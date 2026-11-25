package app.stash.domain

/** The irregular past forms of verbs people use for chores and errands. Regular "-ed" forms are made by rule. */
object PastForms {
    private val IRREGULAR: Map<String, List<String>> = mapOf(
        "bring" to listOf("brought"), "build" to listOf("built"), "buy" to listOf("bought"), "do" to listOf("did", "done"),
        "feed" to listOf("fed"), "find" to listOf("found"), "get" to listOf("got", "gotten"), "give" to listOf("gave", "given"),
        "go" to listOf("went", "gone"), "hang" to listOf("hung"), "lend" to listOf("lent"), "make" to listOf("made"),
        "pay" to listOf("paid"), "put" to listOf("put"), "read" to listOf("read"), "ring" to listOf("rang", "rung"),
        "run" to listOf("ran"), "sell" to listOf("sold"), "send" to listOf("sent"), "set" to listOf("set"),
        "sweep" to listOf("swept"), "take" to listOf("took", "taken"), "tell" to listOf("told"), "write" to listOf("wrote", "written"),
    )

    private val BASE: Map<String, String> =
        IRREGULAR.entries.flatMap { (base, past) -> past.filter { it != base }.map { it to base } }.toMap()

    /** "took" as "take"; any other word as it is. */
    fun base(word: String): String = BASE[word] ?: word

    /** The ways [verb] is said once it is done. */
    fun of(verb: String): Set<String> {
        IRREGULAR[verb]?.let { return it.toSet() }
        val last = verb.lastOrNull() ?: return emptySet()
        return when {
            last == 'e' -> setOf(verb + "d")
            last == 'y' && verb.length > 2 && verb[verb.length - 2] !in "aeiou" -> setOf(verb.dropLast(1) + "ied")
            // "mopped" and "mailed": whether the last letter doubles is not worked out, so both are taken.
            else -> setOf(verb + "ed", verb + last + "ed")
        }
    }
}

/**
 * Card 29: whether a later note says plainly that a to-do was done ("Take the trash out tonight", then "I took the
 * trash out"). Pure and strict: the task's own verb in the past, said by him (or with no subject), followed in the
 * same clause by every word of the task's thing, and by its "out" or "up" when it has one. A plan, a denial, a
 * question or somebody else doing it is not a done phrase. A caller only says "may be done"; nothing is closed on
 * this.
 */
object DonePhrase {
    private val PARTICLES = setOf("out", "up", "off", "in", "down", "back", "away", "over")

    /** What may stand before the task's verb in its title. */
    private val TASK_LEAD = setOf("i", "we", "need", "have", "got", "to", "should", "must", "remember", "remind", "me", "dont", "forget", "please", "also", "still")

    /** Where the task's thing ends: what follows says when, where or why. */
    private val THING_ENDS = setOf(
        "next", "at", "from", "before", "by", "on", "for", "to", "when", "after", "this", "tomorrow", "tonight", "today", "soon",
        "with", "if", "sometime", "later", "every", "because", "so",
    )
    private val SMALL = setOf("the", "a", "an", "my", "our", "some", "more", "his", "her", "their", "and", "of")

    /** What may stand before the verb in the note that says it was done. */
    private val DONE_LEAD = setOf(
        "i", "we", "ive", "weve", "have", "just", "finally", "already", "also", "then", "and", "so", "ok", "okay", "oh", "yes", "yeah",
        "today", "tonight", "yesterday", "earlier", "this", "last", "morning", "afternoon", "evening", "night", "went",
    )
    private val DENIED = setOf("not", "no", "never")

    /** Buying and getting are said either way. */
    private val SAME_AS = mapOf("buy" to listOf("get"), "get" to listOf("buy"))

    private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    private val CLAUSE_END = Regex("[.!;,]+|\\bbut\\b", RegexOption.IGNORE_CASE)

    private fun words(s: String) = Searcher.tokens(s.replace("'", "").replace("’", ""))

    private class Task(val verb: String, val particle: String?, val thing: Set<String>)

    private fun read(title: String): Task? {
        val all = words(title).dropWhile { it in TASK_LEAD }
        val verb = all.firstOrNull() ?: return null
        var particle: String? = null
        val thing = mutableSetOf<String>()
        for ((i, w) in all.drop(1).withIndex()) {
            // "pick up the parcel" or "take the trash out"
            if (w in PARTICLES && (i == 0 || thing.isNotEmpty())) {
                particle = particle ?: w
                if (thing.isNotEmpty()) break
            } else if (w in THING_ENDS) break
            else if (w !in SMALL) thing += Searcher.pluralStem(w)
        }
        return if (thing.isEmpty()) null else Task(verb, particle, thing)
    }

    fun says(task: String, note: String): Boolean {
        val t = read(task) ?: return false
        val verbs = listOf(t.verb) + SAME_AS[t.verb].orEmpty()
        val statements = note.split(SENTENCE_END).filterNot { it.trimEnd().endsWith("?") }
        return statements.flatMap { it.split(CLAUSE_END) }.any { clause ->
            val said = words(clause)
            said.indices.any inner@{ i ->
                val verb = verbs.firstOrNull { said[i] in PastForms.of(it) } ?: return@inner false
                val lead = said.subList(0, i)
                // "put" and "read" are the same now and then: only "I put" says it happened.
                if (said[i] == verb && lead.none { it == "i" || it == "we" }) return@inner false
                if (!lead.all { it in DONE_LEAD }) return@inner false
                val after = said.subList(i + 1, said.size)
                after.none { it in DENIED } && (t.particle == null || t.particle in after) &&
                    after.map(Searcher::pluralStem).toSet().containsAll(t.thing)
            }
        }
    }
}
