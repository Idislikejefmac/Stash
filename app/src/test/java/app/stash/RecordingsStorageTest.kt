package app.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.stash.capture.DirectSink
import app.stash.capture.InboundSink
import app.stash.capture.RecordingSaver
import app.stash.data.CaptureEntity
import app.stash.data.RevisionKind
import app.stash.data.StashDatabase
import app.stash.data.TranscribeState
import app.stash.data.TranscriptionRepository
import app.stash.domain.AudioFormat
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.EncodedAudio
import app.stash.domain.RecordingAge
import app.stash.domain.RecordingsWords
import app.stash.security.AttachmentStore
import app.stash.ui.SpeechModelLines
import app.stash.ui.SpeechModelState
import app.stash.ui.SpeechModelWords
import app.stash.ui.audio.BulkDeleteController
import app.stash.ui.audio.BulkDeleteRecordings
import app.stash.ui.audio.BulkStep
import app.stash.ui.audio.NotesFilter
import app.stash.ui.audio.RecordingsLines
import app.stash.ui.audio.RecordingsNeverLeave
import app.stash.ui.audio.RecordingsOverview
import app.stash.ui.audio.RepositoryRecordingsHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.ZoneId
import kotlin.random.Random

/**
 * Card 26j with a seeded database and real encrypted files: the totals line, which recordings a bulk delete may take,
 * deleting many in batches (and stopping half way), the waiting counts, and the Voice notes lines in Settings.
 */
@RunWith(RobolectricTestRunner::class)
class RecordingsStorageTest {
    @get:Rule val compose = createComposeRule()

    private val engine = "moonshine-base-en-2026-02-27/sherpa-2.0.1"
    private lateinit var db: StashDatabase
    private lateinit var dir: File
    private lateinit var store: AttachmentStore
    private val clock = FakeClock(System.currentTimeMillis())
    private val repo by lazy { TestSupport.repo(db, clock, store) }
    private val sink by lazy { DirectSink(repo.captures, { emptyList() }, afterSave = {}, attachments = repo.attachments, afterRecordingSave = {}) }
    private val saver by lazy { RecordingSaver(store, sink, app.stash.capture.NoPositions, "test", clock) }
    private val events = mutableListOf<Triple<DbgComponent, DbgCode, List<Any?>>>()
    private var seed = 0

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        dir = TestSupport.tempDir()
        store = AttachmentStore(dir)
        Dbg.sink = app.stash.domain.EventSink { c, code, n1, n2, ref, ms -> synchronized(events) { events += Triple(c, code, listOf(n1, n2, ref, ms)) } }
    }

    @After fun tearDown() {
        Dbg.sink = null
        db.close()
        dir.deleteRecursively()
    }

    private suspend fun record(bytes: Int = 1_000, ms: Long = 4_000): CaptureEntity {
        val a = EncodedAudio(ByteArray(bytes).also { Random(++seed).nextBytes(it) }, "audio/ogg", ms, AudioFormat.OPUS_12)
        val r = saver.save(a, capturedLocked = false, markPrivate = false)
        return (r as InboundSink.Result.Saved).capture
    }

    private suspend fun spoken(words: String, bytes: Int = 1_000, ms: Long = 4_000): CaptureEntity {
        val c = record(bytes, ms)
        assertEquals(TranscriptionRepository.First.WORDS, repo.transcriptions.applyFirst(c.id, engine, words))
        return repo.captures.get(c.id)!!
    }

    private suspend fun wordless(): CaptureEntity = record().also { repo.transcriptions.applyFirst(it.id, engine, "  ") }
    private suspend fun gaveUp(): CaptureEntity = record().also {
        assertEquals(TranscribeState.GAVE_UP, repo.transcriptions.recordFailure(it.id, engine, "BROKEN", retryable = false, countAttempt = true))
    }
    private suspend fun retry(): CaptureEntity = record().also {
        assertEquals(TranscribeState.RETRY, repo.transcriptions.recordFailure(it.id, engine, "BUSY", retryable = true, countAttempt = true))
    }

    private fun audioCount() = runBlocking { repo.recordings.totals().count }

    // ---------- totals ----------

    @Test fun threeRecordingsGiveTheRightCountLengthAndSizeAndTheBinIsSaidUntilThePurge() = runBlocking {
        val a = spoken("the ladder is in the shed", bytes = 1_000, ms = 4_000)
        val b = spoken("the drill is in the garage", bytes = 2_000, ms = 61_000)
        val c = spoken("the key is with Syd", bytes = 3_000, ms = 3_600_000)
        val t = repo.recordings.totals()
        assertEquals(3, t.count); assertEquals(6_000L, t.bytes); assertEquals(3_665_000L, t.durationMs)
        assertEquals(0, repo.recordings.inBin())
        assertEquals("Recordings: 3, 1 h 1 min, using less than 1 MB", RecordingsWords.totalsLine(t.count, t.durationMs, t.bytes, 0))
        // two notes to the bin: still counted in bytes, said on the line, never removable
        repo.captures.softDelete(a.id); repo.captures.softDelete(b.id)
        val binned = repo.recordings.totals()
        assertEquals(3, binned.count); assertEquals(6_000L, binned.bytes)
        assertEquals(2, repo.recordings.inBin())
        assertTrue(RecordingsWords.totalsLine(binned.count, binned.durationMs, binned.bytes, 2).endsWith("(includes 2 in the bin)"))
        assertEquals(listOf(c.id), repo.recordings.removable(null).map { it.captureId })
        // the purge removes them
        assertTrue(repo.captures.purge(a.id)); assertTrue(repo.captures.purge(b.id))
        assertEquals(1, repo.recordings.totals().count); assertEquals(3_000L, repo.recordings.totals().bytes)
        assertEquals(0, repo.recordings.inBin())
        // the host gives the same numbers to the screen
        val o = RepositoryRecordingsHost(repo) {}.overview()
        assertEquals(1, o.totals.count); assertEquals(0, o.inBin)
    }

    @Test fun theWordingOfTheLines() {
        assertEquals("Recordings: 214, 3 h 12 min, using 34 MB", RecordingsWords.totalsLine(214, (3 * 3600 + 12 * 60) * 1000L, 34L * 1_048_576L, 0))
        assertEquals("Recordings: none yet", RecordingsWords.totalsLine(0, 0, 0, 0))
        assertEquals("1.5 MB", RecordingsWords.size(1_530_172L)); assertEquals("9.9 MB", RecordingsWords.size(10_400_000L))
        assertEquals("10 MB", RecordingsWords.size(10_485_760L)); assertEquals("2.0 MB", RecordingsWords.size(2_097_152L))
        assertEquals("12 min", RecordingsWords.length(12 * 60_000L)); assertEquals("40 s", RecordingsWords.length(40_000))
        assertEquals("2 recordings are waiting to be written out", RecordingsWords.waitingLine(2))
        assertEquals("1 recording is waiting to be written out", RecordingsWords.waitingLine(1))
        assertNull(RecordingsWords.waitingLine(0))
        assertEquals("1 could not be written out", RecordingsWords.gaveUpLine(1)); assertNull(RecordingsWords.gaveUpLine(0))
        assertEquals(
            "Delete 180 recordings (29 MB)? The words of those notes stay. The recordings can't be brought back. " +
                "3 recordings are kept because they haven't been written out.",
            RecordingsWords.confirm(180, 29L * 1_048_576L, 3, 0),
        )
        assertEquals("Delete 180 recordings", RecordingsWords.confirmButton(180))
        assertEquals("Delete 1 recording", RecordingsWords.confirmButton(1))
        assertEquals("Recordings never leave this phone. They are not sent to any model.", RecordingsWords.NEVER_LEAVE)
        // the "one day" choice is for test builds only
        assertFalse(RecordingAge.DAY in RecordingAge.offered(debugBuild = false))
        assertTrue(RecordingAge.DAY in RecordingAge.offered(debugBuild = true))
        assertEquals(listOf(RecordingAge.THREE_MONTHS, RecordingAge.SIX_MONTHS, RecordingAge.YEAR, RecordingAge.ALL), RecordingAge.offered(false))
    }

    @Test fun theAgeCutoffsAreCalendarMonthsBackAndAllHasNone() {
        val zone = ZoneId.of("America/Phoenix")
        val now = java.time.ZonedDateTime.of(2026, 11, 24, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        fun at(y: Int, m: Int, d: Int) = java.time.ZonedDateTime.of(y, m, d, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(at(2026, 8, 24), RecordingAge.THREE_MONTHS.cutoff(now, zone))
        assertEquals(at(2026, 5, 24), RecordingAge.SIX_MONTHS.cutoff(now, zone))
        assertEquals(at(2025, 11, 24), RecordingAge.YEAR.cutoff(now, zone))
        assertEquals(at(2026, 11, 23), RecordingAge.DAY.cutoff(now, zone))
        assertNull(RecordingAge.ALL.cutoff(now, zone))
    }

    // ---------- which recordings may go ----------

    @Test fun removableExcludesWordlessWaitingRetryingGivenUpAndAskedAgainNotesAndFiltersByCreatedAt() = runBlocking {
        val old = spoken("the old note about the furnace filter")
        val noWords = wordless()
        val pending = record()
        val retrying = retry()
        val failed = gaveUp()
        val asked = spoken("write this one out again please")
        assertEquals(TranscriptionRepository.AskAgain.OFFER_NEXT, repo.transcriptions.askAgain(asked.id))
        clock.advance(100L * 24 * 3600_000L)
        val recent = spoken("the new note about the pool")
        assertEquals(listOf(old.id, recent.id), repo.recordings.removable(null).map { it.captureId })
        // the age filter uses the note's created_at
        assertEquals(listOf(old.id), repo.recordings.removable(recent.createdAt - 1).map { it.captureId })
        assertEquals(listOf(old.id), repo.recordings.removable(recent.createdAt).map { it.captureId }) // made before, not at
        assertTrue(repo.recordings.removable(old.createdAt).isEmpty())
        // the question counts what is kept, and why
        val p = repo.recordings.preview(null)
        assertEquals(2, p.count); assertEquals(2_000L, p.bytes)
        assertEquals(4, p.keptNotWrittenOut) // pending, retrying, gave up, asked again
        assertEquals(1, p.keptNoWords)
        // none of the excluded is ever removed, even if named directly
        val all = listOf(noWords, pending, retrying, failed, asked).map { repo.recordings.info(it.id)!! }
        val out = repo.recordings.removeMany(all)
        assertEquals(0, out.removed); assertEquals(5, out.skipped)
        for (c in listOf(noWords, pending, retrying, failed, asked)) assertNotNull(repo.recordings.info(c.id))
    }

    // ---------- deleting many ----------

    @Test fun deletingOneHundredAndTwentyKeepsEveryWordAndTheExclusions() = runBlocking {
        val notes = (1..120).map { spoken("note number $it about the garage shelf") }
        val texts = notes.associate { it.id to repo.captures.get(it.id)!!.text }
        val keep = listOf(wordless(), record(), gaveUp())
        val keepFiles = keep.map { db.attachments().audioForCapture(it.id).single().fileName }.toSet()
        val list = repo.recordings.removable(null)
        assertEquals(120, list.size)
        val seen = mutableListOf<Pair<Int, Int>>()
        val out = repo.recordings.removeMany(list) { done, total -> seen += done to total }
        assertEquals(120, out.removed); assertEquals(0, out.skipped); assertFalse(out.stopped)
        assertEquals(listOf(0 to 120, 50 to 120, 100 to 120, 120 to 120), seen) // batches of 50
        // no rows, no files, a tombstone and a revision each
        for (n in notes) assertNull(repo.recordings.info(n.id))
        assertEquals(keepFiles, store.list())
        assertEquals(120, db.tombstones().all().count { it.tableName == "attachment" })
        assertEquals(120, notes.sumOf { n -> db.revisions().forCapture(n.id).count { it.what == RevisionKind.AUDIO_REMOVED } })
        // every note's words unchanged
        for (n in notes) assertEquals(texts[n.id], repo.captures.get(n.id)!!.text)
        // the three exclusions still have their recordings
        for (k in keep) assertNotNull(repo.recordings.info(k.id))
        assertEquals(3, audioCount())
        assertTrue(repo.consistency.run().isEmpty())
        // numbers only in the log: one summary event, and AUDIO REMOVED for each with an id and no words
        val bulk = events.single { it.second == DbgCode.BULK_REMOVED }
        assertEquals(DbgComponent.AUDIO, bulk.first); assertEquals(120L, bulk.third[0]); assertEquals(0L, bulk.third[1]); assertNull(bulk.third[2])
        assertEquals(120, events.count { it.first == DbgComponent.AUDIO && it.second == DbgCode.REMOVED })
    }

    @Test fun stoppedAfterTheFirstBatchASecondRunFinishesTheRest() = runBlocking {
        val notes = (1..120).map { spoken("note $it about the pantry") }
        var batches = 0
        val first = repo.recordings.removeMany(repo.recordings.removable(null), keepGoing = { batches++ < 1 })
        assertTrue(first.stopped); assertEquals(50, first.removed)
        // whatever was done is done; the rest is untouched
        assertEquals(70, audioCount())
        assertEquals(50, db.tombstones().all().size)
        assertEquals(70, store.list().size)
        val second = repo.recordings.removeMany(repo.recordings.removable(null))
        assertFalse(second.stopped); assertEquals(70, second.removed)
        assertEquals(0, audioCount()); assertTrue(store.list().isEmpty())
        for (n in notes) assertTrue(repo.captures.get(n.id)!!.text.isNotBlank())
        assertTrue(repo.consistency.run().isEmpty())
    }

    @Test fun theControllerDeletesExactlyWhatItCountedAndOnlyOnTheConfirmingTap() = runBlocking {
        repeat(3) { spoken("counted note $it") }
        val controller = BulkDeleteController(RepositoryRecordingsHost(repo) {}, CoroutineScope(Dispatchers.Unconfined), now = { clock.now() + 1 })
        // nothing happens without the steps
        assertNull(controller.confirm()); assertEquals(BulkStep.Closed, controller.step.value)
        controller.open()
        controller.choose(RecordingAge.ALL)!!.join()
        val ask = controller.step.value as BulkStep.Confirm
        assertEquals(3, ask.preview.count)
        assertEquals(3, audioCount())
        // a note that arrives while the question is open is not in the delete
        val late = spoken("a newer note")
        controller.confirm()!!.join()
        assertEquals(1, audioCount()); assertNotNull(repo.recordings.info(late.id))
        assertEquals(BulkStep.Finished(RecordingsWords.finished(3, 3, false)), controller.step.value)
        assertEquals("3 recordings deleted. The words of every note stay.", (controller.step.value as BulkStep.Finished).message)
        controller.close(); assertEquals(BulkStep.Closed, controller.step.value)
    }

    // ---------- what is waiting ----------

    @Test fun theWaitingCountsMatchTheSeededStates() = runBlocking {
        val p1 = record(); record(); retry(); gaveUp(); spoken("done and dusted"); wordless()
        val binned = record(); repo.captures.softDelete(binned.id)
        val s = repo.transcriptionSummary()
        assertEquals(3, s.waiting); assertEquals(1, s.gaveUp)
        val o = RepositoryRecordingsHost(repo) {}.overview()
        assertEquals(3, o.waiting); assertEquals(1, o.gaveUp); assertEquals(7, o.totals.count); assertEquals(1, o.inBin)
        // the Notes list filters to the same notes
        val live = repo.captures.live()
        assertEquals(3, app.stash.ui.notesFor(live, NotesFilter.WAITING).size)
        assertEquals(1, app.stash.ui.notesFor(live, NotesFilter.GAVE_UP).size)
        assertTrue(p1.id in app.stash.ui.notesFor(live, NotesFilter.WAITING).map { it.capture.id })
        assertEquals(live.size, app.stash.ui.notesFor(live, null).size)
    }

    // ---------- the screen ----------

    @Test fun withNoModelPackTheSectionSaysSoAndOffersTheAddButton() {
        compose.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    SpeechModelLines(SpeechModelState(engineBuilt = true, installed = null), onAdd = {}, onRemove = {})
                    RecordingsNeverLeave()
                }
            }
        }
        compose.onNodeWithTag("speech-model-line").assertTextEquals(SpeechModelWords.NO_MODEL)
        assertEquals(
            "No speech model added. Voice notes are written down by the phone as you speak, and no recording is kept.",
            SpeechModelWords.NO_MODEL,
        )
        compose.onNodeWithText("Add the speech model").assertIsDisplayed()
        compose.onNodeWithText(RecordingsWords.NEVER_LEAVE).assertIsDisplayed()
    }

    @Test fun theLinesAndTheConfirmingButtonShowTheNumbers() {
        var opened: NotesFilter? = null
        val preview = app.stash.data.RecordingRepository.BulkPreview(
            List(180) { app.stash.data.RecordingInfo("a$it", "c$it", 1_000, 170_000, "audio/ogg") }, keptNotWrittenOut = 3, keptNoWords = 0,
        )
        compose.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    RecordingsLines(
                        RecordingsOverview(app.stash.data.AudioTotals(214, 34L * 1_048_576L, (3 * 3600 + 12 * 60) * 1000L), 0, 2, 1),
                        outcomeLine = "Recordings are written out when Stash is open or the phone is charging.",
                        onOpenNotes = { opened = it },
                    )
                    BulkDeleteRecordings(BulkStep.Confirm(RecordingAge.ALL, preview), RecordingAge.offered(false), {}, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithTag("recordings-totals").assertTextEquals("Recordings: 214, 3 h 12 min, using 34 MB")
        compose.onNodeWithText("2 recordings are waiting to be written out").assertIsDisplayed()
        compose.onNodeWithText("1 could not be written out").assertIsDisplayed()
        compose.onNodeWithTag("recordings-outcome").assertIsDisplayed()
        compose.onNodeWithTag("recordings-waiting").performClick()
        assertEquals(NotesFilter.WAITING, opened)
        compose.onNodeWithText("Delete 180 recordings").assertIsDisplayed()
        compose.onNodeWithTag("bulk-question").assertTextEquals(
            "Delete 180 recordings (29 MB)? The words of those notes stay. The recordings can't be brought back. " +
                "3 recordings are kept because they haven't been written out.",
        )
    }

    @Test fun aChoiceThatFindsNothingHasNoDeleteButton() {
        val empty = app.stash.data.RecordingRepository.BulkPreview(emptyList(), 0, 0)
        compose.setContent { MaterialTheme { BulkDeleteRecordings(BulkStep.Confirm(RecordingAge.YEAR, empty), RecordingAge.offered(false), {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("There are no recordings to delete for this choice.").assertIsDisplayed()
        compose.onNodeWithTag("bulk-confirm").assertDoesNotExist()
    }
}
