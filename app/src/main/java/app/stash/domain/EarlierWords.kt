package app.stash.domain

/**
 * Card 50, items 7 to 11: every sentence of "Sort earlier notes", and what the screen shows for a given state of
 * things. Pure Kotlin: it decides, the screen only draws. The words are the card's "New wording" table (OWNER REVIEW);
 * those it does not give are marked "added wording".
 */
object EarlierWords {
    // OWNER REVIEW (card 50)
    const val TITLE = "Sort earlier notes"
    // OWNER REVIEW (card 50)
    const val NOTHING = "There are no earlier notes to sort."
    // OWNER REVIEW (card 50)
    const val HAD = "The phone had: "
    // OWNER REVIEW (card 50)
    const val HAS = "The model has: "
    // OWNER REVIEW (card 50)
    const val PUT_IT_BACK = "Put it back"
    // OWNER REVIEW (card 50)
    const val PUT_BACK = "Put back."
    // OWNER REVIEW (card 50), added wording: in place of the button on a note he has acted on since it was sorted.
    const val CHANGED = "You have changed this one, so it stays as it is."
    // OWNER REVIEW (card 50)
    const val SORT_REST = "Sort the rest"
    // OWNER REVIEW (card 50)
    const val SORT_AGAIN = "Sort again"
    // OWNER REVIEW (card 50)
    const val NOT_NOW = "Not now"
    // OWNER REVIEW (card 50)
    const val STOP = "Stop"
    // OWNER REVIEW (card 50)
    const val UNDER_OFFER = "Earlier notes are sorted oldest first. A note made within three hours of another can take its place " +
        "from it, as new notes do. Sorting them does not tick off or correct other notes."
    // OWNER REVIEW (card 50)
    const val OVER_LIMIT = "This is more than is left this month. Sorting will stop at the limit; you can carry on next month."
    // OWNER REVIEW (card 50)
    const val PHONE_LINE = "Some notes are Private only because they hold a phone number. Review them"

    // OWNER REVIEW (card 50)
    fun intro(n: Int): String = "Your earlier notes were sorted by the phone. The model can sort them again. Start with the newest " +
        // OWNER REVIEW (card 50), added wording: the singular.
        "few and see what you think. This sends ${if (n == 1) "that 1 note" else "those $n notes"}."

    // OWNER REVIEW (card 50)
    fun sortButton(n: Int): String = "Sort ${notes(n)}"

    fun money(cents: Long): String = "$" + (cents / 100) + "." + (cents % 100).toString().padStart(2, '0')

    // OWNER REVIEW (card 50)
    fun offer(n: Int, cents: Long, leftCents: Long): String =
        "${if (n == 1) "1 more note" else "$n more notes"} can be sorted. About ${money(cents)}. ${left(leftCents)}"

    // OWNER REVIEW (card 50)
    fun againOffer(n: Int, cents: Long, leftCents: Long): String = "The way notes are sorted has changed. " +
        "${notes(n)} the model sorted before can be sorted again. About ${money(cents)}. ${left(leftCents)}"

    // OWNER REVIEW (card 50)
    private fun left(cents: Long) = "You have about ${money(cents)} left this month."

    /** The notes left out of an offer, or null when there are none. [changed]: notes with something he did to them. */
    fun leftOut(private: Int, changed: Int): String? {
        // OWNER REVIEW (card 50)
        val p = if (private == 0) null else "$private Private ${if (private == 1) "note" else "notes"}"
        // OWNER REVIEW (card 50)
        val c = if (changed == 0) null else "${notes(changed)} you have changed, which ${if (changed == 1) "stays as it is" else "stay as they are"}"
        // OWNER REVIEW (card 50), added wording: one of the two counts alone.
        return when {
            p != null && c != null -> "Left out: $p, and $c."
            p != null -> "Left out: $p."
            c != null -> "Left out: $c."
            else -> null
        }
    }

    // OWNER REVIEW (card 50)
    fun running(again: Boolean, sorted: Int, of: Int, why: FilingWords.Why?): String =
        "Sorted ${if (again) "again " else ""}$sorted of $of." + (why?.let { " Waiting (${it.words})." } ?: "")

    // OWNER REVIEW (card 50)
    fun done(again: Boolean, sorted: Int, cents: Long, putBack: Int): String =
        "Done. ${notes(sorted)} sorted ${if (again) "again " else ""}for about ${money(cents)}." + if (putBack == 0) "" else " $putBack put back."

    // OWNER REVIEW (card 50); "Stopped. ... sorted again ..." is added wording.
    fun stopped(again: Boolean, sorted: Int, cents: Long): String =
        "Stopped. ${notes(sorted)} sorted ${if (again) "again " else ""}for about ${money(cents)}."

    // OWNER REVIEW (card 50), added wording: the names of the kinds on this screen.
    fun kind(k: RecordKind): String = when (k) {
        RecordKind.PLACED -> "where it is"
        RecordKind.LOAN -> "loan"
        RecordKind.TASK -> "to-do"
        RecordKind.READING -> "measurement"
        RecordKind.EVENT -> "happened"
        RecordKind.REFERENCE -> "fact"
        RecordKind.IDEA -> "idea"
        RecordKind.MUSING -> "musing"
        RecordKind.OPINION -> "opinion"
        RecordKind.SOMEDAY -> "someday"
        RecordKind.OTHER -> "other"
    }

    /** One item of a note. [topic] is its plain name; [place] is said or carried. */
    // OWNER REVIEW (card 50): "at <place>".
    fun item(kind: RecordKind, title: String, topic: String? = null, place: String? = null): String =
        kind(kind) + (topic?.let { ", $it" } ?: "") + ": " + title + (place?.let { ", at $it" } ?: "")

    private fun notes(n: Int) = if (n == 1) "1 note" else "$n notes"
}

/** One note of the first batch: his words, what the phone had and what the model has. */
data class EarlierReview(
    val captureId: String,
    val words: String,
    val had: List<String>,
    val has: List<String>,
    val putBack: Boolean,
    val canPutBack: Boolean,
)

enum class EarlierRun { FIRST, REST, AGAIN }

/**
 * What is known when the screen is drawn. [run] and the counts beside it are about the last thing he asked to have
 * sorted; null when he has asked nothing.
 */
data class EarlierFacts(
    val run: EarlierRun? = null,
    /** Notes still waiting in the queue. */
    val queued: Int = 0,
    /** Of this tap: how many it queued and how many the model has sorted. */
    val tapped: Int = 0,
    val tappedSorted: Int = 0,
    /** Since the first of these taps: sorted, their cost, and how many he put back. */
    val sorted: Int = 0,
    val costCents: Long = 0,
    val putBack: Int = 0,
    val stopped: Boolean = false,
    val why: FilingWords.Why? = null,
    val review: List<EarlierReview> = emptyList(),
    val unsorted: Int = 0,
    val firstBatch: Int = 0,
    val private: Int = 0,
    val changed: Int = 0,
    val restCents: Long = 0,
    val restOver: Boolean = false,
    val again: Int = 0,
    val againChanged: Int = 0,
    val againCents: Long = 0,
    val againOver: Boolean = false,
    val leftCents: Long = 0,
    val phoneNotes: Boolean = false,
)

/** An offer with its two buttons. */
data class EarlierOffer(val text: String, val leftOut: String?, val under: String?, val overLimit: String?)

data class EarlierFirst(val text: String, val button: String)

/** What is drawn. While [running] is set there is nothing to send, only "Stop". */
data class EarlierScreenState(
    val running: String? = null,
    val finished: String? = null,
    val review: List<EarlierReview> = emptyList(),
    val first: EarlierFirst? = null,
    val rest: EarlierOffer? = null,
    val again: EarlierOffer? = null,
    val nothing: String? = null,
    val phoneLine: String? = null,
) {
    companion object {
        /** [notNowRest], [notNowAgain]: he said "Not now" since the screen was opened. */
        fun of(f: EarlierFacts, notNowRest: Boolean = false, notNowAgain: Boolean = false): EarlierScreenState {
            val phone = EarlierWords.PHONE_LINE.takeIf { f.phoneNotes }
            val isAgain = f.run == EarlierRun.AGAIN
            if (f.queued > 0) {
                return EarlierScreenState(
                    running = EarlierWords.running(isAgain, f.tappedSorted, maxOf(f.tapped, f.queued), f.why), phoneLine = phone,
                )
            }
            val finished = when {
                f.run == null -> null
                f.stopped -> EarlierWords.stopped(isAgain, f.sorted, f.costCents)
                f.sorted > 0 -> EarlierWords.done(isAgain, f.sorted, f.costCents, f.putBack)
                else -> null
            }
            val review = if (f.run == EarlierRun.FIRST) f.review else emptyList()
            // "Ten first" until the model has sorted some at his asking: there is something to judge, and a price to go by.
            val judged = f.run != null && f.sorted > 0
            val first = if (!judged && f.unsorted > 0) EarlierFirst(EarlierWords.intro(f.firstBatch), EarlierWords.sortButton(f.firstBatch)) else null
            val rest = if (judged && f.unsorted > 0 && !notNowRest) {
                EarlierOffer(
                    EarlierWords.offer(f.unsorted, f.restCents, f.leftCents), EarlierWords.leftOut(f.private, f.changed),
                    EarlierWords.UNDER_OFFER, EarlierWords.OVER_LIMIT.takeIf { f.restOver },
                )
            } else {
                null
            }
            val again = if (f.again > 0 && !notNowAgain) {
                EarlierOffer(
                    EarlierWords.againOffer(f.again, f.againCents, f.leftCents), EarlierWords.leftOut(0, f.againChanged),
                    null, EarlierWords.OVER_LIMIT.takeIf { f.againOver },
                )
            } else {
                null
            }
            val nothing = EarlierWords.NOTHING.takeIf { f.unsorted == 0 && f.again == 0 && finished == null && review.isEmpty() }
            return EarlierScreenState(null, finished, review, first, rest, again, nothing, phone)
        }
    }
}
