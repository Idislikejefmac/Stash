package app.stash.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.stash.domain.ExplanationTexts
import app.stash.ui.explain.ExplanationDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.stash.capture.CameraActivity
import app.stash.domain.Capability
import app.stash.domain.CameraRules

/** Does this phone have a camera? (The manifest does not require one.) */
fun phoneHasCamera(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

/**
 * Whether the camera buttons are drawn at all (docs/cards/16e): the CAMERA switch is on and pictures are on and the
 * phone has a camera. The permission is not part of it: an owner who has not allowed it yet is asked on first use.
 */
fun cameraVisible(rows: List<CapabilityRow>, hasCamera: Boolean): Boolean = CameraRules.buttonVisible(
    cameraSwitchOn = rows.firstOrNull { it.capability == Capability.CAMERA }?.switchOn == true,
    picturesOn = rows.firstOrNull { it.capability == Capability.PICTURES }?.on == true,
    hasCamera = hasCamera,
)

/** "Take a picture": not drawn at all when [visible] is false. */
@Composable
fun CameraNoteButton(visible: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (!visible) return
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp).testTag("takePicture")) { Text(CameraRules.TAKE_A_PICTURE) }
}

/**
 * The main screen's pair of buttons: Add a note, and Take a picture (a new note) when the camera is on.
 *
 * Card 23 item 4: the first tap, while the Camera permission is not yet allowed, shows "The camera in Stash" with
 * Turn on / Not now before Android's permission dialog. "Not now" turns the camera switch off and the card is not
 * shown again for a month. (The camera buttons on the capture and share screens are card 16k's.)
 */
@Composable
fun AddNoteRow(vm: MainViewModel, addNote: @Composable (Modifier) -> Unit, modifier: Modifier = Modifier) {
    val rows by vm.capabilityRows.collectAsState()
    val ctx = LocalContext.current
    val visible = cameraVisible(rows, phoneHasCamera(ctx))
    var showCard by remember { mutableStateOf(false) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshCapabilities()
        ctx.startActivity(CameraActivity.intent(ctx)) // the camera screen says what it can do without the permission
    }
    if (showCard) {
        ExplanationDialog(
            ExplanationTexts.of(Capability.CAMERA, vm.cardLive()),
            onTurnOn = { showCard = false; vm.firstUseTurnOn(Capability.CAMERA); askCamera.launch(Capability.CAMERA.permissions.first()) },
            onNotNow = { showCard = false; vm.firstUseNotNow(Capability.CAMERA) },
        )
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        addNote(Modifier.weight(1f))
        CameraNoteButton(visible, Modifier.weight(1f)) {
            val granted = rows.firstOrNull { it.capability == Capability.CAMERA }?.permissionGranted == true
            if (!granted && vm.firstUseDue(Capability.CAMERA)) showCard = true else ctx.startActivity(CameraActivity.intent(ctx))
        }
    }
}
