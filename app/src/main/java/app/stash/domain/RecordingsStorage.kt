package app.stash.domain

import java.time.Instant
import java.time.ZoneId

/*
 * Card 26j: what Settings says about recordings, and the ages a bulk delete can choose. Pure Kotlin: numbers in,
 * plain sentences out. Nothing here ever holds a note's words.
 */

/** "Delete recordings, keep the words": which recordings. [debugOnly] choices are offered only in debug builds. */
enum class RecordingAge(val label: String, val debugOnly: Boolean = false) {
    THREE_MONTHS("Older than 3 months"),
    SIX_MONTHS("Older than 6 months"),
    YEAR("Older than a year"),
    ALL("All recordings"),
    /** The real-phone check's "older than one day" (card 26j acceptance checks). Never in a release build. */
    DAY("Older than one day (test builds only)", debugOnly = true);

    /** The note must have been made before this moment (epoch ms), or null for any age. Calendar months in [zone]. */
    fun cutoff(now: Long, zone: ZoneId): Long? {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        return when (this) {
            THREE_MONTHS -> t.minusMonths(3)
            SIX_MONTHS -> t.minusMonths(6)
            YEAR -> t.minusYears(1)
            DAY -> t.minusDays(1)
            ALL -> null
        }?.toInstant()?.toEpochMilli()
    }

    companion object {
        /** The choices to offer: the debug-only one only when [debugBuild]. */
        fun offered(debugBuild: Boolean): List<RecordingAge> = entries.filter { !it.debugOnly || debugBuild }
    }
}

object RecordingsWords {
    const val TITLE = "Recordings"
    const val NEVER_LEAVE = "Recordings never leave this phone. They are not sent to any model."
    const val NO_MODEL = "No speech model added. Voice notes are written down by the phone as you speak, and no recording is kept."
    const val DELETE_BUTTON = "Delete recordings, keep the words"
    const val DELETE_CHOOSE = "Which recordings?"
    const val CANCEL = "Cancel"
    const val STOP = "Stop"
    const val SHOW_ALL = "Show all notes"
    const val FILTER_WAITING = "Showing notes waiting to be written out."
    const val FILTER_GAVE_UP = "Showing notes that could not be written out."

    /** "214, 3 h 12 min, using 34 MB" after "Recordings: ", and "(includes 2 in the bin)" when some are. */
    fun totalsLine(count: Int, durationMs: Long, bytes: Long, inBin: Int): String {
        if (count <= 0) return "Recordings: none yet"
        val bin = if (inBin > 0) " (includes $inBin in the bin)" else ""
        return "Recordings: $count, ${length(durationMs)}, using ${size(bytes)}$bin"
    }

    /** 3 h 12 min; 12 min; 40 s. */
    fun length(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        return when {
            h > 0 -> "$h h $m min"
            m > 0 -> "$m min"
            else -> "$s s"
        }
    }

    /** Under one: "less than 1 MB" (as the pictures line says it); under ten, one decimal ("1.5 MB"); else whole megabytes. */
    fun size(bytes: Long): String {
        if (bytes < 1_048_576L) return "less than 1 MB"
        val tenths = (bytes * 10 + 524_288L) / 1_048_576L
        return if (tenths < 100) "${tenths / 10}.${tenths % 10} MB" else "${(bytes + 524_288L) / 1_048_576L} MB"
    }

    private fun recordings(n: Int) = if (n == 1) "1 recording" else "$n recordings"

    /** "2 recordings are waiting to be written out", or null when none are. */
    fun waitingLine(n: Int): String? = when {
        n <= 0 -> null
        n == 1 -> "1 recording is waiting to be written out"
        else -> "$n recordings are waiting to be written out"
    }

    /** "1 could not be written out", or null when none. */
    fun gaveUpLine(n: Int): String? = if (n <= 0) null else "$n could not be written out"

    /**
     * The question before a bulk delete (card 26j item 7): "Delete 180 recordings (29 MB)? The words of those notes
     * stay. The recordings can't be brought back. 3 recordings are kept because they haven't been written out."
     */
    fun confirm(count: Int, bytes: Long, keptNotWrittenOut: Int, keptNoWords: Int): String = buildString {
        if (count <= 0) append("There are no recordings to delete for this choice.")
        else append("Delete ${recordings(count)} (${size(bytes)})? The words of those notes stay. The recordings can't be brought back.")
        if (keptNotWrittenOut > 0) {
            append(' ')
            append(if (keptNotWrittenOut == 1) "1 recording is kept because it hasn't been written out." else "$keptNotWrittenOut recordings are kept because they haven't been written out.")
        }
        if (keptNoWords > 0) {
            append(' ')
            append(if (keptNoWords == 1) "1 recording is kept because its note has no words." else "$keptNoWords recordings are kept because their notes have no words.")
        }
    }

    /** The one button that deletes, repeating the number: "Delete 180 recordings". */
    fun confirmButton(count: Int): String = "Delete ${recordings(count)}"

    fun progress(done: Int, total: Int): String = "Deleting recordings: $done of $total"

    /** After a bulk delete, finished or stopped. */
    fun finished(removed: Int, total: Int, stopped: Boolean): String {
        val left = (total - removed).coerceAtLeast(0)
        return when {
            stopped -> "Stopped. ${recordings(removed).replaceFirstChar { it.uppercase() }} deleted; the other $left kept. The words of every note stay."
            left > 0 -> "${recordings(removed).replaceFirstChar { it.uppercase() }} deleted. $left kept, because their notes changed. The words of every note stay."
            else -> "${recordings(removed).replaceFirstChar { it.uppercase() }} deleted. The words of every note stay."
        }
    }
}
