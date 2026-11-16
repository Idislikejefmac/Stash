package app.stash.domain

import app.stash.data.TranscribeState
import app.stash.speech.KnownModels
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Card 26h: the words and rules behind listening to a note and fixing its words, as plain Kotlin with no Android
 * import, so every sentence and every choice is tested on the JVM. The screens only draw what these return.
 */

/** The words of the Listen control (card 26h item 3 and 4). */
object ListenWords {
    const val BACK = "Back 5 s"
    const val BACK_SPOKEN = "Back 5 seconds"
    const val BACK_MS = 5_000L
    const val MISSING = "Recording missing"
    const val PRIVATE_ROW = "Private recording · Show"

    /** A length as the clocks of the app show it: 0:07, 0:12, 3:00. */
    fun clock(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /** "Listen · 0:12" (the length is left out while it is not known). */
    fun listen(durationMs: Long?): String = "Listen" + if (durationMs != null) " · " + clock(durationMs) else ""

    fun playing(positionMs: Long, durationMs: Long): String = "Pause · ${clock(positionMs)} / ${clock(durationMs)}"
    fun paused(positionMs: Long, durationMs: Long): String = "Resume · ${clock(positionMs)} / ${clock(durationMs)}"

    /** Where "Back 5 s" goes: five seconds earlier, never before the start. */
    fun seekBack(positionMs: Long, deltaMs: Long = BACK_MS): Long = (positionMs - deltaMs).coerceAtLeast(0)

    /** 0..1 for the position bar. */
    fun fraction(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** A private recording is drawn only after "Show" (until card 02's second unlock replaces it). */
    fun mayDraw(sensitive: Boolean, shown: Boolean): Boolean = !sensitive || shown
}

/** What the panel offers for "write it out again", if anything (card 26h item 6). */
enum class AgainOffer(val label: String) {
    TRY_AGAIN("Try again"),
    TRY_OTHER("Try the other model"),
    WRITE_AGAIN("Write it out again"),
}

/** The choice and, when there is none, the plain sentence that says why. */
data class AgainPlan(val offer: AgainOffer?, val sentence: String?)

object AgainRules {
    const val SAME_MODEL = "The same model would write the same words. Listen and fix them here."
    const val NO_MODEL = "No speech model is installed. Listen and fix the words here."
    const val WRITING = "Writing it out…"
    const val SAME_WORDS = "The same words came out."
    const val COULD_NOT = "I couldn't write it out this time."

    /**
     * The engine is deterministic: the same model on the same recording writes the same words. So the button is shown
     * only when something changed: the note gave up, two packs are installed, or the installed model is not the one
     * that wrote the current words. [wroteWith] is the `engine` of the row now in use; [installedModelId] is
     * `Transcriber.id` (null: no model).
     */
    fun plan(state: TranscribeState?, wroteWith: String?, installedModelId: String?, installedPacks: Int): AgainPlan {
        if (state == TranscribeState.PENDING || state == TranscribeState.RETRY) return AgainPlan(null, null)
        if (state == TranscribeState.GAVE_UP) return AgainPlan(AgainOffer.TRY_AGAIN, null)
        if (installedModelId == null) return AgainPlan(null, NO_MODEL)
        if (installedPacks >= 2) return AgainPlan(AgainOffer.TRY_OTHER, null)
        if (wroteWith != installedModelId) return AgainPlan(AgainOffer.WRITE_AGAIN, null)
        return AgainPlan(null, SAME_MODEL)
    }
}

/** What he is asked before the recording goes (card 26h item 8). */
data class RemoveQuestion(val text: String, val confirm: String, val keep: String, val removesNote: Boolean)

object RemoveRules {
    fun question(hasWords: Boolean): RemoveQuestion =
        if (hasWords) RemoveQuestion("Remove this recording? The words stay. It can't be brought back.", "Remove", "Keep", removesNote = false)
        else RemoveQuestion("This note is only this recording. Remove the note?", "Remove", "Keep", removesNote = true)
}

/** The "Remember: Cabot → Cavit" lines (card 26h item 5). */
object RememberRules {
    fun line(heard: String, meant: String) = "Remember: $heard → $meant"

    /** The changes between the words as they were and as he wrote them: at most one, as `CorrectionLearner` finds it. */
    fun found(before: String, after: String): List<Pair<String, String>> = CorrectionLearner.learn(before, after)
}

/** One writing-out of a recording, as the panel needs it. */
data class WritingOut(val id: String, val at: Long, val engine: String, val text: String, val inUse: Boolean)

/** How a writing-out is described: "Written out by Stash (the model's display name) on 12 Nov". The name comes from the pack list. */
object HowWritten {
    fun modelName(engine: String?): String? = engine?.let { KnownModels.byId(it.substringBefore('/'))?.displayName }

    fun date(at: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern("d MMM", locale).withZone(zone).format(Instant.ofEpochMilli(at))

    fun line(engine: String?, at: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val model = modelName(engine)
        return "Written out by Stash" + (if (model != null) " ($model)" else "") + " on " + date(at, zone, locale)
    }

    fun removedLine(at: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()) =
        "Recording removed on " + date(at, zone, locale)
}

/** One line of "Earlier versions": a title and the words. Read-only. */
data class HistoryLine(val id: String, val title: String, val text: String, val inUse: Boolean)

object HistoryRules {
    /** Oldest first: the first writing-out, then any later ones. Rows with no words (a failed try) are left out. */
    fun lines(rows: List<WritingOut>, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): List<HistoryLine> {
        val withWords = rows.filter { it.text.isNotBlank() }.sortedBy { it.at }
        return withWords.mapIndexed { i, r ->
            val model = HowWritten.modelName(r.engine)
            val who = HowWritten.date(r.at, zone, locale) + if (model != null) " · $model" else ""
            val head = if (i == 0) "First writing-out" else "Written again"
            HistoryLine(r.id, "$head, $who" + if (r.inUse) " (in use)" else "", r.text, r.inUse)
        }
    }
}

/** What a recorded note's row draws, besides its words (card 26h items 3 and 10). */
data class RecordedRow(
    val statusLine: String?,
    val showListen: Boolean,
    val showTryAgain: Boolean,
    val showRemove: Boolean,
    val showLooksWrong: Boolean,
)

object RecordedRowRules {
    /**
     * [state] is `capture.transcribe_state`; [modelReady] is whether a speech model can write a note out now.
     * A note with no recording draws nothing of this. While a pass is running ("Writing it out…") there is nothing to
     * press yet. "Looks wrong" belongs to a note that has words; a note with none has Listen and its one way out.
     */
    fun of(hasRecording: Boolean, state: TranscribeState?, hasWords: Boolean, modelReady: Boolean, durationMs: Long?): RecordedRow? {
        if (!hasRecording) return null
        val line = app.stash.pipeline.TranscribeNotice.voiceNoteRow(state, hasWords, modelReady, durationMs)
        val writingNow = state == TranscribeState.PENDING && modelReady && !hasWords
        return RecordedRow(
            statusLine = line,
            showListen = !writingNow,
            showTryAgain = !hasWords && state == TranscribeState.GAVE_UP,
            showRemove = !hasWords && state == TranscribeState.DONE,
            showLooksWrong = hasWords && state != TranscribeState.PENDING && state != TranscribeState.RETRY,
        )
    }
}
