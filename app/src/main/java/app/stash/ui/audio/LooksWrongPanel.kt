package app.stash.ui.audio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.stash.domain.AgainRules
import app.stash.domain.SoundOffers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Looks wrong" (card 26h section B): a panel over the list, not a new activity. Drawn inside the reading window, so
 * it carries the window's `FLAG_SECURE` (a dialog would be a window of its own). Opening it marks nothing and sends
 * nothing; every change is a button.
 */
@Composable
fun LooksWrongPanel(
    captureId: String,
    host: ListenFixHost,
    session: ListenSession,
    onClose: () -> Unit,
) {
    val controller = remember(captureId) { ListenFixController(captureId, host) }
    val st by controller.state.collectAsState()
    val shownSet by session.shownPrivate.collectAsState()
    val scope = rememberCoroutineScope()
    var showEarlier by remember(captureId) { mutableStateOf(false) }

    LaunchedEffect(captureId) { controller.load() }
    LaunchedEffect(st.writing) {
        while (controller.state.value.writing) {
            delay(1_000)
            controller.refresh()
        }
    }
    LaunchedEffect(st.gone) { if (st.gone) onClose() }
    BackHandler { onClose() }

    Surface(Modifier.fillMaxSize().testTag("looks-wrong-panel"), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Looks wrong", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp).testTag("panel-close")) { Text("Close") }
            }
            if (!st.loaded) return@Column

            NoteRecording(
                captureId = captureId, updatedAt = 0, sensitive = st.sensitive, shown = captureId in shownSet,
                host = host, onShowPrivate = { session.showPrivate(captureId) },
            )

            // The field keeps its own cursor; the words are the controller's. Opened from "Fix it", the word in
            // question is selected, so that typing replaces it.
            val focus = remember(captureId) { FocusRequester() }
            val select = remember(captureId) { session.selectWord?.let { SoundOffers.rangeOf(st.draft, it) } }
            var field by remember(captureId) {
                mutableStateOf(TextFieldValue(st.draft, select?.let { TextRange(it.first, it.last + 1) } ?: TextRange.Zero))
            }
            OutlinedTextField(
                value = if (field.text == st.draft) field else TextFieldValue(st.draft, TextRange(st.draft.length)),
                onValueChange = { field = it; if (it.text != st.draft) controller.edit(it.text) },
                label = { Text("The words") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("words-field"),
            )
            if (select != null) LaunchedEffect(captureId) { focus.requestFocus() }
            st.remember.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("remember-${r.heard}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = r.ticked, onCheckedChange = { controller.toggle(r.heard) })
                    Text(r.line, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { scope.launch { controller.save() } },
                    enabled = st.canSave,
                    modifier = Modifier.heightIn(min = 56.dp).testTag("save"),
                ) { Text("Save") }
                st.message?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            }

            st.howWritten?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("how-written")) }

            // Write it out again: only when it can change something (item 6).
            when (val a = st.againStatus) {
                AgainStatus.Writing -> Text(AgainRules.WRITING, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("writing"))
                is AgainStatus.Offer -> Column(Modifier.testTag("offer"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("New: ${a.newText}", style = MaterialTheme.typography.bodyLarge)
                    Text("Now: ${a.nowText}", style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scope.launch { controller.useNew() } }, modifier = Modifier.heightIn(min = 56.dp).testTag("use-new")) { Text("Use the new words") }
                        OutlinedButton(onClick = { scope.launch { controller.keepMine() } }, modifier = Modifier.heightIn(min = 56.dp).testTag("keep-mine")) { Text("Keep mine") }
                    }
                }
                else -> {
                    if (a == AgainStatus.SameWords) Text(AgainRules.SAME_WORDS, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("same-words"))
                    if (a == AgainStatus.Failed) Text(AgainRules.COULD_NOT, style = MaterialTheme.typography.bodyMedium)
                    val offer = st.again.offer
                    if (offer != null) {
                        OutlinedButton(
                            onClick = { scope.launch { controller.askAgain() } },
                            modifier = Modifier.heightIn(min = 56.dp).testTag("write-again"),
                        ) { Text(offer.label) }
                    } else st.again.sentence?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("same-model"))
                    }
                }
            }

            // Earlier versions, collapsed, read-only.
            if (st.history.isNotEmpty() || st.removedLine != null) {
                TextButton(onClick = { showEarlier = !showEarlier }, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-toggle")) {
                    Text("Earlier versions" + if (showEarlier) " (hide)" else " (show)")
                }
                if (showEarlier) {
                    Column(Modifier.testTag("earlier"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        st.history.forEach { h ->
                            Column {
                                Text(h.title, style = MaterialTheme.typography.labelLarge)
                                Text(h.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        st.removedLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }

            // Remove the recording, at the bottom, and only after asking.
            val q = st.removeQuestion
            if (q == null) {
                OutlinedButton(onClick = controller::askRemove, modifier = Modifier.heightIn(min = 56.dp).testTag("remove-recording")) {
                    Text("Remove the recording")
                }
            } else {
                Column(Modifier.testTag("remove-question"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(q.text, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scope.launch { controller.confirmRemove() } }, modifier = Modifier.heightIn(min = 56.dp).testTag("remove-confirm")) { Text(q.confirm) }
                        OutlinedButton(onClick = controller::keepRecording, modifier = Modifier.heightIn(min = 56.dp).testTag("remove-keep")) { Text(q.keep) }
                    }
                }
            }
        }
    }
}
