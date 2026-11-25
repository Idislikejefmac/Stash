package app.stash.ui.audio

import app.stash.audio.NotePlayback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the Notes screen remembers about recordings while the app is in the foreground: which Private notes the owner
 * tapped "Show" on (the stopgap until card 02's second unlock) and which note's "Looks wrong" panel is open. Ids only.
 * All of it goes, and playback stops, when the activity stops or the app locks (card 26h items 2 and 4).
 */
class ListenSession(private val playback: NotePlayback) {
    private val shown = MutableStateFlow<Set<String>>(emptySet())
    private val panel = MutableStateFlow<String?>(null)

    /** A word of the open panel's note to show selected (card 30's "Fix it"), or null. */
    var selectWord: String? = null
        private set

    /** Notes whose Private recording may be drawn now. */
    val shownPrivate: StateFlow<Set<String>> get() = shown

    /** The note whose panel is open, or null. */
    val openPanel: StateFlow<String?> get() = panel

    fun showPrivate(captureId: String) { shown.value = shown.value + captureId }

    fun openPanel(captureId: String, select: String? = null) {
        selectWord = select
        panel.value = captureId
    }

    fun closePanel() {
        selectWord = null
        panel.value = null
        playback.stop() // closing the panel ends what was playing in it
    }

    /** The activity stopped: hide every Private recording, close the panel, stop the sound, forget the bytes. */
    fun onStop() {
        shown.value = emptySet()
        selectWord = null
        panel.value = null
        playback.stop()
    }

    /** The app locked (card 02): the same. */
    fun onLock() = onStop()
}
