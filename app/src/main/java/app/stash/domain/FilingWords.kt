package app.stash.domain

/**
 * Card 49: the state line of "Let the model sort new notes" and the waiting line on the main screen. Pure Kotlin. The
 * words are the card's "New wording" table (OWNER REVIEW); those it does not give are marked.
 */
object FilingWords {
    const val OFF = "Off."
    const val MODEL_OFF = "On, but the model switch is off, so nothing is sent."
    const val NO_KEY = "On, but there is no key, so nothing is sent."
    const val AT_LIMIT = "This month's limit is reached. New notes are sorted by the phone until next month."

    fun stateLine(on: Boolean, modelSwitchOn: Boolean, keyAdded: Boolean, atLimit: Boolean, sortedThisMonth: Int): String = when {
        !on -> OFF
        !modelSwitchOn -> MODEL_OFF
        !keyAdded -> NO_KEY
        atLimit -> AT_LIMIT
        // OWNER REVIEW, added wording: the singular.
        else -> "On. $sortedThisMonth ${if (sortedThisMonth == 1) "note" else "notes"} sorted this month."
    }

    enum class Why(val words: String) {
        NO_NETWORK("no network"),
        LIMIT("this month's limit is reached"),
        KEY_REFUSED("the key was refused"),

        /** OWNER REVIEW, added wording: the service is busy or failed, or the next pass has not run yet. */
        LATER("it will try again"),
    }

    fun keyRefused(error: String): Boolean = error == "HTTP_401" || error == "HTTP_403" || error == "BAD_KEY"

    /** [lastErrors]: the error codes of the waiting notes' last failed tries. */
    fun why(atLimit: Boolean, online: Boolean, lastErrors: List<String>): Why = when {
        atLimit -> Why.LIMIT
        !online -> Why.NO_NETWORK
        lastErrors.any(::keyRefused) -> Why.KEY_REFUSED
        else -> Why.LATER
    }

    /** Null when nothing is waiting: then nothing is drawn. */
    fun waiting(count: Int, why: Why): String? = when {
        count <= 0 -> null
        // OWNER REVIEW, added wording: the singular.
        count == 1 -> "1 note is waiting for the model (${why.words})."
        else -> "$count notes are waiting for the model (${why.words})."
    }
}
