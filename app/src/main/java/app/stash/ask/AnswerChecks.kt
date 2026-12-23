package app.stash.ask

import app.stash.domain.NumberBlanking
import app.stash.domain.Searcher
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** A note the model cites: its number in the exchange, and the owner's words as they stand in the note. */
data class Cited(val note: Int, val text: String)

/**
 * Card 42 item 8: nothing the model writes is shown until code has checked it against the notes it names. Pure, over
 * the notes as they are on the phone (numbers put back).
 *
 * What it cannot see: words that are all in the notes, put together wrongly (two values swapped, who lent and who
 * borrowed). The quotes shown under the answer are the guard for that.
 */
object AnswerChecks {
    const val NO_QUOTE = "ANSWER_NO_QUOTE"
    const val QUOTE_NOT_FOUND = "ANSWER_QUOTE_NOT_FOUND"
    const val NUMBER_NOT_FOUND = "ANSWER_NUMBER_NOT_FOUND"
    const val WORD_NOT_FOUND = "ANSWER_WORD_NOT_FOUND"
    const val BAD_REPLY = "BAD_REPLY"

    /** Longer than this is not "a few sentences". */
    private const val MAX_ANSWER = 1_200

    sealed interface Result {
        data class Ok(val cited: List<Cited>) : Result
        data class Failed(val code: String) : Result
    }

    /** [note] gives the note with a number, or null when no such note was sent. */
    fun check(reply: ModelReply, question: String, today: LocalDate, note: (Int) -> SendNote?): Result {
        if (reply.answer.isBlank() || reply.answer.length > MAX_ANSWER || NumberBlanking.holdsPlaceholder(reply.answer)) return Result.Failed(BAD_REPLY)
        if (reply.quotes.isEmpty()) return Result.Failed(NO_QUOTE)
        val cited = reply.quotes.map { q ->
            val n = note(q.note) ?: return Result.Failed(QUOTE_NOT_FOUND)
            Cited(q.note, find(q.text, n.text) ?: return Result.Failed(QUOTE_NOT_FOUND))
        }.distinct()
        val notes = cited.map { it.note }.distinct().mapNotNull(note)
        return words(reply.answer, question, notes, today)?.let { Result.Failed(it) } ?: Result.Ok(cited)
    }

    // ---- quotes

    /**
     * [quote] as it stands in [text], or null. Its words must follow one another there; only what is between the words
     * (spaces, commas, the kind of apostrophe) and capitals may differ. A quote of nothing but ordinary words is none.
     */
    fun find(quote: String, text: String): String? {
        val words = Searcher.tokens(quote)
        if (words.none { !QuestionReader.isFiller(it) }) return null
        val said = TOKEN.findAll(text).toList()
        val at = (0..said.size - words.size).firstOrNull { i -> words.indices.all { said[i + it].value.lowercase() == words[it] } } ?: return null
        // Out to the spaces, so that a sign, a currency mark or a bracket beside a word is not lost.
        var from = said[at].range.first
        var to = said[at + words.size - 1].range.last + 1
        while (from > 0 && !text[from - 1].isWhitespace()) from--
        while (to < text.length && !text[to].isWhitespace()) to++
        return text.substring(from, to)
    }

    private val TOKEN = Regex("[\\p{L}\\p{N}]+")

    // ---- the answer's own words

    /** Null when every number, name and content word of [answer] is in [question] or [notes]; else a code. */
    private fun words(answer: String, question: String, notes: List<SendNote>, today: LocalDate): String? {
        val sources = (notes.map { it.text } + question).map(::plain)
        var left = plain(answer)
        left = dropQuoted(left, notes.map { it.text })
        left = dropDates(left, notes.flatMap { it.days }.toSet(), today)
        if (RELATIVE.containsMatchIn(left)) return WORD_NOT_FOUND

        val numbers = sources.flatMap(::numbers).toSet()
        if (numbers(ONE_NOT_A_COUNT.replace(left, " ")).any { it !in numbers }) return NUMBER_NOT_FOUND

        // "5pm" is also "5 pm".
        val tokens = sources.flatMap { Searcher.tokens(it) }.flatMap { listOf(it) + letters(it) }.toSet()
        val stems = tokens.map(Searcher::stem).toSet()
        val negated = tokens.any { it in NEGATIONS }
        fun known(w: String) = w in ORDINARY || w in tokens || Searcher.stem(w) in stems
        val bad = Searcher.tokens(left).any { w ->
            when {
                w in NUMBER_WORDS -> false // counted above
                w in NEGATIONS -> !negated
                w in tokens -> false
                w.any { it.isDigit() } -> letters(w).any { it !in ORDINALS && !known(it) } // its digits were counted above
                else -> !known(w)
            }
        }
        return if (bad) WORD_NOT_FOUND else null
    }

    private val DIGITS = Regex("\\d+")
    private val ORDINALS = setOf("st", "nd", "rd", "th")

    /** The parts of a word with digits in it that are not digits. */
    private fun letters(w: String): List<String> = if (w.none { it.isDigit() }) emptyList() else w.split(DIGITS).filter { it.isNotEmpty() }

    /** Lower case, one kind of apostrophe, and "didn't" as "did not". */
    private fun plain(s: String): String = s.lowercase().replace('\u2019', '\'').replace('\u201c', '"').replace('\u201d', '"')
        .replace("can't", "can not").replace("cannot", "can not").replace("won't", "will not").replace(Regex("n't\\b"), " not")
        .replace(Regex("'(?:s|re|ve|ll|d|m)\\b"), " ")

    private val QUOTED = Regex("\"([^\"]+)\"")

    /** Words the answer gives in quotation marks and that are in a note as they stand need no other check. */
    private fun dropQuoted(answer: String, texts: List<String>) =
        QUOTED.replace(answer) { m -> if (texts.any { find(m.groupValues[1], it) != null }) " , " else m.value }

    // ---- numbers

    private val NUMBER = Regex("\\d+(?:[.,:/]\\d+)*(?:st|nd|rd|th)?")
    private val NUMBER_WORDS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
    ).withIndex().associate { (i, w) -> w to i.toString() } + mapOf("twice" to "2", "both" to "2", "once" to "1", "dozen" to "12", "couple" to "2")

    /** "the one", "one of", "the blue one is": not a count. */
    private val ONE_NOT_A_COUNT = Regex(
        "\\b(?:the|that|this|which|last|new|old|newest|latest|other|no)\\s+one\\b|\\bone\\s+(?:of|is|was|in|on|at|from|by|that|which|you)\\b",
    )

    private fun numbers(s: String): List<String> =
        NUMBER.findAll(s).map { it.value.trimEnd('s', 't', 'n', 'd', 'r', 'h').replace(THOUSANDS, "") }.toList() +
            Searcher.tokens(s).mapNotNull { NUMBER_WORDS[it] }

    private val THOUSANDS = Regex(",(?=\\d{3}(?:\\D|$))")

    // ---- dates

    private const val WD = "(mon|tues?|wed(?:nes)?|thu(?:rs)?|fri|sat(?:ur)?|sun)(?:day)?"
    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val DAY = "(\\d{1,2})(?:st|nd|rd|th)?"
    private val ISO = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private val MONTH_DAY = Regex("\\b(?:$WD,?\\s+)?(?:the\\s+)?$MON\\.?\\s+$DAY(?:,?\\s+(\\d{4}))?\\b")
    private val DAY_MONTH = Regex("\\b(?:$WD,?\\s+)?(?:the\\s+)?$DAY\\s+(?:of\\s+)?$MON(?:,?\\s+(\\d{4}))?\\b")
    private val MONTH = Regex("\\b$MON(?:\\s+(\\d{4}))?\\b")
    private val WEEKDAY = Regex("\\b$WD\\b")
    private val NEAR = Regex("\\b(today|yesterday)\\b")

    /** Said by the model, not the note, these are about today, and only [dropDates] can say whether they are right. */
    private val RELATIVE = Regex("\\b(?:today|yesterday|tomorrow)\\b")

    private fun month(s: String) = Month.entries.first { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase().startsWith(s.take(3)) }
    private fun weekday(d: LocalDate, s: String) = s.isEmpty() || d.dayOfWeek.name.lowercase().startsWith(s.take(3))
    private fun year(d: LocalDate, s: String) = s.isEmpty() || d.year == s.toInt()

    /** Takes out each date that is the day of a cited note. One that is not stays, and must then be in the words. */
    private fun dropDates(s: String, days: Set<LocalDate>, today: LocalDate): String {
        fun String.drop(r: Regex, agrees: (LocalDate, List<String>) -> Boolean) =
            r.replace(this) { m -> if (days.any { agrees(it, m.groupValues) }) " , " else m.value }
        return s.drop(ISO) { d, g -> d.toString() == g[0] }
            .drop(MONTH_DAY) { d, g -> weekday(d, g[1]) && d.month == month(g[2]) && d.dayOfMonth == g[3].toInt() && year(d, g[4]) }
            .drop(DAY_MONTH) { d, g -> weekday(d, g[1]) && d.dayOfMonth == g[2].toInt() && d.month == month(g[3]) && year(d, g[4]) }
            .drop(MONTH) { d, g -> d.month == month(g[1]) && year(d, g[2]) }
            .drop(WEEKDAY) { d, g -> weekday(d, g[1]) }
            .drop(NEAR) { d, g -> d == if (g[1] == "today") today else today.minusDays(1) }
    }

    // ---- ordinary words

    /** Turning a sentence round needs one of these, so the note or the question must have one too. */
    private val NEGATIONS = setOf("not", "no", "never", "none", "nothing", "without", "neither", "nor")

    /**
     * Words an answer may use though no note does. They join a sentence or say that something was said; none names a
     * thing, a person, an amount or a place, says where one thing is from another ("under"), or which came first.
     */
    val ORDINARY: Set<String> = (
        "a an the this that these those it its they them their there here " +
            "i me my mine you your yours yourself he him his she her hers we us our who whom whose which what where when why how " +
            "is are was were be been being am do does did has have had having will would can could should " +
            "and or but so if then than as because while also too again still yet just only " +
            "of to in on at for from by with about into onto " +
            "say says said saying tell told mention mentions mentioned note notes noted wrote write written record recorded " +
            "according describe described refer refers call called " +
            "now current currently most more recent recently latest newest last later earlier since " +
            "put keep kept thing things something someone one"
        ).split(' ').toSet()
}
