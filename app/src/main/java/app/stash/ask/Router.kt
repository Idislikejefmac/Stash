package app.stash.ask

import app.stash.data.Act
import app.stash.domain.DatePhrases
import app.stash.domain.DateResolver
import app.stash.domain.ReadingCatalog
import app.stash.domain.ReadingQuestion
import app.stash.domain.ReadingQuestions
import app.stash.domain.TaskQuestion
import app.stash.domain.TaskQuestions
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Local dates, both included. Resolved on the phone; never sent anywhere. */
data class DateRange(val from: LocalDate, val to: LocalDate) {
    operator fun contains(d: LocalDate): Boolean = !d.isBefore(from) && !d.isAfter(to)
}

/** Which lookup a question goes to (docs/cards/08 B4). [name] is the pattern's code name, kept in the answer trace. */
sealed interface Route {
    val name: String

    data class WhereIs(val item: String) : Route { override val name get() = "where_is" }

    /** "who has X" names the item; "what did I lend P" names the person; "what have I lent" names neither. */
    data class Loans(val person: String?, val item: String?) : Route { override val name get() = "loans" }

    data class OpenTasks(val atPlace: String?) : Route {
        override val name get() = if (atPlace == null) "open_tasks" else "open_tasks_at_place"
    }

    /** Card 59: the to-dos for any outing. */
    data object Errands : Route { override val name get() = "open_tasks_while_out" }

    /** Card 07's readings question, matched against the metrics and subjects he has logged. */
    data class LastReading(val question: ReadingQuestion) : Route { override val name get() = "last_reading" }

    data class LastEvent(val query: String) : Route { override val name get() = "last_event" }

    /** [said] is the time phrase as he said it ("last tuesday"), for the answer's wording. */
    data class OnDate(val range: DateRange, val said: String) : Route { override val name get() = "on_date" }

    data class About(val subject: String) : Route { override val name get() = "about" }

    /** "Did I ever ...?" and "have I ...?" (card 29): a yes with the event, else plain search on [query]. */
    data class DidI(val query: String) : Route { override val name get() = "did_i" }

    /** A shape with no typed lookup yet (card 29): plain search, on the words of the question that name the thing. */
    data class Search(override val name: String, val query: String) : Route
}

/**
 * The router (docs/cards/08 section B). Pure: patterns over the lower-cased question, few and literal. A question it
 * does not recognise returns null; that is not a failure (it goes to the loop or to search). The task shapes of card
 * 05 ([TaskQuestions]) and the readings shapes of card 07 ([ReadingQuestions]) are asked first and unchanged.
 */
object Router {
    /** Stored in every answer trace; bump it when a pattern changes. */
    const val VERSION = "r6"

    private const val LEAD = "(?:(?:hey|ok|okay|so|please|um|uh)\\s+)*"
    private const val ART = "(?:(?:my|the|our|a|an)\\s+)?"

    private val WHERE = listOf(
        Regex("^${LEAD}where (?:is|are|was|were) $ART(.+?)$"),
        Regex("^${LEAD}where did i (?:put|leave|store|keep|hide|park) $ART(.+?)$"),
        Regex("^${LEAD}where do i (?:keep|store) $ART(.+?)$"),
    )
    private val WHERE_TAIL = Regex("\\s+(?:now|again|right now|these days|last|at the moment|anywhere)$")

    // Card 29's shapes.
    private const val ASKING = "(?:do you know|do you remember|any idea|can you tell me)"
    private val WHERE_ASKED = listOf(
        Regex("^${LEAD}have you seen $ART(.+?)$"),
        Regex("^$LEAD$ASKING where i (?:put|left|stored|kept|hid|parked) $ART(.+?)$"),
        Regex("^$LEAD$ASKING where (?:is|are|was|were) $ART(.+?)$"),
        Regex("^$LEAD$ASKING where $ART(.+?) (?:is|are|was|were|went)$"),
    )
    private val OPINION = listOf(
        Regex("^${LEAD}what did i think (?:of|about) $ART(.+?)$"),
        Regex("^${LEAD}did i (?:like|love|enjoy) $ART(.+?)$"),
        Regex("^${LEAD}(?:is|was|are|were) $ART(.+?) any good$"),
    )
    private val WHEN_IS = Regex("^${LEAD}when is $ART(.+?)$")
    private val WHAT_WAS_THAT = Regex("^${LEAD}what (?:was|is) that (.+? i(?: .+)?)$")
    private val WHO_RECOMMENDED = Regex("^${LEAD}who recommended $ART(.+?)$")
    private val WHAT_P_RECOMMENDED = Regex("^${LEAD}what did (.+?) recommend$")
    private val DID_I = Regex("^${LEAD}(?:did i|have i)(?: ever)? (.+?)(?: yet)?$")

    /** What follows "did I" or "have I" when the question is not about something done. */
    private val NOT_A_DEED = Regex("^(?:been|got|want|need|have to|say|said|mention|note|tell|write|save|like|love|enjoy|think)\\b.*")

    private val LOAN_ITEM = listOf(
        Regex("^${LEAD}who has $ART(.+?)$"),
        Regex("^${LEAD}who did i (?:lend|loan|give) $ART(.+?) to$"),
        Regex("^${LEAD}who (?:borrowed|has borrowed|took) $ART(.+?)$"),
    )
    private val LOAN_PERSON = listOf(
        Regex("^${LEAD}what did i (?:lend|loan) (?:to )?(.+?)$"),
        Regex("^${LEAD}what (?:does|did) (.+?) (?:have|borrow)(?: of mine| from me)?$"),
        Regex("^${LEAD}what (?:have i|did i) (?:lent|lend|loaned|loan) (?:to )?(.+?)$"),
    )
    private val LOAN_ANY = listOf(
        Regex("^${LEAD}what (?:have i|did i) (?:lent|lend|loaned|loan)(?: out)?$"),
        Regex("^${LEAD}who has (?:my )?(?:stuff|things|anything of mine)$"),
        Regex("^${LEAD}(?:what|which) (?:things |stuff )?(?:is|are) lent out$"),
    )

    private val TASK_EXTRA = listOf(
        Regex("^${LEAD}what (?:do|should) i (?:need|want) (?:to get )?from (?:the )?(.+?)$"),
        Regex("^${LEAD}what (?:was|am) i (?:going|supposed|meant) to (?:buy|get|pick up) at (?:the )?(.+?)$"),
    )

    private val LAST_EVENT = listOf(
        Regex("^${LEAD}when did i last (.+?)$"),
        Regex("^${LEAD}when was the last time (?:that )?i (.+?)$"),
        Regex("^${LEAD}when did i (.+?) last(?: time)?$"),
    )

    private val ON_DATE = Regex(
        "^${LEAD}what (?:did|have) i (?:say|said|note|noted|write|write down|jot down|save|saved|tell you|record|add)(?: down)?(?: to stash)? (.+?)$",
    )

    private val ABOUT = Regex("^${LEAD}(?:tell me|what do i know|what do you know|what do you have) about $ART(.+?)$")

    // Card 53's walks. A fixed list of verbs, each with what was done and whether it can mean nothing else.
    private val VERBS: Map<String, Pair<Act, Boolean>> = buildMap {
        for (v in listOf("buy", "bought", "purchase", "purchased")) put(v, Act.BOUGHT to true)
        for (v in listOf("get", "got", "pick up", "picked up")) put(v, Act.BOUGHT to false)
        for (v in listOf("eat", "ate", "have", "had", "drink", "drank")) put(v, Act.ATE_OR_DRANK to false)
        for (v in listOf("take", "took")) put(v, Act.TOOK to false)
        for (v in listOf("order", "ordered")) put(v, Act.BOUGHT to false)
    }
    private const val DO = "(buy|purchase|get|pick up|eat|have|drink|order)"
    private const val DID = "(bought|purchased|got|picked up|ate|had|drank|ordered)"
    private const val AT = "(?:at|from)"
    private const val WAS = "(?:was|is)"

    /** What was last bought or eaten at a place: the verb, then the place. */
    private val WHAT_LAST_AT = listOf(
        Regex("^${LEAD}what did i last $DO $AT (.+)$"),
        Regex("^${LEAD}what did i $DO $AT (.+?) (?:the )?last(?: time)?$"),
        Regex("^${LEAD}what did i $DO (?:the )?last time (?:(?:i was )?(?:at|from|in)|i went to) (.+)$"),
        Regex("^${LEAD}what did i $DO $AT (.+?) (?:the )?last time i was there$"),
        Regex("^${LEAD}what (?:was|were|is|are) (?:some of )?the last (?:few )?(?:things?|stuff|items?) (?:that )?i $DID $AT (.+)$"),
    )
    private val LAST_AT: List<Pair<Regex, Act>> = listOf(
        Regex("^${LEAD}what (?:was|is) (?:my|the) last purchase (?:(?:that )?i made )?$AT (.+)$") to Act.BOUGHT,
        Regex("^${LEAD}when (?:did i last shop|$WAS the last time (?:that )?i shopped) at (.+)$") to Act.BOUGHT,
        Regex("^${LEAD}when (?:did i last eat|$WAS the last time (?:that )?i ate) at (.+)$") to Act.ATE_OR_DRANK,
        Regex("^${LEAD}when (?:was i last|$WAS the last time (?:that )?i was) (?:at|in) (.+)$") to Act.VISITED,
        Regex("^${LEAD}when did i last (?:go to|visit) (.+)$") to Act.VISITED,
        Regex("^${LEAD}when $WAS the last time (?:that )?i (?:went to|visited) (.+)$") to Act.VISITED,
        // Card 57: "how long since", and "my last ... trip".
        Regex("^${LEAD}how long (?:has it been )?since i was (?:last )?at (.+)$") to Act.VISITED,
        Regex("^${LEAD}when $WAS my last (?:trip to (.+)|(.+?) (?:trip|run|visit))$") to Act.VISITED,
        Regex("^${LEAD}what did i (?:buy|purchase) on my last (?:trip to (.+)|(.+?) (?:trip|run|visit))$") to Act.BOUGHT,
    )

    /** The verb, the thing, and a place when there is one. */
    private val LAST_OF = listOf(
        Regex("^${LEAD}when did i last (buy|purchase|get|pick up|eat|have|drink|take|order) (.+?)(?: $AT (.+))?$"),
        Regex("^${LEAD}when $WAS the last time (?:that )?i (bought|purchased|got|picked up|ate|had|drank|took|ordered) (.+?)(?: $AT (.+))?$"),
        Regex("^${LEAD}when did i (buy|purchase|get|pick up|eat|have|drink|take|order) (.+?)(?: $AT (.+?))? last(?: time)?$"),
        Regex("^${LEAD}how long ago did i (buy|purchase|get|pick up|eat|have|drink|take|order) (.+?)(?: $AT (.+))?$"),
        Regex("^${LEAD}how long (?:has it been )?since i (bought|purchased|got|picked up|ate|had|drank|took|ordered) (.+?)(?: $AT (.+))?$"),
    )

    // Card 57: with no "last", for buy and purchase only.
    private val WHEN_BOUGHT = Regex("^${LEAD}when did i (buy|purchase) (.+?)(?: $AT (.+))?$")
    private val WHERE_BOUGHT = Regex("^${LEAD}where did i (last )?(buy|purchase) (.+)$")
    private val A_PLACE_IN_IT = Regex("\\b$AT\\b")
    private const val MONTHS = "january|february|march|april|may|june|july|august|september|october|november|december"
    private const val DAYS = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"

    /** A question about one time, not the last one. */
    private val A_TIME = Regex(
        "\\b(?:yesterday|today|tonight|recently|lately|ago|last|weekend|other day|$DAYS|(?:this|next) (?:morning|afternoon|evening|week|month|year)|" +
            "(?:in|on|during|since|before|after) (?:$MONTHS|the \\d+(?:st|nd|rd|th)?|the (?:spring|summer|fall|winter)|\\d{4}))\\b",
    )

    // Card 57: other ways of saying the same question, rewritten to one the patterns above know.
    private val WE = listOf(Regex("\\bwere we\\b") to "was i", Regex("\\bwe\\b") to "i")
    private val TAIL = Regex("\\s+and (?:when|where)\\b.*$")
    private const val ASKED = "(?:tell me|can you tell me|do you know|do you remember|any idea) "
    private val REWORDED = listOf(
        Regex("^$LEAD(?:$ASKED)?(?:the )?last time (?:that )?i (?=(?:bought|purchased) )") to "when was the last time i ",
        Regex("^$LEAD${ASKED}when i last (?=(?:bought|purchased) )") to "when was the last time i ",
        Regex("^$LEAD${ASKED}what i last (?:bought|purchased) (?=$AT )") to "what did i last buy ",
    )

    private val ANYTHING = setOf("something", "anything", "things", "stuff")
    private val WHICH_KIND = Regex(
        "^${LEAD}(?:which|what) (.+?)(?: (?:have i been to|did i go to|do i go to|have i noted|have i mentioned|are in my notes))?$",
    )
    private val BOUGHT_AT_KIND = Regex("^${LEAD}what (?:did i (?:buy|purchase|get|pick up)|have i (?:bought|purchased|gotten|picked up)) $AT (.+)$")

    /**
     * Card 53: a question for the filed items, asked before [route]. Null for any other; and when the walk finds nothing
     * to answer from, the question goes to [route] as before.
     */
    fun walk(question: String): Walk? {
        val q = reworded(normalise(question))
        for (r in WHAT_LAST_AT) r.matchEntire(q)?.let { m ->
            val place = place(m.groupValues[2]) ?: return null
            return Walk.LastAt(place, VERBS.getValue(m.groupValues[1]).first)
        }
        // "my last trip to X" and "my last X trip" fill one group or the other.
        for ((r, act) in LAST_AT) r.matchEntire(q)?.let { m -> return place(m.groupValues.drop(1).first { it.isNotEmpty() })?.let { Walk.LastAt(it, act) } }
        for (r in LAST_OF) r.matchEntire(q)?.let { m -> return lastOf(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
        WHEN_BOUGHT.matchEntire(q)?.let { m ->
            val (verb, thing, at) = m.destructured
            return if (A_TIME.containsMatchIn(thing) || A_TIME.containsMatchIn(at)) null else lastOf(verb, thing, at)
        }
        WHERE_BOUGHT.matchEntire(q)?.let { m ->
            val (last, verb, thing) = m.destructured
            // "Where" asks for the place, so one that names a place is another question.
            return if (A_PLACE_IN_IT.containsMatchIn(thing) || (last.isEmpty() && A_TIME.containsMatchIn(thing))) null else lastOf(verb, thing, "")
        }
        BOUGHT_AT_KIND.matchEntire(q)?.let { m -> return WalkWords.kindAsked(m.groupValues[1])?.let { Walk.ByKind(it, Act.BOUGHT) } }
        WHICH_KIND.matchEntire(q)?.let { m -> return WalkWords.kindAsked(m.groupValues[1])?.let { Walk.ByKind(it, null) } }
        return null
    }

    private fun reworded(q: String): String {
        var s = q
        for ((r, to) in WE) s = s.replace(r, to)
        s = s.replace(TAIL, "")
        for ((r, to) in REWORDED) s = r.replaceFirst(s, to)
        return s
    }

    /** [at] is empty when no place was said. */
    private fun lastOf(verb: String, said: String, at: String): Walk? {
        val (act, plain) = VERBS.getValue(verb)
        val thing = clean(said.replace(Regex("^(?:some|any|more)\\s+"), "")) ?: return null
        val place = at.takeIf { it.isNotBlank() }?.let { place(it) ?: return null }
        if (thing in ANYTHING) return place?.let { Walk.LastAt(it, act) }
        return Walk.LastOf(thing, place, act, plain)
    }

    private fun place(said: String): PlaceAsked? = WalkWords.kindAsked(said) ?: clean(said)?.let(PlaceAsked::Named)

    /** Lower case, apostrophes and punctuation gone, contractions opened, single spaces. */
    fun normalise(question: String): String {
        var s = question.lowercase().replace('’', '\'')
            .replace("what's", "what is").replace("where's", "where is").replace("who's", "who is")
            .replace("how's", "how is").replace("whats", "what is").replace("wheres", "where is")
            .replace("when's", "when is").replace("whens", "when is")
        s = s.replace("'", "").replace(Regex("[^\\p{L}\\p{N} ]+"), " ").replace(Regex("\\s+"), " ").trim()
        return s.replace(Regex("\\s+please$"), "")
    }

    fun route(question: String, catalog: ReadingCatalog, today: LocalDate): Route? {
        val q = normalise(question)
        if (q.isEmpty()) return null

        // Card 05 and card 07 shapes, unchanged.
        when (val t = TaskQuestions.parse(question)) {
            TaskQuestion.WhatToHandle -> return Route.OpenTasks(null)
            is TaskQuestion.AtPlace -> return Route.OpenTasks(t.place)
            TaskQuestion.WhileOut -> return Route.Errands
            null -> {}
        }
        for (r in TASK_EXTRA) r.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.OpenTasks(it) } }
        ReadingQuestions.parse(question, catalog)?.let { return Route.LastReading(it) }

        for (r in WHERE) r.matchEntire(q)?.let { m -> clean(m.groupValues[1].replace(WHERE_TAIL, ""))?.let { return Route.WhereIs(it) } }
        for (r in LOAN_ANY) if (r.matches(q)) return Route.Loans(null, null)
        for (r in LOAN_ITEM) r.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.Loans(null, it) } }
        for (r in LOAN_PERSON) r.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.Loans(it, null) } }
        for (r in LAST_EVENT) r.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.LastEvent(it) } }
        ON_DATE.matchEntire(q)?.let { m ->
            val said = m.groupValues[1].trim()
            QuestionDates.parse(said, today)?.let { return Route.OnDate(it, said) }
        }
        ABOUT.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.About(it) } }

        // Card 29's shapes, after every older one.
        for (r in WHERE_ASKED) r.matchEntire(q)?.let { m -> clean(m.groupValues[1].replace(WHERE_TAIL, ""))?.let { return Route.WhereIs(it) } }
        for (r in OPINION) r.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.Search("opinion", it) } }
        WHEN_IS.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.Search("when_is", it) } }
        WHAT_WAS_THAT.matchEntire(q)?.let { m -> return Route.Search("what_was_that", m.groupValues[1]) }
        WHO_RECOMMENDED.matchEntire(q)?.let { m -> clean(m.groupValues[1])?.let { return Route.Search("recommended", "recommended $it") } }
        WHAT_P_RECOMMENDED.matchEntire(q)?.takeIf { it.groupValues[1] != "i" }
            ?.let { m -> clean(m.groupValues[1])?.let { return Route.Search("recommended", "$it recommended") } }
        DID_I.matchEntire(q)?.let { m -> m.groupValues[1].takeUnless { NOT_A_DEED.matches(it) }?.let { return Route.DidI(it) } }
        return null
    }

    private val ARTICLE = Regex("^(?:my|the|our|a|an|his|her|their)\\s+")

    /** The named thing without a leading article; null when nothing is left. */
    private fun clean(s: String): String? = s.trim().replace(ARTICLE, "").trim().takeIf { it.isNotEmpty() }
}

/**
 * Card 08 B4 "what did I say yesterday / last Tuesday / on the 3rd / this week": [parse] takes a phrase that is wholly
 * a time; [find] (card 28) looks for such a phrase anywhere in a question. Only past or current times are read.
 */
object QuestionDates {
    private const val DAY = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private const val MONTH = "january|february|march|april|may|june|july|august|september|october|november|december"
    private const val ORD = "\\d{1,2}(?:st|nd|rd|th)?|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|eleventh|twelfth|" +
        "thirteenth|fourteenth|fifteenth|sixteenth|seventeenth|eighteenth|nineteenth|twentieth|thirtieth|(?:twenty|thirty) (?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth)"

    private val WEEKDAY = Regex("^(?:on |last |this past )?($DAY)$")
    private val MONTH_DAY = Regex("^(?:on )?($MONTH) (?:the )?($ORD)$")
    private val DAY_OF_MONTH = Regex("^(?:on )?the ($ORD)$")
    private val AGO = Regex("^(\\d+|a|one|two|three|four|five|six|seven|eight|nine|ten) (day|week)s? ago$")

    private val IN_MONTH = Regex("^in ($MONTH)$")
    private val BARE_WEEKDAY = Regex("^(?:$DAY)$")

    /** The longest phrase [find] tries ("on september the twenty first" is five words). */
    private const val LONGEST = 5

    /** "since Monday" and "before October" are not that day or month themselves. */
    private val NOT_THEN = setOf("since", "before", "after", "until", "till")

    /** A time phrase found in a question: which of its words it is, and the days it means. */
    data class Found(val words: IntRange, val range: DateRange)

    /**
     * The first (and there the longest) time phrase among a question's lower-cased [words]. Stricter than [parse]: a
     * weekday needs "on" or "last" ("the Saturday market"), and a day of the month needs "on" and nothing but a
     * filler word after it ("on the second shelf").
     */
    fun find(words: List<String>, today: LocalDate, isFiller: (String) -> Boolean): Found? {
        for (i in words.indices) {
            if (i > 0 && words[i - 1] in NOT_THEN) continue
            for (n in minOf(LONGEST, words.size - i) downTo 1) {
                val phrase = words.subList(i, i + n).joinToString(" ")
                if (BARE_WEEKDAY.matches(phrase)) continue
                if (DAY_OF_MONTH.matches(phrase)) {
                    val next = words.getOrNull(i + n)
                    if (!phrase.startsWith("on ") || (next != null && !isFiller(next))) continue
                }
                parse(phrase, today)?.let { return Found(i until i + n, it) }
            }
        }
        return null
    }

    fun parse(phrase: String, today: LocalDate): DateRange? {
        val p = phrase.trim().lowercase()
        when (p) {
            "today", "earlier today", "this morning", "this afternoon", "this evening", "tonight" -> return DateRange(today, today)
            "yesterday", "last night", "yesterday morning", "yesterday afternoon", "yesterday evening" ->
                return today.minusDays(1).let { DateRange(it, it) }
            "this week" -> return DateRange(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today)
            "last week" -> {
                val mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
                return DateRange(mon, mon.plusDays(6))
            }
            "this month" -> return DateRange(today.withDayOfMonth(1), today)
            "last month" -> YearMonth.from(today).minusMonths(1).let { return DateRange(it.atDay(1), it.atEndOfMonth()) }
            "over the weekend", "on the weekend", "at the weekend", "last weekend", "this weekend" -> return weekend(p, today)
        }
        IN_MONTH.matchEntire(p)?.let { m ->
            // The latest such month that has begun.
            var ym = YearMonth.of(today.year, Month.valueOf(m.groupValues[1].uppercase()))
            if (ym.isAfter(YearMonth.from(today))) ym = ym.minusYears(1)
            return DateRange(ym.atDay(1), minOf(ym.atEndOfMonth(), today))
        }
        if (WEEKDAY.matches(p) || MONTH_DAY.matches(p) || AGO.matches(p)) {
            val d = DateResolver.resolveHappened(DatePhrases.parseWhen(p), today) ?: return null
            if (d.isAfter(today)) return null
            return if (AGO.matches(p) && p.contains("week")) DateRange(d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), d.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).let { if (it.isAfter(today)) today else it })
            else DateRange(d, d)
        }
        DAY_OF_MONTH.matchEntire(p)?.let { m ->
            val n = DatePhrases.parseDayNum(m.groupValues[1].replace(' ', '-')) ?: return null
            var ym = YearMonth.from(today)
            repeat(13) {
                if (n <= ym.lengthOfMonth() && !ym.atDay(n).isAfter(today)) return ym.atDay(n).let { DateRange(it, it) }
                ym = ym.minusMonths(1)
            }
        }
        return null
    }

    /**
     * The Saturday and Sunday last begun, up to today. "Last weekend", said during a weekend, is the one before; "this
     * weekend", said on a weekday, has not happened (null).
     */
    private fun weekend(p: String, today: LocalDate): DateRange? {
        val now = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
        if (p == "this weekend" && !now) return null
        var sat = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))
        if (p == "last weekend" && now) sat = sat.minusWeeks(1)
        return DateRange(sat, minOf(sat.plusDays(1), today))
    }
}
