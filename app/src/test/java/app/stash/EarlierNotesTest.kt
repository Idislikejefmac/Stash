package app.stash

import app.stash.data.CaptureEntity
import app.stash.data.EarlierNote
import app.stash.data.EarlierNotes
import app.stash.data.EarlierRules
import app.stash.data.ExtractState
import app.stash.data.ExtractionRunner
import app.stash.data.MemoryCaptureIdList
import app.stash.data.PrefsCaptureIdList
import app.stash.data.SubjectEntity
import app.stash.data.SubjectType
import app.stash.model.ExtractContext
import app.stash.model.ExtractResult
import app.stash.model.FilerScript
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.rules.RulesExtractor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 50, pass 1 part 1: which earlier notes may be queued, the queue, the first batch and the cost. */
@RunWith(RobolectricTestRunner::class)
class EarlierNotesTest {
    private lateinit var db: app.stash.data.StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private lateinit var earlier: EarlierNotes
    private val clock = FakeClock(1_794_398_400_000L)
    private val queue = MemoryCaptureIdList()
    private val stopped = MemoryCaptureIdList()
    private val putBack = MemoryCaptureIdList()
    private var from: Long? = null

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
        earlier = EarlierNotes(db, repo.captures, queue, stopped, putBack, AnthropicApi.PRICES, { from }, clock::now, { ZoneOffset.UTC })
    }

    @After fun tearDown() = db.close()

    private val runner get() = ExtractionRunner(db, repo.records, clock)

    /** A note filed by the phone's rules, made [after] the one before it. */
    private suspend fun note(text: String, after: Long = DAY, private: Boolean = false): CaptureEntity {
        clock.advance(after)
        val c = repo.captures.insertCapture(text, text, sensitive = private, zone = "UTC")
        runner.runLocal(c.id, RulesExtractor())
        return c
    }

    private suspend fun sortedByModel(c: CaptureEntity, version: String = FilerScript.VERSION, tokensIn: Int = 2_000, tokensOut: Int = 400) {
        clock.advance(1)
        runner.run(c.id, "anthropic-filer-$version") { capture, _ ->
            (RulesExtractor().extract(capture.text, ExtractContext()) as ExtractResult.Ok).copy(tokensIn = tokensIn, tokensOut = tokensOut)
        }
    }

    private suspend fun pin(c: CaptureEntity) = db.records().forCapture(c.id).forEach { db.records().pinBySystem(it.id, clock.now()) }

    private suspend fun state(c: CaptureEntity) = db.captures().get(c.id)!!.extractState

    @Test fun eachExclusionIsLeftOutAndCounted() = runBlocking {
        val plain = note("The ladder is in the shed")
        note("The spare key is under the step", private = true)
        db.subjects().insert(SubjectEntity(id = "s", type = SubjectType.PERSON, name = "Quillon", normName = "quillon", sensitive = true, createdAt = 0, updatedAt = 0))
        note("Quillon borrowed the drill")
        pin(note("Buy lamp oil soon"))
        val back = note("The tent is in the loft")
        earlier.rememberPutBack(back.id)
        val binned = note("The rake is by the gate")
        repo.captures.softDelete(binned.id)
        sortedByModel(note("The paint is on the top shelf"))
        clock.advance(DAY)
        repo.captures.insertCapture("", "x").let { db.captures().update(it.copy(text = " ")) } // no words of its own

        val s = earlier.unsorted()

        assertEquals(listOf(plain.id), s.notes.map { it.id })
        assertEquals(2, s.private)
        assertEquals(1, s.pinned)
        assertEquals(1, s.putBack)
    }

    private fun at(vararg minutes: Long) = minutes.mapIndexed { i, m -> EarlierNote("n$i", m * 60_000L) }

    @Test fun theFirstBatchIsTheTenNewestAndIsNotCutInsideARun() {
        val days = (1L..14L).map { it * 1440 }.toLongArray()
        assertEquals((4..13).map { "n$it" }, EarlierRules.firstBatch(at(*days)).map { it.id })

        // The tenth and eleventh newest are ten minutes apart: eleven.
        days[3] = days[4] - 10
        assertEquals((3..13).map { "n$it" }, EarlierRules.firstBatch(at(*days)).map { it.id })

        // And the twelfth is three hours before the eleventh: repeated until there is none.
        days[2] = days[3] - 180
        assertEquals((2..13).map { "n$it" }, EarlierRules.firstBatch(at(*days)).map { it.id })

        days[2] = days[3] - 181
        assertEquals(11, EarlierRules.firstBatch(at(*days)).size)
        assertEquals(3, EarlierRules.firstBatch(at(1, 2, 3)).size)
        assertTrue(EarlierRules.firstBatch(emptyList()).isEmpty())
    }

    @Test fun theFirstTapQueuesTheBatchAsPendingAndOfferedNotesShrink() = runBlocking {
        val notes = (1..13).map { note("Invented thought number $it", after = if (it == 4) 600_000 else DAY) }

        val queued = earlier.queueFirst()

        // The tenth newest is the fourth; the third is ten minutes before it.
        assertEquals(notes.drop(2).map { it.id }, queued)
        assertEquals(queued.toSet(), earlier.queued())
        queued.forEach { assertEquals(ExtractState.PENDING, db.captures().get(it)!!.extractState) }
        assertEquals(ExtractState.DONE, state(notes[0]))
        assertEquals(notes.take(2).map { it.id }, earlier.unsorted().notes.map { it.id })
        assertEquals(notes.take(2).map { it.id }, earlier.queueRest())
        assertEquals(13, earlier.queued().size)

        earlier.leave(notes[0].id)
        assertFalse(earlier.isQueued(notes[0].id))
        earlier.stop()
        assertTrue(earlier.queued().isEmpty())
        assertEquals(12, stopped.all().size)
    }

    /** It gets its full treatment from the pipeline. */
    @Test fun aNewNoteStillWaitingForTheModelIsNotAnEarlierNote() = runBlocking {
        val old = note("The ladder is in the shed")
        from = clock.now() + 1
        val unread = note("The rake is by the gate").also { repo.captures.requestReread(it.id) }
        val retry = note("The tent is in the loft")
        db.captures().update(db.captures().get(retry.id)!!.copy(extractState = ExtractState.RETRY))
        // The model could do nothing with this one: it waits no more, and may be asked for.
        val settled = note("The paint is on the top shelf")
        assertEquals(listOf(old.id, settled.id), earlier.unsorted().notes.map { it.id })

        // Older than the switch: it would never go by itself.
        from = clock.now() + 1
        assertEquals(listOf(old.id, unread.id, retry.id, settled.id), earlier.unsorted().notes.map { it.id })
    }

    @Test fun afterARestoreNothingThatHasASortingIsLeftWaiting() = runBlocking {
        val queued = note("The ladder is in the shed")
        val sorted = note("The rake is by the gate").also { sortedByModel(it); repo.captures.requestReread(it.id) }
        earlier.queueFirst()
        from = clock.now() + 1
        val new = note("The tent is in the loft").also { repo.captures.requestReread(it.id) }

        earlier.forgetAfterRestore()

        assertTrue(earlier.queued().isEmpty() && stopped.all().isEmpty())
        assertEquals(listOf(ExtractState.DONE, ExtractState.DONE, ExtractState.PENDING), listOf(queued, sorted, new).map { state(it) })
    }

    @Test fun aNoteThatNoLongerWaitsIsForgottenByTheQueue() = runBlocking {
        val notes = listOf(note("The ladder is in the shed"), note("The rake is by the gate"))
        earlier.queueRest()
        repo.captures.markDone(notes[0].id)
        earlier.tidy()
        assertEquals(setOf(notes[1].id), earlier.queued())
    }

    @Test fun aPinnedNoteIsNeverQueuedAndItsRecordsStay() = runBlocking {
        val kept = note("Buy lamp oil soon")
        pin(kept)
        val old = note("Order more twine soon")
        sortedByModel(old, version = "f3")
        pin(old)
        note("The ladder is in the shed")
        val before = listOf(kept, old).map { db.records().forCapture(it.id) }

        earlier.queueFirst()
        earlier.queueRest()
        earlier.queueAgain()

        assertEquals(1, earlier.queued().size)
        assertFalse(earlier.isQueued(kept.id) || earlier.isQueued(old.id))
        assertEquals(before, listOf(kept, old).map { db.records().forCapture(it.id) })
        assertEquals(ExtractState.DONE, state(kept))
    }

    @Test fun sortAgainOffersOnlyNotesSortedUnderAnotherInstruction() = runBlocking {
        val old = note("The ladder is in the shed")
        sortedByModel(old, version = "f3")
        sortedByModel(note("The paint is on the top shelf"))
        note("The tent is in the loft")
        val changed = note("Buy lamp oil soon")
        sortedByModel(changed, version = "f2")
        pin(changed)
        val back = note("The rake is by the gate")
        sortedByModel(back, version = "f3")
        earlier.rememberPutBack(back.id)

        val s = earlier.sortedUnderAnOlderInstruction()

        assertEquals(listOf(old.id), s.notes.map { it.id })
        assertEquals(1, s.pinned)
        assertEquals(1, s.putBack)
        assertEquals(listOf(old.id), earlier.queueAgain())
        assertEquals(ExtractState.PENDING, state(old))
        assertTrue(earlier.sortedUnderAnOlderInstruction().notes.isEmpty())
    }

    @Test fun theCostComesFromStoredTokenCounts() = runBlocking {
        assertEquals(EarlierRules.DEFAULT_NOTE_NANOS, earlier.meanNoteNanos())
        val a = note("The ladder is in the shed")
        val b = note("The tent is in the loft")
        note("The rake is by the gate")
        sortedByModel(a, tokensIn = 2_000, tokensOut = 400) // 400,000 billionths
        sortedByModel(b, tokensIn = 4_000, tokensOut = 1_000) // 900,000

        assertEquals(650_000L, earlier.meanNoteNanos())
        assertEquals(400_000L, earlier.meanNoteNanos(listOf(a.id)))
        assertEquals(EarlierRules.DEFAULT_NOTE_NANOS, earlier.meanNoteNanos(emptyList()))
    }

    @Test fun theEstimateIsRoundedUpToACent() {
        assertEquals(0L, EarlierRules.estimateCents(650_000, 0))
        assertEquals(1L, EarlierRules.estimateCents(650_000, 1))
        assertEquals(32L, EarlierRules.estimateCents(650_000, 480))
        assertEquals(8L, EarlierRules.estimateCents(650_000, 118))
        assertEquals(2L, EarlierRules.meanNanos(listOf(1, 2)))
        val left = EarlierRules.leftNanos(200, 1_999_000_000)
        assertEquals(1_000_000L, left)
        assertFalse(EarlierRules.overLimit(500_000, 2, left))
        assertTrue(EarlierRules.overLimit(500_000, 3, left))
        assertEquals(0L, EarlierRules.leftNanos(200, 3_000_000_000))
    }

    @Test fun theQueueOutlivesTheObjectThatWroteIt() {
        val first = PrefsCaptureIdList(TestSupport.context, "earlier_test")
        first.add("a")
        first.addAll(listOf("a", "b"))
        val second = PrefsCaptureIdList(TestSupport.context, "earlier_test")
        assertEquals(setOf("a", "b"), second.all())
        assertTrue(second.remove("a"))
        assertFalse(second.remove("a"))
        assertTrue("b" in first)
        first.clear()
        assertTrue(second.all().isEmpty())
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
