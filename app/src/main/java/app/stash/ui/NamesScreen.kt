package app.stash.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.data.KindsBy
import app.stash.domain.NameBook
import app.stash.domain.NameEntry
import app.stash.domain.NameKind
import app.stash.domain.NamesWords
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the Names screen can ask for. Each leaves the screen's [NameBook] up to date. */
interface NamesActions {
    suspend fun setKinds(id: String, kinds: List<NameKind>)
    suspend fun join(id: String, intoId: String): Boolean
    suspend fun separate(id: String): Boolean
    suspend fun different(a: String, b: String)
}

/** The way in from Settings and from Lists (card 53c). */
@Composable
fun NamesRow(onOpen: () -> Unit) {
    OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("namesRow")) { Text(NamesWords.TITLE) }
}

/** "Names" (docs/cards/53c). Only `MainActivity` draws it, so nothing here shows on a locked phone. */
@Composable
fun NamesScreen(vm: MainViewModel, snackbar: SnackbarHostState, onClose: () -> Unit) {
    val book by vm.names.collectAsState()
    val notes by vm.notes.collectAsState()
    androidx.compose.runtime.LaunchedEffect(notes) { vm.refreshNames() }
    NamesContent(book, vm.namesActions, snackbar, onClose)
}

/** Stateless but for which page is open, so a test can draw it from a seeded database. [book] is null while it is read. */
@Composable
fun NamesContent(book: NameBook?, actions: NamesActions, snackbar: SnackbarHostState, onClose: () -> Unit) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var checking by rememberSaveable { mutableStateOf(false) }
    // The two names he is asked about: the first goes under the second.
    var asking by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    val scope = rememberCoroutineScope()

    fun say(words: String, undo: (suspend () -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val timer = launch { delay(5_000); snackbar.currentSnackbarData?.dismiss() }
            val result = snackbar.showSnackbar(words, actionLabel = undo?.let { NamesWords.UNDO }, duration = SnackbarDuration.Indefinite)
            timer.cancel()
            if (result == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }

    val open = openId?.let { book?.entry(it) }
    fun back() {
        when {
            picking -> picking = false
            open != null -> openId = null
            checking -> checking = false
            else -> onClose()
        }
    }
    BackHandler(onBack = ::back)

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 24.dp).testTag("names"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            book == null -> Heading(NamesWords.TITLE)
            open != null && picking -> Picking(book, open) { asking = open.id to it }
            open != null -> NamePage(open, actions, onSameAs = { picking = true }) { under ->
                scope.launch { if (actions.separate(under)) say(NamesWords.SEPARATED) }
            }
            checking && book.pairs.isNotEmpty() -> Pairs(book, onSame = { a, b -> asking = a to b }) { a, b -> scope.launch { actions.different(a, b) } }
            else -> {
                Heading(NamesWords.TITLE)
                if (book.pairs.isNotEmpty()) {
                    Choice(NamesWords.lookAlikes(book.lookAlikes), "lookAlikes") { checking = true }
                }
                if (book.entries.isEmpty()) Text(NamesWords.NONE_YET)
                Sort(book, NamesWords.PLACES, places = true) { openId = it }
                Sort(book, NamesWords.THINGS, places = false) { openId = it }
            }
        }
        TextButton(onClick = ::back, modifier = Modifier.heightIn(min = 56.dp).testTag("namesBack")) { Text(NamesWords.BACK) }
    }

    asking?.let { (from, into) ->
        val a = book?.entry(from)
        val b = book?.entry(into)
        if (a == null || b == null) return@let
        AlertDialog(
            onDismissRequest = { asking = null },
            text = { Text(NamesWords.same(a.name, b.name, a.isPlace)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = null
                        val fromPage = openId == from
                        scope.launch {
                            if (!actions.join(from, into)) return@launch
                            picking = false
                            if (fromPage) openId = into
                            say(NamesWords.joined(b.name)) { actions.separate(from) }
                        }
                    },
                    modifier = Modifier.heightIn(min = 56.dp).testTag("sameYes"),
                ) { Text(NamesWords.YES) }
            },
            dismissButton = {
                TextButton(onClick = { asking = null }, modifier = Modifier.heightIn(min = 56.dp).testTag("sameCancel")) { Text(NamesWords.CANCEL) }
            },
        )
    }
}

@Composable
private fun Heading(words: String) {
    Text(words, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Choice(words: String, tag: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(tag)) { Text(words) }
}

@Composable
private fun Sort(book: NameBook, title: String, places: Boolean, onOpen: (String) -> Unit) {
    val groups = book.groups(places)
    if (groups.isEmpty()) return
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    for (g in groups) {
        Text(g.heading, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        for (e in g.names) {
            OutlinedButton(onClick = { onOpen(e.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("name-${e.id}")) {
                Column(Modifier.fillMaxWidth()) {
                    Text(e.name)
                    e.also.forEach { Text(NamesWords.alsoSaid(it.name), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NamePage(e: NameEntry, actions: NamesActions, onSameAs: () -> Unit, onSeparate: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    // What is ticked is shown at once, so that a second tick does not wait for the first to be read back.
    var ticks by remember(e.id, e.kinds) { mutableStateOf(e.kinds) }
    Heading(NamesWords.question(e.name))
    for (k in NameKind.entries.filter { it.of == if (e.isPlace) NameKind.Of.PLACE else NameKind.Of.THING }) {
        val on = k in ticks
        val may = on || ticks.size < NameKind.MAX
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("kind-${k.name}").toggleable(value = on, enabled = may, role = Role.Checkbox) { now ->
                ticks = if (now) ticks + k else ticks - k
                val all = ticks
                scope.launch { actions.setKinds(e.id, all) }
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = on, onCheckedChange = null, enabled = may)
            Text(NamesWords.kind(k), Modifier.weight(1f))
        }
    }
    e.kindsBy?.let { Text(if (it == KindsBy.OWNER) NamesWords.BY_OWNER else NamesWords.BY_MODEL, style = MaterialTheme.typography.bodyMedium) }
    for (a in e.also) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(NamesWords.alsoSaid(a.name), Modifier.padding(vertical = 16.dp))
            // The same word stands on every such row: TalkBack is told which name.
            TextButton(
                onClick = { onSeparate(a.id) },
                modifier = Modifier.heightIn(min = 56.dp).testTag("separate-${a.id}").semantics { contentDescription = "${NamesWords.SEPARATE}. ${a.name}" },
            ) { Text(NamesWords.SEPARATE) }
        }
    }
    Choice(NamesWords.SAME_AS, "sameAs", onSameAs)
}

@Composable
private fun Picking(book: NameBook, e: NameEntry, onChoose: (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    Heading(NamesWords.WHICH)
    OutlinedTextField(
        value = typed, onValueChange = { typed = it }, singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("sameTyped").semantics { contentDescription = NamesWords.WHICH },
    )
    val offered = book.offered(e.id, typed)
    if (offered.isEmpty()) Text(NamesWords.NO_OTHER)
    offered.forEach { Choice(it.name, "offer-${it.id}") { onChoose(it.id) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pairs(book: NameBook, onSame: (String, String) -> Unit, onDifferent: (String, String) -> Unit) {
    Heading(NamesWords.TITLE)
    for (p in book.pairs) {
        Text(NamesWords.pair(p.name.name, p.kept.name), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { onSame(p.name.id, p.kept.id) },
                modifier = Modifier.heightIn(min = 56.dp).testTag("same-${p.name.id}-${p.kept.id}"),
            ) { Text(NamesWords.SAME) }
            OutlinedButton(
                onClick = { onDifferent(p.name.id, p.kept.id) },
                modifier = Modifier.heightIn(min = 56.dp).testTag("different-${p.name.id}-${p.kept.id}"),
            ) { Text(NamesWords.DIFFERENT) }
        }
    }
}
