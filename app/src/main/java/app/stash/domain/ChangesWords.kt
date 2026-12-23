package app.stash.domain

import app.stash.data.CaptureEntity
import app.stash.data.LinkKind
import app.stash.data.LinkState
import app.stash.data.RecordEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One thing a note did, or may have done, to an earlier one. [record] carries the link; [target] is the earlier item. */
data class Change(
    val kind: LinkKind,
    val state: LinkState,
    val record: RecordEntity,
    val capture: CaptureEntity,
    val target: RecordEntity,
    val targetCapture: CaptureEntity,
)

/** The list of "What Stash changed", in its three parts. */
data class ChangeSections(
    val questions: List<Change> = emptyList(),
    val changes: List<Change> = emptyList(),
    val earlier: List<Change> = emptyList(),
) {
    val isEmpty: Boolean get() = questions.isEmpty() && changes.isEmpty() && earlier.isEmpty()

    companion object {
        private const val EARLIER_MS = 30L * 24 * 3600_000

        fun build(all: List<Change>, now: Long) = ChangeSections(
            questions = all.filter { it.state == LinkState.ASKED },
            changes = all.filter { it.state == LinkState.APPLIED },
            earlier = all.filter { it.state != LinkState.ASKED && it.state != LinkState.APPLIED && now - it.record.updatedAt <= EARLIER_MS },
        )
    }
}

/** Every word of card 47 that is shown (OWNER REVIEW in the card). */
object ChangesWords {
    const val TITLE = "What Stash changed"
    const val EXPLAIN = "When a new note finishes or corrects an older one, Stash makes the change and lists it here. Undo puts it back."
    const val UNDO = "Undo"
    const val OK = "OK"
    const val PUT_BACK = "Put back."
    const val DONE = "Done."
    const val CLEAR = "Clear the list"
    const val EARLIER = "Earlier"
    const val EMPTY = "Nothing has been changed."
    const val CLOSE = "Close"
    const val CORRECTED_BY = "Corrected by a later note"
    const val ADDED_TO_BY = "Added to by a later note"

    /** The main screen's row, or null when there is nothing to say. */
    fun row(changes: Int, questions: Int): String? {
        val changed = if (changes == 1) "changed 1 thing" else "changed $changes things"
        val asks = if (questions == 1) "has 1 question" else "has $questions questions"
        return when {
            changes > 0 && questions > 0 -> "Stash $changed and $asks"
            changes > 0 -> "Stash $changed"
            questions > 0 -> "Stash $asks"
            else -> null
        }
    }

    fun line(c: Change): String {
        val title = c.target.title
        val finishes = c.kind == LinkKind.FINISHES
        return when (c.state) {
            LinkState.ASKED -> if (finishes) "Did this finish “$title”?" else "Does this replace “$title”?"
            LinkState.APPLIED, LinkState.KEPT -> if (finishes) "Marked done: $title" else "Replaced: $title"
            LinkState.UNDONE -> "Put back: $title"
            LinkState.DECLINED -> if (finishes) "Not finished: $title" else "Kept both: $title"
        }
    }

    /** His own words and the day he said them. */
    fun quote(c: Change, now: Long, zone: ZoneId): String {
        val lead = if (c.state == LinkState.APPLIED || c.state == LinkState.KEPT) "Because you said" else "You said"
        return "$lead: “${c.record.quote}” (${day(c.capture.createdAt, now, zone)})"
    }

    private fun day(at: Long, now: Long, zone: ZoneId): String {
        val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val sameYear = d.year == Instant.ofEpochMilli(now).atZone(zone).year
        return d.format(DateTimeFormatter.ofPattern(if (sameYear) "d MMM" else "d MMM yyyy", Locale.ENGLISH))
    }

    fun yes(kind: LinkKind) = if (kind == LinkKind.FINISHES) "Yes, it's done" else "Yes, replace it"
    fun no(kind: LinkKind) = if (kind == LinkKind.FINISHES) "No" else "No, keep both"

    /** Under an item on its note's own screen. */
    fun onNote(kind: LinkKind, title: String): String = when (kind) {
        LinkKind.FINISHES -> "Finishes: $title"
        LinkKind.CORRECTS -> "Corrects: $title"
        LinkKind.ADDS_TO -> "Adds to: $title"
    }
}
