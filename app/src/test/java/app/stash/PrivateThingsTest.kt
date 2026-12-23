package app.stash

import app.stash.data.*
import app.stash.domain.CheckedRecord
import app.stash.domain.ExtractedRecord
import app.stash.domain.ExtractedThing
import app.stash.domain.NudgeSettings
import app.stash.domain.OutboundGate
import app.stash.domain.ProjectionContext
import app.stash.domain.Projector
import app.stash.domain.RecordKind
import app.stash.domain.StoredPlan
import app.stash.domain.AlarmKind
import app.stash.domain.PostedNudge
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.anthropic.AnthropicFiler
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.reminders.NotificationPoster
import app.stash.reminders.PlanStore
import app.stash.reminders.PostLedger
import app.stash.reminders.ReminderEngine
import app.stash.reminders.ReminderSettingsAccess
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Card 52 items 4 and 9 to 11: a note one of whose things is a Private name is neither shown, listed, counted in the
 * review nor sent. The words of these notes never say the name, so that only the thing row can hide them. Invented words.
 */
@RunWith(RobolectricTestRunner::class)
class PrivateThingsTest {
    private val clock = FakeClock(1_794_398_400_000L)
    private val db = TestSupport.memoryDb()
    private val repo = TestSupport.repo(db, clock)

    @After fun close() = db.close()

    private suspend fun names() {
        db.subjects().insert(SubjectEntity("secret", SubjectType.THING, "Zanzibar parcel", "zanzibar parcel", sensitive = true, createdAt = 1, updatedAt = 1))
        db.subjects().insert(SubjectEntity("plain", SubjectType.THING, "kite", "kite", createdAt = 1, updatedAt = 1))
    }

    private suspend fun file(id: String, text: String, kind: RecordKind, thing: String, change: (RecordEntity) -> RecordEntity = { it }, readings: List<ReadingEntity> = emptyList()): String {
        clock.advance(60_000)
        val c = repo.captures.insertCapture(text, text, createdAt = clock.now())
        repo.records.replaceRecordsFor(
            c.id, ExtractionEntity("x-$id", c.id, clock.now(), "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(
                RecordBundle(
                    change(RecordEntity(id, c.id, "", 0, kind, text, text, createdAt = 1, updatedAt = 1)),
                    task = if (kind == RecordKind.TASK) TaskEntity(id, lastActiveAt = clock.now(), createdAt = 1, updatedAt = 1) else null,
                    whereabouts = if (kind == RecordKind.LOAN) WhereaboutsEntity(id, itemText = "it", direction = Direction.LENT, createdAt = 1, updatedAt = 1) else null,
                    readings = readings, things = listOf(thing),
                ),
            ),
        )
        return c.id
    }

    @Test fun notesAndToDosAreHidden() = runBlocking {
        names()
        file("e1", "I fetched it", RecordKind.EVENT, "secret"); file("e2", "I flew it", RecordKind.EVENT, "plain")
        file("t1", "Wrap it", RecordKind.TASK, "secret"); file("t2", "Mend it", RecordKind.TASK, "plain")
        assertEquals(setOf("e2", "t2"), repo.ask.notes(includeSensitive = false).map { it.recordId }.toSet())
        assertEquals(setOf("e1", "t1"), repo.ask.privateNotesForCounting().map { it.recordId }.toSet())
        assertEquals(4, repo.ask.notes(includeSensitive = true).size)
        assertEquals(listOf("t2"), repo.ask.tasks(includeSensitive = false).map { it.record.id })
        assertEquals(2, repo.ask.tasks(includeSensitive = true).size)
    }

    @Test fun changesAreNotListedAndALinkToOneIsTakenOff() = runBlocking {
        names()
        file("old", "It was red", RecordKind.EVENT, "secret")
        val c = file("new", "It was blue", RecordKind.EVENT, "plain", { it.copy(linkKind = LinkKind.CORRECTS, linkRecordId = "old", linkState = LinkState.APPLIED) })
        assertEquals(emptyList<String>(), repo.changes.changes(includeSensitive = false).map { it.record.id })
        assertTrue(repo.changes.linesOnNote(c, includeSensitive = false).isEmpty())
        assertEquals(1, repo.changes.changes(includeSensitive = true).size)
        assertTrue(repo.changes.target(db.records().get("new")!!)!!.outOfReach)
    }

    @Test fun aValueInSuchANoteIsHidden() = runBlocking {
        names()
        db.metrics().insert(MetricEntity("m", null, "weight", "weight", createdAt = 1, updatedAt = 1))
        for ((id, thing) in listOf("a" to "secret", "b" to "plain")) {
            file(id, "It weighs 3", RecordKind.READING, thing, readings = listOf(ReadingEntity("v$id", id, null, "m", "3", 3.0, measuredAt = 1, createdAt = 1, updatedAt = 1)))
        }
        assertEquals(listOf("b"), repo.readings.all("m", includeSensitive = false).map { it.recordId })
        assertEquals(1, repo.readings.summaries(includeSensitive = false).single().count)
        assertEquals(2, repo.readings.all("m", includeSensitive = true).size)
    }

    private object Nowhere : PlanStore, PostLedger {
        override fun get(kind: AlarmKind): StoredPlan? = null
        override fun put(plan: StoredPlan) = Unit
        override fun clear(kind: AlarmKind) = Unit
        override fun recent() = emptyList<PostedNudge>()
        override fun add(p: PostedNudge) = Unit
    }

    private suspend fun review() = ReminderEngine(
        { Store.Ready(db) }, Nowhere, Nowhere, NotificationPoster { }, ReminderSettingsAccess({ NudgeSettings() }, { }, { false }, { }), { true },
        { TaskRepository(it, clock, zone = { ZoneOffset.UTC }) }, clock, { ZoneOffset.UTC },
    ).let { e -> clock.advance(40 * 86_400_000L); e.reviewNow()!! }

    @Test fun theReviewLeavesThemOut() = runBlocking {
        names()
        file("t1", "Wrap it", RecordKind.TASK, "secret"); file("l1", "I lent it", RecordKind.LOAN, "secret")
        file("a1", "It is odd", RecordKind.EVENT, "secret", { it.copy(attention = "MISSING_FIELD") })
        assertTrue(review().lines().toString(), review().isEmpty)
        file("t2", "Mend it", RecordKind.TASK, "plain"); file("l2", "I lent it", RecordKind.LOAN, "plain")
        file("a2", "It is odd", RecordKind.EVENT, "plain", { it.copy(attention = "MISSING_FIELD") })
        assertTrue(!review().isEmpty)
    }

    @Test fun theReviewLeavesOutEveryOtherPrivateNameToo() = runBlocking {
        names()
        file("s", "It is odd", RecordKind.EVENT, "plain", { it.copy(subjectId = "secret", attention = "MISSING_FIELD") })
        file("p", "It is odd", RecordKind.EVENT, "plain", { it.copy(placeSubjectId = "secret", attention = "MISSING_FIELD") })
        file("t", "Do it", RecordKind.TASK, "plain"); db.tasks().update(db.tasks().get("t")!!.copy(atPlaceSubjectId = "secret"))
        file("l", "I lent it", RecordKind.LOAN, "plain"); db.whereabouts().update(db.whereabouts().get("l")!!.copy(personSubjectId = "secret"))
        file("i", "I lent it", RecordKind.LOAN, "plain"); db.whereabouts().update(db.whereabouts().get("i")!!.copy(itemSubjectId = "secret"))
        assertTrue(review().lines().toString(), review().isEmpty)
    }

    @Test fun suchANoteIsNeitherSentNorOffered() = runBlocking {
        names()
        val bodies = mutableListOf<String>()
        val filer = AnthropicFiler(GatedPoster(OutboundGate { }, HttpPoster { bodies += it.body; HttpReply(500, "{}") }), { "k" }, { }, io = { it.run() })
        val pipeline = ExtractionPipeline(
            store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { filer }, hostedOn = { true }, hasKey = { true },
            networkAvailable = { true }, clock = clock, zone = { ZoneOffset.UTC }, canSpend = { true },
        )
        val hidden = file("e1", "The ladder went to the attic with it", RecordKind.EVENT, "secret")
        file("e2", "The ladder came back down", RecordKind.EVENT, "plain")
        db.records().pinBySystem("e1", clock.now())
        repo.captures.requestReread(hidden)
        pipeline.runPass()
        assertTrue("a note with a Private thing is not sent", bodies.isEmpty())
        clock.advance(60_000)
        repo.captures.insertCapture("The ladder is wobbly", "The ladder is wobbly", createdAt = clock.now())
        pipeline.runPass()
        assertTrue(bodies.single().contains("came back down"))
        assertTrue("nor offered with another", !bodies.single().contains("attic"))
    }

    @Test fun thingsNamedInAPrivateNoteAreMadePrivate() {
        fun made(private: Boolean) = Projector.project(
            CaptureEntity("c", 1, 1, rawText = "x", text = "x", sensitive = private), "x",
            listOf(CheckedRecord(ExtractedRecord(RecordKind.EVENT, "x", "x", things = listOf(ExtractedThing("kite"), ExtractedThing("string"))))),
            ProjectionContext(today = LocalDate.of(2026, 11, 11), zone = ZoneOffset.UTC, now = 1),
        ).newSubjects.map { it.name to it.sensitive }
        assertEquals(listOf("kite" to true, "string" to true), made(true))
        assertEquals(listOf("kite" to false, "string" to false), made(false))
    }
}
