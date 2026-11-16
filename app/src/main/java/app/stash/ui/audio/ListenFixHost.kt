package app.stash.ui.audio

import app.stash.audio.NotePlayback
import app.stash.data.RecordingInfo
import app.stash.data.Repository
import app.stash.data.TranscribeState
import app.stash.data.TranscriptionEntity
import app.stash.data.TranscriptionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the panel needs to know of a note. Never a key, a file name or bytes. */
data class NoteFacts(val text: String, val rawText: String, val sensitive: Boolean, val state: TranscribeState?)

enum class RemoveOutcome { RECORDING_REMOVED, NOTE_REMOVED, NOTHING }

/**
 * Everything the listening and fixing composables need from the rest of the app, and nothing else (the same shape as
 * `PictureHost`): ids in, information out. Screens never see a DAO, a key or the recording's bytes; playing is
 * [NotePlayback]'s job and it reads the bytes itself.
 */
interface ListenFixHost {
    val playback: NotePlayback

    /** The note's recording, or null: none, or the note is in the bin. */
    suspend fun recording(captureId: String): RecordingInfo?

    suspend fun note(captureId: String): NoteFacts?

    /** Every writing-out, newest first. */
    suspend fun history(captureId: String): List<TranscriptionEntity>

    suspend fun recordingRemovedAt(captureId: String): Long?

    /** `Transcriber.id`: the model that would write a note out now, or null when none can. */
    suspend fun installedModelId(): String?

    suspend fun installedPacks(): Int

    /** The words he wrote while listening ([TranscriptionRepository] is not involved: the existing correction path). */
    suspend fun save(captureId: String, newText: String, rules: List<Pair<String, String>>): Boolean

    suspend fun writeOutAgain(captureId: String): TranscriptionRepository.AskAgain

    /** An "again" was asked for and no offer has come back yet. */
    fun waitingForOffer(captureId: String): Boolean

    suspend fun use(transcriptionId: String): Boolean

    suspend fun keepMine(transcriptionId: String): Boolean

    /** Stops playback first. Words: only the recording goes. No words: the note goes to the bin. */
    suspend fun removeRecording(captureId: String): RemoveOutcome
}

class RepositoryListenFixHost(
    private val repo: Repository,
    override val playback: NotePlayback,
    /** The note is read again after its words change (`Container.readAgain`). */
    private val readAgain: suspend (String) -> Unit,
    /** `Container.writeOutAgain`: asks, then starts a pass. */
    private val writeOut: suspend (String) -> TranscriptionRepository.AskAgain,
    private val modelId: () -> String?,
    private val packCount: () -> Int,
) : ListenFixHost {
    override suspend fun recording(captureId: String): RecordingInfo? {
        val c = repo.captures.get(captureId) ?: return null
        if (c.deletedAt != null) return null
        return repo.recordings.info(captureId)
    }

    override suspend fun note(captureId: String): NoteFacts? {
        val c = repo.captures.get(captureId) ?: return null
        if (c.deletedAt != null) return null
        return NoteFacts(c.text, c.rawText, c.sensitive, c.transcribeState)
    }

    override suspend fun history(captureId: String) = repo.transcriptions.history(captureId)

    override suspend fun recordingRemovedAt(captureId: String) = repo.recordingRemovedAt(captureId)

    override suspend fun installedModelId(): String? = withContext(Dispatchers.IO) { runCatching(modelId).getOrNull() }

    override suspend fun installedPacks(): Int = withContext(Dispatchers.IO) { runCatching(packCount).getOrDefault(0) }

    override suspend fun save(captureId: String, newText: String, rules: List<Pair<String, String>>): Boolean {
        val ok = repo.saveFixedWords(captureId, newText, rules)
        if (ok) readAgain(captureId)
        return ok
    }

    override suspend fun writeOutAgain(captureId: String) = writeOut(captureId)

    override fun waitingForOffer(captureId: String) = repo.transcriptions.wantsNewOffer(captureId)

    override suspend fun use(transcriptionId: String): Boolean {
        val captureId = repo.db.transcriptions().get(transcriptionId)?.captureId
        val ok = repo.transcriptions.use(transcriptionId)
        if (ok && captureId != null) readAgain(captureId)
        return ok
    }

    override suspend fun keepMine(transcriptionId: String) = repo.transcriptions.keepMine(transcriptionId)

    override suspend fun removeRecording(captureId: String): RemoveOutcome {
        playback.stop()
        val note = repo.captures.get(captureId) ?: return RemoveOutcome.NOTHING
        if (note.text.isBlank()) {
            repo.deleteCapture(captureId)
            return RemoveOutcome.NOTE_REMOVED
        }
        return when (repo.recordings.remove(captureId)) {
            app.stash.data.RecordingRepository.Removal.REMOVED -> RemoveOutcome.RECORDING_REMOVED
            else -> RemoveOutcome.NOTHING
        }
    }
}
