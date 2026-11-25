package app.stash.ask

import app.stash.domain.CommonWords
import app.stash.domain.Searcher
import app.stash.domain.SoundKey

/*
 * Card 30: a name the speech engine wrote down wrongly ("doon" for "Dune") is found by how it sounds. Pure Kotlin;
 * English only (see [SoundKey]). Nothing here leaves the phone, and no note's words are logged.
 */

/** A word or name of a note that sounds like one in the question: the question's [asked], the note's [heard]. */
data class SoundMatch(val captureId: String, val asked: String, val heard: String) {
    /** As the trace keeps it: "dune ~ doon". */
    val label: String get() = "${asked.lowercase()} ~ ${heard.lowercase()}"
}

/** A word of the question that looks like a name: where it is among the content words, and as it was typed. */
data class NameWord(val index: Int, val typed: String) {
    val lower: String get() = typed.lowercase()
}

/**
 * One name of a question: one word, or several capitalised words in a row ("Bon Iver"), which must then be matched
 * together and in order. [capitalised] is that it was typed as a name.
 */
data class Name(val words: List<NameWord>, val capitalised: Boolean)

object QuestionNames {
    private val TOKEN = Regex("[\\p{L}\\p{N}]+")

    /** Between two words of one name. */
    private val JOINS = Regex("^[ \\-'\u2019]*$")
    private val SENTENCE_END = Regex("[.!?]")

    /**
     * The names among the content words [words] of the question [asked], as typed: a word with a capital letter, or one
     * that is not an ordinary word. The capital that only starts a sentence does not count on an ordinary word, and
     * when every word has a capital, none counts.
     */
    fun of(asked: String, words: List<ContentWord>, isCommon: (String) -> Boolean = CommonWords::has): List<Name> {
        val tokens = TOKEN.findAll(asked).toList()
        val long = tokens.filter { it.value.length > 1 }
        val titleCase = long.size >= 3 && long.all { it.value[0].isUpperCase() }
        val out = mutableListOf<Name>()
        var run = mutableListOf<NameWord>()
        var runEnd = 0
        fun close() {
            if (run.isNotEmpty()) out += Name(run, capitalised = true)
            run = mutableListOf()
        }
        tokens.forEachIndexed { i, m ->
            val lower = m.value.lowercase()
            // What an apostrophe leaves behind ("Sarah's") neither is a name nor ends one.
            if (lower == "s" && m.range.first > 0 && asked[m.range.first - 1] in "'\u2019") {
                if (run.isNotEmpty()) runEnd = m.range.last + 1
                return@forEachIndexed
            }
            val index = words.indexOfFirst { it.said == lower }
            val first = i == 0 || SENTENCE_END.containsMatchIn(asked.substring(tokens[i - 1].range.last + 1, m.range.first))
            val capital = !titleCase && m.value[0].isUpperCase() && !(first && isCommon(lower))
            val usable = index >= 0 && lower.length >= 3 && lower.none { it.isDigit() }
            when {
                usable && capital -> {
                    if (run.isNotEmpty() && !JOINS.matches(asked.substring(runEnd, m.range.first))) close()
                    run += NameWord(index, m.value)
                    runEnd = m.range.last + 1
                }
                else -> {
                    close()
                    if (usable && !isCommon(lower)) out += Name(listOf(NameWord(index, m.value)), capitalised = false)
                }
            }
        }
        close()
        return out
    }
}

/**
 * The sound keys of the words of the notes, kept in memory and worked out when first needed. [of] is told the full-text
 * index's version: when that has changed, everything kept is dropped, so that the words of a note since changed or
 * removed do not stay. It is given only the rows a caller may see.
 */
class SoundIndex(private val isCommon: (String) -> Boolean = CommonWords::has) {
    private class Heard(val start: Int, val end: Int, val lower: String, val key: String?, val capital: Boolean)

    private var version = Long.MIN_VALUE

    /** A text as its stretches between punctuation, each a list of words. */
    private val kept = HashMap<String, List<List<Heard>>>()

    @Synchronized
    private fun of(text: String, now: Long): List<List<Heard>> {
        if (now != version) {
            kept.clear()
            version = now
        }
        return kept.getOrPut(text) {
            val out = mutableListOf<MutableList<Heard>>()
            var end = 0
            for (m in WORD.findAll(text)) {
                if (out.isEmpty() || BREAK.containsMatchIn(text.substring(end, m.range.first))) out += mutableListOf<Heard>()
                val lower = m.value.lowercase()
                out.last() += Heard(m.range.first, m.range.last + 1, lower, SoundKey.of(lower), m.value[0].isUpperCase())
                end = m.range.last + 1
            }
            out
        }
    }

    /**
     * What a record is about, in words. A record's row also carries its whole capture, which may hold words of another
     * record about a Private subject, so that is read only for a capture with no records.
     */
    private fun texts(n: NoteRow): List<String> =
        (if (n.recordId == null) listOf(n.captureText) else listOf(n.quote, n.title, n.subjectName, n.itemText) + n.itemNames + n.subjectAliases)
            .filterNotNull().filter { it.isNotBlank() }.distinct()

    /** How [name] is heard in the note [n]: which of its words in [unfound] it covers, and the match; null when it is not. */
    fun find(name: Name, unfound: Set<Int>, n: NoteRow, now: Long): Pair<List<Int>, SoundMatch>? {
        if (name.words.none { it.index in unfound }) return null
        for (text in texts(n)) {
            for (stretch in of(text, now)) {
                val found = if (name.words.size == 1) one(name, stretch) else several(name, unfound, stretch)
                if (found != null) {
                    val (covered, asked, heard) = found
                    return covered to SoundMatch(n.captureId, asked, text.substring(heard.first().start, heard.last().end))
                }
            }
        }
        return null
    }

    private data class Found(val covered: List<Int>, val asked: String, val heard: List<Heard>)

    /**
     * One word: a word of the note that sounds like it and is not an ordinary word; or, for a word typed as a name, two
     * or three words of the note that run together sound like it ("Kate Lynn" for "Caitlin").
     */
    private fun one(name: Name, stretch: List<Heard>): Found? {
        val w = name.words.single()
        val key = SoundKey.of(w.lower) ?: return null
        val sounds = SoundKey.consonants(key)
        if (sounds >= MIN_SOUNDS) {
            stretch.firstOrNull { it.key == key && it.lower.length >= 3 && SoundKey.alike(w.lower, it.lower) && !isCommon(it.lower) }
                ?.let { return Found(listOf(w.index), w.typed, listOf(it)) }
        }
        if (!name.capitalised || sounds < MIN_JOINED_SOUNDS) return null
        return run(stretch, w.lower, 2..3)?.let { Found(listOf(w.index), w.typed, it) }
    }

    /** The first run of [sizes] words that, written together, sounds like [word]. */
    private fun run(stretch: List<Heard>, word: String, sizes: IntRange): List<Heard>? {
        for (size in sizes) {
            for (i in 0..stretch.size - size) {
                val part = stretch.subList(i, i + size)
                // An ordinary word alone is never taken for a name. Several ordinary words run together ("more than"
                // sounds like Morton) are one only when the note wrote them as a name, with capitals ("Sell A Don").
                if (part.all { isCommon(it.lower) } && (size == 1 || !(part.first().capital && part.last().capital))) continue
                if (SoundKey.alike(word, part.joinToString("") { it.lower })) return part
            }
        }
        return null
    }

    /** Several words: each matches by spelling or by sound, in order; or the name and the note's words sound alike run together. */
    private fun several(name: Name, unfound: Set<Int>, stretch: List<Heard>): Found? {
        val joined = name.words.joinToString("") { it.lower }
        val sounds = SoundKey.of(joined)?.let(SoundKey::consonants) ?: return null
        if (sounds < MIN_JOINED_SOUNDS) return null
        val size = name.words.size
        for (i in 0..stretch.size - size) {
            val part = stretch.subList(i, i + size)
            val spelled = name.words.indices.map { Searcher.stem(name.words[it].lower) == Searcher.stem(part[it].lower) }
            if (!name.words.indices.all { spelled[it] || SoundKey.alike(name.words[it].lower, part[it].lower) }) continue
            val bySound = name.words.indices.filter { !spelled[it] }
            val covered = bySound.map { name.words[it].index }.filter { it in unfound }
            if (covered.isEmpty()) continue
            val from = bySound.first()
            val to = bySound.last()
            return Found(covered, name.words.subList(from, to + 1).joinToString(" ") { it.typed }, part.subList(from, to + 1))
        }
        val part = run(stretch, joined, 1..size + 1) ?: return null
        return Found(name.words.map { it.index }.filter { it in unfound }, name.words.joinToString(" ") { it.typed }, part)
    }

    private companion object {
        /** A word needs this many consonant sounds to be matched by sound at all; fewer sound like too much. */
        const val MIN_SOUNDS = 2

        /** And this many when words are run together, or a name has several. */
        const val MIN_JOINED_SOUNDS = 3

        val WORD = Regex("[\\p{L}\\p{N}]+")
        val BREAK = Regex("[.,!?;:()\"\\n]")
    }
}
