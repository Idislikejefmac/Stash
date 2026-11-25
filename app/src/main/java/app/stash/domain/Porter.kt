package app.stash.domain

/**
 * The Porter stemming algorithm (M. F. Porter, "An algorithm for suffix stripping", 1980), as published, so that the
 * words code compares meet the same way the full-text index's porter tokenizer makes them meet. For search only:
 * names and task identity keep [Searcher.pluralStem]. A word that is not all a to z, or is one or two letters long,
 * is returned unchanged.
 */
object Porter {
    fun stem(word: String): String {
        if (word.length <= 2 || word.any { it !in 'a'..'z' }) return word
        var w = step1a(word)
        w = step1b(w)
        w = step1c(w)
        w = replace(w, STEP2, 0)
        w = replace(w, STEP3, 0)
        w = step4(w)
        return step5(w)
    }

    private fun consonant(w: String, i: Int): Boolean = when (w[i]) {
        'a', 'e', 'i', 'o', 'u' -> false
        'y' -> i == 0 || !consonant(w, i - 1)
        else -> true
    }

    /** m: how many times a run of vowels is followed by a run of consonants. */
    private fun measure(w: String): Int {
        var m = 0
        for (i in 1 until w.length) if (consonant(w, i) && !consonant(w, i - 1)) m++
        return m
    }

    private fun hasVowel(w: String): Boolean = w.indices.any { !consonant(w, it) }

    private fun doubleConsonant(w: String): Boolean = w.length >= 2 && w[w.length - 1] == w[w.length - 2] && consonant(w, w.length - 1)

    /** Ends consonant, vowel, consonant, the last not w, x or y ("hop"). */
    private fun cvc(w: String): Boolean {
        val n = w.length
        return n >= 3 && consonant(w, n - 3) && !consonant(w, n - 2) && consonant(w, n - 1) && w[n - 1] !in "wxy"
    }

    private fun step1a(w: String): String = when {
        w.endsWith("sses") || w.endsWith("ies") -> w.dropLast(2)
        w.endsWith("ss") -> w
        w.endsWith("s") -> w.dropLast(1)
        else -> w
    }

    private fun step1b(w: String): String {
        if (w.endsWith("eed")) return if (measure(w.dropLast(3)) > 0) w.dropLast(1) else w
        val s = when {
            w.endsWith("ed") && hasVowel(w.dropLast(2)) -> w.dropLast(2)
            w.endsWith("ing") && hasVowel(w.dropLast(3)) -> w.dropLast(3)
            else -> return w
        }
        return when {
            s.endsWith("at") || s.endsWith("bl") || s.endsWith("iz") -> s + "e"
            doubleConsonant(s) && s.last() !in "lsz" -> s.dropLast(1)
            measure(s) == 1 && cvc(s) -> s + "e"
            else -> s
        }
    }

    private fun step1c(w: String): String = if (w.endsWith("y") && hasVowel(w.dropLast(1))) w.dropLast(1) + "i" else w

    /** In each list a longer suffix comes before any shorter one it ends with: only the longest match is tried. */
    private val STEP2 = listOf(
        "ational" to "ate", "tional" to "tion", "enci" to "ence", "anci" to "ance", "izer" to "ize", "abli" to "able",
        "alli" to "al", "entli" to "ent", "eli" to "e", "ousli" to "ous", "ization" to "ize", "ation" to "ate",
        "ator" to "ate", "alism" to "al", "iveness" to "ive", "fulness" to "ful", "ousness" to "ous", "aliti" to "al",
        "iviti" to "ive", "biliti" to "ble",
    )

    private val STEP3 = listOf(
        "icate" to "ic", "ative" to "", "alize" to "al", "iciti" to "ic", "ical" to "ic", "ful" to "", "ness" to "",
    )

    private val STEP4 = listOf(
        "al", "ance", "ence", "er", "ic", "able", "ible", "ant", "ement", "ment", "ent", "ion", "ou", "ism", "ate",
        "iti", "ous", "ive", "ize",
    )

    private fun replace(w: String, rules: List<Pair<String, String>>, over: Int): String {
        val (suffix, with) = rules.firstOrNull { w.endsWith(it.first) } ?: return w
        val stem = w.dropLast(suffix.length)
        return if (measure(stem) > over) stem + with else w
    }

    private fun step4(w: String): String {
        val suffix = STEP4.filter { w.endsWith(it) }.maxByOrNull { it.length } ?: return w
        val stem = w.dropLast(suffix.length)
        if (measure(stem) <= 1) return w
        if (suffix == "ion" && !(stem.endsWith("s") || stem.endsWith("t"))) return w
        return stem
    }

    private fun step5(w: String): String {
        var s = w
        if (s.endsWith("e")) {
            val stem = s.dropLast(1)
            val m = measure(stem)
            if (m > 1 || (m == 1 && !cvc(stem))) s = stem
        }
        if (s.endsWith("ll") && measure(s) > 1) s = s.dropLast(1)
        return s
    }
}
