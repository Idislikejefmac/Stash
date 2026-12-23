package app.stash

import app.stash.ask.AskTools
import app.stash.ask.Lookups
import app.stash.ask.ToolCall
import app.stash.data.CaptureEntity
import app.stash.data.CaptureSource
import app.stash.data.DueKind
import app.stash.data.ExtractionRunner
import app.stash.data.LinkKind
import app.stash.data.LinkState
import app.stash.data.RecordEntity
import app.stash.data.Repository
import app.stash.data.StashDatabase
import app.stash.data.Violation
import app.stash.data.ViolationKind
import app.stash.domain.CheckedRecord
import app.stash.domain.DateExpr
import app.stash.domain.DateResolver
import app.stash.domain.ExtractedLink
import app.stash.domain.ExtractedRecord
import app.stash.domain.ExtractionChecks
import app.stash.domain.ExtractionJson
import app.stash.domain.NoteKind
import app.stash.domain.ProjectionContext
import app.stash.domain.Projector
import app.stash.domain.RecordKind
import app.stash.model.ExtractResult
import app.stash.model.hosted.anthropic.Rendered
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Card 45: what the filer returns, from the extraction shape through the checks to the rows, the index and the lookups. */
@RunWith(RobolectricTestRunner::class)
class FiledFieldsTest {
    private val clock = FakeClock(Instant.parse("2026-11-11T12:00:00Z").toEpochMilli()) // a Wednesday
    private lateinit var db: StashDatabase
    private lateinit var repo: Repository

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
    }

    @After fun tearDown() = db.close()

    private val fresh = listOf(RecordKind.MUSING, RecordKind.OPINION, RecordKind.SOMEDAY)

    /** Says [text] and files it as a pretend model would. */
    private suspend fun file(text: String, vararg records: ExtractedRecord, capture: CaptureEntity? = null): List<RecordEntity> {
        val c = capture ?: repo.captures.insertCapture(rawText = text, text = text, source = CaptureSource.TYPED, sensitive = false)
        val out = ExtractionRunner(db, repo.records, clock) { ZoneOffset.UTC }
            .run(c.id, "fake") { _, _ -> ExtractResult.Ok(records.toList(), ExtractionJson.serialise(records.toList())) }
        assertTrue(out.toString(), out is ExtractionRunner.Outcome.Stored)
        return db.records().forCapture(c.id)
    }

    // ---------------------------------------------------------------- the shape

    private val full = ExtractedRecord(
        RecordKind.TASK, "Buy a dog lead", "buy a dog lead", topic = "pet", otherWords = listOf("leash", "walkies"), remind = true,
        link = ExtractedLink(LinkKind.CORRECTS, "R3"), due = DateExpr("at 3", time = "15:00"),
    )

    @Test fun everyNewFieldGoesThroughJsonAndBack() {
        val all = LinkKind.entries.map { full.copy(link = ExtractedLink(it, "R1")) } + full.copy(remind = false) +
            fresh.map { ExtractedRecord(it, "t", "q") }
        assertEquals(all, ExtractionJson.parse(ExtractionJson.serialise(all)))
    }

    @Test fun aVersion1ObjectReadsAsBefore() {
        val v1 = """{"records":[{"kind":"idea","title":"A kite","quote":"a kite","aliases":["glider"],"tags":["toys"],"sure":"high","readings":[],"due":null}]}"""
        val r = ExtractionJson.parse(v1)!!.single()
        assertEquals(ExtractedRecord(RecordKind.IDEA, "A kite", "a kite", aliases = listOf("glider"), tags = listOf("toys"), sure = app.stash.data.Confidence.HIGH), r)
    }

    @Test fun aLinkWithoutAKnownKindOrALabelIsNoLinkAndOtherWordsMustBeAList() {
        fun parsed(extra: String) = ExtractionJson.parse("""{"records":[{"kind":"idea","title":"t","quote":"q",$extra}]}""")
        assertNull(parsed(""""link":{"kind":"eats","to":"R1"}""")!!.single().link)
        assertNull(parsed(""""link":{"kind":"finishes","to":null}""")!!.single().link)
        assertNull(parsed(""""other_words":"leash""""))
    }

    // ---------------------------------------------------------------- the checks

    @Test fun eachNewCheckBothWays() {
        fun check(r: ExtractedRecord, labels: Set<String> = setOf("R3")) = ExtractionChecks.check(listOf(r), "buy a dog lead", linkLabels = labels).single()
        assertEquals(CheckedRecord(full), check(full))
        assertEquals("pet", check(full.copy(topic = " Pet ")).record.topic)
        assertEquals(full.copy(topic = null), check(full.copy(topic = "boats")).record)
        assertNull(check(full.copy(kind = RecordKind.SOMEDAY)).record.remind)
        assertEquals(full.copy(link = null), check(full, labels = setOf("R1")).record)
        assertNull(check(full, labels = emptySet()).attention)
    }

    // ---------------------------------------------------------------- the time

    private fun remindAt(expr: DateExpr?, said: String, zone: String = "UTC"): String? =
        DateResolver.remindAt(expr, Instant.parse(said).toEpochMilli(), ZoneId.of(zone))?.let { Instant.ofEpochMilli(it).toString() }

    @Test fun theReminderTimeIsOnTheDayHeSaidOrTheNextSuchTime() {
        val wed = "2026-11-11T12:00:00Z"
        assertEquals("2026-11-12T15:00:00Z", remindAt(DateExpr("Thursday at 3", weekday = "thu", time = "15:00"), wed))
        assertEquals("2026-11-12T15:00:00Z", remindAt(DateExpr("by Thursday at 3", weekday = "thu", strictness = "by", time = "15:00"), wed))
        assertEquals("2026-11-14T09:00:00Z", remindAt(DateExpr("this weekend at 9", named = "this_weekend", time = "09:00"), wed))
        val at3 = DateExpr("at 3", time = "15:00")
        assertEquals("2026-11-11T15:00:00Z", remindAt(at3, wed))
        assertEquals("2026-11-12T15:00:00Z", remindAt(at3, "2026-11-11T15:00:00Z"))
        assertEquals("2026-11-12T15:00:00Z", remindAt(at3, "2026-11-11T20:00:00Z"))
        for (none in listOf(null, DateExpr("Thursday", weekday = "thu"), at3.copy(time = "25:00"), at3.copy(time = "3pm"), at3.copy(named = "someday"), at3.copy(named = "soon"), at3.copy(month = 2, day = 31))) {
            assertNull(none.toString(), remindAt(none, wed))
        }
    }

    @Test fun aroundMeansTheDayHeSaid() {
        val wed = "2026-11-11T12:00:00Z"
        assertEquals("2026-11-25T09:00:00Z", remindAt(DateExpr("in about two weeks at 9", n = 2, unit = "week", strictness = "around", time = "09:00"), wed))
        assertEquals("2026-11-12T09:00:00Z", remindAt(DateExpr("in about a day at 9", n = 1, unit = "day", strictness = "around", time = "09:00"), wed))
        assertEquals("2026-12-11T09:00:00Z", remindAt(DateExpr("in about a month at 9", n = 1, unit = "month", strictness = "around", time = "09:00"), wed))
        assertEquals("2026-11-13T09:00:00Z", remindAt(DateExpr("around Friday at 9", weekday = "fri", strictness = "around", time = "09:00"), wed))
    }

    @Test fun aReminderIsNeverInThePast() {
        val wed = "2026-11-11T12:00:00Z"
        val nine = DateExpr("at 9", time = "09:00")
        assertEquals("today", "2026-11-12T09:00:00Z", remindAt(nine.copy(named = "today"), wed))
        assertEquals("this week", "2026-11-12T09:00:00Z", remindAt(nine.copy(named = "this_week"), wed))
        assertEquals("yesterday", "2026-11-11T15:00:00Z", remindAt(nine.copy(named = "yesterday", time = "15:00"), wed))
        assertEquals("this Wednesday", "2026-11-18T09:00:00Z", remindAt(nine.copy(weekday = "wed", which = "this"), wed))
        assertEquals("last Monday", "2026-11-16T09:00:00Z", remindAt(nine.copy(weekday = "mon", which = "last"), wed))
        assertEquals("in 0 days", "2026-11-12T09:00:00Z", remindAt(nine.copy(n = 0, unit = "day"), wed))
        assertEquals("11 November", "2027-11-11T09:00:00Z", remindAt(nine.copy(month = 11, day = 11), wed))
        assertEquals("the 11th", "2026-12-11T09:00:00Z", remindAt(nine.copy(day = 11), wed))
        assertEquals("in November", "2026-11-12T09:00:00Z", remindAt(nine.copy(month = 11), wed))
        assertNull("a year gone by", remindAt(nine.copy(month = 3, day = 1, year = 2026), wed))
        // At that very minute it is already too late.
        assertEquals("2026-11-12T09:00:00Z", remindAt(nine.copy(named = "today"), "2026-11-11T09:00:00Z"))
    }

    @Test fun theTopicOtherIsNotAWordToFindANoteBy() = runBlocking {
        val r = file("the gate squeaks", ExtractedRecord(RecordKind.IDEA, "the gate squeaks", "the gate squeaks", topic = "other")).single()
        assertEquals("other", r.topic)
        assertTrue(repo.index.search("other").isEmpty())
        assertEquals("3 things for someday", "3 " + app.stash.ask.AnswerWriter.kindWord("SOMEDAY", 3))
        assertEquals("1 thing for someday", "1 " + app.stash.ask.AnswerWriter.kindWord("SOMEDAY", 1))
    }

    @Test fun theReminderTimeIsInTheZoneTheNoteWasMadeIn() {
        // 02:00 UTC on Thursday is still Wednesday evening in Phoenix (UTC-7).
        val said = "2026-11-12T02:00:00Z"
        assertEquals("2026-11-12T22:00:00Z", remindAt(DateExpr("tomorrow at 3", named = "tomorrow", time = "15:00"), said, "America/Phoenix"))
        assertEquals("2026-11-12T04:00:00Z", remindAt(DateExpr("at 9", time = "21:00"), said, "America/Phoenix"))
        assertEquals("2026-11-12T22:00:00Z", remindAt(DateExpr("at 3", time = "15:00"), said, "America/Phoenix"))
    }

    // ---------------------------------------------------------------- the rows

    @Test fun aMusingAndAReminderAreStoredFoundAndOnlyTheReminderIsNudged() = runBlocking {
        val (musing, reminder) = file(
            "Funny how the dog lead always tangles. Remind me on Friday at 3 to oil the gate",
            ExtractedRecord(RecordKind.MUSING, "The dog lead always tangles", "Funny how the dog lead always tangles", topic = "pet", otherWords = listOf("leash"), link = ExtractedLink(LinkKind.ADDS_TO, "R1")),
            ExtractedRecord(RecordKind.TASK, "Oil the gate", "Remind me on Friday at 3 to oil the gate", topic = "home", remind = true, due = DateExpr("Friday at 3", weekday = "fri", time = "15:00")),
        )
        assertEquals(RecordKind.MUSING, musing.kind)
        assertEquals("pet", musing.topic); assertEquals("[\"leash\"]", musing.otherWords)
        assertNull(musing.linkKind); assertNull(musing.linkRecordId); assertNull(musing.linkState) // nothing was offered
        assertNull(db.tasks().get(musing.id))
        assertEquals(setOf(musing.id), repo.index.search("leash").map { it.docId }.toSet())
        assertEquals(setOf(musing.id), repo.index.search("pets").map { it.docId }.toSet())
        val t = db.tasks().get(reminder.id)!!
        assertTrue(t.remind)
        assertEquals(Instant.parse("2026-11-13T15:00:00Z").toEpochMilli(), t.remindAt)
        assertEquals(DueKind.ON, t.dueKind); assertEquals("2026-11-13", t.nextNudgeOn)
        assertEquals(listOf(reminder.id), repo.ask.tasks(includeSensitive = false).map { it.record.id })
        assertTrue(repo.consistency.run().isEmpty())
        // The phone's own search, as a question uses it.
        val hit = Lookups(repo.ask, clock::now, { ZoneOffset.UTC }).searchNotes("leash", includeSensitive = false).first()
        assertEquals(musing.id, hit.recordId); assertEquals("pet", hit.topic)
    }

    @Test fun aTaskHeOnlyMeansToDoIsNotAReminder() = runBlocking {
        val r = file("oil the gate tomorrow at 3", ExtractedRecord(RecordKind.TASK, "Oil the gate", "oil the gate tomorrow at 3", due = DateExpr("tomorrow at 3", named = "tomorrow", time = "15:00"))).single()
        val t = db.tasks().get(r.id)!!
        assertFalse(t.remind); assertNull(t.remindAt)
    }

    @Test fun aLinkIsWrittenOnlyForALabelThatWasOffered() {
        val capture = CaptureEntity("c", clock.now(), clock.now(), rawText = "x", text = "x")
        fun project(related: Map<String, String>) = Projector.project(
            capture, "x", listOf(CheckedRecord(full)), ProjectionContext(today = LocalDate.of(2026, 11, 11), zone = ZoneOffset.UTC, now = 7, related = related),
        ).bundles.single().record
        val linked = project(mapOf("R3" to "old"))
        assertEquals(LinkKind.CORRECTS, linked.linkKind); assertEquals("old", linked.linkRecordId); assertNull(linked.linkState)
        val other = project(mapOf("R1" to "old"))
        assertNull(other.linkKind); assertNull(other.linkRecordId)
    }

    @Test fun aLinkToARecordThatGoesAwayIsClearedAndALooseOneIsReported() = runBlocking {
        val idea = ExtractedRecord(RecordKind.IDEA, "a kite", "a kite")
        val target = file("a kite", idea).single()
        val from = file("make it red", idea.copy(title = "make it red", quote = "make it red")).single()
        suspend fun link(to: String) = db.records().update(db.records().get(from.id)!!.copy(linkKind = LinkKind.ADDS_TO, linkRecordId = to, linkState = LinkState.KEPT))
        suspend fun link() = db.records().get(from.id)!!.let { listOf(it.linkKind, it.linkRecordId, it.linkState) }
        link(target.id)
        assertTrue(repo.consistency.run().isEmpty())
        // Read again: the target gets a new row that says the same, and the link follows it (card 47).
        val again = file("a kite", idea, capture = db.captures().get(target.captureId)).single()
        assertEquals(listOf(LinkKind.ADDS_TO, again.id, LinkState.KEPT), link())
        assertTrue(repo.captures.purge(target.captureId))
        assertEquals(listOf(null, null, null), link())
        val left = db.revisions().forCapture(from.captureId).single { it.what == app.stash.data.RevisionKind.LINK_DROPPED }
        assertEquals("ADDS_TO:KEPT", left.oldValue); assertEquals(from.id, left.recordId)
        link("gone")
        assertEquals(listOf(Violation(ViolationKind.LINK_WITHOUT_RECORD, from.id)), repo.consistency.run())
    }

    // ---------------------------------------------------------------- never a task

    @Test fun theNewKindsAreNeverTasksAndNoReminderCodeNamesThem() = runBlocking {
        for (k in fresh) {
            assertEquals(NoteKind.OTHER, k.toNoteKind())
            val r = file("a boat trip", ExtractedRecord(k, "a boat trip", "a boat trip", remind = true, due = DateExpr("soon", named = "soon"))).single()
            assertEquals(k, r.kind); assertNull(db.tasks().get(r.id))
        }
        assertTrue(repo.ask.tasks(includeSensitive = true).isEmpty())
        val main = File("src/main/java/app/stash")
        val files = File(main, "reminders").listFiles()!!.toList() +
            File(main, "domain").listFiles()!!.filter { it.name.startsWith("Nudge") || it.name in setOf("DigestPlanner.kt", "TaskRules.kt") }
        assertTrue(files.size >= 9)
        for (f in files) assertFalse(f.name, Regex("\\b(MUSING|OPINION|SOMEDAY|RecordKind)\\b").containsMatchIn(f.readText()))
    }

    // ---------------------------------------------------------------- the model's lookups

    @Test fun theModelsSearchTakesATopicAndEachNoteNamesItsOwn() = runBlocking {
        file("the lead tangles", ExtractedRecord(RecordKind.MUSING, "the lead tangles", "the lead tangles", topic = "pet"))
        file("the gate squeaks", ExtractedRecord(RecordKind.OPINION, "the gate squeaks", "the gate squeaks", topic = "home"))
        file("a plain thing", ExtractedRecord(RecordKind.OTHER, "a plain thing", "a plain thing"))
        val tools = AskTools(Lookups(repo.ask, clock::now, { ZoneOffset.UTC }), LocalDate.of(2026, 11, 11))
        suspend fun search(input: String) = tools.run(ToolCall("t", AskTools.SEARCH, JSONObject(input)))
        suspend fun notes(input: String) = JSONObject(Rendered.text(search(input).content)).getJSONArray("notes").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val pet = notes("""{"words":[],"topic":"pet"}""").single()
        assertEquals("the lead tangles", pet.getString("text"))
        assertEquals("""["pet"]""", pet.getJSONArray("topics").toString())
        assertEquals("""["musing"]""", pet.getJSONArray("types").toString())
        assertEquals(3, notes("""{"words":[]}""").size)
        assertFalse(notes("""{"words":["plain"]}""").single().has("topics"))
        assertTrue(notes("""{"words":[],"topic":"pet","kind":"opinion"}""").isEmpty())
        assertTrue(search("""{"words":[],"topic":"boats"}""").failed)
        assertNotNull(tools.note(1))
    }
}
