package app.stash.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.stash.data.AudioTotals
import app.stash.data.RecordingInfo
import app.stash.data.RecordingRepository
import app.stash.data.Repository
import app.stash.domain.RecordingAge
import app.stash.domain.RecordingsWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

/*
 * Card 26j: Settings, "Voice notes": the space recordings use, what is waiting to be written out, and deleting many
 * recordings while keeping every word. The one place where a single tap removes many recordings, so: the exact count
 * on the one button that deletes, no wordless or waiting note ever in the list, nothing automatic, no shortcut.
 */

/** Which notes the Notes list shows after a tap on a "waiting" line in Settings. */
enum class NotesFilter { WAITING, GAVE_UP }

/** Numbers only. */
data class RecordingsOverview(
    val totals: AudioTotals = AudioTotals(0, 0, 0),
    val inBin: Int = 0,
    val waiting: Int = 0,
    val gaveUp: Int = 0,
)

/** What the section needs from the rest of the app: numbers in, ids handed back. Never a key, a file or words. */
interface RecordingsHost {
    suspend fun overview(): RecordingsOverview
    suspend fun preview(olderThan: Long?): RecordingRepository.BulkPreview
    suspend fun removeMany(
        list: List<RecordingInfo>,
        keepGoing: () -> Boolean,
        progress: suspend (Int, Int) -> Unit,
    ): RecordingRepository.BulkOutcome
}

class RepositoryRecordingsHost(
    private val repo: Repository,
    /** A recording playing now is stopped before any is removed (card 26h item 2). */
    private val stopPlayback: () -> Unit,
) : RecordingsHost {
    override suspend fun overview(): RecordingsOverview {
        val s = repo.transcriptionSummary()
        return RecordingsOverview(repo.recordings.totals(), repo.recordings.inBin(), s.waiting, s.gaveUp)
    }

    override suspend fun preview(olderThan: Long?) = repo.recordings.preview(olderThan)

    override suspend fun removeMany(list: List<RecordingInfo>, keepGoing: () -> Boolean, progress: suspend (Int, Int) -> Unit): RecordingRepository.BulkOutcome {
        stopPlayback()
        return repo.recordings.removeMany(list, keepGoing = keepGoing, progress = progress)
    }
}

/** Where "Delete recordings, keep the words" stands. */
sealed interface BulkStep {
    data object Closed : BulkStep
    data object Choosing : BulkStep
    data object Counting : BulkStep
    data class Confirm(val age: RecordingAge, val preview: RecordingRepository.BulkPreview) : BulkStep
    data class Deleting(val done: Int, val total: Int) : BulkStep
    data class Finished(val message: String) : BulkStep
}

/**
 * The bulk delete's behaviour, apart from drawing. Only [confirm] deletes, only from [BulkStep.Confirm], and it deletes
 * exactly the recordings that were counted for the question (each checked again as it goes).
 */
class BulkDeleteController(
    private val host: RecordingsHost,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Told when a delete has ended, so the totals line is counted again. */
    private val afterDelete: () -> Unit = {},
) {
    private val flow = MutableStateFlow<BulkStep>(BulkStep.Closed)
    val step: StateFlow<BulkStep> get() = flow
    private val going = AtomicBoolean(true)
    private var job: Job? = null

    fun open() { if (!busy()) flow.value = BulkStep.Choosing }

    fun close() { if (!busy()) flow.value = BulkStep.Closed }

    private fun busy() = flow.value is BulkStep.Deleting || flow.value is BulkStep.Counting

    /** An age was picked: count what would go, and ask. */
    fun choose(age: RecordingAge): Job? {
        if (flow.value != BulkStep.Choosing) return null
        flow.value = BulkStep.Counting
        return scope.launch {
            val p = withContext(Dispatchers.IO) { host.preview(age.cutoff(now(), zone())) }
            flow.value = BulkStep.Confirm(age, p)
        }
    }

    /** The one confirming tap, on the button that repeats the number. */
    fun confirm(): Job? {
        val c = flow.value as? BulkStep.Confirm ?: return null
        if (c.preview.count == 0) return null
        val list = c.preview.recordings
        going.set(true)
        flow.value = BulkStep.Deleting(0, list.size)
        return scope.launch {
            val out = withContext(Dispatchers.IO) {
                host.removeMany(list, keepGoing = { going.get() }) { done, total -> flow.value = BulkStep.Deleting(done, total) }
            }
            flow.value = BulkStep.Finished(RecordingsWords.finished(out.removed, list.size, out.stopped))
            afterDelete()
        }.also { job = it }
    }

    /** Stop after the batch in hand: what was done is done, the rest is untouched. */
    fun stop() { going.set(false) }
}

/**
 * Items 1, 3 and 5: the totals line, what is waiting (each line opens the Notes list on those notes), the sentence of
 * check C1's outcome when it names one, and the line that is always there.
 */
@Composable
fun RecordingsLines(
    overview: RecordingsOverview,
    outcomeLine: String?,
    onOpenNotes: (NotesFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val t = overview.totals
        Text(
            RecordingsWords.totalsLine(t.count, t.durationMs, t.bytes, overview.inBin),
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("recordings-totals"),
        )
        RecordingsWords.waitingLine(overview.waiting)?.let {
            TextButton(onClick = { onOpenNotes(NotesFilter.WAITING) }, modifier = Modifier.heightIn(min = 56.dp).testTag("recordings-waiting")) { Text(it) }
        }
        RecordingsWords.gaveUpLine(overview.gaveUp)?.let {
            TextButton(onClick = { onOpenNotes(NotesFilter.GAVE_UP) }, modifier = Modifier.heightIn(min = 56.dp).testTag("recordings-gave-up")) { Text(it) }
        }
        if (overview.waiting > 0 || overview.gaveUp > 0) outcomeLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("recordings-outcome")) }
    }
}

/** Item 5. Always drawn, whatever else is on or off. */
@Composable
fun RecordingsNeverLeave() {
    Text(RecordingsWords.NEVER_LEAVE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("recordings-never-leave"))
}

/** Items 7 and 8, drawn inline in Settings (inside the secure window, like 26h's questions). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkDeleteRecordings(
    step: BulkStep,
    ages: List<RecordingAge>,
    onOpen: () -> Unit,
    onChoose: (RecordingAge) -> Unit,
    onConfirm: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("bulk-delete"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (step) {
            BulkStep.Closed -> OutlinedButton(onClick = onOpen, modifier = Modifier.heightIn(min = 56.dp).testTag("bulk-open")) {
                Text(RecordingsWords.DELETE_BUTTON)
            }
            BulkStep.Choosing -> {
                Text(RecordingsWords.DELETE_CHOOSE, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ages.forEach { a ->
                        OutlinedButton(onClick = { onChoose(a) }, modifier = Modifier.heightIn(min = 56.dp).testTag("bulk-age-" + a.name)) { Text(a.label) }
                    }
                }
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp)) { Text(RecordingsWords.CANCEL) }
            }
            BulkStep.Counting -> Text("Counting…", style = MaterialTheme.typography.bodyMedium)
            is BulkStep.Confirm -> {
                val p = step.preview
                Text(step.age.label, style = MaterialTheme.typography.titleSmall)
                Text(
                    RecordingsWords.confirm(p.count, p.bytes, p.keptNotWrittenOut, p.keptNoWords),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("bulk-question"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.count > 0) {
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.heightIn(min = 56.dp).testTag("bulk-confirm"),
                        ) { Text(RecordingsWords.confirmButton(p.count)) }
                    }
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp).testTag("bulk-cancel")) { Text(RecordingsWords.CANCEL) }
                }
            }
            is BulkStep.Deleting -> {
                Text(RecordingsWords.progress(step.done, step.total), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("bulk-progress"))
                OutlinedButton(onClick = onStop, modifier = Modifier.heightIn(min = 56.dp).testTag("bulk-stop")) { Text(RecordingsWords.STOP) }
            }
            is BulkStep.Finished -> {
                Text(step.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("bulk-finished"))
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp)) { Text("OK") }
            }
        }
    }
}
