package app.stash.domain

/**
 * Whether a piece of text says the name of a Private subject, word for word (plurals meet). One rule for everything
 * that may be sent: a note or question to the assistant (card 42) and a note to the filer (card 46). Pure.
 */
class PrivateNames(names: List<String>) {
    private val stems = names.map(::stemsOf).filter { it.isNotEmpty() }

    fun saidIn(text: String): Boolean {
        if (stems.isEmpty()) return false
        val have = stemsOf(text)
        return stems.any { name -> have.windowed(name.size).any { it == name } }
    }

    private fun stemsOf(s: String) = Searcher.tokens(s).map(Searcher::pluralStem)
}
