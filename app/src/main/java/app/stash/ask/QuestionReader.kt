package app.stash.ask

import app.stash.domain.Searcher
import java.time.LocalDate

/** A word of a question that says what it is about: as said (the index is asked for this) and stemmed (code compares this). */
data class ContentWord(val said: String, val stem: String)

/**
 * What a question asks about (docs/cards/28). [words] are its content words, one per stem. [on] is the date range of a
 * time phrase said anywhere in it. [recent] ("lately") favours new notes and never leaves old ones out. [rest] is the
 * question's words with the time phrases cut out.
 */
data class QuestionRead(val words: List<ContentWord>, val on: DateRange?, val recent: Boolean, val rest: String)

/** Pure. [today] is the phone's date; nothing here leaves the phone. */
object QuestionReader {
    /**
     * Words that shape a question without saying what it is about, on top of [Searcher]'s own stop words (which task
     * folding also uses, so these are not added to those). Verbs that name a thing done ("watch", "read", "buy",
     * "park") are signals and stay.
     */
    private val FILLER: Set<String> = (
        // question words and auxiliaries
        "whom whose why am be been being done doing having will would shall should may might must " +
            // pronouns and determiners
            "we us our ours he him his she her hers they them their theirs its these those there here myself yourself " +
            "some any anything something anyone someone anybody somebody all other another one ones " +
            // saying and noting
            "say says said saying note notes noted mention mentions mentioned told telling knew known " +
            // filler
            "need needs needed want wants wanted like good thing things stuff kind sort time just also really very ever " +
            "still yet then than so if but not no yes from by as into up out please get gets got much many more most " +
            // what is left of a contraction
            "t d ll re im ive dont didnt don didn doesnt doesn isnt isn aren wasn weren haven hasn hadn won wouldn " +
            "couldn shouldn wheres whos hows"
        ).split(' ').toSet()

    private val RECENT = listOf(listOf("these", "days"), listOf("of", "late"), listOf("recently"), listOf("lately"), listOf("recent"))

    fun isFiller(word: String): Boolean = Searcher.isStopWord(word) || word in FILLER

    fun read(question: String, today: LocalDate): QuestionRead {
        var left = Searcher.tokens(question)
        var on: DateRange? = null
        while (true) {
            // The first time phrase is the range; any later one is cut out too, so that its words are not searched for.
            val date = QuestionDates.find(left, today, ::isFiller) ?: break
            if (on == null) on = date.range
            left = left.filterIndexed { i, _ -> i !in date.words }
        }
        var recent = false
        for (phrase in RECENT) {
            var at = indexOf(left, phrase)
            while (at >= 0) {
                recent = true
                left = left.subList(0, at) + left.subList(at + phrase.size, left.size)
                at = indexOf(left, phrase)
            }
        }
        // A single letter is what an apostrophe leaves behind.
        val words = left.filter { !isFiller(it) && (it.length > 1 || it[0].isDigit()) }
            .map { ContentWord(it, Searcher.stem(it)) }.distinctBy { it.stem }
        return QuestionRead(words, on, recent, left.joinToString(" "))
    }

    private fun indexOf(words: List<String>, phrase: List<String>): Int =
        (0..words.size - phrase.size).firstOrNull { words.subList(it, it + phrase.size) == phrase } ?: -1
}
