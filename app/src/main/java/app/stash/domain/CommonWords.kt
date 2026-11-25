package app.stash.domain

/**
 * Ordinary English words (docs/cards/30), from `common-words.txt` among the app's Java resources, so that the app and
 * the JVM tests read the same file. The list was written for this app from general knowledge; it is not a copy of
 * anyone's word list. A word on it, or another form of one, is not taken for a name. English only.
 */
object CommonWords {
    private const val FILE = "common-words.txt"

    val words: Set<String> by lazy {
        // Without the list every word would look like a name, so a missing file is an error, not an empty list.
        val stream = checkNotNull(CommonWords::class.java.classLoader?.getResourceAsStream(FILE)) { "$FILE is missing" }
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filterNot { it.startsWith("#") }.flatMap { it.split(' ').asSequence() }.filter { it.isNotBlank() }.toHashSet()
        }
    }

    private val stems: Set<String> by lazy { words.mapTo(HashSet()) { Porter.stem(it) } }

    /** [word] or its stem is on the list. Anything with a digit in it is no name either. */
    fun has(word: String): Boolean {
        val w = word.lowercase()
        return w.any { it.isDigit() } || w in words || Porter.stem(w) in stems
    }
}
