package app.stash.ui.backup

import app.stash.backup.BackupContents
import app.stash.backup.BackupFailure
import app.stash.backup.BackupFailure.Why
import app.stash.backup.BackupService
import app.stash.backup.CheckedBackup
import app.stash.backup.RecoveryCode
import app.stash.backup.SaveTarget
import app.stash.domain.BackupWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import java.time.ZoneId

/** Where the screen stands. A step that holds the recovery code hides it from `toString`, so it cannot reach a log. */
sealed interface BackupStep {
    data object Home : BackupStep
    data class Working(val line: String) : BackupStep
    class ShowCode(val code: String) : BackupStep { override fun toString() = "ShowCode" }
    class CheckCode(val code: String, val wrong: Boolean = false) : BackupStep { override fun toString() = "CheckCode" }
    class EnterCode(val file: String, val problem: String? = null) : BackupStep { override fun toString() = "EnterCode" }
    class Confirm(val file: String, val checked: CheckedBackup) : BackupStep {
        val contents: BackupContents get() = checked.contents
        override fun toString() = "Confirm"
    }
    data object ExportWarning : BackupStep
}

data class BackupUi(
    val step: BackupStep = BackupStep.Home,
    val hasCode: Boolean = false,
    val hasFolder: Boolean = false,
    val folderName: String? = null,
    val lastLine: String = BackupWords.NEVER,
    val failedLine: String? = null,
    val includeRecordings: Boolean = true,
    /** What the last action came to. */
    val message: String? = null,
)

/** The behaviour of "Back up and restore", apart from drawing. It outlives the screen: leaving does not stop a restore. */
class BackupController(
    private val service: BackupService,
    private val openFile: (String) -> () -> InputStream,
    private val createFile: (String) -> SaveTarget,
    private val scope: CoroutineScope,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val flow = MutableStateFlow(BackupUi())
    val ui: StateFlow<BackupUi> get() = flow

    private fun step(s: BackupStep, message: String? = null) = flow.update { it.copy(step = s, message = message) }
    private val step get() = flow.value.step

    fun refresh() = scope.launch { reload() }

    private fun reload() {
        val p = service.prefs
        val hasCode = service.vault.get() != null
        val title = service.folderTitle()
        flow.update {
            it.copy(
                hasCode = hasCode, hasFolder = p.folder != null, folderName = title, includeRecordings = p.includeRecordings,
                lastLine = p.lastOkAt?.let { t -> BackupWords.lastBackup(t, zone()) } ?: BackupWords.NEVER,
                failedLine = p.lastFailedAt?.let { t -> BackupWords.lastFailed(t, p.lastFailure, zone()) },
            )
        }
    }

    /** One piece of work; a failure's sentence is shown on the screen [onFail] gives. */
    private fun work(line: String, onFail: (Why) -> BackupStep = { BackupStep.Home }, f: suspend () -> Unit) {
        if (step is BackupStep.Working) return
        step(BackupStep.Working(line))
        scope.launch {
            try {
                f()
            } catch (e: BackupFailure) {
                val to = onFail(e.why)
                step(to, if (to is BackupStep.EnterCode) null else BackupWords.failure(e.why))
            }
            reload()
        }
    }

    // --- the code ---

    /** First set-up, or a new code. Nothing is stored until the owner has typed the last group back. */
    fun newCode() { if (step == BackupStep.Home) step(BackupStep.ShowCode(RecoveryCode.encode(RecoveryCode.newKey()))) }

    fun codeWritten() { (step as? BackupStep.ShowCode)?.let { step(BackupStep.CheckCode(it.code)) } }

    fun showCodeAgain() { (step as? BackupStep.CheckCode)?.let { step(BackupStep.ShowCode(it.code)) } }

    fun checkCode(typed: String) {
        val s = step as? BackupStep.CheckCode ?: return
        if (RecoveryCode.tidy(typed) != RecoveryCode.groups(s.code).last()) { step(BackupStep.CheckCode(s.code, wrong = true)); return }
        work(BackupWords.WORKING_CHECK) {
            if (!service.vault.put(RecoveryCode.decode(s.code))) throw BackupFailure(Why.KEY_NOT_KEPT)
            step(BackupStep.Home, BackupWords.CODE_KEPT)
        }
    }

    // --- backing up ---

    /** [uri] null: Android would not let Stash keep the folder. */
    fun folderPicked(uri: String?) {
        if (uri == null) { flow.update { it.copy(message = BackupWords.FOLDER_REFUSED) }; return }
        service.prefs.folder = uri
        flow.update { it.copy(message = null) }
        refresh()
    }

    fun setIncludeRecordings(on: Boolean) { service.prefs.includeRecordings = on; flow.update { it.copy(includeRecordings = on) } }

    fun backUpNow() = work(BackupWords.WORKING_BACKUP) { step(BackupStep.Home, BackupWords.backedUp(service.backUpNow())) }

    // --- restoring ---

    fun filePicked(uri: String) {
        work(BackupWords.WORKING_CHECK) {
            if (service.opensWithOwnCode(openFile(uri))) step(BackupStep.Confirm(uri, service.check(openFile(uri), null)))
            else step(BackupStep.EnterCode(uri))
        }
    }

    fun codeEntered(typed: String) {
        val s = step as? BackupStep.EnterCode ?: return
        work(BackupWords.WORKING_CHECK, onFail = { why -> if (why in ABOUT_THE_CODE) BackupStep.EnterCode(s.file, BackupWords.failure(why)) else BackupStep.Home }) {
            step(BackupStep.Confirm(s.file, service.check(openFile(s.file), typed)))
        }
    }

    fun restore() {
        val s = step as? BackupStep.Confirm ?: return
        work(BackupWords.WORKING_RESTORE) { step(BackupStep.Home, BackupWords.restored(service.restore(openFile(s.file), s.checked))) }
    }

    // --- the readable file ---

    fun askExport() { if (step == BackupStep.Home) step(BackupStep.ExportWarning) }

    /** The place was picked in Android's own "save as" screen, after the warning. */
    fun exportTo(uri: String) = work(BackupWords.WORKING_EXPORT) {
        service.exportJson(createFile(uri))
        step(BackupStep.Home, BackupWords.EXPORTED)
    }

    /** Back or Cancel. Work that has started goes on. */
    fun cancel() { if (step !is BackupStep.Working) step(BackupStep.Home) }

    private companion object { val ABOUT_THE_CODE = setOf(Why.WRONG_CODE, Why.CODE_LENGTH, Why.CODE_CHARACTER, Why.CODE_TYPO) }
}
