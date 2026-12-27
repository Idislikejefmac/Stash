package app.stash.eval

import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Card 46 item 8: the scoring run with a fake service, so that the command is known to work before it is paid for. */
@RunWith(RobolectricTestRunner::class)
class FilerScoreTest {
    private fun note(id: String, text: String, privacy: String = "no", held: Boolean = false) =
        EvalCorpus.Note(id, 40.0 - id.drop(1).toInt(), text, privacy, emptyList(), held, emptyList())

    private val notes = listOf(
        note("n001", "The Alvarinho is lovely with fish"),
        note("n002", "A secret thing", privacy = "said"),
        note("n003", "Held out words", held = true),
        note("n004", "I saw a heron by the canal"),
    )

    @Test fun itFilesCountsRecordsAndReplays() {
        val bodies = mutableListOf<String>()
        val service = HttpPoster { r ->
            bodies += r.body
            val asked = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            val item = JSONObject(
                """{"type":"musing","title":"A thought","quote":"","topic":null,"tags":[],"people":[],"place":"","thing":"","where":"",
                   "direction":null,"when":null,"readings":[],"other_words":[],"link":null,"sure":"low","act":"none","things":[],"place_kinds":[],"now":false}""",
            ).put("quote", asked.getString("note"))
            HttpReply(
                200, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", JSONObject().put("items", JSONArray().put(item)).toString())))
                    .put("stop_reason", "end_turn").put("usage", JSONObject().put("input_tokens", 10_000).put("output_tokens", 1_000)).toString(),
            )
        }
        val recorder = AssistantScore.Recorder(service)
        val said = mutableListOf<String>()
        val asked = mutableListOf<String>()
        assertEquals(2, FilerScore.run(notes, FilerScore.Options(cases = 5), recorder.poster, "secret-key", { asked += it; recorder.question = it }) { said += it })
        assertEquals(listOf("n001", "n004"), asked)
        assertEquals(2, bodies.size)
        assertFalse(bodies.any { "secret thing" in it || "Held out" in it })
        assertTrue(said.toString(), said.any { it == "tokens: 20000 in, 2000 out; cost \$0.00300, \$0.00150 a note" })
        assertFalse((said + recorder.json()).any { "secret-key" in it })

        val again = AssistantScore.Replayer(recorder.json())
        assertEquals(2, FilerScore.run(notes, FilerScore.Options(cases = 5), again.poster, "x", { again.question = it }) { })
        assertEquals("nothing was sent for the replay", 2, bodies.size)
    }

    // ---------- card 52: the sentences and their marks

    private val cases = KindsScore.load()

    @Test fun theSentencesAreWellFormedAndNotOfTheCorpus() {
        assertEquals((1..89).map { "k%02d".format(it) }, cases.map { it.id })
        for (c in cases) for (e in c.items) {
            assertTrue(c.id, app.stash.domain.ExtractionChecks.quoteInText(e.word, c.text))
            // Everything expected is said there, but for what comes from the note before.
            if (e.from == null) for (x in e.things.orEmpty() + listOfNotNull(e.place?.takeIf { it.isNotEmpty() }, e.atPlace)) assertTrue("${c.id} $x", app.stash.domain.ExtractionChecks.quoteInText(x, c.text))
        }
        val notes = KindsScore.notes(cases)
        assertEquals(cases.map { it.id }, notes.sortedByDescending { it.daysAgo }.map { it.id })
        assertEquals(0.0, notes.last().daysAgo, 0.0)
        assertEquals(FilerScore.Options(Int.MAX_VALUE, 10, null, "kinds"), FilerScore.Options.parse(arrayOf("set=kinds")))
    }

    /** A service that files every sentence as expected, or as [change] makes it. Hand-made replies; nothing is sent. */
    private fun marks(change: (String, JSONObject) -> Unit = { _, _ -> }): KindsScore.Report {
        val byText = cases.associateBy { it.text }
        val service = HttpPoster { r ->
            val asked = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            val c = byText.getValue(asked.getString("note"))
            val related = asked.getJSONArray("related")
            fun numberOf(text: String) = (0 until related.length()).map { related.getJSONObject(it) }.first { text == it.getString("words") }.getInt("n")
            val items = JSONArray(c.items.map { e ->
                val kind = e.kinds.first().name
                val type = when (kind) { "EVENT" -> "happened"; "TASK" -> if (e.remind == true) "reminder" else "to_do"; "OTHER" -> "unsure"; "REFERENCE" -> "fact"; "PLACED" -> "where_it_is"; else -> kind.lowercase() }
                val said = if (e.from == null) e else e.copy(things = if (e.from.name == "CORRECTED") emptyList() else e.things, place = if (e.from.name == "CORRECTED") e.place else "")
                val before = cases[cases.indexOf(c) - if (c.id == "k30") 2 else 1.coerceAtMost(cases.indexOf(c))]
                val link = e.link?.name?.lowercase() ?: if (e.from != null) "adds_to" else null
                JSONObject(
                    """{"type":"$type","title":"","topic":null,"tags":[],"people":[],"where":"","direction":null,"when":null,"readings":[],"other_words":[],"link":null,"sure":"high"}""",
                ).put("quote", c.text).put("act", e.act?.takeIf { it.isNotEmpty() && e.from?.name != "CORRECTED" } ?: "none").put("now", e.now == true)
                    .put("place", said.atPlace ?: said.place.orEmpty()).put("thing", if (kind == "PLACED") said.things!!.first() else "").put("where", if (kind == "PLACED") "in the garage drawer" else "")
                    .put("things", JSONArray(said.things.orEmpty().map { JSONObject().put("name", it).put("kinds", JSONArray()) }))
                    .put("place_kinds", JSONArray(e.placeKinds.orEmpty().take(1).map { it.replyName }))
                    .apply {
                        val day = e.day?.toIntOrNull()
                        if (e.day == "last_week" || (day != null && day < 0)) put(
                            "when", JSONObject().put("said", "then").put("named", "").put("weekday", "").put("which", if (day == null) "last" else "").put("n", day?.let { -it } ?: JSONObject.NULL)
                                .put("unit", if (day == null) "week" else "day").put("month", JSONObject.NULL).put("day", JSONObject.NULL).put("year", JSONObject.NULL).put("strictness", "").put("time", ""),
                        )
                        if (link != null) put("link", JSONObject().put("kind", link).put("to", numberOf(before.text)))
                    }.also { change(c.id, it) }
            })
            HttpReply(
                200, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", JSONObject().put("items", items).toString())))
                    .put("stop_reason", "end_turn").put("usage", JSONObject().put("input_tokens", 10).put("output_tokens", 1)).toString(),
            )
        }
        val filed = mutableListOf<KindsScore.Filed>()
        FilerScore.run(KindsScore.notes(cases), FilerScore.Options.parse(arrayOf("set=kinds")), service, "k", { }, { filed += it }) { }
        return KindsScore.grade(cases, filed)
    }

    @Test fun aPerfectFilerPassesEveryMeasure() {
        val r = marks()
        assertTrue(r.lines.joinToString("\n"), r.passed)
        assertTrue(r.lines.joinToString("\n"), r.lines.dropLast(1).all { ": 0 of " in it })
    }

    @Test fun eachFaultFailsItsOwnFloor() {
        fun failed(change: (String, JSONObject) -> Unit) = marks(change).also { assertFalse(it.passed) }.lines.filter { it.startsWith("FAIL") }.map { it.substringAfter("FAIL ").substringBefore(":") }
        assertEquals(listOf("place, act or type wrong"), failed { id, o -> if (id in setOf("k01", "k02")) o.put("act", "paid") })
        assertEquals(listOf("things missed"), failed { _, o -> if (o.getString("type") == "happened") o.put("things", JSONArray()) })
        assertEquals(listOf("bought against to-buy confused"), failed { id, o -> if (id == "k13") o.put("type", "happened") })
        assertEquals(listOf("bought against to-buy confused"), failed { id, o -> if (id == "k21") o.put("act", "bought") })
        assertEquals(listOf("now on a past purchase"), failed { id, o -> if (id == "k11") o.put("now", true) })
        assertEquals(listOf("place of the wrong parent kind"), failed { id, o -> if (id == "k01") o.put("place_kinds", JSONArray(listOf("restaurant"))) })
        assertEquals(listOf("place of a wrong kind"), failed { id, o -> if (id in setOf("k01", "k02", "k03", "k04")) o.put("place_kinds", JSONArray(listOf("pet_store"))) })
    }

    /** Card 52b's two marks, told with no floor, and marked only where a sentence expects them. */
    @Test fun aReminderAndAnOutingAreMarkedWhereExpected() {
        fun line(name: String, change: (String, JSONObject) -> Unit = { _, _ -> }) = marks(change).also { assertTrue(it.lines.joinToString("\n"), it.passed) }.lines.single { "$name:" in it }.trim()
        val remind = "reminder and to-do confused"
        assertEquals("$remind: 0 of 2", line(remind))
        assertEquals("$remind: 1 of 2  k77", line(remind) { id, o -> if (id == "k77") o.put("type", "to_do") })
        assertEquals("$remind: 1 of 2  k78", line(remind) { id, o -> if (id == "k78") o.put("type", "reminder") })
        val place = "to-do's place, or outing, wrong or missing"
        assertEquals("$place: 0 of 2", line(place))
        assertEquals("the first word may be there or not", "$place: 0 of 2", line(place) { id, o -> if (id == "k79") o.put("place", "on my next errand") })
        assertEquals("the phone finds the words itself, but the model did not", "$place: 1 of 2  k79", line(place) { id, o -> if (id == "k79") o.put("place", "") })
    }

    // ---------- card 52b: card 58's notes against their stand-in

    /** Records a run on the pretend service, changed by [change], and gives the report of its replay. */
    private fun spoken(change: (String, JSONArray) -> Unit = { _, _ -> }): List<String> {
        val notes = SpokenSet.notes()
        val filed = SpokenSet.filed().onEach { (id, items) -> change(id, items) }
        // The stand-in leaves s45 unanswered; the real service answers it, here with another note's one plain item in its words.
        val s45 = JSONObject(filed.getValue("s08").getJSONObject(0).toString()).put("quote", notes.single { it.id == "s45" }.text)
        val service = SpokenSet.Service(notes, filed + ("s45" to JSONArray().put(s45)))
        val o = FilerScore.Options.parse(arrayOf("set=spoken"))
        val recorder = AssistantScore.Recorder(service.poster)
        FilerScore.runSpoken(o, recorder.poster, "k", { recorder.question = it }) { }
        val sent = service.requests.toMap()
        assertEquals(notes.map { it.id }.toSet() - SpokenSet.PRIVATE, sent.keys)
        assertEquals(emptyList<String>(), service.faults)
        val again = AssistantScore.Replayer(recorder.json())
        val said = mutableListOf<String>()
        FilerScore.runSpoken(o, again.poster, "x", { again.question = it }) { said += it }
        assertEquals("nothing was sent for the replay", sent, service.requests.toMap())
        return said.dropWhile { !it.startsWith("against the hand-written") }.drop(1)
    }

    @Test fun theSpokenSetSaysWhereAReplyDiffersFromTheStandIn() {
        assertEquals(listOf("s45: no line in the stand-in", "as the stand-in: 44 of 45 notes"), spoken())
        val said = spoken { id, items ->
            val o = items.getJSONObject(0)
            when (id) {
                "s01" -> o.put("place", "").put("act", "none")
                "s02" -> items.remove(0)
                "s08" -> items.put(JSONObject(o.toString()).put("quote", "Testing"))
                "s21" -> o.put("type", "fact")
                // The stand-in gives the candles no when (card 52b), so here the reply is the one that gives it.
                "s32" -> o.put("when", JSONObject("""{"said": "December 12th", "named": "", "weekday": "", "which": "", "n": null, "unit": "", "month": 12, "day": 12, "year": null, "strictness": "on", "time": ""}"""))
                "s37" -> o.getJSONArray("things").remove(13)
            }
        }
        assertEquals(
            listOf(
                """s01: act bought / none ("We're at Halloran's and we got oat milk,"); place Halloran's / - ("We're at Halloran's and we got oat milk,")""",
                """s02: item missing "Made pancakes, the last of the blueberries went into them"""",
                """s08: item added "Testing"""",
                """s21: type happened / fact ("Took the allergy pill at seven thirty.")""",
                """s32: when none / given ("Got the beeswax candles and the long mat")""",
                """s37: things 14 / 13 ("Okay we are at Halloran's and we got pap")""",
                "s45: no line in the stand-in",
                "as the stand-in: 38 of 45 notes; differences: act 1, place 1, item missing 1, item added 1, type 1, when 1, things 1",
            ),
            said,
        )
    }

    @Test fun oneWrongIsAllowedAndANoteFiledByThePhoneOrNotRunIsNotAPass() {
        assertTrue(marks { id, o -> if (id == "k01") o.put("act", "paid") }.passed)
        val r = marks { id, o -> if (id == "k05") o.put("quote", "not in the note") }
        assertFalse(r.passed); assertTrue(r.lines.any { it.endsWith("not marked: k05") })
        assertFalse(KindsScore.grade(cases, emptyList()).passed)
    }

    // ---------- card 65: chosen notes only, and a note asked again

    @Test fun chosenNotesOfTheSpokenSetOnly() {
        fun parse(vararg a: String) = FilerScore.Options.parse(arrayOf(*a))
        assertEquals(listOf("s10", "s25"), parse("set=spoken", "only=s10,s25").only)
        assertEquals(null, parse("set=spoken").only)
        for (bad in listOf(
            arrayOf("only=s10"), arrayOf("set=kinds", "only=s10"), arrayOf("set=scorecard", "only=s10"),
            arrayOf("set=spoken", "only=s10,s99"), arrayOf("set=spoken", "only="), arrayOf("set=spoken", "only=${SpokenSet.PRIVATE}"),
        )) assertThrows(bad.joinToString(), IllegalArgumentException::class.java) { parse(*bad) }
    }

    @Test fun onlyThoseNotesAreSentAndTheOneAskedAgainSaysSo() {
        val notes = SpokenSet.notes()
        val pretend = SpokenSet.Service(notes, SpokenSet.filed())
        val limits = mutableListOf<Pair<String, Int>>()
        // The first asking of s25 comes back cut.
        val service = HttpPoster { r ->
            val id = SpokenSet.noteOf(notes, SpokenSet.asked(r))!!.id
            val limit = JSONObject(r.body).getInt("max_tokens")
            limits += id to limit
            if (id != "s25" || limit > 4_000) pretend.poster.post(r) else HttpReply(
                200, JSONObject().put("content", JSONArray()).put("stop_reason", "max_tokens")
                    .put("usage", JSONObject().put("input_tokens", 700).put("output_tokens", 4_000)).toString(),
            )
        }
        val said = mutableListOf<String>()
        val o = FilerScore.Options.parse(arrayOf("set=spoken", "only=s10,s25"))
        assertEquals(2, FilerScore.runSpoken(o, service, "k", { }) { said += it })
        assertEquals(listOf("s10" to 4_000, "s25" to 4_000, "s25" to 16_000), limits.sortedBy { it.first })
        assertTrue(said.toString(), said.single { it.startsWith("s10 (") }.startsWith("s10 (model; 10 in, 1 out, "))
        assertFalse("asked again" in said.single { it.startsWith("s10 (") })
        val line = said.single { it.startsWith("s25 (") }
        assertTrue(line, line.startsWith("s25 (model; 710 in, 4001 out, "))
        assertTrue(line, Regex("""; asked again: first 700 in, 4000 out; second 10 in, 1 out, \d+\.\d s\) """).containsMatchIn(line))
        assertTrue(said.toString(), "filed 2 of 2 notes, 2 by the model" in said)
    }

    @Test fun theFirstRoomCanBeCutOnlyForChosenNotes() {
        fun parse(vararg a: String) = FilerScore.Options.parse(arrayOf(*a))
        assertEquals(null, parse("set=spoken", "only=s10").firstTokens)
        for (n in listOf(200, 1500, 4000)) assertEquals(n, parse("set=spoken", "only=s10", "firstTokens=$n").firstTokens)
        for (bad in listOf("199", "4001", "1500.5", "many", "")) {
            assertThrows(bad, IllegalArgumentException::class.java) { parse("set=spoken", "only=s10", "firstTokens=$bad") }
        }
        assertThrows(IllegalArgumentException::class.java) { parse("set=spoken", "firstTokens=1500") }
        assertThrows(IllegalArgumentException::class.java) { parse("firstTokens=1500") }
    }

    @Test fun aCutFirstRoomGoesWithTheFirstRequestAndTheReportSaysSo() {
        val notes = SpokenSet.notes()
        val pretend = SpokenSet.Service(notes, SpokenSet.filed())
        val limits = mutableListOf<Int>()
        val service = HttpPoster { r ->
            val limit = JSONObject(r.body).getInt("max_tokens")
            limits += limit
            if (limit >= 16_000) pretend.poster.post(r) else HttpReply(
                200, JSONObject().put("content", JSONArray()).put("stop_reason", "max_tokens")
                    .put("usage", JSONObject().put("input_tokens", 700).put("output_tokens", limit)).toString(),
            )
        }
        val said = mutableListOf<String>()
        val o = FilerScore.Options.parse(arrayOf("set=spoken", "only=s25", "firstTokens=1500"))
        assertEquals(1, FilerScore.runSpoken(o, service, "k", { }) { said += it })
        assertEquals(listOf(1_500, 16_000), limits)
        assertTrue(said.first(), said.first().startsWith("NOT AN ORDINARY RUN") && "cut to 1500 tokens" in said.first())
        assertTrue(said.toString(), said.any { "asked again: first 700 in, 1500 out; second 10 in, 1 out" in it })
    }

    @Test fun noTestTaskCanRunItAndOnlyMainStartsIt() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("""tasks.withType<Test>().configureEach { exclude("**/FilerScoreRun*") }"""))
        assertEquals(null, System.getProperty(FilerScoreRun.STARTED))
        assertEquals(FilerScore.Options(5, 3, null), FilerScore.Options.parse(arrayOf("cases=5", "maxCents=3")))
    }
}
