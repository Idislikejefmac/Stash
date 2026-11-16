package app.stash.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.stash.data.RecordingInfo
import app.stash.data.TranscribeState
import app.stash.domain.RecordedRowRules
import app.stash.domain.RemoveRules
import kotlinx.coroutines.launch

/**
 * What a recorded note's row shows besides its words (card 26h items 3, 5 and 10): the status line, the Listen
 * control, and the one or two things that can be done now ("Looks wrong", "Try again", "Remove"). A note with no
 * recording draws nothing here. A note's row never changes size while a recording plays.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordedNoteRow(
    captureId: String,
    updatedAt: Long,
    sensitive: Boolean,
    hasWords: Boolean,
    transcribeState: TranscribeState?,
    speechReady: Boolean,
    shown: Boolean,
    host: ListenFixHost,
    onShowPrivate: () -> Unit,
    onLooksWrong: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (transcribeState == null) return
    var info by remember(captureId) { mutableStateOf<RecordingInfo?>(null) }
    LaunchedEffect(captureId, updatedAt, transcribeState) { info = host.recording(captureId) }
    val row = RecordedRowRules.of(info != null, transcribeState, hasWords, speechReady, info?.durationMs) ?: return
    val scope = rememberCoroutineScope()
    var asking by remember(captureId) { mutableStateOf(false) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        row.statusLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("voice-note-row")) }
        if (row.showListen) {
            NoteRecording(captureId, updatedAt, sensitive, shown, host, onShowPrivate)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (row.showLooksWrong) {
                TextButton(onClick = onLooksWrong, modifier = Modifier.heightIn(min = 56.dp).testTag("looks-wrong")) { Text("Looks wrong") }
            }
            if (row.showTryAgain) {
                TextButton(
                    onClick = { scope.launch { host.writeOutAgain(captureId) } },
                    modifier = Modifier.heightIn(min = 56.dp).testTag("try-again"),
                ) { Text("Try again") }
            }
            if (row.showRemove && !asking) {
                TextButton(onClick = { asking = true }, modifier = Modifier.heightIn(min = 56.dp).testTag("row-remove")) { Text("Remove") }
            }
        }
        if (row.showRemove && asking) {
            val q = RemoveRules.question(hasWords = false)
            Column(Modifier.testTag("row-remove-question"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(q.text, style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { scope.launch { host.removeRecording(captureId) } },
                        modifier = Modifier.heightIn(min = 56.dp).testTag("row-remove-confirm"),
                    ) { Text(q.confirm) }
                    OutlinedButton(onClick = { asking = false }, modifier = Modifier.heightIn(min = 56.dp)) { Text(q.keep) }
                }
            }
        }
    }
}
