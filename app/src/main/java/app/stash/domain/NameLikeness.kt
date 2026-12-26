package app.stash.domain

/** Whether two names may be one heard or written two ways. Used to point out, and to offer (card 53c); never to join (D39). */
object NameLikeness {
    private fun plain(s: String) = s.replace("'", "").replace("\u2019", "")

    /** A name as compared: no apostrophes, no leading "the", each word singular. */
    fun key(name: String): String = SubjectResolver.normalise(plain(name))

    private fun words(key: String) = Searcher.tokens(key).map(Searcher::pluralStem)

    /** One letter more, less or other, after the same first letter ("Cosco", "Costco"). */
    private fun oneApart(a: String, b: String): Boolean {
        if (a == b || minOf(a.length, b.length) < 5 || kotlin.math.abs(a.length - b.length) > 1 || a[0] != b[0]) return false
        val same = a.commonPrefixWith(b).length
        val (x, y) = a.drop(same) to b.drop(same)
        return x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1)
    }

    /** [a] and [b] are [key]s: a letter apart (two ordinary words are not), or alike in sound. */
    fun alike(a: String, b: String): Boolean =
        (oneApart(a, b) && !(CommonWords.has(a) && CommonWords.has(b))) || SoundKey.sameName(words(a), words(b), CommonWords::has)
}
