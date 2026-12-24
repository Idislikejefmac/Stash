package app.stash

import app.stash.capture.CaptureEntry
import app.stash.capture.DirectSink
import app.stash.capture.InboundSink
import app.stash.capture.NotePositions
import app.stash.capture.PositionRequest
import app.stash.capture.RecordingSaver
import app.stash.data.CaptureEntity
import app.stash.data.CaptureSource
import app.stash.data.ExtractState
import app.stash.data.LocationFix
import app.stash.data.LocationSource
import app.stash.data.NoLocation
import app.stash.data.Repository
import app.stash.data.StashDatabase
import app.stash.domain.AudioFormat
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.EncodedAudio
import app.stash.domain.PositionRules
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

/** Card 54a: a fresh position for each note, with a fake source and invented coordinates. */
@RunWith(RobolectricTestRunner::class)
class NotePositionsTest {
    private lateinit var db: StashDatabase
    private lateinit var repo: Repository
    private val clock = FakeClock(System.currentTimeMillis())
    private val store by lazy { TestSupport.tempStore() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = mutableListOf<List<Any?>>()

    private class FakeSource : LocationSource {
        /** Completed by the test, or before the note; left open it is a fix that never comes. */
        var fresh = CompletableDeferred<LocationFix?>()
        var last: List<LocationFix> = emptyList()
        var asked = 0
        override suspend fun current(): LocationFix? { asked++; return fresh.await() }
        override fun lastKnown() = last
    }

    private val source = FakeSource()
    private var on = true
    private var waitMs = 5_000L

    private val positions by lazy {
        NotePositions({ if (on) source else NoLocation }, scope, { id, f -> repo.captures.attachPosition(id, f) }, clock, waitMs)
    }
    private val sink by lazy { DirectSink(repo.captures, { emptyList() }, attachments = repo.attachments) }
    private val entry by lazy { CaptureEntry({ it }, sink, positions, "test", clock) }

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock, store)
        Dbg.sink = app.stash.domain.EventSink { c, code, n1, n2, ref, ms ->
            synchronized(events) { events += listOf(c, code, n1, n2, ref, ms) }
        }
    }

    @After fun tearDown() {
        Dbg.sink = null
        db.close()
    }

    private fun fix(accuracy: Double? = 12.0, at: Long? = clock.now(), lat: Double = 12.3456789) =
        LocationFix(lat, -98.7654321, accuracy, at)

    private suspend fun save(text: String = "I put the ladder in the shed", request: PositionRequest? = null): CaptureEntity =
        (entry.save(text, CaptureSource.TYPED, false, position = request) as InboundSink.Result.Saved).capture

    private suspend fun settle() = withTimeout(30_000) { scope.coroutineContext.job.children.toList().joinAll() }

    private suspend fun row(c: CaptureEntity) = db.captures().get(c.id)!!

    private fun counts() = synchronized(events) { events.filter { it[1] == DbgCode.POSITION }.map { it[2] } }

    @Test fun usableNeedsATimeWithinTwoMinutesAndFiftyMetres() {
        val t = 1_000_000L
        assertTrue(PositionRules.usable(t, 50.0, t))
        assertTrue(PositionRules.usable(t - 120_000, 5.0, t))
        assertTrue(PositionRules.usable(t + 120_000, 5.0, t))
        assertFalse(PositionRules.usable(t - 120_001, 5.0, t))
        assertFalse(PositionRules.usable(t + 120_001, 5.0, t))
        assertFalse(PositionRules.usable(t, 50.1, t))
        assertFalse(PositionRules.usable(t, 2_000.0, t))
        assertFalse(PositionRules.usable(null, 5.0, t))
        assertFalse(PositionRules.usable(t, null, t))
    }

    @Test fun preciseIsAskedForOnceAndOnlyWhileTheSwitchIsOn() {
        assertTrue(PositionRules.askForPrecise(switchOn = true, fineGranted = false, askedBefore = false))
        assertFalse(PositionRules.askForPrecise(switchOn = false, fineGranted = false, askedBefore = false))
        assertFalse(PositionRules.askForPrecise(switchOn = true, fineGranted = true, askedBefore = false))
        assertFalse(PositionRules.askForPrecise(switchOn = true, fineGranted = false, askedBefore = true))
    }

    @Test fun theSaveDoesNotWaitAndThePositionIsAttachedWhenItArrives() = runBlocking {
        val c = save()
        assertNull(row(c).lat)
        assertNull(row(c).locAt)
        val measured = clock.now()
        source.fresh.complete(fix(at = measured))
        settle()
        val r = row(c)
        assertEquals(12.3456789, r.lat!!, 0.0)
        assertEquals(-98.7654321, r.lon!!, 0.0)
        assertEquals(12.0, r.accuracyM!!, 0.0)
        assertEquals(measured, r.locAt)
        assertEquals(listOf<Any?>(1L), counts())
    }

    @Test fun aRoughFixIsKeptButNotCountedOrUsable() = runBlocking {
        source.fresh = CompletableDeferred(fix(accuracy = 2_000.0))
        source.last = listOf(fix(accuracy = 500.0, lat = 3.0), fix(at = clock.now() - 600_000, accuracy = 5.0, lat = 4.0))
        val c = save()
        settle()
        val r = row(c)
        assertEquals(3.0, r.lat!!, 0.0) // the least rough of the recent ones; the exact one is too old
        assertEquals(500.0, r.accuracyM!!, 0.0)
        assertFalse(PositionRules.usable(r.locAt, r.accuracyM, r.createdAt))
        assertEquals(listOf<Any?>(0L), counts())
    }

    @Test fun aStaleATimelessOrNoFixLeavesNoPosition() = runBlocking {
        val bad = listOf(fix(at = clock.now() - 600_000), fix(at = null), null)
        for (f in bad) {
            source.fresh = CompletableDeferred(f)
            source.last = listOfNotNull(f)
            val c = save()
            settle()
            val r = row(c)
            assertNull(r.lat); assertNull(r.lon); assertNull(r.accuracyM); assertNull(r.locAt)
        }
        assertEquals(List<Any?>(bad.size) { 0L }, counts())
    }

    @Test fun aLateFixIsNotAttached() = runBlocking {
        waitMs = 20
        val c = save()
        settle()
        source.fresh.complete(fix())
        assertNull(row(c).locAt)
        assertEquals(listOf<Any?>(0L), counts())
    }

    @Test fun anExactRecentLastKnownPositionIsPreferredToARoughFreshOne() = runBlocking {
        source.fresh = CompletableDeferred(fix(accuracy = 80.0))
        source.last = listOf(fix(at = clock.now() - 600_000, lat = 1.0), fix(at = clock.now() - 30_000, lat = 2.0))
        val c = save()
        settle()
        assertEquals(2.0, row(c).lat!!, 0.0)
    }

    @Test fun anEditMadeMeanwhileStaysAndNothingIsReadAgain() = runBlocking {
        val edited = save("the ladder is in the shed")
        repo.captures.updateText(edited.id, "the ladder is on the porch")
        val read = save()
        repo.captures.markDone(read.id)
        source.fresh.complete(fix())
        settle()
        assertEquals("the ladder is on the porch", row(edited).text)
        assertEquals(ExtractState.PENDING, row(edited).extractState)
        assertNotNull(row(edited).locAt)
        assertEquals(ExtractState.DONE, row(read).extractState)
        assertNotNull(row(read).locAt)
    }

    @Test fun aNoteDeletedBeforeTheFixGetsNone() = runBlocking {
        val c = save()
        repo.captures.softDelete(c.id)
        source.fresh.complete(fix())
        settle()
        val r = row(c)
        assertNull(r.lat); assertNull(r.locAt); assertNotNull(r.deletedAt)
        assertEquals(listOf<Any?>(0L), counts())
    }

    @Test fun aPositionSavedEarlierIsNeverUsableAndIsLeftAlone() = runBlocking {
        val old = repo.captures.insertCapture("old", "old", CaptureSource.TYPED, false, lat = 5.0, lon = 6.0, accuracyM = 9.0)
        val r = row(old)
        assertNull(r.locAt)
        assertFalse(PositionRules.usable(r.locAt, r.accuracyM, r.createdAt))
        assertEquals(5.0, r.lat!!, 0.0)
    }

    @Test fun switchedOffNothingIsAskedOrCounted() = runBlocking {
        on = false
        assertNull(positions.ask())
        val c = save()
        settle()
        assertNull(row(c).locAt)
        assertEquals(0, source.asked)
        assertTrue(counts().isEmpty())
    }

    @Test fun aFailingSourceDoesNotFailTheNote() = runBlocking {
        source.fresh.completeExceptionally(SecurityException("refused"))
        val c = save()
        settle()
        assertNull(row(c).locAt)
        assertEquals(listOf<Any?>(0L), counts())
    }

    @Test fun aRecordingUsesTheRequestFromItsStartAndAsksAgainOnlyWhenThatIsTooOld() = runBlocking {
        val saver = RecordingSaver(store, sink, positions, "test", clock)
        val audio = EncodedAudio(ByteArray(64) { it.toByte() }, "audio/ogg", 1_000, AudioFormat.OPUS_12)
        suspend fun record(spokenFor: Long): CaptureEntity {
            source.fresh = CompletableDeferred(fix(at = clock.now(), lat = 1.0))
            val started = positions.ask()!!
            settle()
            clock.advance(spokenFor)
            source.fresh = CompletableDeferred(fix(at = clock.now(), lat = 2.0))
            val saved = (saver.save(audio, false, false, started) as InboundSink.Result.Saved).capture
            settle()
            return row(saved)
        }
        assertEquals(1.0, record(60_000).lat!!, 0.0)
        assertEquals(1, source.asked)
        assertEquals(2.0, record(170_000).lat!!, 0.0)
        assertEquals(3, source.asked)
    }

    @Test fun noCoordinateIsInAnyEvent() = runBlocking {
        source.fresh.complete(fix())
        save()
        settle()
        val all = synchronized(events) { events.toString() }
        for (digits in listOf("12.345", "98.765")) assertFalse(digits, all.contains(digits))
    }

    /** Nothing that builds a request reads a position. */
    @Test fun noRequestBuildingCodeReadsAPosition() {
        val root = File("src/main/java/app/stash")
        val reads = Regex("""\.lat\b|\.lon\b|\blocAt\b|\bLocationFix\b""")
        val files = listOf("model", "ask", "pipeline").flatMap { File(root, it).walk().filter { f -> f.extension == "kt" }.toList() }
        assertTrue(files.isNotEmpty())
        assertEquals(emptyList<String>(), files.filter { reads.containsMatchIn(it.readText()) }.map { it.name })
    }
}
