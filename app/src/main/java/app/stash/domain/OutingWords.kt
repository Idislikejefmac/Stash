package app.stash.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every word of card 59. Pure. */
object OutingWords {
    // OWNER REVIEW (card 59)
    const val WHILE_OUT = "While you're out"

    // OWNER REVIEW (card 59)
    const val HEADING = "$WHILE_OUT:"

    // OWNER REVIEW (card 59)
    fun headingAt(place: String) = "At ${place.trim()}:"

    // OWNER REVIEW (card 59)
    fun more(n: Int) = "and $n more"

    // OWNER REVIEW (card 59)
    const val DONE = "Done"

    // OWNER REVIEW (card 59)
    const val NOT_NOW = "Not now"

    /** On a locked phone: a count, never a title. */
    fun locked(n: Int) =
        // OWNER REVIEW (card 59), added wording: the sentence for one.
        if (n == 1) "1 thing to do while you're out. Unlock to see it."
        // OWNER REVIEW (card 59)
        else "$n things to do while you're out. Unlock to see them."

    private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.US)

    // OWNER REVIEW (card 59)
    fun stops(on: LocalDate) = "Stash stops showing this on ${on.format(DAY)}."

    // OWNER REVIEW (card 59)
    const val KEEP = "Keep"

    // OWNER REVIEW (card 59), added wording: beside "Undo" after "Keep".
    const val KEPT = "Kept on your list"

    fun stoppingSoon(n: Int) =
        // OWNER REVIEW (card 59), added wording: the sentence for one.
        if (n == 1) "1 thing for a place or an outing stops showing in the next two weeks."
        // OWNER REVIEW (card 59)
        else "$n things for a place or an outing stop showing in the next two weeks."

    // OWNER REVIEW (card 59)
    const val NOTHING = "Nothing on your list for while you're out."

    // OWNER REVIEW (card 59), added wording: every errand may be done, by a newer note.
    const val ALL_MAY_BE_DONE = "Everything on your list for while you're out may be done."

    // OWNER REVIEW (card 59)
    fun answer(titles: List<String>) = "$HEADING ${listed(titles)}"

    // OWNER REVIEW (card 59)
    fun also(titles: List<String>) = "Also while you're out: ${listed(titles)}"

    private fun listed(titles: List<String>): String {
        val more = titles.size - TaskAnswers.TOP
        return titles.take(TaskAnswers.TOP).joinToString("; ") { it.trimEnd('.') } + if (more > 0) "; ${more(more)}." else "."
    }
}
