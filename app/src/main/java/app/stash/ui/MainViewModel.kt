package app.stash.ui

import app.stash.ask.ListItem
import app.stash.ask.ListKind
import app.stash.ask.Lookups
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.stash.StashApp
import app.stash.capture.Cues
import app.stash.capture.InboundSink
import app.stash.data.CaptureSource
import app.stash.data.CorrectionEntity
import app.stash.domain.Capability
import app.stash.domain.FilingWords
import app.stash.domain.SensitiveReason
import app.stash.data.CaptureWithRecords
import app.stash.data.PictureStats
import app.stash.data.PrefsCaptureIdSet
import app.stash.domain.PictureWords
import app.stash.share.PreparerIntake
import app.stash.ui.pictures.PictureAdder
import app.stash.ui.audio.ListenFixHost
import app.stash.ui.audio.ListenSession
import app.stash.ui.audio.RepositoryListenFixHost
import app.stash.ui.audio.BulkDeleteController
import app.stash.ui.audio.NotesFilter
import app.stash.ui.audio.RecordingsOverview
import app.stash.ui.audio.RepositoryRecordingsHost
import app.stash.domain.RecordingAge
import app.stash.domain.RecordingQuality
import app.stash.pipeline.TranscriptionWorkShape
import app.stash.ui.pictures.PictureHost
import app.stash.ui.pictures.PictureSession
import app.stash.ui.pictures.RepositoryPictureHost
import app.stash.ui.pictures.StoredPictureLoader
import app.stash.data.TaskEntity
import app.stash.data.TaskItems
import app.stash.domain.Change
import app.stash.domain.ChangeSections
import app.stash.domain.CloseSetting
import app.stash.domain.SnoozePreset
import app.stash.domain.TaskSections
import app.stash.data.NudgeOutcome
import app.stash.domain.AlarmKind
import app.stash.domain.NudgeSettings
import app.stash.domain.OutingCardView
import app.stash.domain.WeeklyReview
import app.stash.reminders.ReminderIntents
import app.stash.reminders.TestOutcome
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import java.time.LocalDate
import app.stash.speech.AndroidSpeechEngine
import app.stash.speech.SpeechEngine
import app.stash.speech.ImportFailure
import app.stash.speech.ImportResult
import app.stash.speech.ImportWords
import app.stash.speech.KnownPack
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.Notice
import app.stash.domain.OpenSourceNotices
import app.stash.triggers.NoteNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AskState(
    val question: String = "",
    val listening: Boolean = false,
    /** The answer (card 08): its words, sources and trace. Null until a question has been asked. */
    val result: app.stash.ask.AskResult? = null,
    /** "Why this answer?", once opened: the trace in plain sentences. */
    val why: List<String>? = null,
    /** After "That's not it": the plain search list (empty: nothing matched). */
    val wrongList: List<app.stash.ask.SourceNote>? = null,
    val message: String? = null,
    /** A question is being answered; it can be cancelled (card 42). */
    val working: Boolean = false,
)

/** Settings, "Voice notes" (card 26d): which speech model is on the phone, and an import in progress. */
data class SpeechModelState(
    val engineBuilt: Boolean,
    val installed: KnownPack? = null,
    val busy: Boolean = false,
    val progress: String? = null,
    val message: String? = null,
)

/** One line of "What Stash may use". */
data class CapabilityRow(val capability: Capability, val switchOn: Boolean, val permissionGranted: Boolean, val on: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as StashApp).container
    private val repo = container.repo
    val settings = container.settings

    val notes: StateFlow<List<CaptureWithRecords>> =
        repo.observeCaptures().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val vocab: StateFlow<List<String>> =
        repo.observeVocab().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val corrections: StateFlow<List<CorrectionEntity>> =
        repo.observeCorrections().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val today = MutableStateFlow(LocalDate.now())

    /** The "To do" screen. Private tasks are not drawn here: the app gate (card 02) that would allow it does not exist yet. */
    val taskSections: StateFlow<TaskSections> =
        combine(notes, today) { n, d -> TaskSections.build(TaskItems.from(n, includeSensitive = false), d, System.currentTimeMillis()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, TaskSections())

    /**
     * The "Readings" tab (card 07): one line per metric. Private readings are not drawn: the app gate (card 02) that would
     * allow it does not exist yet, so includeSensitive is false here and in every call below.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val readingSummaries: StateFlow<List<app.stash.data.MetricSummary>> =
        notes.mapLatest { withContext(Dispatchers.IO) { repo.readings.summaries(includeSensitive = false) } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** "What Stash changed" (card 47). Private notes are neither listed nor counted, as above. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val changes: StateFlow<ChangeSections> =
        notes.mapLatest { withContext(Dispatchers.IO) { ChangeSections.build(repo.changes.changes(includeSensitive = false), System.currentTimeMillis()) } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ChangeSections())

    private val lookups = Lookups(repo.ask, System::currentTimeMillis, java.time.ZoneId::systemDefault)

    /** The lists (card 48), worked out only while they are on screen; null until then. Private notes are not on them. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val lists: StateFlow<Map<ListKind, List<ListItem>>?> =
        notes.mapLatest {
            withContext(Dispatchers.IO) { lookups.allLists(includeSensitive = false) }.also { all ->
                Dbg.event(DbgComponent.LISTS, DbgCode.OK, n1 = all.values.sumOf { it.size })
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    /** The Names screen (card 53c); null until it is first read. Private names are not in it. */
    val names = MutableStateFlow<app.stash.domain.NameBook?>(null)

    suspend fun refreshNames() { names.value = withContext(Dispatchers.IO) { repo.names.book() } }

    val namesActions: NamesActions = object : NamesActions {
        private suspend fun <T> done(change: suspend () -> T): T = withContext(Dispatchers.IO) { change() }.also { refreshNames() }

        override suspend fun setKinds(id: String, kinds: List<app.stash.domain.NameKind>) { done { repo.names.setKinds(id, kinds) } }
        override suspend fun join(id: String, intoId: String) = done { repo.names.join(id, intoId) }
        override suspend fun separate(id: String) = done { repo.names.separate(id) }
        override suspend fun different(a: String, b: String) { done { repo.names.different(a, b) } }
    }

    suspend fun undoChange(c: Change): Boolean = withContext(Dispatchers.IO) { repo.changes.undo(c.record.id) }
    suspend fun answerChange(c: Change, yes: Boolean): Boolean =
        withContext(Dispatchers.IO) { if (yes) repo.changes.yes(c.record.id) else repo.changes.no(c.record.id) }
    suspend fun keepChanges(all: List<Change>): Boolean = withContext(Dispatchers.IO) { repo.changes.keep(all.map { it.record.id }) > 0 }
    suspend fun linesOnNote(captureId: String): Map<String, List<String>> =
        withContext(Dispatchers.IO) { repo.changes.linesOnNote(captureId, includeSensitive = false) }

    /** Every value of one metric, newest first (the plain list, card 07 pass 1). */
    suspend fun metricValues(metricId: String): List<app.stash.domain.ReadingFact> =
        withContext(Dispatchers.IO) { repo.readings.all(metricId, includeSensitive = false) }

    val pictureSize = MutableStateFlow(settings.pictureSize)

    // --- pictures on a note (card 16d) ---

    private val pictureLoader = StoredPictureLoader({ id -> repo.attachments.openBytes(id) })
    /** What is shown and open right now; cleared when the activity stops. */
    val pictures = PictureSession(pictureLoader)
    val pictureHost: PictureHost = RepositoryPictureHost(repo, pictureLoader)
    // --- listening to a note and fixing its words (card 26h) ---

    /** Which Private recordings are shown and which panel is open; cleared, with the sound, when the activity stops. */
    val listen = ListenSession(container.notePlayback)
    val listenHost: ListenFixHost = RepositoryListenFixHost(
        repo, container.notePlayback,
        readAgain = { container.readAgain(it) },
        writeOut = { container.writeOutAgain(it) },
        modelId = { container.transcriber.id },
        packCount = { container.modelLocator.installed().size },
    )

    // --- recordings in Settings: space used, what is waiting, deleting many (card 26j) ---

    val recordingsOverview = MutableStateFlow(RecordingsOverview())
    private val recordingsHost = RepositoryRecordingsHost(repo, stopPlayback = { container.notePlayback.stop() })
    val bulk = BulkDeleteController(recordingsHost, viewModelScope, afterDelete = { refreshRecordings() })

    /** Check C1's sentence ("Recordings are written out when Stash is open or the phone is charging."), if its outcome names one. */
    val outcomeLine: String? = TranscriptionWorkShape.OUTCOME.settingsLine

    /** The ages offered; "older than one day" only in a debug build (for the real-phone check). */
    val recordingAges: List<RecordingAge> = RecordingAge.offered(
        (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0,
    )

    /** The Notes list shows only these notes after a tap on a "waiting" line in Settings; null shows all. */
    val notesFilter = MutableStateFlow<NotesFilter?>(null)

    fun refreshRecordings() {
        viewModelScope.launch {
            recordingsOverview.value = withContext(Dispatchers.IO) {
                runCatching { recordingsHost.overview() }.getOrDefault(recordingsOverview.value)
            }
        }
    }

    val recordingQuality = MutableStateFlow(settings.recordingQuality)

    fun setRecordingQuality(q: RecordingQuality) {
        settings.recordingQuality = q
        recordingQuality.value = q
    }

    private val adder by lazy {
        PictureAdder(PreparerIntake(container.picturePreparer, container.attachmentStore, app.contentResolver), container.sink)
    }
    /** A note being added to: "k of n". */
    val adding = MutableStateFlow<Map<String, Pair<Int, Int>>>(emptyMap())
    val pictureMessage = MutableStateFlow<String?>(null)
    val pictureStats = MutableStateFlow(PictureStats(0, 0))

    fun refreshPictureStats() {
        viewModelScope.launch { pictureStats.value = withContext(Dispatchers.IO) { repo.attachments.pictureStats() } }
    }

    /** Picked in the system photo picker: prepared, then handed to the sink as one [app.stash.capture.Inbound.AddAttachments]. */
    fun addPictures(captureId: String, uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        pictureMessage.value = null
        if (!container.capabilities.isOn(Capability.PICTURES)) {
            pictureMessage.value = app.stash.domain.ShareRules.PICTURES_OFF
            return
        }
        viewModelScope.launch {
            val outcome = try {
                adder.add(captureId, uris) { k, n -> adding.value = adding.value + (captureId to (k to n)) }
            } finally {
                adding.value = adding.value - captureId
            }
            pictureMessage.value = when {
                outcome.failed -> PictureWords.ADD_FAILED
                else -> app.stash.domain.ShareRules.couldNotAdd(outcome.couldNotRead)
            }
        }
    }

    fun setPictureSize(s: app.stash.domain.PictureSize) {
        settings.pictureSize = s
        pictureSize.value = s
    }

    val closeSetting = MutableStateFlow(settings.closeSetting)

    fun setCloseSetting(c: CloseSetting) {
        settings.closeSetting = c
        closeSetting.value = c
    }

    /** The day can change while the app is open. */
    fun refreshToday() { today.value = LocalDate.now() }

    suspend fun markDone(recordId: String): TaskEntity? = withContext(Dispatchers.IO) { repo.tasks.markDone(recordId) }
    suspend fun dropTask(recordId: String): TaskEntity? = withContext(Dispatchers.IO) { repo.tasks.drop(recordId) }
    suspend fun reopenTask(recordId: String): TaskEntity? = withContext(Dispatchers.IO) { repo.tasks.reopen(recordId) }
    suspend fun bringBackTask(recordId: String): TaskEntity? = withContext(Dispatchers.IO) { repo.tasks.bringBack(recordId) }
    suspend fun snoozeTask(recordId: String, preset: SnoozePreset): TaskEntity? =
        withContext(Dispatchers.IO) { repo.tasks.snooze(recordId, preset.resolve(LocalDate.now())) }
    suspend fun undoTask(previous: TaskEntity) = withContext(Dispatchers.IO) { repo.tasks.restore(previous) }.also { reviewAgain() }

    /** "Keep" on a to-do that is about to stop being shown (card 59). */
    suspend fun keepTask(recordId: String): TaskEntity? = withContext(Dispatchers.IO) { repo.tasks.keep(recordId) }.also { reviewAgain() }

    /** The weekly review, if it is open, names what still stops soon. */
    private fun reviewAgain() { if (review.value != null) loadReview() }

    /**
     * Card 59: the "While you're out" card. Worked out again when a note, the outing or a switch changes, and every minute,
     * since an outing ends by the clock. This screen never shows on a locked phone.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val outingCard: StateFlow<OutingCardView?> by lazy {
        val minutes = flow { while (true) { emit(Unit); delay(60_000) } }
        combine(notes, container.outings.state, capabilityRows, minutes) { _, _, _, _ -> }
            .mapLatest { withContext(Dispatchers.IO) { OutingCardView.of(container.outings.now(), locked = false) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)
    }

    fun notNowOuting() = container.outings.notNow()

    val ask = MutableStateFlow(AskState())
    val hostedEnabled = MutableStateFlow(settings.hostedEnabled)
    val notificationEnabled = MutableStateFlow(settings.notificationEnabled)
    val hasKey = MutableStateFlow(settings.apiKey != null)

    private val engine: SpeechEngine = AndroidSpeechEngine(app)
    private val cues = Cues(app)

    val alwaysPrivate = MutableStateFlow(settings.alwaysPrivateWords)
    val capabilityRows = MutableStateFlow(rows())
    /** Card 54a: is the precise position allowed (not only the approximate one)? */
    val preciseLocation = MutableStateFlow(fineGranted())

    private fun fineGranted() = getApplication<Application>().checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    fun shouldAskPrecise(): Boolean = app.stash.domain.PositionRules.askForPrecise(
        container.capabilities.enabled(Capability.LOCATION_AT_CAPTURE), fineGranted(), settings.preciseLocationAsked,
    )

    fun preciseAsked() { settings.preciseLocationAsked = true }
    /** Shown under the typed-note box: "Saved", or what went wrong. */
    val typedStatus = MutableStateFlow<String?>(null)

    private fun rows() = Capability.entries.map {
        CapabilityRow(it, container.capabilities.switchOn(it), container.capabilities.permissionGranted(it), container.capabilities.isOn(it))
    }

    // --- reminders (card 06) ---

    val nudge = MutableStateFlow(settings.nudge)

    /** Where a tap on a reminder asked the app to go: "to_handle" or "review". Cleared once the screen has gone there. */
    val openRequest = MutableStateFlow<String?>(null)
    val review = MutableStateFlow<WeeklyReview?>(null)
    val reminderTestAvailable: Boolean get() = container.reminders.isDebuggable()

    fun setNudge(n: NudgeSettings) {
        settings.nudge = n
        nudge.value = settings.nudge
        container.reminders.settingsChanged()
    }

    fun setDailyOn(on: Boolean) {
        settings.setDailyOn(on, System.currentTimeMillis())
        nudge.value = settings.nudge
        container.reminders.settingsChanged()
    }

    /** A reminder was tapped: mark it opened and go to the screen it names. */
    fun handleReminderIntent(intent: android.content.Intent?) {
        val open = intent?.getStringExtra(ReminderIntents.EXTRA_OPEN) ?: return
        intent.removeExtra(ReminderIntents.EXTRA_OPEN)
        val postId = intent.getStringExtra(ReminderIntents.EXTRA_POST_ID)
        if (postId != null) viewModelScope.launch(Dispatchers.IO) { container.reminders.engine.outcome(postId, NudgeOutcome.OPENED) }
        openRequest.value = open
        if (open == ReminderIntents.OPEN_REVIEW) loadReview()
    }

    fun loadReview() {
        viewModelScope.launch(Dispatchers.IO) { review.value = container.reminders.engine.reviewNow() }
    }

    suspend fun testReminder(kind: AlarmKind): String = when (withContext(Dispatchers.IO) { container.reminders.debugTest(kind) }) {
        TestOutcome.READY -> "Set. Lock your phone now. It should ring in about a minute."
        TestOutcome.NO_TASK -> "There is no open to-do to use. Add a note like: remind me to water the plants soon."
        TestOutcome.NOTHING_TO_REVIEW -> "There is nothing to put in a review yet."
    }

    /** Called when the screen comes back, since permissions are changed outside the app. */
    fun refreshCapabilities() {
        nudge.value = settings.nudge
        container.reminders.scheduleAlarms()
        capabilityRows.value = rows()
        preciseLocation.value = fineGranted()
        hostedEnabled.value = settings.hostedEnabled
        notificationEnabled.value = settings.notificationEnabled
        lockedMicBlocked.value = settings.lockedMicBlocked // the capture screen may have set it
        refreshSpeechReady()
        refreshLeaves()
        refreshFiling()
    }

    // --- card 26g: the voice-note settings ---

    val endPause = MutableStateFlow(settings.endPause)
    val lockedMicBlocked = MutableStateFlow(settings.lockedMicBlocked)
    val lockedChoice = MutableStateFlow(settings.lockedChoice)

    fun setEndPause(p: app.stash.domain.EndPause) {
        settings.endPause = p
        endPause.value = p
    }

    /** "Try recording on the lock screen again": forget that the locked microphone was blocked. */
    fun tryLockedRecordingAgain() {
        settings.lockedMicBlocked = false
        lockedMicBlocked.value = false
    }

    fun setLockedChoice(c: app.stash.capture.LockedChoice) {
        settings.lockedChoice = c
        lockedChoice.value = c
    }

    /** The length of a note's recording, for its row while it has no words (card 26g item 13). Null: no recording. */
    suspend fun recordingMs(captureId: String): Long? =
        withContext(Dispatchers.IO) { runCatching { repo.recordings.info(captureId)?.durationMs }.getOrNull() }

    /** Card 26f: whether a note waiting for its words can be written out now (a speech model is ready). */
    val speechModelReady = MutableStateFlow(false)

    fun refreshSpeechReady() {
        viewModelScope.launch {
            speechModelReady.value = withContext(Dispatchers.IO) {
                runCatching { container.transcriber.availability() == app.stash.speech.Availability.Ready }.getOrDefault(false)
            }
        }
    }

    // --- card 23: explanation cards, first use, "What leaves my phone" ---

    val provider: app.stash.model.hosted.ProviderFacts get() = app.stash.model.hosted.Providers.current

    /** The live values the cards fill in, from what the screen already holds. */
    fun cardLive(): app.stash.domain.CardLive {
        val totals = recordingsOverview.value.totals
        return app.stash.domain.CardLive(
            provider = provider.name,
            termsLink = provider.termsLink,
            recordingRoute = container.capabilities.isOn(Capability.VOICE_RECORDING) && speechModelReady.value,
            recordingKbPerMinute = app.stash.domain.CardLive.kbPerMinute(recordingQuality.value.format.approxBytesPerMinute),
            recordingsCount = totals.count,
            recordingsBytes = totals.bytes,
            modelMegabytes = speechModel.value.installed?.megabytes,
            lockScreenFirstTask = nudge.value.lockScreenFirstTask,
            // Card 26k: the state line and the two variant sentences of "Keep the recording".
            modelName = speechModel.value.installed?.displayName,
            modelReady = speechModelReady.value,
            lockedMicBlocked = lockedMicBlocked.value,
            lockedAskUnlock = lockedChoice.value == app.stash.capture.LockedChoice.ASK_UNLOCK,
            writtenOutOnlyOpenOrCharging = app.stash.pipeline.TranscriptionWorkShape.OUTCOME.needsCharging,
        )
    }

    val leaves = MutableStateFlow(buildLeaves())

    private fun buildLeaves() = app.stash.ui.explain.leavesModel(
        container.capabilities, container.outboundCounter, provider, System.currentTimeMillis(), java.time.ZoneId.systemDefault(),
        keyAdded = settings.apiKey != null,
    )

    fun refreshLeaves() { leaves.value = buildLeaves() }

    /** "Turn everything off": every sending capability off in one tap; the app keeps working on the phone. */
    fun turnEverythingOff() {
        app.stash.domain.LeavesMyPhone.turnEverythingOff { c, on -> container.capabilities.setSwitch(c, on) }
        container.scheduler.enqueueNow()
        refreshCapabilities()
    }

    /** Item 4: should the card be shown before this capability is first used? */
    fun firstUseDue(c: Capability): Boolean =
        app.stash.domain.FirstUse.shouldShow(container.firstUse.turnedOnAt(c), container.firstUse.notNowAt(c), System.currentTimeMillis())

    fun firstUseTurnOn(c: Capability) {
        container.firstUse.turnedOn(c, System.currentTimeMillis())
        setCapability(c, true)
    }

    /** "Not now": the switch goes off, and the card is not shown again for a month. */
    fun firstUseNotNow(c: Capability) {
        container.firstUse.notNow(c, System.currentTimeMillis())
        setCapability(c, false)
    }

    // --- card 49: filing ---

    /** The state line under "Let the model sort new notes". */
    val filingState = MutableStateFlow(FilingWords.OFF)

    /** The waiting line of the main screen, or null to draw nothing. */
    val filingWaiting = MutableStateFlow<String?>(null)

    fun refreshFiling() {
        viewModelScope.launch {
            val (state, waiting) = withContext(Dispatchers.IO) {
                FilingWords.stateLine(
                    on = container.capabilities.isOn(Capability.MODEL_FILING),
                    modelSwitchOn = container.capabilities.isOn(Capability.HOSTED_MODEL),
                    keyAdded = settings.apiKey != null,
                    atLimit = container.spend.atLimit(),
                    sortedThisMonth = container.sortedThisMonth(),
                ) to container.filingWaiting()
            }
            filingState.value = state
            filingWaiting.value = waiting
        }
    }

    // --- card 50: earlier notes ---

    /** "Sort earlier notes", or null while it is not shown. */
    val earlier = MutableStateFlow<app.stash.domain.EarlierScreenState?>(null)
    private var notNowRest = false
    private var notNowAgain = false

    fun refreshEarlier() { viewModelScope.launch { loadEarlier() } }

    private suspend fun loadEarlier() {
        earlier.value = withContext(Dispatchers.IO) { container.earlierSorting.facts() }
            ?.let { app.stash.domain.EarlierScreenState.of(it, notNowRest, notNowAgain) }
    }

    private fun earlierDoes(work: suspend app.stash.data.EarlierSorting.() -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.earlierSorting.work() }
            loadEarlier()
        }
    }

    val earlierActions = EarlierActions(
        sortFirst = { earlierDoes { sortFirst() } },
        sortRest = { earlierDoes { sortRest() } },
        sortAgain = { earlierDoes { sortAgain() } },
        notNowRest = { notNowRest = true; refreshEarlier() },
        notNowAgain = { notNowAgain = true; refreshEarlier() },
        stop = { earlierDoes { stop() } },
        putBack = { id -> earlierDoes { putBack(id) } },
    )

    /** The phone-number list of card 31, asked for from Settings: shown whether or not it was answered before. */
    fun openPhoneReview() = viewModelScope.launch(Dispatchers.IO) {
        phoneReview.value = repo.captures.phoneNumberNotes(settings.alwaysPrivateWords)
    }

    fun setCapability(c: Capability, on: Boolean) {
        container.capabilities.setSwitch(c, on)
        // Card 49: a note waiting for the model is settled, or sent, at once when the model's switches change.
        if (c in app.stash.domain.ExplanationTexts.NEEDS_KEY) container.scheduler.enqueueNow()
        if (c == Capability.CAPTURE_NOTIFICATION) NoteNotification.sync(getApplication(), container.capabilities.isOn(c))
        // Card 16f item 12: turning picture reading on reads the pictures that were stored without it.
        if (c == Capability.PICTURE_TEXT && on) viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            try { container.pictureCatchUp.run() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { }
        }
        refreshCapabilities()
    }

    /** Type a note instead of speaking it: the same door, the same save-then-read. */
    fun saveTyped(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { container.entry.save(t, CaptureSource.TYPED, capturedLocked = false) }
            if (result is InboundSink.Result.Saved) {
                cues.saved()
                typedStatus.value = "Saved"
            } else {
                cues.failed()
                typedStatus.value = "I couldn't save that note."
            }
            // A passing message, not a button: it goes away by itself (owner, phone check 2026-11-13).
            val shown = typedStatus.value
            kotlinx.coroutines.delay(2_500)
            if (typedStatus.value == shown) typedStatus.value = null
        }
    }

    fun clearTypedStatus() { typedStatus.value = null }

    /**
     * Card 31 item 5: private notes that hold only phone numbers, offered once. Empty once answered. Ids and words stay
     * in memory for the screen; nothing is logged but counts.
     */
    val phoneReview = MutableStateFlow<List<app.stash.data.CaptureEntity>>(emptyList())

    fun refreshPhoneReview() = viewModelScope.launch(Dispatchers.IO) {
        phoneReview.value = if (settings.phoneReviewDone) emptyList()
        else runCatching { repo.captures.phoneNumberNotes(settings.alwaysPrivateWords) }.getOrDefault(emptyList())
    }

    /** He answered the list: [ticked] become ordinary notes (none if he kept them all). The list is not offered again. */
    fun answerPhoneReview(ticked: Set<String>, onDone: (Int) -> Unit) = viewModelScope.launch(Dispatchers.IO) {
        val offered = phoneReview.value.size
        val changed = if (ticked.isEmpty()) 0 else repo.captures.makeOrdinary(ticked, settings.alwaysPrivateWords)
        settings.phoneReviewDone = true
        phoneReview.value = emptyList()
        app.stash.domain.Dbg.event(app.stash.domain.DbgComponent.CAPTURE, app.stash.domain.DbgCode.PHONE_REVIEW, n1 = offered, n2 = changed)
        withContext(Dispatchers.Main) { onDone(changed) }
    }

    /** Turning Private on is always allowed; the screen asks before turning it off. */
    fun setPrivate(n: CaptureWithRecords, on: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        repo.captures.setSensitive(n.capture.id, on, if (on) SensitiveReason.SAID.code else null)
    }

    fun readAgain(n: CaptureWithRecords) = viewModelScope.launch(Dispatchers.IO) { container.readAgain(n.capture.id) }

    fun addPrivateWord(w: String) {
        settings.alwaysPrivateWords = settings.alwaysPrivateWords + w
        alwaysPrivate.value = settings.alwaysPrivateWords
    }

    fun removePrivateWord(w: String) {
        settings.alwaysPrivateWords = settings.alwaysPrivateWords - w
        alwaysPrivate.value = settings.alwaysPrivateWords
    }

    fun setQuestion(q: String) { ask.value = ask.value.copy(question = q) }

    /**
     * One pipeline for every question (docs/cards/08 section E): the router and coded answers (the task and readings
     * questions of cards 05 and 07 are routes now), then the model when it may be used (card 42), then plain search.
     * Each question leaves one answer trace. One question at a time: a new one stops the one before. Spoken and typed
     * questions go the same way (card 43, D102).
     */
    fun submitQuestion() {
        val q = ask.value.question.trim()
        if (q.isEmpty()) return
        asking?.cancel()
        ask.value = ask.value.copy(result = null, why = null, wrongList = null, message = "Looking...", working = true)
        asking = viewModelScope.launch {
            val me = coroutineContext[kotlinx.coroutines.Job]
            try {
                val r = withContext(Dispatchers.IO) {
                    container.askEngine.ask(q, onModel = { viewModelScope.launch { if (asking === me && ask.value.working) ask.value = ask.value.copy(message = ASKING_MODEL) } })
                }
                ask.value = ask.value.copy(result = r, why = null, wrongList = null, message = null, working = false)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ask.value = ask.value.copy(message = "I couldn't work that out.", working = false)
            }
        }
    }

    private var asking: kotlinx.coroutines.Job? = null

    /** "Cancel" while a question is being answered: whatever is being sent is broken off. */
    fun cancelQuestion() {
        asking?.cancel()
        asking = null
        ask.value = ask.value.copy(message = "Stopped.", working = false)
    }

    /** "Why this answer?" under the answer: opens (or closes) the trace in plain words. */
    fun toggleWhy() {
        val r = ask.value.result ?: return
        if (ask.value.why != null) {
            ask.value = ask.value.copy(why = null)
            return
        }
        viewModelScope.launch {
            val lines = withContext(Dispatchers.IO) { container.askEngine.why(r.traceId) } ?: listOf("This answer's record has been deleted.")
            ask.value = ask.value.copy(why = lines)
        }
    }

    /** Card 30: notes already asked about a word heard wrongly. Ids only. */
    private val soundOffered = PrefsCaptureIdSet(app, "sound_offered")

    /** The question to put on a note opened from an answer, or null. Each note is asked about once. */
    fun soundOffer(captureId: String, text: String, sensitive: Boolean, sounds: List<app.stash.ask.SoundMatch>): app.stash.ask.SoundMatch? {
        val offer = sounds.firstOrNull { it.captureId == captureId && app.stash.domain.SoundOffers.mayAsk(text, sensitive, it.heard, it.asked) }
            ?: return null
        if (soundOffered.contains(captureId)) return null
        soundOffered.add(captureId)
        return offer
    }

    /** "Fix it": card 26h's panel with the word selected when the note has a recording, else [typed]. */
    fun fixSound(offer: app.stash.ask.SoundMatch, typed: () -> Unit) {
        viewModelScope.launch {
            if (listenHost.recording(offer.captureId) != null) listen.openPanel(offer.captureId, select = offer.heard) else typed()
        }
    }

    /** "That's not it": marked on the trace, added to the miss log, and the plain search list shown. */
    fun markWrong() {
        val r = ask.value.result ?: return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { container.askEngine.markWrong(r.traceId) }
            ask.value = ask.value.copy(wrongList = list, why = null)
        }
    }

    fun startVoice(): Boolean {
        if (ask.value.listening) {
            engine.stop()
            return true
        }
        asking?.cancel()
        ask.value = ask.value.copy(listening = true, message = "Listening...", result = null, why = null, wrongList = null, working = false)
        viewModelScope.launch {
            val words = withContext(Dispatchers.IO) { repo.vocabWords() }
            engine.start(object : SpeechEngine.Listener {
                override fun onPartial(text: String) { ask.value = ask.value.copy(question = text) }
                override fun onFinal(text: String) {
                    viewModelScope.launch {
                        val fixed = withContext(Dispatchers.IO) { repo.correct(text) }
                        ask.value = ask.value.copy(question = fixed, listening = false, message = null)
                        submitQuestion()
                    }
                }
                override fun onFailure(message: String, noSpeech: Boolean) {
                    ask.value = ask.value.copy(listening = false, message = message)
                }
            }, words)
        }
        return true
    }

    // --- the quiet "Add a picture?" offer on a note's row (card 16g) ---
    private val offerLogged = mutableSetOf<String>()

    /** Is the offer showing for this note? One row and one count, by id. The first time it shows, one counted event. */
    suspend fun offerShown(captureId: String): Boolean {
        val shown = withContext(Dispatchers.IO) { repo.captures.pictureOfferShown(captureId) }
        if (shown && offerLogged.add(captureId)) app.stash.domain.Dbg.event(app.stash.domain.DbgComponent.OFFER, app.stash.domain.DbgCode.OFFERED, n1 = 2, refId = captureId)
        return shown
    }

    /** "Add a picture" on the offer line. The caller then opens the same choice as the row's ordinary button. */
    fun offerAccepted(captureId: String) =
        app.stash.domain.Dbg.event(app.stash.domain.DbgComponent.OFFER, app.stash.domain.DbgCode.ACCEPTED, n1 = 2, refId = captureId)

    /** "No thanks": the offer is closed for good. No revision, no message. */
    fun dismissOffer(captureId: String) = viewModelScope.launch(Dispatchers.IO) {
        if (repo.captures.setPhotoHint(captureId, app.stash.data.PhotoHint.DISMISSED)) {
            app.stash.domain.Dbg.event(app.stash.domain.DbgComponent.OFFER, app.stash.domain.DbgCode.DISMISSED, n1 = 1, refId = captureId)
        }
    }

    fun deleteNote(n: CaptureWithRecords) = viewModelScope.launch(Dispatchers.IO) {
        container.notePlayback.stop() // a deleted note's recording stops at once (card 26h item 2)
        repo.deleteCapture(n.capture.id)
    }

    fun correctWord(n: CaptureWithRecords, heard: String, meant: String) =
        viewModelScope.launch(Dispatchers.IO) {
            repo.correctWord(n.capture.id, heard, meant)
            // A fixed word can change a reading ("for" heard for "4"): read the note again so every list follows the
            // corrected words. Pinned records stay (owner, phone check 2026-11-13).
            container.readAgain(n.capture.id)
        }

    fun addWord(w: String) = viewModelScope.launch(Dispatchers.IO) {
        if (w.isNotBlank()) repo.addWord(w.trim())
    }

    fun removeWord(w: String) = viewModelScope.launch(Dispatchers.IO) { repo.removeWord(w) }

    fun addCorrection(heard: String, meant: String) = viewModelScope.launch(Dispatchers.IO) {
        if (heard.isNotBlank() && meant.isNotBlank()) repo.putCorrection(heard.trim().lowercase(), meant.trim())
    }

    fun removeCorrection(heard: String) = viewModelScope.launch(Dispatchers.IO) { repo.removeCorrection(heard) }

    fun setHosted(on: Boolean) { setCapability(Capability.HOSTED_MODEL, on) }

    fun setNotification(on: Boolean) { setCapability(Capability.CAPTURE_NOTIFICATION, on) }

    fun saveKey(key: String) {
        settings.apiKey = key.ifBlank { null }
        hasKey.value = settings.apiKey != null
        container.scheduler.enqueueNow()
        refreshFiling()
    }

    /** Card 10: held by the container, so a backup or restore goes on when the screen is left. */
    val backup get() = container.backupController

    /** A restore on a phone with no notes brings the owner's settings too: show them as they are now. */
    fun refreshAfterRestore() {
        alwaysPrivate.value = settings.alwaysPrivateWords
        pictureSize.value = settings.pictureSize
        recordingQuality.value = settings.recordingQuality
        closeSetting.value = settings.closeSetting
        endPause.value = settings.endPause
        lockedChoice.value = settings.lockedChoice
        refreshCapabilities()
        refreshRecordings()
        refreshPictureStats()
    }

    fun exportText(): String = repo.exportText(notes.value)

    // --- the speech model pack and the open source notices (card 26d) ---

    val speechModel = MutableStateFlow(SpeechModelState(engineBuilt = container.speechEngineBuilt))

    fun refreshSpeechModel() {
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { container.modelLocator.find()?.pack }
            speechModel.value = speechModel.value.copy(installed = p)
        }
    }

    /** The file the owner picked in the system file picker. Read once, verified, installed; nothing is downloaded. */
    fun importSpeechModel(uri: android.net.Uri) {
        if (speechModel.value.busy) return
        speechModel.value = speechModel.value.copy(busy = true, message = null, progress = "Adding the speech model...")
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                container.transcriber.release() // a loaded model may be replaced
                var shown = -1L
                val input = runCatching { getApplication<Application>().contentResolver.openInputStream(uri) }.getOrNull()
                input?.use {
                    container.modelImporter.import(it) { done, total ->
                        val pct = if (total > 0) done * 100 / total else 0
                        if (pct != shown) {
                            shown = pct
                            speechModel.value = speechModel.value.copy(progress = "Adding the speech model: $pct%")
                        }
                    }
                } ?: ImportResult.Failed(ImportFailure.IO_ERROR)
            }
            val p = withContext(Dispatchers.IO) { container.modelLocator.find()?.pack }
            speechModel.value = speechModel.value.copy(busy = false, progress = null, message = ImportWords.message(result), installed = p)
            refreshSpeechReady()
        }
    }

    fun removeSpeechModel() {
        val p = speechModel.value.installed ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.transcriber.release()
                container.modelPacks.remove(p.id)
            }
            val left = withContext(Dispatchers.IO) { container.modelLocator.find()?.pack }
            speechModel.value = speechModel.value.copy(installed = left, message = "Speech model removed.")
            refreshSpeechReady()
        }
    }

    val notices: List<Notice> = OpenSourceNotices.forBuild(container.speechEngineBuilt)

    /** One notice's full text: its files, in order, unchanged. */
    suspend fun noticeText(n: Notice): String = withContext(Dispatchers.IO) {
        val assets = getApplication<Application>().assets
        n.assetPaths.joinToString("\n\n") { path ->
            runCatching { assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("(This text is missing from this build.)")
        }
    }

    override fun onCleared() { engine.destroy(); cues.release() }
}
