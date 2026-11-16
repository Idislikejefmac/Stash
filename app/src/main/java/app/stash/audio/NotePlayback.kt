package app.stash.audio

import kotlinx.coroutines.flow.StateFlow

/*
 * Card 26h item 1: playing a note's recording. The screens hand over ids only; the code that opens the recording's
 * bytes lives in this package (a source-scan test allows `openRecording` nowhere else). Pure Kotlin here: the real
 * player is in MediaNotePlayback.kt and tests use a fake.
 */

enum class PlayStatus {
    IDLE,
    /** The bytes are being read and the player prepared. */
    LOADING,
    PLAYING,
    PAUSED,
    /** The recording could not be opened or played. */
    MISSING,
}

/** [attachmentId] is the recording the state is about (null when idle). Times are in milliseconds. */
data class PlaybackState(
    val attachmentId: String? = null,
    val status: PlayStatus = PlayStatus.IDLE,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
) {
    fun isFor(id: String) = attachmentId == id
}

/**
 * One recording plays at a time. [play] starts the recording of [attachmentId] (stored as [mime]; or resumes it when it is the one
 * paused); starting another stops the first. Everything is dropped on [stop]. There is no media session, no
 * notification and no lock-screen control: playing happens only while `MainActivity` is on screen.
 */
interface NotePlayback {
    val state: StateFlow<PlaybackState>

    suspend fun play(attachmentId: String, mime: String)

    fun pause()

    /** Moves by [deltaMs] (negative: back), never past either end. Does nothing when nothing is loaded. */
    fun seekBy(deltaMs: Long)

    /** Stops at once and forgets the bytes. */
    fun stop()
}
