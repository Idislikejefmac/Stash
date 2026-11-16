package app.stash.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.audio.PlayStatus
import app.stash.data.RecordingInfo
import app.stash.domain.ListenWords
import app.stash.ui.privateTextStyle
import kotlinx.coroutines.launch

/**
 * The note's recording: **the only composable that plays stored sound** (docs/cards/26h item 3). Under the note's
 * text: Listen · 0:12 (Play or Pause, at least 56 dp), a position bar and Back 5 s. A note with no recording, or one
 * in the bin, shows nothing. A recording that cannot be opened shows "Recording missing". A Private note shows one
 * row until [onShowPrivate] is called and [shown] turns true (the interim of card 02); until then nothing of it is
 * opened.
 *
 * [updatedAt] is only a reason to look again after a removal (which stamps the note).
 */
@Composable
fun NoteRecording(
    captureId: String,
    updatedAt: Long,
    sensitive: Boolean,
    shown: Boolean,
    host: ListenFixHost,
    onShowPrivate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var found by remember(captureId) { mutableStateOf<RecordingInfo?>(null) }
    LaunchedEffect(captureId, updatedAt) { found = host.recording(captureId) }
    val rec = found ?: return
    if (!ListenWords.mayDraw(sensitive, shown)) {
        TextButton(onClick = onShowPrivate, modifier = modifier.heightIn(min = 56.dp).testTag("private-recording-row")) {
            Text(ListenWords.PRIVATE_ROW, style = privateTextStyle(true, MaterialTheme.typography.labelLarge))
        }
        return
    }
    val play by host.playback.state.collectAsState()
    val mine = play.isFor(rec.attachmentId)
    val scope = rememberCoroutineScope()
    val duration = if (mine && play.durationMs > 0) play.durationMs else rec.durationMs ?: 0L
    val label = when {
        mine && play.status == PlayStatus.PLAYING -> ListenWords.playing(play.positionMs, duration)
        mine && play.status == PlayStatus.PAUSED -> ListenWords.paused(play.positionMs, duration)
        mine && play.status == PlayStatus.LOADING -> "Opening…"
        else -> ListenWords.listen(rec.durationMs)
    }
    Column(modifier.fillMaxWidth()) {
        if (mine && play.status == PlayStatus.MISSING) {
            Text(ListenWords.MISSING, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("recording-missing"))
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (mine && play.status == PlayStatus.PLAYING) host.playback.pause()
                    else scope.launch { host.playback.play(rec.attachmentId, rec.mime) }
                },
                modifier = Modifier.heightIn(min = 56.dp).testTag("listen"),
            ) { Text(label) }
            val active = mine && (play.status == PlayStatus.PLAYING || play.status == PlayStatus.PAUSED)
            OutlinedButton(
                onClick = { host.playback.seekBy(-ListenWords.BACK_MS) },
                enabled = active,
                modifier = Modifier.heightIn(min = 56.dp).testTag("back5").semantics { contentDescription = ListenWords.BACK_SPOKEN },
            ) { Text(ListenWords.BACK) }
        }
        if (mine && (play.status == PlayStatus.PLAYING || play.status == PlayStatus.PAUSED)) {
            LinearProgressIndicator(
                progress = { ListenWords.fraction(play.positionMs, duration) },
                modifier = Modifier.fillMaxWidth().testTag("position"),
            )
        }
    }
}
