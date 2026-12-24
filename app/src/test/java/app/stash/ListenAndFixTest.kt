package app.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.stash.audio.NotePlayback
import app.stash.audio.PlayStatus
import app.stash.audio.PlaybackState
import app.stash.capture.DirectSink
import app.stash.capture.InboundAttachment
import app.stash.capture.InboundSink
import app.stash.capture.RecordingSaver
import app.stash.data.AttachmentKind
import app.stash.data.AttachmentSource
import app.stash.data.CaptureEntity
import app.stash.data.CaptureSource
import app.stash.data.ExtractState
import app.stash.data.Ids
import app.stash.data.RevisionKind
import app.stash.data.StashDatabase
import app.stash.data.TranscribeState
import app.stash.data.TranscriptionRepository
import app.stash.data.TranscriptionStatus
import app.stash.domain.AgainOffer
import app.stash.domain.AudioFormat
import app.stash.domain.EncodedAudio
import app.stash.ui.audio.AgainStatus
import app.stash.ui.audio.ListenFixController
import app.stash.ui.audio.ListenSession
import app.stash.ui.audio.NoteRecording
import app.stash.ui.audio.RemoveOutcome
import app.stash.ui.audio.RepositoryListenFixHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.random.Random

/** A player that plays nothing: it records what it was asked and can be told that a recording cannot be opened. */
private class FakePlayback : NotePlayback {
    private val flow = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> get() = flow
    var failOpen = false
    var stops = 0
    val played = mutableListOf<Pair<String, String>>()
    val seeks = mutableListOf<Long>()

    override suspend fun play(attachmentId: String, mime: String) {
        played += attachmentId to mime
        flow.value = if (failOpen) PlaybackState(attachmentId, PlayStatus.MISSING)
        else PlaybackState(attachmentId, PlayStatus.PLAYING, 0, 4_200)
    }
    override fun pause() { flow.value = flow.value.copy(status = PlayStatus.PAUSED) }
    override fun seekBy(deltaMs: Long) { seeks += deltaMs }
    override fun stop() { stops++; flow.value = PlaybackState() }
}

/**
 * Card 26h with a seeded database and encrypted files: the Listen control, the Private stopgap, fixing the words,
 * writing it out again, earlier versions and removing the recording. A fake player and a fake model id stand in for
 * the phone's.
 */
@RunWith(RobolectricTestRunner::class)
class ListenAndFixTest {
    @get:Rule val compose = createComposeRule()

    private val base = "moonshine-base-en-2026-02-27/sherpa-2.0.1"
    private val tiny = "moonshine-tiny-en-2026-02-27/sherpa-2.0.1"

    private lateinit var db: StashDatabase
    private lateinit var dir: File
    private lateinit var store: app.stash.security.AttachmentStore
    private val clock = FakeClock(System.currentTimeMillis())
    private val repo by lazy { TestSupport.repo(db, clock, store) }
    private val playback = FakePlayback()
    private val readAgainFor = mutableListOf<String>()
    private var installedModel: String? = base
    private var installedPacks = 1
    private val sink by lazy { DirectSink(repo.captures, { emptyList() }, afterSave = {}, attachments = repo.attachments, afterRecordingSave = {}) }
    private val saver by lazy { RecordingSaver(store, sink, app.stash.capture.NoPositions, "test", clock) }
    private val host by lazy {
        RepositoryListenFixHost(
            repo, playback,
            readAgain = { readAgainFor += it },
            writeOut = { repo.transcriptions.askAgain(it) },
            modelId = { installedModel }, packCount = { installedPacks },
        )
    }

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        dir = TestSupport.tempDir()
        store = app.stash.security.AttachmentStore(dir)
    }

    @After fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private suspend fun record(private: Boolean = false): CaptureEntity {
        val a = EncodedAudio(ByteArray(3_000).also { Random(5).nextBytes(it) }, "audio/ogg", 4_200, AudioFormat.OPUS_12)
        val r = saver.save(a, capturedLocked = false, markPrivate = private)
        return (r as InboundSink.Result.Saved).capture
    }

    /** A recorded note whose first writing-out (by [engine]) has arrived. */
    private suspend fun spoken(words: String, private: Boolean = false, engine: String = base): CaptureEntity {
        val c = record(private)
        assertEquals(TranscriptionRepository.First.WORDS, repo.transcriptions.applyFirst(c.id, engine, words))
        return repo.captures.get(c.id)!!
    }

    private suspend fun picture(captureId: String) {
        val id = Ids.new(); val key = store.newKey(); val name = store.newFileName()
        val w = store.write(name, key, id, ByteArrayInputStream("pic".toByteArray()))
        repo.attachments.addTo(captureId, listOf(InboundAttachment(id, AttachmentKind.PHOTO, AttachmentSource.SHARE, "image/webp", name, key, w.byteSize, w.sha256, 10, 10)))
    }

    private fun showControl(captureId: String, sensitive: Boolean = false, session: ListenSession? = null) {
        compose.setContent {
            MaterialTheme {
                val shown = session?.shownPrivate?.collectAsState()?.value ?: emptySet()
                NoteRecording(captureId, 0, sensitive, captureId in shown, host, onShowPrivate = { session?.showPrivate(captureId) })
            }
        }
        compose.waitForIdle()
    }

    private fun controls() = compose.onAllNodesWithTag("listen").fetchSemanticsNodes().size

    // ---------------------------------------------------------------- the Listen control

    @Test fun aNoteWithARecordingDrawsListen() = runBlocking<Unit> {
        val withAudio = spoken("sid has the key")
        showControl(withAudio.id)
        compose.onNodeWithTag("listen").assertTextContains("Listen · 0:04")
        compose.onNodeWithTag("back5").assertExists()
    }

    @Test fun aNoteWithNoRecordingDrawsNoControl() = runBlocking<Unit> {
        val typed = repo.captures.insertCapture(rawText = "typed note", text = "typed note", source = CaptureSource.TYPED)
        showControl(typed.id)
        assertEquals(0, controls())
        compose.onAllNodesWithTag("back5").assertCountEquals(0)
    }

    @Test fun aPictureIsNotOfferedAsARecording() = runBlocking<Unit> {
        val c = repo.captures.insertCapture(rawText = "a bottle", text = "a bottle", source = CaptureSource.SHARED)
        picture(c.id)
        assertNull(host.recording(c.id))
        showControl(c.id)
        assertEquals(0, controls())
    }

    @Test fun aNoteInTheBinShowsNoControl() = runBlocking<Unit> {
        val c = spoken("gone soon")
        repo.deleteCapture(c.id)
        assertNull(host.recording(c.id))
        showControl(c.id)
        assertEquals(0, controls())
    }

    @Test fun tappingListenPlaysTheRecordingAndBackFiveMovesBack() = runBlocking<Unit> {
        val c = spoken("sid has the key")
        showControl(c.id)
        compose.onNodeWithTag("listen").performClick()
        compose.waitForIdle()
        assertEquals(listOf(host.recording(c.id)!!.attachmentId to "audio/ogg"), playback.played)
        compose.onNodeWithTag("listen").assertTextContains("Pause · 0:00 / 0:04")
        compose.onNodeWithTag("back5").performClick()
        assertEquals(listOf(-5_000L), playback.seeks)
        compose.onNodeWithTag("listen").performClick() // Pause
        compose.waitForIdle()
        compose.onNodeWithTag("listen").assertTextContains("Resume · 0:00 / 0:04")
    }

    @Test fun aRecordingThatCannotBeOpenedSaysSoWithoutACrash() = runBlocking<Unit> {
        val c = spoken("sid has the key")
        playback.failOpen = true
        showControl(c.id)
        compose.onNodeWithTag("listen").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("recording-missing").assertTextContains("Recording missing")
    }

    // ---------------------------------------------------------------- Private

    @Test fun aPrivateNoteDrawsOnlyShowUntilTappedAndStoppingHidesItAgain() = runBlocking<Unit> {
        val c = spoken("private thing", private = true)
        assertTrue(repo.captures.get(c.id)!!.sensitive)
        val session = ListenSession(playback)
        showControl(c.id, sensitive = true, session = session)
        compose.onNodeWithTag("private-recording-row").assertTextContains("Private recording · Show")
        assertEquals(0, controls())
        compose.onNodeWithTag("private-recording-row").performClick()
        compose.waitForIdle()
        assertEquals(1, controls())
        compose.onAllNodesWithTag("private-recording-row").assertCountEquals(0)

        compose.onNodeWithTag("listen").performClick()
        compose.waitForIdle()
        assertEquals(PlayStatus.PLAYING, playback.state.value.status)

        session.onStop() // the activity stopped
        compose.waitForIdle()
        assertEquals(0, controls())
        compose.onNodeWithTag("private-recording-row").assertExists()
        assertEquals(PlayStatus.IDLE, playback.state.value.status) // and the sound stopped
        assertTrue(session.shownPrivate.value.isEmpty())
    }

    @Test fun stoppingTheActivityStopsThePlaybackAndClosesThePanel() {
        val session = ListenSession(playback)
        session.openPanel("c")
        assertEquals("c", session.openPanel.value)
        val before = playback.stops
        session.onStop()
        assertNull(session.openPanel.value)
        assertEquals(before + 1, playback.stops)
        session.openPanel("c"); session.onLock()
        assertNull(session.openPanel.value)
        session.openPanel("c"); session.closePanel()
        assertEquals(before + 3, playback.stops)
    }

    // ---------------------------------------------------------------- fix and Save

    @Test fun saveChangesTheWordsOnlyAndOneTickedChangeBecomesARule() = runBlocking<Unit> {
        val c = spoken("Total Wine has the Cabot Pinot Grigio")
        val raw = c.rawText
        val panel = ListenFixController(c.id, host)
        panel.load()
        assertFalse("nothing to save before an edit", panel.state.value.canSave)
        panel.edit("Total Wine has the Cavit Pinot Grigio")
        assertEquals(listOf("Remember: cabot → Cavit"), panel.state.value.remember.map { it.line })
        assertTrue(panel.state.value.remember.single().ticked)
        assertTrue(panel.save())

        val after = repo.captures.get(c.id)!!
        assertEquals("Total Wine has the Cavit Pinot Grigio", after.text)
        assertEquals("raw_text never changes", raw, after.rawText)
        assertEquals(ExtractState.PENDING, after.extractState)
        assertEquals(listOf(c.id), readAgainFor)
        val revs = db.revisions().forCapture(c.id).filter { it.what == RevisionKind.TEXT_CORRECTED }
        assertEquals(1, revs.size)
        assertEquals("Total Wine has the Cabot Pinot Grigio", revs.single().oldValue)
        assertEquals("Cavit", db.corrections().all().single { it.heard == "cabot" }.meant)
        assertTrue(db.vocab().all().contains("Cavit"))
        // the next recording of the sentence comes out right
        assertEquals("Total Wine has the Cavit Pinot Grigio", repo.correct("Total Wine has the Cabot Pinot Grigio"))
    }

    @Test fun anUntickedChangeIsKeptInTheWordsButIsNotARule() = runBlocking<Unit> {
        val c = spoken("Total Wine has the Cabot Pinot Grigio")
        val panel = ListenFixController(c.id, host)
        panel.load()
        panel.edit("Total Wine has the Cavit Pinot Grigio")
        panel.toggle("cabot")
        assertFalse(panel.state.value.remember.single().ticked)
        assertTrue(panel.save())
        assertEquals("Total Wine has the Cavit Pinot Grigio", repo.captures.get(c.id)!!.text)
        assertTrue(db.corrections().all().none { it.heard == "cabot" })
        assertEquals(1, db.revisions().forCapture(c.id).count { it.what == RevisionKind.TEXT_CORRECTED })
    }

    @Test fun openingAndClosingThePanelChangesNothing() = runBlocking<Unit> {
        val c = spoken("Total Wine has the Cabot Pinot Grigio")
        val before = repo.captures.get(c.id)!!
        val rows = repo.transcriptions.history(c.id)
        val panel = ListenFixController(c.id, host)
        panel.load()
        panel.refresh()
        assertEquals(before, repo.captures.get(c.id))
        assertEquals(rows, repo.transcriptions.history(c.id))
        assertTrue(readAgainFor.isEmpty())
        assertEquals(0, db.revisions().forCapture(c.id).size)
    }

    // ---------------------------------------------------------------- write it out again

    @Test fun theButtonIsAbsentForTheSameModelAndPresentWhenSomethingChanged() = runBlocking<Unit> {
        val c = spoken("sid has the key")
        val panel = ListenFixController(c.id, host)
        panel.load()
        assertNull(panel.state.value.again.offer)
        assertEquals("The same model would write the same words. Listen and fix them here.", panel.state.value.again.sentence)
        assertEquals("Written out by Stash (Moonshine base) on " + app.stash.domain.HowWritten.date(repo.transcriptions.history(c.id).single().at), panel.state.value.howWritten)

        installedModel = tiny // a different pack is the one installed now
        panel.refresh()
        assertEquals(AgainOffer.WRITE_AGAIN, panel.state.value.again.offer)

        installedModel = base; installedPacks = 2
        panel.refresh()
        assertEquals(AgainOffer.TRY_OTHER, panel.state.value.again.offer)
    }

    @Test fun aNoteThatGaveUpOffersTryAgainAndAsksForANewPass() = runBlocking<Unit> {
        val c = record()
        repo.transcriptions.recordFailure(c.id, base, "ENGINE_ERROR", retryable = false, countAttempt = true)
        assertEquals(TranscribeState.GAVE_UP, repo.captures.get(c.id)!!.transcribeState)
        val panel = ListenFixController(c.id, host)
        // a wordless note has no panel in the app, but the controller must still say what it would offer
        panel.load()
        assertEquals(AgainOffer.TRY_AGAIN, panel.state.value.again.offer)
        panel.askAgain()
        assertEquals(TranscribeState.PENDING, repo.captures.get(c.id)!!.transcribeState)
        assertEquals(AgainStatus.Writing, panel.state.value.againStatus)
    }

    @Test fun anOfferThenUseReplacesTheWordsAndKeepsEveryVersion() = runBlocking<Unit> {
        val c = spoken("Total Wine has the Cabot Pinot Grigio")
        installedModel = tiny
        val panel = ListenFixController(c.id, host)
        panel.load()
        panel.askAgain()
        assertEquals(AgainStatus.Writing, panel.state.value.againStatus)
        repo.transcriptions.offer(c.id, tiny, "Total Wine has the Cavit Pinot Grigio")
        panel.refresh()
        val offer = panel.state.value.againStatus as AgainStatus.Offer
        assertEquals("Total Wine has the Cavit Pinot Grigio", offer.newText)
        assertEquals("Total Wine has the Cabot Pinot Grigio", offer.nowText)

        panel.useNew()
        val after = repo.captures.get(c.id)!!
        assertEquals("Total Wine has the Cavit Pinot Grigio", after.text)
        assertEquals("Total Wine has the Cabot Pinot Grigio", after.rawText)
        assertEquals(listOf(c.id), readAgainFor)
        val rows = repo.transcriptions.history(c.id)
        assertEquals(2, rows.size)
        assertEquals(TranscriptionStatus.CURRENT, rows.first().status)
        assertEquals(AgainStatus.Idle, panel.state.value.againStatus)
        assertEquals(2, panel.state.value.history.size)
        assertTrue(panel.state.value.howWritten!!.contains("Moonshine tiny"))
    }

    @Test fun anOfferThenKeepMineLeavesTheWordsAndKeepsBothVersions() = runBlocking<Unit> {
        val c = spoken("Total Wine has the Cabot Pinot Grigio")
        installedModel = tiny
        val panel = ListenFixController(c.id, host)
        panel.load()
        panel.askAgain()
        repo.transcriptions.offer(c.id, tiny, "Total Wine has the Cavit Pinot Grigio")
        panel.refresh()
        panel.keepMine()
        assertEquals("Total Wine has the Cabot Pinot Grigio", repo.captures.get(c.id)!!.text)
        assertTrue(readAgainFor.isEmpty())
        assertEquals(2, panel.state.value.history.size)
        assertEquals(AgainStatus.Idle, panel.state.value.againStatus)
        assertTrue(repo.transcriptions.history(c.id).none { it.status == TranscriptionStatus.OFFERED })
    }

    @Test fun theSameWordsComingOutIsSaidSo() = runBlocking<Unit> {
        val c = spoken("sid has the key")
        installedModel = tiny
        val panel = ListenFixController(c.id, host)
        panel.load()
        panel.askAgain()
        repo.transcriptions.offer(c.id, tiny, "sid has the key")
        panel.refresh()
        assertEquals(AgainStatus.SameWords, panel.state.value.againStatus)
    }

    // ---------------------------------------------------------------- remove the recording

    @Test fun removeNeedsTheQuestionAndThenKeepsTheWordsAndTheHistory() = runBlocking<Unit> {
        val c = spoken("sid has the key")
        val att = host.recording(c.id)!!.attachmentId
        val panel = ListenFixController(c.id, host)
        panel.load()

        assertEquals("no question asked, nothing removed", RemoveOutcome.NOTHING, panel.confirmRemove())
        assertNotNull(host.recording(c.id))

        panel.askRemove()
        assertEquals("Remove this recording? The words stay. It can't be brought back.", panel.state.value.removeQuestion!!.text)
        panel.keepRecording()
        assertNull(panel.state.value.removeQuestion)
        assertEquals(RemoveOutcome.NOTHING, panel.confirmRemove())
        assertNotNull(host.recording(c.id))

        val stopsBefore = playback.stops
        panel.askRemove()
        assertEquals(RemoveOutcome.RECORDING_REMOVED, panel.confirmRemove())
        assertTrue("playback was stopped by the removal", playback.stops > stopsBefore)
        assertNull(host.recording(c.id))
        assertNull(db.attachments().get(att))
        assertTrue(panel.state.value.gone)
        val note = repo.captures.get(c.id)!!
        assertEquals("sid has the key", note.text)
        assertNull(note.deletedAt)
        assertEquals(1, repo.transcriptions.history(c.id).size)
        assertNotNull(repo.recordingRemovedAt(c.id))
        // no file is left behind
        assertEquals(0, dir.walkTopDown().count { it.isFile && !it.name.endsWith(".tmp") })
    }

    @Test fun removingTheRecordingOfANoteWithNoWordsRemovesTheNote() = runBlocking<Unit> {
        val c = record()
        repo.transcriptions.applyFirst(c.id, base, "")
        assertEquals("", repo.captures.get(c.id)!!.text)
        assertEquals(RemoveOutcome.NOTE_REMOVED, host.removeRecording(c.id))
        assertNotNull("the note is in the 30-day bin", repo.captures.get(c.id)!!.deletedAt)
        assertTrue(repo.captures.live().none { it.capture.id == c.id })
        assertTrue(playback.stops > 0)
    }

    @Test fun theQuestionForANoteWithNoWordsIsAboutTheNote() = runBlocking<Unit> {
        val c = record()
        repo.transcriptions.applyFirst(c.id, base, "")
        val panel = ListenFixController(c.id, host)
        panel.load()
        panel.askRemove()
        assertEquals("This note is only this recording. Remove the note?", panel.state.value.removeQuestion!!.text)
    }

    @Test fun theHistoryNamesARemovedRecording() = runBlocking<Unit> {
        val c = spoken("sid has the key")
        host.removeRecording(c.id)
        // the panel closes itself (the recording is gone), but the line is what it would read
        assertNotNull(host.recordingRemovedAt(c.id))
    }

    // ---------------------------------------------------------------- "Fix it" from an answer (card 30)

    @Test fun thePanelOpensWithTheWordInQuestionSelectedAndTypingFixesIt() = runBlocking<Unit> {
        val c = spoken("watch doon part two")
        val session = ListenSession(playback)
        session.openPanel(c.id, select = "doon")
        compose.setContent { MaterialTheme { app.stash.ui.audio.LooksWrongPanel(c.id, host, session, onClose = {}) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("words-field").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val field = compose.onNodeWithTag("words-field")
        assertEquals(
            androidx.compose.ui.text.TextRange(6, 10),
            field.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange],
        )
        field.performTextInput("Dune")
        compose.waitForIdle()
        field.assertTextContains("watch Dune part two")
        compose.onNodeWithTag("remember-doon").assertExists()
        session.closePanel()
        assertNull(session.selectWord)
    }

    // ---------------------------------------------------------------- where it is drawn

    @Test fun thePanelAndThePlayerAreDrawnInsideTheReadingWindowAndNothingElsePlaysSound() {
        val panel = File("src/main/java/app/stash/ui/audio/LooksWrongPanel.kt").readText()
        assertFalse("a dialog is a window of its own and would not be secure", Regex("""\b(AlertDialog|Dialog)\(""").containsMatchIn(panel))
        // the playing code builds no media session and no notification
        val play = File("src/main/java/app/stash/audio/MediaNotePlayback.kt").readText()
        assertFalse(Regex("""MediaSession\w*\(""").containsMatchIn(play))
        assertFalse(Regex("""NotificationManager|NotificationCompat|setForeground""").containsMatchIn(play))
        // only MediaNotePlayback and the control call the player
        val callers = File("src/main/java/app/stash").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""playback\.play\(""").containsMatchIn(it.readText()) }
            .map { it.name }.sorted().toList()
        assertEquals(listOf("NoteRecording.kt"), callers)
    }
}
