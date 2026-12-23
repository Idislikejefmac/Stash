package app.stash.ui.backup

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.stash.backup.RecoveryCode
import app.stash.domain.BackupWords
import java.time.LocalDate
import java.time.ZoneId

/** Card 10: Settings, "Back up and restore". STOPGAP (card 02 not built): inside MainActivity, like every reading screen. */
@Composable
fun BackupScreen(c: BackupController, onClose: () -> Unit) {
    val ui by c.ui.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { c.refresh() }
    DisposableEffect(c) {
        c.opened()
        // Turning the phone is not leaving.
        onDispose { if (generateSequence(ctx) { (it as? ContextWrapper)?.baseContext }.none { it is Activity && it.isChangingConfigurations }) c.close() }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val kept = runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.isSuccess
            c.folderPicked(if (kept) uri.toString() else null)
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { c.filePicked(it.toString()) } }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) c.exportTo(uri.toString()) else c.cancel()
    }
    BackHandler { if (ui.step == BackupStep.Home || ui.step is BackupStep.Working) onClose() else c.cancel() }
    BackupContent(
        ui, c, onClose,
        onPickFolder = { pickFolder.launch(null) },
        onPickFile = { pickFile.launch(arrayOf("*/*")) },
        onSaveAs = { saveAs.launch("stash-notes-${LocalDate.now()}.json") },
    )
}

@Composable
private fun Big(text: String, tag: String, enabled: Boolean = true, main: Boolean = false, onClick: () -> Unit) {
    val m = Modifier.heightIn(min = 56.dp).testTag(tag)
    if (main) Button(onClick, m, enabled) { Text(text) } else OutlinedButton(onClick, m, enabled) { Text(text) }
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)

@Composable
fun BackupContent(ui: BackupUi, c: BackupController, onClose: () -> Unit, onPickFolder: () -> Unit, onPickFile: () -> Unit, onSaveAs: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 24.dp, bottom = 24.dp).testTag("backup"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(BackupWords.TITLE, style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp)) { Text(BackupWords.BACK) }
        ui.message?.let { Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("backup-message").semantics { liveRegion = LiveRegionMode.Polite }) }
        when (val s = ui.step) {
            is BackupStep.Working -> {
                CircularProgressIndicator()
                Body(s.line, Modifier.testTag("backup-working").semantics { liveRegion = LiveRegionMode.Polite })
            }
            is BackupStep.Confirm -> {
                Text(BackupWords.CONFIRM_TITLE, style = MaterialTheme.typography.titleMedium)
                Body(BackupWords.contents(s.contents, ZoneId.systemDefault()), Modifier.testTag("backup-contents"))
                if (!s.checked.recordingsIncluded) Body(BackupWords.RECORDINGS_LEFT_OUT)
                Body(BackupWords.CONFIRM_KEEPS)
                Big(BackupWords.CONFIRM_BUTTON, "backup-restore-confirm", main = true) { c.restore() }
                Big(BackupWords.CANCEL, "backup-cancel") { c.cancel() }
            }
            BackupStep.ExportWarning -> {
                Text(BackupWords.EXPORT_TITLE, style = MaterialTheme.typography.titleMedium)
                Body(BackupWords.EXPORT_WARNING)
                Big(BackupWords.CANCEL, "backup-cancel", main = true) { c.cancel() }
                Big(BackupWords.EXPORT_CONFIRM, "backup-export-confirm") { onSaveAs() }
            }
            else -> Home(ui, c, onPickFolder, onPickFile)
        }
    }
    CodeDialogs(ui.step, c)
}

@Composable
private fun ColumnScope.Home(ui: BackupUi, c: BackupController, onPickFolder: () -> Unit, onPickFile: () -> Unit) {
    Body(BackupWords.WHAT)
    Body(BackupWords.SENDS)
    Body(BackupWords.CODE_NEEDED)
    if (!ui.hasCode) {
        Big(BackupWords.SET_UP, "backup-set-up", main = true) { c.newCode() }
    } else {
        if (ui.hasFolder) {
            Body(BackupWords.folder(ui.folderName))
            Body(ui.lastLine, Modifier.testTag("backup-last"))
            ui.failedLine?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("backup-failed")) }
            Big(BackupWords.BACK_UP_NOW, "backup-now", main = true) { c.backUpNow() }
        } else {
            Body(BackupWords.NEED_FOLDER)
        }
        Big(if (ui.hasFolder) BackupWords.CHANGE_FOLDER else BackupWords.CHOOSE_FOLDER, "backup-folder", main = !ui.hasFolder) { onPickFolder() }
        Body(BackupWords.FOLDER_ON_PHONE)
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(BackupWords.INCLUDE_RECORDINGS, Modifier.weight(1f))
            Switch(ui.includeRecordings, { c.setIncludeRecordings(it) }, Modifier.testTag("backup-recordings"))
        }
        if (!ui.includeRecordings) Body(BackupWords.INCLUDE_RECORDINGS_OFF)
        Body(BackupWords.KEEPS)
        Big(BackupWords.NEW_CODE, "backup-new-code") { c.newCode() }
        Body(BackupWords.NEW_CODE_NOTE)
    }
    Text(BackupWords.RESTORE_HEADING, style = MaterialTheme.typography.titleMedium)
    Body(BackupWords.RESTORE_NOTE)
    Big(BackupWords.RESTORE, "backup-restore") { onPickFile() }
    Text(BackupWords.EXPORT_HEADING, style = MaterialTheme.typography.titleMedium)
    Big(BackupWords.EXPORT_BUTTON, "backup-export") { c.askExport() }
}

/**
 * Every place the recovery code can be seen is a window of its own that is always FLAG_SECURE, in every build: the
 * developer's screenshot switch clears the flag of the main window only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeDialogs(step: BackupStep, c: BackupController) {
    if (step !is BackupStep.ShowCode && step !is BackupStep.CheckCode && step !is BackupStep.EnterCode) return
    Dialog(
        onDismissRequest = { c.cancel() },
        properties = DialogProperties(dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn, usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (step) {
                    is BackupStep.ShowCode -> {
                        Text(BackupWords.CODE_TITLE, style = MaterialTheme.typography.titleLarge)
                        Text(BackupWords.CODE_WRITE)
                        FlowRow(Modifier.testTag("backup-code"), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            RecoveryCode.groups(step.code).forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineSmall) }
                        }
                        Text(BackupWords.CODE_NEEDED)
                        Big(BackupWords.CODE_WRITTEN, "backup-code-written", main = true) { c.codeWritten() }
                    }
                    is BackupStep.CheckCode -> {
                        Text(BackupWords.CODE_CHECK_TITLE, style = MaterialTheme.typography.titleLarge)
                        CodeField(BackupWords.CODE_CHECK, if (step.wrong) BackupWords.CODE_CHECK_WRONG else null, BackupWords.CONTINUE, key = "check") { c.checkCode(it) }
                        Big(BackupWords.CODE_SHOW_AGAIN, "backup-code-again") { c.showCodeAgain() }
                    }
                    is BackupStep.EnterCode -> {
                        Text(BackupWords.ENTER_CODE_TITLE, style = MaterialTheme.typography.titleLarge)
                        CodeField(BackupWords.ENTER_CODE, step.problem, BackupWords.OPEN_FILE, key = "enter") { c.codeEntered(it) }
                    }
                    else -> Unit
                }
                Big(BackupWords.CANCEL, "backup-code-cancel") { c.cancel() }
            }
        }
    }
}

/** A password-type field, so the keyboard does not learn the code; shown as typed, because it is long. */
@Composable
private fun CodeField(label: String, problem: String?, button: String, key: String, onDone: (String) -> Unit) {
    var typed by remember(key) { mutableStateOf("") }
    Text(label)
    OutlinedTextField(
        typed, { typed = it.take(200) }, modifier = Modifier.fillMaxWidth().testTag("backup-code-field"),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        isError = problem != null,
    )
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("backup-code-problem").semantics { liveRegion = LiveRegionMode.Polite }) }
    Big(button, "backup-code-done", enabled = typed.isNotBlank(), main = true) { onDone(typed) }
}
