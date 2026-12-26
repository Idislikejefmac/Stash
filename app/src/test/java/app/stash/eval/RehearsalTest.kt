package app.stash.eval

import app.stash.TestSupport
import app.stash.ask.AskEngine
import app.stash.ask.Lookups
import app.stash.data.Ids
import app.stash.data.Store
import app.stash.data.SubjectEntity
import app.stash.data.SubjectType
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import kotlinx.coroutines.runBlocking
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
import java.time.ZoneId

/** The rehearsal on an invented database, with a pretend service. Nothing is sent. */
@RunWith(RobolectricTestRunner::class)
class RehearsalTest {
    private val plain = listOf(
        "The marmalade jar is in the pantry", "Bought turnips at Grindlewood market", "The kayak paddle is behind the boiler",
        "Quincunx tiles look nice for the porch", "The gazebo poles are under the stairs", "Watched the herons by the weir",
        "The sewing kit is in the blue hamper", "Planted rhubarb along the fence", "The tent pegs are in the glovebox",
        "Heard a lovely oboe piece at the library", "The spare fuses are in the biscuit tin",
    )
    private val toDo = "Remember to varnish the dinghy tomorrow"
    private val secret = "My diary about the orchard stays with me"
    private val namesPrivate = "Lunch with Zorblat went long"
    private val pinned = "The croquet set is in the loft"
    private val binned = "Sold the old mangle to a neighbour"
    private val every = plain + listOf(toDo, secret, namesPrivate, pinned, binned)

    private val hour = 3_600_000L

    /** An invented copy of the phone's database, in a folder of its own, with its write-ahead file. */
    private fun database(vararg more: Pair<String, Long>): File = runBlocking {
        val name = "invented-${System.nanoTime()}.db"
        val db = TestSupport.fileDb(name)
        val now = System.currentTimeMillis()
        val repo = TestSupport.repo(db)
        suspend fun note(text: String, ago: Long, sensitive: Boolean = false) =
            repo.captures.insertCapture(text, text, sensitive = sensitive, createdAt = now - ago, zone = ZoneId.systemDefault().id).id
        plain.forEachIndexed { i, text -> note(text, (i + 2) * 24 * hour) }
        note(toDo, hour)
        more.forEach { (text, ago) -> note(text, ago) }
        note(secret, 30 * 24 * hour, sensitive = true)
        note(namesPrivate, 31 * 24 * hour)
        val kept = note(pinned, 32 * 24 * hour)
        val gone = note(binned, 33 * 24 * hour)
        val blank = note("x", 34 * 24 * hour)
        db.captures().update(db.captures().get(blank)!!.copy(text = "", rawText = ""))
        db.subjects().insert(SubjectEntity(Ids.new(), SubjectType.PERSON, "Zorblat", "zorblat", sensitive = true, createdAt = now, updatedAt = now))
        val rules = ExtractionPipeline(
            store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { null }, hostedOn = { false }, hasKey = { false },
            networkAvailable = { false },
        )
        rules.runPass()
        db.records().forCapture(kept).forEach { db.records().pinBySystem(it.id, now) }
        repo.captures.softDelete(gone)
        AskEngine(Lookups(repo.ask, { now }, { ZoneId.systemDefault() }), repo.traces, { now }, { ZoneId.systemDefault() }, "test").ask("where is the kayak paddle")
        val folder = TestSupport.tempDir()
        val live = TestSupport.context.getDatabasePath(name)
        // Copied while open, so that some of it is still in the write-ahead file, as in a copy off the phone.
        live.copyTo(File(folder, "stash.db"))
        File(live.path + "-wal").takeIf { it.isFile }?.copyTo(File(folder, "stash.db-wal"))
        db.close()
        folder
    }

    /** Files each note as a fact with one thing and a place; the to-do as a to-do due the next day. */
    private class Pretend(private val inputTokens: Int = 100) {
        var calls = 0
        val poster = HttpPoster { r ->
            calls++
            val asked = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            val words = asked.getString("note")
            val isToDo = words.startsWith("Remember")
            val bought = words.startsWith("Got")
            val happened = words.startsWith("Watched") || bought
            val must = words.startsWith("Must")
            fun said(named: String, strictness: String) = JSONObject().put("said", named).put("named", named).put("weekday", "").put("which", "")
                .put("n", JSONObject.NULL).put("unit", "").put("month", JSONObject.NULL).put("day", JSONObject.NULL)
                .put("year", JSONObject.NULL).put("strictness", strictness).put("time", "")
            val item = JSONObject().put("type", if (isToDo || must) "to_do" else if (happened) "happened" else "fact")
                .put("title", if (bought) words.substringBeforeLast(' ') else words).put("quote", words)
                .put("topic", JSONObject.NULL).put("tags", JSONArray()).put("people", JSONArray())
                .put("place", if (words.contains("Grindlewood")) "Grindlewood market" else "").put("thing", "").put("where", "").put("direction", JSONObject.NULL)
                .put("when", if (isToDo) said("tomorrow", "on") else if (happened && !bought) said("yesterday", "") else JSONObject.NULL)
                .put("readings", JSONArray()).put("other_words", JSONArray()).put("link", JSONObject.NULL).put("sure", "high").put("act", if (bought) "bought" else "none")
                .put("things", JSONArray((if (bought) words.split(" ").drop(1) else listOf(words.split(" ").maxBy { it.length })).map { JSONObject().put("name", it).put("kinds", JSONArray()) }))
                .put("place_kinds", JSONArray()).put("now", bought)
            HttpReply(
                200, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", JSONObject().put("items", JSONArray().put(item)).toString())))
                    .put("stop_reason", "end_turn").put("usage", JSONObject().put("input_tokens", inputTokens).put("output_tokens", 10)).toString(),
            )
        }
    }

    private fun options(db: File, out: File = TestSupport.tempDir(), vararg more: String) =
        Rehearsal.Options.parse(arrayOf("db=${db.path}", "out=${out.path}", *more))

    private fun run(o: Rehearsal.Options, pretend: Pretend?, said: MutableList<String> = mutableListOf()): Rehearsal.Totals = Rehearsal.run(
        o, transport = { pretend?.poster ?: error("a connection was asked for") }, key = { if (pretend == null) error("the key was read") else "invented" },
        say = { said += it }, pause = {},
    )

    private fun report(o: Rehearsal.Options) = o.out.listFiles()!!.single { it.name.startsWith("report-") }.readText()

    private fun hashes(folder: File) = folder.listFiles()!!.sortedBy { it.name }
        .map { it.name to java.security.MessageDigest.getInstance("SHA-256").digest(it.readBytes()).toList() }

    @Test fun aDryRunCountsWhatWouldGoAndSendsNothing() {
        val o = options(database())
        val t = run(o, null)
        assertEquals(12, t.eligible)
        assertEquals(1, t.private)
        assertEquals(1, t.namesPrivate)
        assertEquals(1, t.pinned)
        assertEquals(1, t.noWords)
        assertEquals(1, t.binned)
        assertEquals(0, t.alreadySorted)
        assertEquals(t.live, t.eligible + t.private + t.namesPrivate + t.pinned + t.noWords)
        assertEquals("one request a note: the first ten, then the rest", 12, t.requests)
        assertEquals((plain + toDo).sumOf { it.length }.toLong(), t.noteChars)
        assertTrue(t.requestBytes > t.noteChars)
        assertEquals(1L, t.estimateCents)
        assertEquals(0L, t.costNanos)
        assertEquals(1, t.storedQuestions)
        assertTrue(o.out.listFiles()!!.none { it.name.startsWith("replies-") })
    }

    @Test fun anOutFolderInsideTheRepositoryIsRefused() {
        val db = database()
        val root = Rehearsal.repositoryRoot()
        for (inside in listOf(root, File(root, "app/build/rehearsal"), File(root, "docs"))) {
            val e = assertThrows(Rehearsal.Refusal::class.java) { options(db, inside) }
            assertTrue(e.message!!.contains("inside the repository"))
        }
        assertThrows(Rehearsal.Refusal::class.java) { options(db, db) }
        assertThrows(Rehearsal.Refusal::class.java) { Rehearsal.Options.parse(arrayOf("db=${db.path}")) }
        assertThrows(Rehearsal.Refusal::class.java) { Rehearsal.Options.parse(arrayOf("db=${db.path}", "out=relative")) }
    }

    @Test fun sendingNeedsSendYesAndACapAndAKey() {
        val db = database()
        val out = TestSupport.tempDir()
        assertThrows(Rehearsal.Refusal::class.java) { options(db, out, "maxCents=10") }
        assertThrows(Rehearsal.Refusal::class.java) { options(db, out, "send=true", "maxCents=10") }
        assertThrows(Rehearsal.Refusal::class.java) { options(db, out, "send=", "maxCents=10") }
        assertThrows(Rehearsal.Refusal::class.java) { options(db, out, "send=yes") }
        assertThrows(Rehearsal.Refusal::class.java) { options(db, out, "send=yes", "maxCents=0") }
        assertEquals(Rehearsal.Mode.DRY, options(db, out).mode)
        val send = options(db, out, "send=yes", "maxCents=10")
        assertEquals(Rehearsal.Mode.SEND, send.mode)
        assertThrows(Rehearsal.Refusal::class.java) {
            Rehearsal.run(send, transport = { error("a connection was asked for") }, key = { null }, say = {})
        }
    }

    @Test fun theCapStopsTheRun() {
        // 60,000 tokens in is about 0.6 cents a note, so the second reaches a cap of one cent.
        val pretend = Pretend(inputTokens = 60_000)
        val o = options(database(), TestSupport.tempDir(), "send=yes", "maxCents=1")
        val t = run(o, pretend)
        assertTrue(t.stoppedAtCap)
        assertEquals(2, pretend.calls)
        assertEquals(2, t.sorted)
        assertEquals(10, t.waiting)
        assertEquals(0, t.gaveUp)
    }

    @Test fun theTotalsAreThoseOfTheFiledCopyAndTheQuestionsAreAnswered() {
        val pretend = Pretend()
        val o = options(database(), TestSupport.tempDir(), "send=yes", "maxCents=20", "questions=asked")
        val t = run(o, pretend)
        assertEquals(12, pretend.calls)
        assertEquals(12, t.sorted)
        assertEquals(0, t.gaveUp)
        assertEquals(0, t.waiting)
        assertEquals(12, t.things)
        assertEquals(12, t.notesWithThings)
        assertEquals(0, t.notesAtThingCap)
        assertEquals(1, t.placeSaid)
        assertEquals(12, t.placeSaid + t.placeCarried + t.placeNone)
        assertEquals("what happened was the day before it was said", 1, t.otherDay)
        assertEquals(1, t.toDos)
        assertEquals(1, t.toDosRemind)
        assertEquals(1_200L, t.tokensIn)
        assertEquals(120L, t.tokensOut)
        assertEquals(1, t.questions)
        assertEquals(1, t.bySentence + t.byList + t.notAnswered)
        assertEquals(0, t.notAnswered)
        assertTrue(report(o).contains("Q: where is the kayak paddle"))
    }

    @Test fun theReportCountsWhatAReadThroughLooksFor() {
        val shopping = "Got limes figs dates plums pears kiwis melons guavas leeks radishes onions beets corn okra kale squash " +
            "basil thyme sage flour sugar salt rice lentils"
        val stale = "Must oil the trellis hinges"
        val o = options(database(shopping to 2 * hour, stale to 100 * 24 * hour), TestSupport.tempDir(), "send=yes", "maxCents=20")
        val t = run(o, Pretend())
        assertEquals(14, t.sorted)
        assertEquals(0, t.noDay)
        assertEquals(1, t.titleCutShort)
        assertEquals(1, t.notesAtThingCap)
        assertEquals(1, t.boughtNoShop)
        assertEquals(2, t.toDos)
        assertEquals(1, t.toDosOpen)
        assertEquals(1, t.toDosStopped)
        assertEquals(1, t.toDosRemind)
        val text = report(o)
        for (line in listOf(
            "items with no day: 0", "items whose title is the note cut short: 1", "notes at the cap of 24 for one item: 1",
            "purchase items with no shop: 1", "to-dos found: 2; open: 1; stopped at once: 1; would now remind: 1",
        )) assertTrue(line, text.contains(line))
        val lines = text.lines()
        assertTrue(lines.any { it.startsWith("    event |") && it.endsWith("| now") })
        assertTrue(lines.any { it.startsWith("    task |") && it.endsWith("| expired, quiet") })
    }

    @Test fun aReplayFilesAsTheRecordedRunDidAndSendsNothing() {
        val db = database()
        val sent = options(db, TestSupport.tempDir(), "send=yes", "maxCents=20")
        val first = run(sent, Pretend())
        val recording = sent.out.listFiles()!!.single { it.name.startsWith("replies-") }
        assertFalse("no key in the recording", recording.readText().contains("x-api-key"))
        val replayed = options(db, TestSupport.tempDir(), "replay=${recording.path}")
        val again = run(replayed, null)
        assertEquals(0, again.notRecorded)
        assertEquals(first.sorted, again.sorted)
        fun notes(o: Rehearsal.Options) = report(o).substringAfter("=== NOTES ===")
        assertEquals(notes(sent), notes(replayed))
        assertEquals(first.copy(databaseVersion = 0), again.copy(databaseVersion = 0))
    }

    @Test fun aReplayFindsAReplyByTheNotesWordsWhenTheRequestHasChanged() {
        val db = database()
        val sent = options(db, TestSupport.tempDir(), "send=yes", "maxCents=20")
        run(sent, Pretend())
        val recorded = sent.out.listFiles()!!.single { it.name.startsWith("replies-") }.readText()
        fun replay(change: (JSONArray) -> Unit): Pair<Rehearsal.Totals, String> {
            val file = File(TestSupport.tempDir(), "changed.json")
            file.writeText(JSONObject(recorded).also { change(it.getJSONArray("exchanges")) }.toString())
            val o = options(db, TestSupport.tempDir(), "replay=${file.path}")
            return run(o, null) to report(o)
        }

        // One note went with another word list when it was recorded than it does now.
        val (t, text) = replay { a ->
            val exchange = a.getJSONObject(a.length() - 1)
            val body = JSONObject(exchange.getString("request"))
            val content = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0)
            content.put("text", JSONObject(content.getString("text")).put("word_list", JSONArray().put("Quibblewick")).toString())
            exchange.put("request", body.toString())
        }
        assertEquals(1, t.matchedByWords)
        assertEquals(0, t.notRecorded)
        assertEquals(12, t.sorted)
        assertTrue(text.contains("replies matched by the note's words only (the request differed): 1"))
        assertTrue(text.contains("requests with no recorded reply: 0"))

        // A note with no recorded exchange at all.
        val (gone, _) = replay { a -> a.remove(a.length() - 1) }
        assertEquals(0, gone.matchedByWords)
        assertTrue(gone.notRecorded > 0)
        assertEquals(11, gone.sorted)
    }

    @Test fun theGivenFolderIsLeftAsItWas() {
        val db = database()
        val before = hashes(db)
        run(options(db), null)
        run(options(db, TestSupport.tempDir(), "send=yes", "maxCents=20"), Pretend())
        assertEquals(before, hashes(db))
    }

    @Test fun noWordOfANoteOrAQuestionReachesTheConsole() {
        val db = database()
        val said = mutableListOf<String>()
        val console = java.io.ByteArrayOutputStream()
        val was = System.out to System.err
        System.setOut(java.io.PrintStream(console, true))
        System.setErr(java.io.PrintStream(console, true))
        try {
            run(options(db, TestSupport.tempDir(), "send=yes", "maxCents=20", "questions=asked"), Pretend(), said)
            run(options(db, TestSupport.tempDir(), "questions=asked"), null, said)
        } finally {
            System.setOut(was.first)
            System.setErr(was.second)
        }
        val all = (said.joinToString("\n") + console).lowercase()
        assertTrue(said.isNotEmpty())
        val words = (every + "where is the kayak paddle" + "Zorblat").flatMap { it.lowercase().split(" ") }.filter { it.length > 5 }
        val allowed = setOf("remember", "tomorrow")
        for (w in words - allowed) assertFalse("the console has '$w'", Regex("\\b$w\\b").containsMatchIn(all))
    }
}
