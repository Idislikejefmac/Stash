package app.stash.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import app.stash.data.AttachmentRepository
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.Pcm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Card 26h item 1: the real [NotePlayback]. The recording is decrypted into memory ([AttachmentRepository.openRecording])
 * and played from there: `MediaPlayer` over an in-memory `MediaDataSource` first (speech content type, media usage,
 * audio focus asked for and honoured); if that route refuses the stored format, the recording is decoded with 26b's
 * [Decoder] and its samples are played through an `AudioTrack` (the card's named fallback). Nothing is written to disk,
 * no `MediaSession` is created, and the bytes are dropped on [stop].
 *
 * Everything that touches the players runs on the main thread; reading and preparing run on the IO dispatcher.
 */
class MediaNotePlayback(
    private val context: Context,
    private val attachments: AttachmentRepository,
    private val decoder: Decoder = AudioDecoder(),
) : NotePlayback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val flow = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> get() = flow

    // Main thread only.
    private var player: Player? = null
    private var loadToken = 0
    private var ticker: Job? = null
    private var focus: AudioFocusRequest? = null
    private var screenOff: BroadcastReceiver? = null

    private val audioManager get() = context.getSystemService(AudioManager::class.java)

    /** What plays: one of the two routes. */
    private interface Player {
        val durationMs: Long
        val positionMs: Long
        /** The route's own end-of-recording check, for the one that has no callback. */
        val finished: Boolean
        val route: Int
        fun start()
        fun pause()
        fun seekTo(ms: Long)
        fun release()
    }

    override suspend fun play(attachmentId: String, mime: String) = withContext(Dispatchers.Main.immediate) {
        val now = flow.value
        if (now.isFor(attachmentId) && player != null) {
            if (now.status == PlayStatus.PAUSED) resume()
            return@withContext
        }
        stopNow()
        val token = ++loadToken
        flow.value = PlaybackState(attachmentId, PlayStatus.LOADING)
        val loaded = withContext(Dispatchers.IO) { load(attachmentId, mime) { onFinished(token) } }
        if (token != loadToken) { // stopped, or another recording asked for, while this one was loading
            loaded?.release()
            return@withContext
        }
        if (loaded == null) {
            flow.value = PlaybackState(attachmentId, PlayStatus.MISSING)
            return@withContext
        }
        if (!takeFocus()) {
            loaded.release()
            flow.value = PlaybackState()
            return@withContext
        }
        player = loaded
        listenForScreenOff()
        loaded.start()
        flow.value = PlaybackState(attachmentId, PlayStatus.PLAYING, 0, loaded.durationMs)
        Dbg.event(DbgComponent.AUDIO, DbgCode.STARTED, n1 = loaded.durationMs, n2 = loaded.route.toLong())
        startTicker()
    }

    private fun resume() {
        val p = player ?: return
        if (!takeFocus()) { stopNow(); return }
        p.start()
        flow.value = flow.value.copy(status = PlayStatus.PLAYING)
        startTicker()
    }

    override fun pause() = onMain { pauseNow() }
    override fun seekBy(deltaMs: Long) = onMain { seekNow(deltaMs) }
    override fun stop() = onMain { stopNow() }

    /** The players are touched on the main thread only; a call from another thread is queued there. */
    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else Handler(Looper.getMainLooper()).post(block)
    }

    private fun pauseNow() {
        val p = player ?: return
        if (flow.value.status != PlayStatus.PLAYING) return
        p.pause()
        ticker?.cancel()
        flow.value = flow.value.copy(status = PlayStatus.PAUSED, positionMs = p.positionMs)
    }

    private fun seekNow(deltaMs: Long) {
        val p = player ?: return
        val to = (p.positionMs + deltaMs).coerceIn(0, p.durationMs)
        p.seekTo(to)
        flow.value = flow.value.copy(positionMs = to)
    }

    private fun stopNow() {
        loadToken++
        ticker?.cancel()
        ticker = null
        val p = player
        player = null
        if (p != null) runCatching { p.release() }
        dropFocus()
        stopListeningForScreenOff()
        flow.value = PlaybackState()
    }

    private fun onFinished(token: Int) {
        scope.launch { if (token == loadToken) stopNow() }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val p = player ?: break
                if (p.finished) { stopNow(); break }
                flow.value = flow.value.copy(positionMs = p.positionMs.coerceAtMost(p.durationMs))
                delay(250)
            }
        }
    }

    // ---- audio focus and the screen ----

    private val attrs = AudioAttributes.Builder()
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .build()

    private fun takeFocus(): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                // Another sound took the speaker (a call, an alarm, music): stop at once.
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) scope.launch { stopNow() }
            }
            .build()
        val ok = audioManager?.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (ok) focus = req
        return ok
    }

    private fun dropFocus() {
        val f = focus ?: return
        focus = null
        runCatching { audioManager?.abandonAudioFocusRequest(f) }
    }

    private fun listenForScreenOff() {
        if (screenOff != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { stopNow() }
        }
        screenOff = r
        context.registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
    }

    private fun stopListeningForScreenOff() {
        val r = screenOff ?: return
        screenOff = null
        runCatching { context.unregisterReceiver(r) }
    }

    // ---- loading: the bytes, then a route ----

    /** Off the main thread. Null: the recording cannot be read or played. */
    private suspend fun load(attachmentId: String, mime: String, onDone: () -> Unit): Player? {
        val bytes = try {
            attachments.openRecording(attachmentId).use { it.readBytes() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Dbg.event(DbgComponent.AUDIO, DbgCode.FAILED, n1 = 301)
            return null
        } catch (e: OutOfMemoryError) {
            Dbg.event(DbgComponent.AUDIO, DbgCode.FAILED, n1 = 303)
            return null
        }
        try {
            return MediaRoute(bytes, onDone)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
        }
        // The platform player refused the format: decode it and play the samples.
        return try {
            TrackRoute(decoder.decode(bytes, mime))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Dbg.event(DbgComponent.AUDIO, DbgCode.FAILED, n1 = 302)
            null
        }
    }

    /** Route 1: MediaPlayer over the bytes in memory. Throws when it cannot prepare them or learns no length. */
    private inner class MediaRoute(bytes: ByteArray, onDone: () -> Unit) : Player {
        private val mp = MediaPlayer()
        override val route = 1
        override val durationMs: Long = prepare(bytes, onDone)

        private fun prepare(bytes: ByteArray, onDone: () -> Unit): Long {
            try {
                mp.setAudioAttributes(attrs)
                mp.setDataSource(BytesSource(bytes))
                mp.prepare()
                val d = mp.duration
                if (d <= 0) throw IllegalStateException("no length")
                mp.setOnCompletionListener { onDone() }
                mp.setOnErrorListener { _, _, _ -> onDone(); true }
                return d.toLong()
            } catch (t: Throwable) {
                runCatching { mp.release() }
                throw t
            }
        }

        override val positionMs: Long get() = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
        override val finished: Boolean get() = false // the completion listener tells
        override fun start() = mp.start()
        override fun pause() = mp.pause()
        override fun seekTo(ms: Long) = mp.seekTo(ms.toInt())
        override fun release() { runCatching { mp.stop() }; mp.release() }
    }

    /** Route 2 (the fallback): the decoded 16 kHz samples through a static AudioTrack. */
    private inner class TrackRoute(pcm: Pcm) : Player {
        private val frames = pcm.samples.size
        private val track: AudioTrack
        override val durationMs: Long = pcm.durationMs
        override val route = 2

        init {
            if (frames == 0) throw IllegalStateException("no samples")
            val t = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                )
                .setBufferSizeInBytes(frames * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                if (t.write(pcm.samples, 0, frames) != frames) throw IllegalStateException("short write")
            } catch (e: Throwable) {
                t.release()
                throw e
            }
            track = t
        }

        override val positionMs: Long get() = track.playbackHeadPosition.toLong() * 1000L / SAMPLE_RATE
        override val finished: Boolean get() = track.playbackHeadPosition >= frames
        override fun start() = track.play()
        override fun pause() = track.pause()
        override fun seekTo(ms: Long) {
            // A static track takes a new position while it is paused or stopped.
            val was = track.playState == AudioTrack.PLAYSTATE_PLAYING
            if (was) track.pause()
            track.setPlaybackHeadPosition((ms * SAMPLE_RATE / 1000L).toInt().coerceIn(0, frames - 1))
            if (was) track.play()
        }
        override fun release() { runCatching { track.stop() }; track.release() }
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
    }
}
