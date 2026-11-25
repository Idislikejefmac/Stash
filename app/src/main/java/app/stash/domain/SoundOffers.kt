package app.stash.domain

/**
 * Card 30 item 6, pure: the one question put on a note that was found by how a word sounds, and the rules for putting
 * it. Fixing is the owner's own act, through the same correction as any other.
 */
object SoundOffers {
    fun line(heard: String, meant: String) = "Is \"$heard\" really \"$meant\"? · Fix it"

    /** Where [word] stands in [text] as a whole word or phrase, or null when it no longer does. */
    fun rangeOf(text: String, word: String): IntRange? = Corrector.wholeWord(word).find(text)?.range

    /** Never on a Private note, and only while the note still holds the word and there is something to change. */
    fun mayAsk(text: String, sensitive: Boolean, heard: String, meant: String): Boolean =
        !sensitive && !heard.equals(meant, ignoreCase = true) && rangeOf(text, heard) != null
}
