package app.stash.domain

/**
 * Card 59: the words that put a to-do off until he is next out ("on my next errand", "next time I'm out"). They name no
 * shop, so they are not a place name. The list is fixed: a phrase that is not on it is not an outing. Pure.
 */
object Outing {
    /** He may speak to the app, so "you" counts too. */
    private const val WHO = "(?:i|we|you)"
    private const val AM = "(?:\\s+(?:am|are)|'m|'re)"
    private const val NEXT = "(?:when|(?:the\\s+)?next\\s+time|whenever)"
    private const val NEXT_OR_WHILE = "(?:$NEXT|while)"
    private const val WHOSE = "(?:(?:my|our|your|the|an|some|any)\\s+)?"

    /** Not "out of milk", "out of town", "out to dinner", "out for a walk", "out with Tobin". */
    private const val JUST_OUT = "out(?:\\s+and\\s+about)?+\\b(?!\\s+(?:of|to|for|with)\\b)"

    private const val NEXT_ERRAND = "${WHOSE}next\\s+errands?"

    private val PHRASE = listOf(
        "(?:on|during|for)\\s+$NEXT_ERRAND",
        "$NEXT_OR_WHILE\\s+$WHO(?:\\s+(?:go\\s+on|run|do)|$AM\\s+on)\\s+$WHOSE(?:next\\s+)?errands?",
        "$NEXT_OR_WHILE\\s+$WHO$AM\\s+$JUST_OUT",
        "$NEXT\\s+$WHO(?:\\s+(?:go|head)|$AM\\s+going)\\s+$JUST_OUT",
        "$NEXT_OR_WHILE\\s+$WHO\\s+leave\\s+the\\s+house",
        "(?:(?:on|during|for)\\s+)?${WHOSE}next\\s+trip\\s+$JUST_OUT",
    ).joinToString("|")

    private val FIND = Regex("\\b(?:$PHRASE)\\b", RegexOption.IGNORE_CASE)

    /** A stored text may have lost its first word: a place is "my next errand", not "on my next errand". */
    private val WHOLE = Regex("(?:$PHRASE|$NEXT_ERRAND)", RegexOption.IGNORE_CASE)

    /** Same length as [s], so that what is found can be cut out of [s] itself. */
    private fun plain(s: String) = s.replace('\u2019', '\'')

    /** The outing phrase in a to-do's words, as he said it, or null. */
    fun phrase(words: String): String? = FIND.find(plain(words))?.let { words.substring(it.range) }

    /** Whether a to-do's stored `at_place_text` is an outing and not a place. */
    fun isAny(atPlaceText: String?): Boolean = atPlaceText != null && WHOLE.matches(plain(atPlaceText).trim().trimEnd('.', ','))

    /** [text] with every outing phrase taken out. */
    fun without(text: String): String {
        var s = text
        while (true) {
            val r = FIND.find(plain(s))?.range ?: return s
            s = s.removeRange(r)
        }
    }

    /** A title as it is shown under "While you're out": "get the mail". The whole title when nothing else is in it. */
    fun shown(title: String): String =
        without(title).replace(Regex("\\s+"), " ").replace(" ,", ",").trim(' ', ',', '.', ';', ':').ifEmpty { title.trim() }
}
