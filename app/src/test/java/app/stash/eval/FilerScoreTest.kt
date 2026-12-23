package app.stash.eval

import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(60, cases.size); assertEquals(60, cases.map { it.id }.toSet().size)
        for (c in cases) for (e in c.items) {
            assertTrue(c.id, app.stash.domain.ExtractionChecks.quoteInText(e.word, c.text))
            // Everything expected is said there, but for what comes from the note before.
            if (e.from == null) for (x in e.things.orEmpty() + listOfNotNull(e.place?.takeIf { it.isNotEmpty() })) assertTrue("${c.id} $x", app.stash.domain.ExtractionChecks.quoteInText(x, c.text))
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
                val type = when (kind) { "EVENT" -> "happened"; "TASK" -> "to_do"; "PLACED" -> "where_it_is"; else -> kind.lowercase() }
                val said = if (e.from == null) e else e.copy(things = if (e.from.name == "CORRECTED") emptyList() else e.things, place = if (e.from.name == "CORRECTED") e.place else "")
                val before = cases[cases.indexOf(c) - if (c.id == "k30") 2 else 1.coerceAtMost(cases.indexOf(c))]
                val link = e.link?.name?.lowercase() ?: if (e.from != null) "adds_to" else null
                JSONObject(
                    """{"type":"$type","title":"","topic":null,"tags":[],"people":[],"where":"","direction":null,"when":null,"readings":[],"other_words":[],"link":null,"sure":"high"}""",
                ).put("quote", c.text).put("act", e.act?.takeIf { it.isNotEmpty() && e.from?.name != "CORRECTED" } ?: "none").put("now", e.now == true)
                    .put("place", said.place.orEmpty()).put("thing", if (kind == "PLACED") said.things!!.first() else "").put("where", if (kind == "PLACED") "in the garage drawer" else "")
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

    @Test fun oneWrongIsAllowedAndANoteFiledByThePhoneOrNotRunIsNotAPass() {
        assertTrue(marks { id, o -> if (id == "k01") o.put("act", "paid") }.passed)
        val r = marks { id, o -> if (id == "k05") o.put("quote", "not in the note") }
        assertFalse(r.passed); assertTrue(r.lines.any { it.endsWith("not marked: k05") })
        assertFalse(KindsScore.grade(cases, emptyList()).passed)
    }

    @Test fun noTestTaskCanRunItAndOnlyMainStartsIt() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("""tasks.withType<Test>().configureEach { exclude("**/FilerScoreRun*") }"""))
        assertEquals(null, System.getProperty(FilerScoreRun.STARTED))
        assertEquals(FilerScore.Options(5, 3, null), FilerScore.Options.parse(arrayOf("cases=5", "maxCents=3")))
    }
}
