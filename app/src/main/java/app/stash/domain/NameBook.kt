package app.stash.domain

import app.stash.data.KindsBy

/** A name shown under the one it was joined with. */
data class AlsoName(val id: String, val name: String)

/** One row of the Names screen: a place or thing name that is not under another. [uses]: how many items name it or one under it. */
data class NameEntry(
    val id: String,
    val name: String,
    val isPlace: Boolean,
    val kinds: List<NameKind>,
    val kindsBy: KindsBy?,
    val also: List<AlsoName> = emptyList(),
    val uses: Int = 0,
    val createdAt: Long = 0,
) {
    fun spellings(): List<String> = listOf(name) + also.map { it.name }
}

/** Two names that look alike: saying "Same" puts [name] under [kept]. */
data class NamePair(val name: NameEntry, val kept: NameEntry)

data class NameGroup(val heading: String, val names: List<NameEntry>)

/** What the Names screen shows (card 53c). Pure; the caller has left the Private names out. */
data class NameBook(val entries: List<NameEntry> = emptyList(), val pairs: List<NamePair> = emptyList()) {
    private val byName = compareBy<NameEntry>({ it.name.lowercase() }, { it.id })

    fun entry(id: String): NameEntry? = entries.firstOrNull { it.id == id }

    /** The places or the things, by main kind in the fixed order, then those with none. */
    fun groups(places: Boolean): List<NameGroup> {
        val mine = entries.filter { it.isPlace == places }.sortedWith(byName).groupBy { it.kinds.firstOrNull() }
        return NameKind.entries.mapNotNull { k -> mine[k]?.let { NameGroup(NamesWords.kind(k), it) } } +
            listOfNotNull(mine[null]?.let { NameGroup(NamesWords.NO_KIND, it) })
    }

    /** What [id] may be the same as: those that look alike first, then the others, by name; [typed] narrows the list. */
    fun offered(id: String, typed: String = ""): List<NameEntry> {
        val me = entry(id) ?: return emptyList()
        val want = NameLikeness.key(typed)
        val others = entries.filter { it.id != id && it.isPlace == me.isPlace }
            .filter { e -> typed.isBlank() || e.spellings().any { NameLikeness.key(it).contains(want) } }
        val (alike, rest) = others.sortedWith(byName).partition { alike(me, it) }
        return alike + rest
    }

    /** How many names are in a pair. */
    val lookAlikes: Int get() = pairs.flatMap { listOf(it.name.id, it.kept.id) }.distinct().size

    companion object {
        private fun alike(a: NameEntry, b: NameEntry) = a.spellings().any { x ->
            val k = NameLikeness.key(x)
            b.spellings().any { NameLikeness.alike(k, NameLikeness.key(it)) }
        }

        /** [different]: pairs of ids he has said are not one. The name used more is the one kept. */
        fun of(entries: List<NameEntry>, different: Set<Set<String>>): NameBook {
            val keep = compareByDescending<NameEntry> { it.uses }.thenBy { it.createdAt }.thenBy { it.id }
            val order = entries.sortedWith(keep)
            val pairs = mutableListOf<NamePair>()
            for ((i, kept) in order.withIndex()) {
                for (other in order.drop(i + 1)) {
                    if (other.isPlace == kept.isPlace && setOf(kept.id, other.id) !in different && alike(kept, other)) pairs += NamePair(other, kept)
                }
            }
            return NameBook(entries, pairs)
        }
    }
}
