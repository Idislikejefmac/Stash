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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.ask.ListItem
import app.stash.ask.ListKind
import app.stash.ask.ReminderWhen
import app.stash.data.TaskState
import app.stash.domain.ListsWords
import app.stash.domain.Topics
import java.time.ZoneId

/** The main screen's way in (docs/cards/48). */
@Composable
fun ListsRow(onOpen: () -> Unit) {
    OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("listsRow")) { Text(ListsWords.TITLE) }
}

/** "Lists" (docs/cards/48). Only `MainActivity` draws it, so nothing here shows on a locked phone. */
@Composable
fun ListsScreen(vm: MainViewModel, snackbar: SnackbarHostState, onToHandle: () -> Unit, onClose: () -> Unit, onOpenNames: () -> Unit) {
    val lists by vm.lists.collectAsState()
    val notes by vm.notes.collectAsState()
    val sections by vm.taskSections.collectAsState()
    var detail by remember { mutableStateOf<String?>(null) }
    val actions = taskActions(vm, snackbar) { detail = it }
    BackHandler(onBack = onClose)
    lists?.let {
        ListsContent(it, sections.openCount, System.currentTimeMillis(), ZoneId.systemDefault(), actions, openNote = { id -> detail = id }, onToHandle, onClose, onOpenNames)
    }
    detail?.let { id ->
        val n = notes.firstOrNull { it.capture.id == id }
        if (n == null) detail = null
        else CaptureDetailDialog(n, onReadAgain = { vm.readAgain(n) }, onClose = { detail = null }, links = linesOnNote(vm, n))
    }
}

private fun nameOf(kind: ListKind) = when (kind) {
    ListKind.TO_DO -> ListsWords.TO_DO
    ListKind.REMINDERS -> ListsWords.REMINDERS
    ListKind.IDEAS -> ListsWords.IDEAS
    ListKind.MUSINGS -> ListsWords.MUSINGS
    ListKind.SOMEDAY -> ListsWords.SOMEDAY
}

/** Stateless but for which list and which chip are open, so a test can draw it from a seeded database. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListsContent(
    lists: Map<ListKind, List<ListItem>>,
    /** The rows still to be done on the "To do" screen, so that the two always agree. */
    toDoCount: Int,
    now: Long,
    zone: ZoneId,
    actions: TaskActions,
    openNote: (String) -> Unit,
    onToHandle: () -> Unit,
    onClose: () -> Unit,
    onOpenNames: () -> Unit = {},
) {
    var chosen by rememberSaveable { mutableStateOf<ListKind?>(null) }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    // A list emptied from under him (the last reminder ticked) goes back to the names.
    val open = chosen?.takeIf { lists[it].orEmpty().isNotEmpty() }
    val back = { chosen = null; topic = null }
    BackHandler(enabled = open != null, onBack = back)

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 24.dp).testTag("lists"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(open?.let(::nameOf) ?: ListsWords.TITLE, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        if (open == null) {
            fun count(kind: ListKind) = if (kind == ListKind.TO_DO) toDoCount else lists[kind].orEmpty().size
            val there = ListKind.entries.filter { count(it) > 0 }
            if (there.isEmpty()) Text(ListsWords.EMPTY)
            there.forEach { kind ->
                OutlinedButton(
                    // To do has its own screen: this row only counts what is on it.
                    onClick = { if (kind == ListKind.TO_DO) onToHandle() else { chosen = kind; topic = null } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("list-$kind"),
                ) { Text(ListsWords.row(nameOf(kind), count(kind))) }
            }
            NamesRow(onOpenNames)
            TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp)) { Text(ListsWords.CLOSE) }
        } else {
            val all = lists.getValue(open)
            if (open == ListKind.REMINDERS) Text(ListsWords.APPROXIMATE, style = MaterialTheme.typography.bodyMedium)
            val topics = Topics.ALL.filter { t -> all.any { it.topic == t.id } }
            // A topic whose last row has gone filters nothing.
            val only = topic?.takeIf { id -> topics.size >= 2 && topics.any { it.id == id } }
            if (topics.size >= 2) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    topics.forEach { t ->
                        FilterChip(
                            selected = only == t.id, onClick = { topic = if (only == t.id) null else t.id },
                            label = { Text(t.plainName) }, modifier = Modifier.heightIn(min = 56.dp).testTag("chip-${t.id}"),
                        )
                    }
                }
            }
            all.filter { only == null || it.topic == only }.forEach { ListRow(it, open, now, zone, actions, openNote) }
            TextButton(onClick = back, modifier = Modifier.heightIn(min = 56.dp)) { Text(ListsWords.BACK) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListRow(item: ListItem, kind: ListKind, now: Long, zone: ZoneId, actions: TaskActions, openNote: (String) -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable { openNote(item.captureId) }.testTag("row-${item.recordId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            Text("\"${item.quote}\"", style = MaterialTheme.typography.bodyMedium)
            Text(ListsWords.said(item.capturedAt, now, item.zoneOr(zone)), style = MaterialTheme.typography.bodySmall)
            Topics.plainName(item.topic)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            val task = item.task
            if (kind != ListKind.REMINDERS || task == null) return@Column
            val at = item.zoneOr(zone)
            val w = ReminderWhen.of(task, at)
            task.task.dueText?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            ListsWords.comes(w.day, w.until, w.time, now, at)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            val snoozed = task.task.state == TaskState.SNOOZED
            if (snoozed) task.task.snoozedUntil?.let { Text("Back on your list on $it", style = MaterialTheme.typography.bodyMedium) }

            // Card 05's actions, read aloud with the row they are on: the same words stand on every row.
            @Composable
            fun Choice(words: String, onClick: () -> Unit) =
                TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 56.dp).semantics { contentDescription = "$words. ${item.title}" }) { Text(words) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Choice("Done") { actions.done(task) }
                if (snoozed) Choice("Put back now") { actions.notDone(task) } else LaterButton(task, actions)
                Choice("Don't need") { actions.dontNeed(task) }
            }
        }
    }
}
