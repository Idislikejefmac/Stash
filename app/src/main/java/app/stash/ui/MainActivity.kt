package app.stash.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.stash.capture.CameraActivity
import app.stash.capture.CaptureActivity
import app.stash.domain.CameraRules
import app.stash.data.CaptureWithRecords
import app.stash.data.ExtractState
import app.stash.data.PhotoHint
import app.stash.domain.PictureOffer
import app.stash.domain.RecordKind
import app.stash.domain.Capability
import app.stash.data.NoteViews
import app.stash.domain.Age
import app.stash.domain.Searcher
import app.stash.domain.CloseSetting
import app.stash.domain.TaskLabels
import app.stash.domain.PictureWords
import app.stash.ui.audio.LooksWrongPanel
import app.stash.ui.audio.RecordedNoteRow
import app.stash.ui.pictures.NotePictures
import app.stash.ui.pictures.PictureViewer

/** The main app. It is NOT shown over the lock screen: the phone must be unlocked to open it. */
class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onStop() {
        super.onStop()
        // Private pictures are hidden again, the viewer closes and every decoded picture is forgotten (card 16d).
        vm.pictures.onStop()
        // Private recordings are hidden again, the panel closes and the sound stops (card 26h items 2 and 4).
        vm.listen.onStop()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshCapabilities() // permissions are changed outside the app
        vm.refreshToday()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.handleReminderIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every reading screen blocks screenshots and recent-apps thumbnails, in every build (card 16d, D80).
        ScreenSecurity.secure(window)
        vm.handleReminderIntent(intent)
        setContent {
            MaterialTheme {
                val askPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    vm.setNotification(vm.settings.notificationEnabled) // post it now that it may be allowed
                }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    askPerms.launch(
                        arrayOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ),
                    )
                }
                App(vm)
                // Card 54a: location is asked for after its card, precise and approximate together.
                var askPrecise by remember { mutableStateOf(vm.shouldAskPrecise()) }
                val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    vm.refreshCapabilities()
                }
                if (askPrecise) {
                    app.stash.ui.explain.ExplanationDialog(
                        app.stash.domain.ExplanationTexts.of(Capability.LOCATION_AT_CAPTURE, vm.cardLive()),
                        onTurnOn = { askPrecise = false; vm.preciseAsked(); askLocation.launch(LOCATION_PERMISSIONS) },
                        onNotNow = { askPrecise = false; vm.preciseAsked() },
                        lead = app.stash.domain.ExplanationTexts.PRECISE_LOCATION_LEAD,
                    )
                }
            }
        }
    }
}

/** Both together, so Android's dialog offers Precise and Approximate (card 54a item 4). */
private val LOCATION_PERMISSIONS =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

@Composable
private fun App(vm: MainViewModel) {
    var tab by remember { mutableStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val act = undoable(snackbar, vm::undoTask)
    val sections by vm.taskSections.collectAsState()
    val openRequest by vm.openRequest.collectAsState()
    var showReview by remember { mutableStateOf(false) }
    var showChanges by remember { mutableStateOf(false) }
    var showLists by remember { mutableStateOf(false) }
    var showNames by remember { mutableStateOf(false) }
    val viewing by vm.pictures.viewer.collectAsState()
    val panelFor by vm.listen.openPanel.collectAsState()
    // A tap on a reminder: "To do", or the weekly review (docs/cards/06 item 11).
    androidx.compose.runtime.LaunchedEffect(openRequest) {
        when (openRequest) {
            "to_handle" -> { tab = 2; showReview = false }
            "review" -> showReview = true
        }
        if (openRequest != null) { showChanges = false; showLists = false; showNames = false }
        if (openRequest != null) vm.openRequest.value = null
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            // Labels of the bar are capped at 1.3 times the text size so five words fit on one line each at 200% text
            // (the rest of the app still follows the owner's size).
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, minOf(density.fontScale, 1.3f)),
            ) {
            NavigationBar {
                listOf("Ask", "Notes", "To do", "Readings", "Settings").forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i; showChanges = false; showLists = false; showNames = false }, icon = {},
                        label = {
                            if (i == 2 && sections.badge > 0) {
                                BadgedBox(
                                    badge = { Badge { Text("${sections.badge}") } },
                                    modifier = Modifier.semantics { contentDescription = "To do, ${sections.badge} due or soon" },
                                ) { Text(label) }
                            } else Text(label)
                        },
                    )
                }
            }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            val reviewNow by vm.review.collectAsState()
            if (showReview) {
                WeeklyReviewContent(
                    reviewNow,
                    onTarget = { t -> tab = if (t == app.stash.domain.ReviewTarget.TO_HANDLE) 2 else 1; showReview = false },
                    onClose = { showReview = false },
                    onKeep = { t -> act(app.stash.domain.OutingWords.KEPT) { vm.keepTask(t.recordId) } },
                )
                return@Column
            }
            // Card 53c: above whatever it was opened from, so that Back returns there.
            if (showNames) {
                ScreenNameLine("Names")
                NamesScreen(vm, snackbar, onClose = { showNames = false })
                return@Column
            }
            if (showChanges) {
                ScreenNameLine("Changes")
                ChangesScreen(vm, onClose = { showChanges = false })
                return@Column
            }
            if (showLists) {
                ScreenNameLine("Lists")
                ListsScreen(vm, snackbar, onToHandle = { tab = 2; showLists = false }, onClose = { showLists = false }, onOpenNames = { showNames = true })
                return@Column
            }
            ScreenNameLine(listOf("Ask", "Notes", "To do", "Readings", "Settings").getOrElse(tab) { "Main" })
            // Card 49: the waiting line, on the two main screens. Looked at again when the notes or the tab change.
            if (tab <= 1) {
                val notesNow by vm.notes.collectAsState()
                val waiting by vm.filingWaiting.collectAsState()
                androidx.compose.runtime.LaunchedEffect(notesNow, tab) { vm.refreshFiling() }
                waiting?.let { Text(it, Modifier.padding(top = 24.dp).testTag("filing-waiting"), style = MaterialTheme.typography.bodyMedium) }
            }
            when (tab) {
                0 -> AskScreen(
                    vm, onOpenChanges = { showChanges = true }, onOpenLists = { showLists = true }, onOpenToDo = { tab = 2 },
                    onDone = { id -> act(MARKED_DONE) { vm.markDone(id) } }, onOpenNames = { showNames = true },
                )
                1 -> NotesScreen(vm)
                2 -> TasksScreen(vm, snackbar)
                3 -> ReadingsScreen(vm)
                else -> SettingsScreen(vm, onOpenNotes = { f -> vm.notesFilter.value = f; tab = 1 }, onOpenNames = { showNames = true })
            }
        }

    }
    // The full-screen picture viewer, over the list (card 16d item 5).
    viewing?.let { v -> PictureViewer(v.captureId, v.pictureId, vm.pictureHost, onClose = { vm.pictures.closeViewer() }) }
    // The "Looks wrong" panel, over the list (card 26h item 5). Inside this window, so it is secure like the rest.
    panelFor?.let { id -> LooksWrongPanel(id, vm.listenHost, vm.listen, onClose = { vm.listen.closePanel() }) }
    }
}

@Composable
private fun AddNoteButton(modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Button(
        onClick = { ctx.startActivity(Intent(ctx, CaptureActivity::class.java)) },
        modifier = modifier.heightIn(min = 56.dp),
    ) { Text("Add a note") }
}

@Composable
private fun AskScreen(vm: MainViewModel, onOpenChanges: () -> Unit, onOpenLists: () -> Unit, onOpenToDo: () -> Unit, onDone: (String) -> Unit, onOpenNames: () -> Unit) {
    val outing by vm.outingCard.collectAsState()
    val changes by vm.changes.collectAsState()
    val st by vm.ask.collectAsState()
    val notes by vm.notes.collectAsState()
    var detail by remember { mutableStateOf<String?>(null) }
    var fixing by remember { mutableStateOf<Pair<CaptureWithRecords, app.stash.ask.SoundMatch>?>(null) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) vm.startVoice() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        outing?.let { OutingCard(it, onDone = { l -> onDone(l.recordId) }, onNotNow = vm::notNowOuting, onMore = onOpenToDo) }
        Text("Ask Stash", style = MaterialTheme.typography.headlineSmall)
        AddNoteRow(vm, { AddNoteButton(it) })
        ChangesRow(changes, onOpenChanges)
        ListsRow(onOpenLists)
        OutlinedTextField(
            value = st.question,
            onValueChange = vm::setQuestion,
            label = { Text("Where did I put my...?") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.submitQuestion() }),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.submitQuestion() }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Ask") }
            OutlinedButton(
                onClick = {
                    if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) vm.startVoice()
                    else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.heightIn(min = 56.dp),
            ) { Text(if (st.listening) "Stop listening" else "Speak") }
        }
        app.stash.ui.AskProgress(st.message, st.working, vm::cancelQuestion)
        st.result?.let { r ->
            AskAnswer(r, st.why, st.wrongList, onOpenNote = { detail = it }, onWhy = vm::toggleWhy, onWrong = vm::markWrong, onChange = onOpenNames)
        }
    }
    // A source tapped: the note it came from (card 08 F17), the same view as the "To do" tab's.
    detail?.let { id ->
        val n = notes.firstOrNull { it.capture.id == id }
        if (n == null) detail = null
        else {
            // Card 30: a note found by how a name sounds asks once whether the word was heard wrongly. Not after
            // "That's not it".
            val offer = remember(id, st.result?.traceId) {
                st.result?.sounds?.takeIf { st.wrongList == null }
                    ?.let { vm.soundOffer(id, n.capture.text, n.capture.sensitive, it) }
            }
            CaptureDetailDialog(n, onReadAgain = { vm.readAgain(n) }, onClose = { detail = null }, links = linesOnNote(vm, n)) {
                if (offer != null && st.wrongList == null) {
                    TextButton(
                        onClick = {
                            detail = null
                            vm.fixSound(offer) { fixing = n to offer }
                        },
                        modifier = Modifier.heightIn(min = 56.dp).testTag("soundOffer"),
                    ) { Text(app.stash.domain.SoundOffers.line(offer.heard, offer.asked)) }
                }
            }
        }
    }
    // "Fix it" on a note with no recording: the same "Which word is wrong?" as on the Notes list, filled in.
    fixing?.let { (n, m) ->
        CorrectDialog(n, onDismiss = { fixing = null }, heard = m.heard, suggested = m.asked) { heard, meant ->
            vm.correctWord(n, heard, meant)
            fixing = null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotesScreen(vm: MainViewModel) {
    val notes by vm.notes.collectAsState()
    val shownPrivate by vm.pictures.shownPrivate.collectAsState()
    val shownRecordings by vm.listen.shownPrivate.collectAsState()
    val adding by vm.adding.collectAsState()
    val pictureMessage by vm.pictureMessage.collectAsState()
    // The note a picture is being picked for (an id only).
    var pickFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    // The note whose "Add a picture" offers the camera as well (card 16e): an id only.
    var chooseFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val capRows by vm.capabilityRows.collectAsState()
    val cameraOn = cameraVisible(capRows, phoneHasCamera(androidx.compose.ui.platform.LocalContext.current))
    val notesCtx = androidx.compose.ui.platform.LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        pickFor?.let { vm.addPictures(it, uris) }
        pickFor = null
    }
    // The same choice for the row's "Add a picture" and the quiet offer's: camera or gallery, or the gallery alone.
    val addPictureTo: (String) -> Unit = { id ->
        if (cameraOn) {
            chooseFor = id // card 16e: the camera is the second choice
        } else {
            pickFor = id
            picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
    var query by remember { mutableStateOf("") }
    val speechReady by vm.speechModelReady.collectAsState()
    var correcting by remember { mutableStateOf<CaptureWithRecords?>(null) }
    var unmarking by remember { mutableStateOf<CaptureWithRecords?>(null) }
    var typed by remember { mutableStateOf("") }
    val typedStatus by vm.typedStatus.collectAsState()
    val now = System.currentTimeMillis()
    // Card 26j item 3: opened from a "waiting" line in Settings, the list shows only those notes until "Show all notes".
    val filter by vm.notesFilter.collectAsState()
    val filtered = notesFor(notes, filter)
    // Card 31 item 5: the one-time list of private notes that hold only phone numbers.
    val phoneReview by vm.phoneReview.collectAsState()
    var reviewing by remember { mutableStateOf(false) }
    var reviewDone by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshPhoneReview() }
    if (reviewing && phoneReview.isNotEmpty()) {
        PhoneReviewScreen(
            phoneReview.map { PhoneReviewNote(it.id, it.text, Age.describe(it.createdAt, now)) },
            onAnswer = { ids -> vm.answerPhoneReview(ids) { n -> reviewDone = app.stash.domain.PhoneNumberReview.done(n) }; reviewing = false },
            onNotNow = { reviewing = false },
            modifier = Modifier.padding(top = 24.dp),
        )
        return
    }
    val shown = if (query.isBlank()) filtered else {
        val kws = Searcher.tokens(query).filterNot(Searcher::isStopWord).ifEmpty { Searcher.tokens(query) }
        filtered.filter { n ->
            val parts = n.records.filter { it.record.deletedAt == null }.map { NoteViews.view(n.capture, it, emptyMap()) }
            val hay = Searcher.tokens("${n.capture.text} " + parts.joinToString(" ") { "${it.item} ${it.place} ${it.person}" })
            // A word being typed matches as a prefix; a whole word also matches its other forms.
            kws.all { k -> hay.any { Searcher.pluralStem(it).startsWith(Searcher.pluralStem(k)) || Searcher.stem(it) == Searcher.stem(k) } }
        }
    }
    Column(Modifier.padding(top = 24.dp)) {
        if (phoneReview.isNotEmpty()) PhoneReviewBanner(phoneReview.size, onReview = { reviewing = true }, Modifier.padding(bottom = 8.dp))
        reviewDone?.let { Text(it, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium) }
        AddNoteRow(vm, { AddNoteButton(it) }, Modifier.padding(bottom = 8.dp))
        OutlinedTextField(
            value = typed, onValueChange = { typed = it; vm.clearTypedStatus() }, label = { Text("Type a note") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.saveTyped(typed); typed = "" }),
        )
        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { vm.saveTyped(typed); typed = "" }, enabled = typed.isNotBlank(), modifier = Modifier.heightIn(min = 56.dp)) { Text("Save note") }
            typedStatus?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, label = { Text("Search notes") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        filter?.let { f ->
            Row(Modifier.fillMaxWidth().testTag("notes-filter"), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (f == app.stash.ui.audio.NotesFilter.WAITING) app.stash.domain.RecordingsWords.FILTER_WAITING else app.stash.domain.RecordingsWords.FILTER_GAVE_UP,
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { vm.notesFilter.value = null }, modifier = Modifier.heightIn(min = 56.dp)) { Text(app.stash.domain.RecordingsWords.SHOW_ALL) }
            }
        }
        pictureMessage?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
        if (shown.isEmpty()) Text(if (notes.isEmpty()) "No notes yet. Tap Add a note, or use the notification or the Add a note tile." else "No notes match.", Modifier.padding(top = 16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(shown, key = { it.capture.id }) { n ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        if (n.capture.text.isNotBlank()) Text(n.capture.text, style = MaterialTheme.typography.titleMedium)
                        NotePictures(
                            captureId = n.capture.id, updatedAt = n.capture.updatedAt, sensitive = n.capture.sensitive,
                            shown = n.capture.id in shownPrivate, host = vm.pictureHost,
                            onShowPrivate = { vm.pictures.showPrivate(n.capture.id) },
                            onOpen = { vm.pictures.open(n.capture.id, it.id) },
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        adding[n.capture.id]?.let { (k, total) -> Text(PictureWords.adding(k, total), style = MaterialTheme.typography.bodyMedium) }
                        if (n.capture.sensitive) PrivateLabel(true, text = "Private: stays on this phone", base = MaterialTheme.typography.labelMedium)
                        Text(
                            Age.describe(n.capture.createdAt, now) + if (n.capture.lat != null) "  |  location saved" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        // The records the app made from this note, beneath it.
                        n.records.filter { it.record.deletedAt == null }.sortedBy { it.record.seq }.forEach { r ->
                            val v = NoteViews.view(n.capture, r, emptyMap())
                            val bits = listOfNotNull(
                                v.kind.name.lowercase().replace('_', ' '),
                                v.item?.let { "item: $it" }, v.place?.let { "where: $it" },
                                v.person?.let { "who: $it" }, v.eventDate?.let { "when: $it" },
                                if (r.record.supersedesRecordId != null) "replaces an older note" else null,
                                r.task?.let { "task: " + TaskLabels.stateLabel(it.state, it.snoozedUntil) },
                            )
                            Text(bits.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                        }
                        // Cards 26f, 26g and 26h: a recorded note's status line, its Listen control and what can be done now.
                        val hasWords = n.capture.text.isNotBlank()
                        RecordedNoteRow(
                            captureId = n.capture.id, updatedAt = n.capture.updatedAt, sensitive = n.capture.sensitive,
                            hasWords = hasWords, transcribeState = n.capture.transcribeState, speechReady = speechReady,
                            shown = n.capture.id in shownRecordings, host = vm.listenHost,
                            onShowPrivate = { vm.listen.showPrivate(n.capture.id) },
                            onLooksWrong = { vm.listen.openPanel(n.capture.id) },
                        )
                        if (hasWords || n.capture.transcribeState == null) filingNote(n)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (n.capture.rawText != n.capture.text && !n.capture.sensitive) Text("Heard: ${n.capture.rawText}", style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PrivateLabel(n.capture.sensitive, Modifier.weight(1f))
                            Switch(
                                checked = n.capture.sensitive,
                                onCheckedChange = { on -> if (on) vm.setPrivate(n, true) else unmarking = n },
                            )
                        }
                        // Card 16g: while the offer stands, one quiet line. No badge, no count, no sound.
                        if (n.capture.photoHint == PhotoHint.PENDING) {
                            val offered by androidx.compose.runtime.produceState(false, n.capture.id, n.capture.photoHint, n.capture.updatedAt, n.capture.sensitive) {
                                value = vm.offerShown(n.capture.id)
                            }
                            if (offered) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("pictureOffer")) {
                                    TextButton(
                                        onClick = { vm.offerAccepted(n.capture.id); addPictureTo(n.capture.id) },
                                        modifier = Modifier.heightIn(min = 56.dp),
                                    ) { Text(PictureOffer.ADD_LABEL) }
                                    Text("·", style = MaterialTheme.typography.bodyMedium)
                                    TextButton(
                                        onClick = { vm.dismissOffer(n.capture.id) },
                                        modifier = Modifier.heightIn(min = 56.dp),
                                    ) { Text(PictureOffer.NO_THANKS_LABEL) }
                                }
                            }
                        }
                        FlowRow {
                            TextButton(
                                onClick = { addPictureTo(n.capture.id) },
                                enabled = adding[n.capture.id] == null,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Add a picture") }
                            TextButton(onClick = { vm.readAgain(n) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Read it again") }
                            TextButton(onClick = { correcting = n }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Correct a word") }
                            TextButton(onClick = { vm.deleteNote(n) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
    chooseFor?.let { id ->
        AlertDialog(
            onDismissRequest = { chooseFor = null },
            title = { Text("Add a picture") },
            confirmButton = {
                TextButton(
                    onClick = { chooseFor = null; notesCtx.startActivity(CameraActivity.intent(notesCtx, id)) },
                    modifier = Modifier.heightIn(min = 56.dp),
                ) { Text(CameraRules.TAKE_A_PICTURE) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        chooseFor = null
                        pickFor = id
                        picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                ) { Text("Choose from gallery") }
            },
        )
    }
    unmarking?.let { n ->
        AlertDialog(
            onDismissRequest = { unmarking = null },
            title = { Text("Stop keeping this note private?") },
            text = { Text("It may then be sent to a hosted model if you have switched one on, and it will show in answers.") },
            confirmButton = { TextButton(onClick = { vm.setPrivate(n, false); unmarking = null }) { Text("Stop keeping it private") } },
            dismissButton = { TextButton(onClick = { unmarking = null }) { Text("Keep it private") } },
        )
    }
    correcting?.let { n -> CorrectDialog(n, onDismiss = { correcting = null }) { heard, meant -> vm.correctWord(n, heard, meant); correcting = null } }
}

/** Card 26j item 3: the notes a "waiting" line in Settings opens (the same states Settings counts). */
internal fun notesFor(notes: List<CaptureWithRecords>, filter: app.stash.ui.audio.NotesFilter?): List<CaptureWithRecords> = when (filter) {
    null -> notes
    app.stash.ui.audio.NotesFilter.WAITING -> notes.filter {
        it.capture.transcribeState == app.stash.data.TranscribeState.PENDING || it.capture.transcribeState == app.stash.data.TranscribeState.RETRY
    }
    app.stash.ui.audio.NotesFilter.GAVE_UP -> notes.filter { it.capture.transcribeState == app.stash.data.TranscribeState.GAVE_UP }
}

/**
 * How a note was filed, so the phone never looks broken (docs/cards/13 C2): a small mark for the offline rules, a
 * plain line for a note that is not sorted, and where a waiting note stands.
 */
private fun filingNote(n: CaptureWithRecords): String? {
    val live = n.records.filter { it.record.deletedAt == null }
    val fromRules = live.any { it.extraction?.extractor?.contains("rules") == true }
    val fromModel = live.any { it.extraction?.extractor?.let { x -> !x.contains("rules") } == true }
    val unsorted = live.isEmpty() || live.all { it.record.kind == RecordKind.OTHER }
    return when {
        n.capture.extractState == ExtractState.PENDING && live.isEmpty() -> "Saved. Sorting it..."
        n.capture.extractState == ExtractState.GAVE_UP && live.isEmpty() -> "Saved. I could not sort it."
        unsorted && n.capture.sensitive -> "Saved. Not sorted: Private notes are never sent to a model."
        unsorted && !fromModel -> "Saved. Not sorted: needs a model"
        n.capture.extractState == ExtractState.RETRY -> "Filed by simple rules. Will try a model again later."
        fromRules && !fromModel -> "Filed by simple rules"
        else -> null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CorrectDialog(
    note: CaptureWithRecords,
    onDismiss: () -> Unit,
    /** Already filled in (card 30): the word or words heard, and what they may have been. */
    heard: String? = null,
    suggested: String = "",
    onSave: (String, String) -> Unit,
) {
    val words = remember(note.capture.id) {
        Regex("[\\p{L}\\p{N}'][\\p{L}\\p{N}']*").findAll(note.capture.text).map { it.value }.distinct().toList()
    }
    var picked by remember { mutableStateOf(heard) }
    var meant by remember { mutableStateOf(suggested) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which word is wrong?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    words.forEach { w ->
                        FilterChip(selected = picked == w, onClick = { picked = w; meant = w }, label = { Text(w) })
                    }
                }
                if (picked != null) {
                    OutlinedTextField(value = meant, onValueChange = { meant = it }, label = { Text("It should say") }, singleLine = true)
                    Text("Stash will fix this note and change \"${picked}\" to this word from now on.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picked != null && meant.isNotBlank() && meant != picked, onClick = { onSave(picked!!, meant.trim()) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsScreen(vm: MainViewModel, onOpenNotes: (app.stash.ui.audio.NotesFilter) -> Unit, onOpenNames: () -> Unit) {
    val vocab by vm.vocab.collectAsState()
    val corrections by vm.corrections.collectAsState()
    val hosted by vm.hostedEnabled.collectAsState()
    val notif by vm.notificationEnabled.collectAsState()
    val hasKey by vm.hasKey.collectAsState()
    val privateWords by vm.alwaysPrivate.collectAsState()
    val capRows by vm.capabilityRows.collectAsState()
    val filingState by vm.filingState.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshFiling() }
    val closeSetting by vm.closeSetting.collectAsState()
    val pictureSize by vm.pictureSize.collectAsState()
    val nudge by vm.nudge.collectAsState()
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshCapabilities() }
    var newPrivate by remember { mutableStateOf("") }
    var newWord by remember { mutableStateOf("") }
    var heard by remember { mutableStateOf("") }
    var meant by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showNotices by remember { mutableStateOf(false) }
    // Card 50: earlier notes, under the filing switch. Asked again when a note changes, and while the queue runs.
    val earlier by vm.earlier.collectAsState()
    val notesNow by vm.notes.collectAsState()
    val filingOn = capRows.any { it.capability == Capability.MODEL_FILING && it.on }
    androidx.compose.runtime.LaunchedEffect(notesNow, filingOn, hosted, hasKey) { vm.refreshEarlier() }
    androidx.compose.runtime.LaunchedEffect(earlier?.running != null) {
        while (vm.earlier.value?.running != null) { kotlinx.coroutines.delay(3_000); vm.refreshEarlier(); vm.refreshFiling() }
    }
    var reviewPhones by remember { mutableStateOf(false) }
    val phoneNotes by vm.phoneReview.collectAsState()
    if (reviewPhones && phoneNotes.isNotEmpty()) {
        val now = System.currentTimeMillis()
        PhoneReviewScreen(
            phoneNotes.map { PhoneReviewNote(it.id, it.text, Age.describe(it.createdAt, now)) },
            onAnswer = { ids -> vm.answerPhoneReview(ids) { vm.refreshEarlier() }; reviewPhones = false },
            onNotNow = { vm.refreshPhoneReview(); reviewPhones = false },
            modifier = Modifier.padding(top = 24.dp),
        )
        return
    }
    if (showNotices) {
        OpenSourceNoticesScreen(vm.notices, { vm.noticeText(it) }, onClose = { showNotices = false })
        return
    }
    // Card 23 item 5: "What leaves my phone" (inside MainActivity: the stopgap for card 02's app gate).
    var showLeaves by remember { mutableStateOf(false) }
    if (showLeaves) {
        val leaves by vm.leaves.collectAsState()
        androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshLeaves() }
        app.stash.ui.explain.LeavesMyPhoneScreen(leaves, onTurnEverythingOff = vm::turnEverythingOff, onClose = { showLeaves = false })
        return
    }
    // Card 10: backup, restore and the readable file.
    var showBackup by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (showBackup) {
        app.stash.ui.backup.BackupScreen(vm.backup, onClose = { showBackup = false; vm.refreshAfterRestore() })
        return
    }
    // Card 23 item 3: turning on a switch that needs a permission shows the card first, then Android's dialog. If the
    // permission is refused, the card's state line says so and the switch stays off.
    var asking by remember { mutableStateOf<Capability?>(null) }
    var refused by remember { mutableStateOf(setOf<Capability>()) }
    var pendingPermission by remember { mutableStateOf<Capability?>(null) }
    val askForSwitch = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val c = pendingPermission
        pendingPermission = null
        if (c != null) {
            if (granted) { refused = refused - c; vm.setCapability(c, true) } else { refused = refused + c; vm.refreshCapabilities() }
        }
    }
    val precise by vm.preciseLocation.collectAsState()
    // Card 54a: either answer (precise or approximate) turns the switch on.
    val askLocationForSwitch = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val c = Capability.LOCATION_AT_CAPTURE
        if (granted.values.any { it }) { refused = refused - c; vm.setCapability(c, true) } else { refused = refused + c; vm.refreshCapabilities() }
    }
    asking?.let { c ->
        val location = c == Capability.LOCATION_AT_CAPTURE
        app.stash.ui.explain.ExplanationDialog(
            app.stash.domain.ExplanationTexts.of(c, vm.cardLive()),
            onTurnOn = {
                asking = null
                if (location) {
                    vm.preciseAsked()
                    askLocationForSwitch.launch(LOCATION_PERMISSIONS)
                } else {
                    pendingPermission = c
                    askForSwitch.launch(c.permissions.first())
                }
            },
            onNotNow = { asking = null },
            lead = if (location) app.stash.domain.ExplanationTexts.PRECISE_LOCATION_LEAD else null,
        )
    }

    LazyColumn(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    "Prototype: notes are not encrypted yet; don't store anything sensitive.",
                    Modifier.padding(12.dp), style = MaterialTheme.typography.titleSmall,
                )
            }
        }
        item {
            OutlinedButton(onClick = { showLeaves = true }, modifier = Modifier.heightIn(min = 56.dp).testTag("open-leaves-my-phone")) {
                Text(app.stash.domain.LeavesMyPhone.TITLE)
            }
        }
        item {
            OutlinedButton(onClick = { showBackup = true }, modifier = Modifier.heightIn(min = 56.dp).testTag("open-backup")) {
                Text(app.stash.domain.BackupWords.TITLE)
            }
        }
        item { NamesRow(onOpenNames) }
        item { Text("What Stash may use", style = MaterialTheme.typography.titleMedium) }
        // Card 23 item 3: each capability as its explanation card. Card 26j item 4: "Keep a recording of each voice
        // note" is drawn in the Voice notes section instead, as its card "Keep the recording" (card 26k).
        items(capRows.filter { it.capability != Capability.VOICE_RECORDING }, key = { "cap" + it.capability.name }) { row ->
            val c = row.capability
            val permission = c.permissions.firstOrNull()
            val approximate = c == Capability.LOCATION_AT_CAPTURE && row.on && !precise
            val stateLine = if (c == Capability.MODEL_FILING) filingState
            else if (approximate) app.stash.domain.CardState.APPROXIMATE
            else app.stash.domain.CardState.line(row.switchOn, row.on, permission, row.permissionGranted, c in refused && !row.switchOn)
            app.stash.ui.explain.ExplanationCard(
                app.stash.domain.ExplanationTexts.of(c, vm.cardLive()),
                app.stash.ui.explain.CardStateView(row.switchOn, stateLine, showAllow = permission != null && row.switchOn && (!row.permissionGranted || approximate)),
                modifier = Modifier.padding(vertical = 4.dp),
                onSwitch = { on ->
                    if (on && permission != null && !row.permissionGranted) asking = c else vm.setCapability(c, on)
                },
                onAllow = {
                    if (c == Capability.LOCATION_AT_CAPTURE) asking = c
                    else if (permission != null) askPermission.launch(permission)
                },
                extra = {
                    if (c in app.stash.domain.ExplanationTexts.NEEDS_KEY) {
                        Text(vm.provider.line(), style = MaterialTheme.typography.bodySmall)
                        if (vm.provider.needsRecheck(java.time.LocalDate.now())) {
                            Text(vm.provider.recheckLine(), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (c == Capability.MODEL_FILING && row.on) {
                        earlier?.let { EarlierSection(it, vm.earlierActions.withPhoneReview { vm.openPhoneReview(); reviewPhones = true }) }
                    }
                },
            )
        }
        val remindersRow = capRows.firstOrNull { it.capability == Capability.REMINDERS }
        reminderSettingsItems(vm, nudge, remindersRow?.permissionGranted ?: false, remindersRow?.switchOn ?: false)
        item { Text("Picture size", style = MaterialTheme.typography.titleMedium) }
        item {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                app.stash.domain.PictureSize.entries.forEach { p ->
                    FilterChip(
                        selected = pictureSize == p, onClick = { vm.setPictureSize(p) }, label = { Text(pictureSizeName(p)) },
                        modifier = Modifier.heightIn(min = 56.dp),
                    )
                }
            }
        }
        item { Text(pictureSizeLine(pictureSize), style = MaterialTheme.typography.bodyMedium) }
        item { Text("Applies to pictures you add from now on.", style = MaterialTheme.typography.bodySmall) }
        item {
            val stats by vm.pictureStats.collectAsState()
            androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshPictureStats() }
            Text(PictureWords.storageLine(stats.count, stats.bytes), style = MaterialTheme.typography.bodyMedium)
        }
        // Card 26d: the speech model pack, and the Open source notices row.
        speechModelItems(vm, showNotices = { showNotices = true }, onOpenNotes = onOpenNotes)
        item { Text("When I say I did something", style = MaterialTheme.typography.titleMedium) }
        item {
            Text(
                "If you say you finished something on your list, Stash can close that task for you.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CloseSetting.entries.forEach { c ->
                    FilterChip(
                        selected = closeSetting == c, onClick = { vm.setCloseSetting(c) }, label = { Text(c.label) },
                        modifier = Modifier.heightIn(min = 56.dp),
                    )
                }
            }
        }
        item { Text("Always private words", style = MaterialTheme.typography.titleMedium) }
        item { Text("A note that says one of these is kept Private: never sent anywhere.", style = MaterialTheme.typography.bodySmall) }
        items(privateWords, key = { "pw$it" }) { w ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(w, Modifier.weight(1f))
                TextButton(onClick = { vm.removePrivateWord(w) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newPrivate, { newPrivate = it }, label = { Text("New private word") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { vm.addPrivateWord(newPrivate); newPrivate = "" }, enabled = newPrivate.isNotBlank(), modifier = Modifier.heightIn(min = 56.dp)) { Text("Add") }
            }
        }
        item { Text("Words I use", style = MaterialTheme.typography.titleMedium) }
        item { Text("Names and words the speech engine should get right.", style = MaterialTheme.typography.bodySmall) }
        items(vocab, key = { "w$it" }) { w ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(w, Modifier.weight(1f))
                TextButton(onClick = { vm.removeWord(w) }) { Text("Remove") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newWord, { newWord = it }, label = { Text("New word") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { vm.addWord(newWord); newWord = "" }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Add") }
            }
        }
        item { Text("Corrections (heard, then meant)", style = MaterialTheme.typography.titleMedium) }
        items(corrections, key = { "c${it.heard}" }) { c ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${c.heard}  ->  ${c.meant}", Modifier.weight(1f))
                TextButton(onClick = { vm.removeCorrection(c.heard) }) { Text("Remove") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(heard, { heard = it }, label = { Text("Heard") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(meant, { meant = it }, label = { Text("Meant") }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
        item { Button(onClick = { vm.addCorrection(heard, meant); heard = ""; meant = "" }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Add correction") } }
        item { Text("Hosted model (optional)", style = MaterialTheme.typography.titleMedium) }
        item {
            Text(
                app.stash.domain.ExplanationTexts.HOSTED_SETTINGS,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Use the hosted model", Modifier.weight(1f))
                Switch(checked = hosted, onCheckedChange = vm::setHosted)
            }
        }
        item {
            Text(if (hasKey) "A key is saved (kept encrypted by the phone's Keystore)." else "No key saved.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                key, { key = it }, label = { Text("API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.saveKey(key); key = "" }, enabled = key.isNotBlank(), modifier = Modifier.heightIn(min = 56.dp)) { Text("Save key") }
                OutlinedButton(onClick = { vm.saveKey("") }, enabled = hasKey, modifier = Modifier.heightIn(min = 56.dp)) { Text("Remove key") }
            }
        }
        item { Text("Export", style = MaterialTheme.typography.titleMedium) }
        item {
            Button(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Stash notes")
                        putExtra(Intent.EXTRA_TEXT, vm.exportText())
                    }
                    ctx.startActivity(Intent.createChooser(send, "Export notes as text"))
                },
                modifier = Modifier.heightIn(min = 56.dp),
            ) { Text("Export notes as text") }
            Spacer(Modifier.padding(16.dp))
        }
    }
}

private fun pictureSizeName(p: app.stash.domain.PictureSize) = when (p) {
    app.stash.domain.PictureSize.SMALL -> "Small"
    app.stash.domain.PictureSize.STANDARD -> "Standard"
    app.stash.domain.PictureSize.LARGE -> "Large"
}

private fun pictureSizeLine(p: app.stash.domain.PictureSize) = when (p) {
    app.stash.domain.PictureSize.SMALL -> "Small: about 1000 dots wide. Fine for most photos."
    app.stash.domain.PictureSize.STANDARD -> "Standard: small print stays readable."
    app.stash.domain.PictureSize.LARGE -> "Large: for documents and fine detail. About twice the storage."
}
