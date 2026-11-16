package app.stash.ui.audio

import app.stash.data.TranscribeState
import app.stash.data.TranscriptionEntity
import app.stash.data.TranscriptionRepository
import app.stash.data.TranscriptionStatus
import app.stash.domain.AgainPlan
import app.stash.domain.AgainRules
import app.stash.domain.HistoryLine
import app.stash.domain.HistoryRules
import app.stash.domain.HowWritten
import app.stash.domain.RememberRules
import app.stash.domain.RemoveQuestion
import app.stash.domain.RemoveRules
import app.stash.domain.WritingOut
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The "Write it out again" part of the panel. */
sealed interface AgainStatus {
    data object Idle : AgainStatus
    data object Writing : AgainStatus
    /** The same words came out. */
    data object SameWords : AgainStatus
    data object Failed : AgainStatus
    /** New words are waiting for his choice. */
    data class Offer(val transcriptionId: String, val newText: String, val nowText: String) : AgainStatus
}

data class RememberItem(val heard: String, val meant: String, val ticked: Boolean) {
    val line get() = RememberRules.line(heard, meant)
}

data class PanelState(
    val loaded: Boolean = false,
    /** The note or its recording is gone: the panel closes. */
    val gone: Boolean = false,
    val sensitive: Boolean = false,
    val original: String = "",
    val draft: String = "",
    val remember: List<RememberItem> = emptyList(),
    val howWritten: String? = null,
    val history: List<HistoryLine> = emptyList(),
    val removedLine: String? = null,
    val again: AgainPlan = AgainPlan(null, null),
    val againStatus: AgainStatus = AgainStatus.Idle,
    val removeQuestion: RemoveQuestion? = null,
    val message: String? = null,
) {
    val canSave: Boolean get() = loaded && draft.trim().isNotEmpty() && draft.trim() != original.trim()
    val writing: Boolean get() = againStatus == AgainStatus.Writing
}

/**
 * The "Looks wrong" panel's behaviour (card 26h section B), apart from how it is drawn. It reads through
 * [ListenFixHost] only. Opening it ([load]) and closing it write nothing; every change is a named call.
 */
class ListenFixController(
    private val captureId: String,
    private val host: ListenFixHost,
    private val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    private val locale: java.util.Locale = java.util.Locale.getDefault(),
) {
    private val flow = MutableStateFlow(PanelState())
    val state: StateFlow<PanelState> get() = flow

    private val unticked = mutableSetOf<String>()
    private var asked = false
    private var rowsAtAsk = 0
    private var removing = false

    /** Reads everything. Never writes. */
    suspend fun load() {
        refresh(resetDraft = true)
    }

    /** Read again (while "Writing it out..." is showing, and after each change). Keeps what he is typing. */
    suspend fun refresh(resetDraft: Boolean = false) {
        val note = host.note(captureId)
        val rec = host.recording(captureId)
        if (note == null || rec == null) {
            flow.value = flow.value.copy(loaded = true, gone = true)
            return
        }
        val rows = host.history(captureId)
        val prev = flow.value
        val wordsChanged = note.text.trim() != prev.original.trim()
        val keepDraft = !resetDraft && prev.loaded && prev.draft.trim() != prev.original.trim() && !wordsChanged
        val draft = if (keepDraft) prev.draft else note.text
        val inUse = rows.firstOrNull { it.status == TranscriptionStatus.CURRENT }
        val againStatus = againStatus(rows, note.text)
        val plan = AgainRules.plan(note.state, inUse?.engine, host.installedModelId(), host.installedPacks())
        flow.value = prev.copy(
            loaded = true, gone = false, sensitive = note.sensitive,
            original = note.text, draft = draft, remember = remembered(note.text, draft),
            howWritten = inUse?.let { HowWritten.line(it.engine, it.at, zone, locale) },
            history = HistoryRules.lines(rows.map { it.toWriting(inUse) }, zone, locale),
            removedLine = host.recordingRemovedAt(captureId)?.let { HowWritten.removedLine(it, zone, locale) },
            again = plan, againStatus = againStatus,
        )
    }

    private fun TranscriptionEntity.toWriting(inUse: TranscriptionEntity?) = WritingOut(id, at, engine, text, inUse?.id == id)

    private fun againStatus(rows: List<TranscriptionEntity>, nowText: String): AgainStatus {
        rows.firstOrNull { it.status == TranscriptionStatus.OFFERED }?.let {
            asked = false
            return AgainStatus.Offer(it.id, it.text, nowText)
        }
        if (!asked) return AgainStatus.Idle
        val newer = rows.take((rows.size - rowsAtAsk).coerceAtLeast(0))
        val newest = newer.firstOrNull()
        return when {
            newest == null -> AgainStatus.Writing
            newest.status == TranscriptionStatus.FAILED -> { asked = false; AgainStatus.Failed }
            newest.status == TranscriptionStatus.REPLACED -> { asked = false; AgainStatus.SameWords }
            newest.status == TranscriptionStatus.CURRENT -> { asked = false; AgainStatus.Idle }
            else -> AgainStatus.Writing
        }
    }

    // ---- fixing the words ----

    fun edit(text: String) {
        val s = flow.value
        flow.value = s.copy(draft = text, remember = remembered(s.original, text), message = null)
    }

    /** The ticked lines are the ones that become rules; an unticked line is left out. */
    fun toggle(heard: String) {
        if (!unticked.add(heard)) unticked.remove(heard)
        val s = flow.value
        flow.value = s.copy(remember = remembered(s.original, s.draft))
    }

    private fun remembered(before: String, after: String): List<RememberItem> =
        RememberRules.found(before, after).map { (h, m) -> RememberItem(h, m, h !in unticked) }

    /** Save: the words change, ticked changes become rules, the note is read again. */
    suspend fun save(): Boolean {
        val s = flow.value
        if (!s.canSave) return false
        val rules = s.remember.filter { it.ticked }.map { it.heard to it.meant }
        val ok = host.save(captureId, s.draft.trim(), rules)
        unticked.clear()
        refresh(resetDraft = true)
        flow.value = flow.value.copy(message = if (ok) "Saved" else null)
        return ok
    }

    // ---- writing it out again ----

    suspend fun askAgain() {
        if (flow.value.again.offer == null) return
        rowsAtAsk = host.history(captureId).size
        val r = host.writeOutAgain(captureId)
        if (r == TranscriptionRepository.AskAgain.NOTHING) return
        asked = true
        flow.value = flow.value.copy(againStatus = AgainStatus.Writing)
    }

    suspend fun useNew() {
        val offer = flow.value.againStatus as? AgainStatus.Offer ?: return
        host.use(offer.transcriptionId)
        refresh(resetDraft = true)
    }

    suspend fun keepMine() {
        val offer = flow.value.againStatus as? AgainStatus.Offer ?: return
        host.keepMine(offer.transcriptionId)
        refresh()
    }

    // ---- removing the recording ----

    /** Asks the question; nothing is removed yet. */
    fun askRemove() {
        val hasWords = flow.value.original.isNotBlank()
        removing = true
        flow.value = flow.value.copy(removeQuestion = RemoveRules.question(hasWords))
    }

    fun keepRecording() {
        removing = false
        flow.value = flow.value.copy(removeQuestion = null)
    }

    /** Only after [askRemove]. */
    suspend fun confirmRemove(): RemoveOutcome {
        if (!removing) return RemoveOutcome.NOTHING
        removing = false
        val out = host.removeRecording(captureId)
        flow.value = flow.value.copy(removeQuestion = null)
        if (out != RemoveOutcome.NOTHING) flow.value = flow.value.copy(gone = true)
        return out
    }
}
