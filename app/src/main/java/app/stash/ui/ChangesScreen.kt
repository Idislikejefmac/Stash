package app.stash.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.data.CaptureWithRecords
import app.stash.data.LinkState
import app.stash.domain.Change
import app.stash.domain.ChangeSections
import app.stash.domain.ChangesWords
import kotlinx.coroutines.launch
import java.time.ZoneId

/** What a row can do. The screen owns none of the logic. */
interface ChangeActions {
    fun undo(c: Change)
    fun ok(c: Change)
    fun yes(c: Change)
    fun no(c: Change)
    fun clear(all: List<Change>)
    fun open(c: Change)
    fun close()
}

/** The main screen's one row (docs/cards/47 item 6). Draws nothing when nothing was changed or asked. */
@Composable
fun ChangesRow(sections: ChangeSections, onOpen: () -> Unit) {
    val words = ChangesWords.row(sections.changes.size, sections.questions.size) ?: return
    OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("changesRow")) { Text(words) }
}

/** "What Stash changed" (docs/cards/47 section C). */
@Composable
fun ChangesScreen(vm: MainViewModel, onClose: () -> Unit) {
    val sections by vm.changes.collectAsState()
    val notes by vm.notes.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<String?>(null) }

    fun act(words: String, change: suspend () -> Boolean) {
        scope.launch { message = if (change()) words else null }
    }
    val actions = object : ChangeActions {
        override fun undo(c: Change) = act(ChangesWords.PUT_BACK) { vm.undoChange(c) }
        override fun ok(c: Change) = act(ChangesWords.DONE) { vm.keepChanges(listOf(c)) }
        override fun yes(c: Change) = act(ChangesWords.DONE) { vm.answerChange(c, yes = true) }
        override fun no(c: Change) = act(ChangesWords.DONE) { vm.answerChange(c, yes = false) }
        override fun clear(all: List<Change>) = act(ChangesWords.DONE) { vm.keepChanges(all) }
        override fun open(c: Change) { detail = c.capture.id }
        override fun close() = onClose()
    }
    BackHandler(onBack = onClose)
    ChangesContent(sections, message, System.currentTimeMillis(), ZoneId.systemDefault(), actions)

    detail?.let { id ->
        val n = notes.firstOrNull { it.capture.id == id }
        if (n == null) detail = null
        else CaptureDetailDialog(n, onReadAgain = { vm.readAgain(n) }, onClose = { detail = null }, links = linesOnNote(vm, n))
    }
}

/** What each item of [n] did to an earlier one, or a later one did to it: record id to lines. */
@Composable
internal fun linesOnNote(vm: MainViewModel, n: CaptureWithRecords): Map<String, List<String>> {
    val lines by produceState(emptyMap<String, List<String>>(), n) { value = vm.linesOnNote(n.capture.id) }
    return lines
}

/** Stateless, so a test can draw it. */
@Composable
fun ChangesContent(sections: ChangeSections, message: String?, now: Long, zone: ZoneId, actions: ChangeActions) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 24.dp).testTag("changes"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(ChangesWords.TITLE, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(ChangesWords.EXPLAIN)
        message?.let { Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (sections.isEmpty) Text(ChangesWords.EMPTY)
        sections.questions.forEach { ChangeRow(it, now, zone, actions) }
        sections.changes.forEach { ChangeRow(it, now, zone, actions) }
        if (sections.changes.isNotEmpty()) {
            OutlinedButton(onClick = { actions.clear(sections.changes) }, modifier = Modifier.heightIn(min = 56.dp)) { Text(ChangesWords.CLEAR) }
        }
        if (sections.earlier.isNotEmpty()) {
            Text(ChangesWords.EARLIER, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("changes-earlier").semantics { heading() })
            sections.earlier.forEach { ChangeRow(it, now, zone, actions) }
        }
        TextButton(onClick = actions::close, modifier = Modifier.heightIn(min = 56.dp)) { Text(ChangesWords.CLOSE) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeRow(c: Change, now: Long, zone: ZoneId, actions: ChangeActions) {
    val line = ChangesWords.line(c)
    // Read aloud with the item it is about: the same words stand on every row.
    @Composable
    fun Choice(words: String, onClick: () -> Unit) =
        TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 56.dp).semantics { contentDescription = "$words. $line" }) { Text(words) }

    Card(
        Modifier.fillMaxWidth().testTag("change-${c.record.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(line, style = MaterialTheme.typography.titleMedium)
            Text(
                ChangesWords.quote(c, now, zone), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().clickable { actions.open(c) }.heightIn(min = 56.dp).padding(vertical = 8.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (c.state) {
                    LinkState.ASKED -> {
                        Choice(ChangesWords.yes(c.kind)) { actions.yes(c) }
                        Choice(ChangesWords.no(c.kind)) { actions.no(c) }
                    }
                    LinkState.APPLIED -> {
                        Choice(ChangesWords.UNDO) { actions.undo(c) }
                        Choice(ChangesWords.OK) { actions.ok(c) }
                    }
                    else -> {}
                }
            }
        }
    }
}
