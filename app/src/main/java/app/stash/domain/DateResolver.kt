package app.stash.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** When a task is wanted, resolved on the phone from what he said. */
sealed interface Due {
    data object None : Due
    data object Soon : Due
    data class On(val date: LocalDate) : Due
    data class By(val date: LocalDate) : Due
    data class Window(val from: LocalDate, val to: LocalDate) : Due
}

/**
 * Turns a [DateExpr] into dates. Pure: [today] is passed in (the phone's clock and zone, never the model's).
 * Weeks run Monday to Sunday.
 */
object DateResolver {
    private val WEEKDAYS = mapOf(
        "mon" to DayOfWeek.MONDAY, "tue" to DayOfWeek.TUESDAY, "wed" to DayOfWeek.WEDNESDAY,
        "thu" to DayOfWeek.THURSDAY, "fri" to DayOfWeek.FRIDAY, "sat" to DayOfWeek.SATURDAY, "sun" to DayOfWeek.SUNDAY,
    )

    fun resolveDue(expr: DateExpr?, today: LocalDate): Due {
        if (expr == null) return Due.None
        val by = expr.strictness == "by"
        val around = expr.strictness == "around"

        fun date(d: LocalDate?): Due = when {
            d == null -> Due.None
            by -> Due.By(d)
            else -> Due.On(d)
        }

        fun window(from: LocalDate, to: LocalDate): Due = if (by) Due.By(to) else Due.Window(from, to)

        when (expr.named) {
            "soon" -> return Due.Soon
            "someday" -> return Due.None
            "today", "tonight" -> return date(today)
            "tomorrow" -> return date(today.plusDays(1))
            "yesterday" -> return date(today.minusDays(1))
            "this_weekend" -> return when (today.dayOfWeek) {
                DayOfWeek.SATURDAY -> window(today, today.plusDays(1))
                DayOfWeek.SUNDAY -> window(today, today)
                else -> {
                    val sat = today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
                    window(sat, sat.plusDays(1))
                }
            }
            "next_weekend" -> {
                val sat = if (today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY) {
                    today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
                } else {
                    today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY)).plusDays(7)
                }
                return window(sat, sat.plusDays(1))
            }
            "this_week" -> return window(today, today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)))
            "next_week" -> {
                val mon = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                return window(mon, mon.plusDays(6))
            }
            "end_of_month" -> return date(YearMonth.from(today).atEndOfMonth())
        }

        val wd = expr.weekday?.let { WEEKDAYS[it] }
        if (wd != null) {
            val d = when (expr.which) {
                "this" -> today.with(TemporalAdjusters.nextOrSame(wd))
                // "next Friday": the Friday of next week (Monday to Sunday), not merely the next one to come.
                "next" -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(wd))
                "last" -> today.with(TemporalAdjusters.previous(wd))
                else -> today.with(TemporalAdjusters.next(wd))
            }
            return date(d)
        }

        if (expr.n != null && expr.unit != null) {
            val n = expr.n.toLong()
            val d = when (expr.unit) {
                "day" -> today.plusDays(n)
                "week" -> today.plusWeeks(n)
                "month" -> today.plusMonths(n)
                else -> return Due.None
            }
            if (around) {
                val slack = slack(expr.unit)
                return Due.Window(d.minusDays(slack), d.plusDays(slack))
            }
            return date(d)
        }

        val month = expr.month
        val day = expr.day
        if (month != null && month in 1..12) {
            if (day == null) {
                val ym = if (expr.year != null) YearMonth.of(expr.year, month) else nextMonthOccurrence(month, today)
                val from = if (today.isAfter(ym.atDay(1)) && YearMonth.from(today) == ym) today else ym.atDay(1)
                return window(from, ym.atEndOfMonth())
            }
            return date(dayOfYear(month, day, expr.year, today, future = true))
        }
        if (month == null && day != null && day in 1..31) {
            var ym = YearMonth.from(today)
            repeat(14) {
                if (day <= ym.lengthOfMonth() && !ym.atDay(day).isBefore(today)) return date(ym.atDay(day))
                ym = ym.plusMonths(1)
            }
        }
        return Due.None
    }

    /**
     * Card 45: the moment he asked to be reminded, in UTC milliseconds, or null when he said no time. The time is on the
     * day he said (the first day of a span such as "this weekend"; for "around", the day itself), in [zone], where the
     * note was made. A time with no day is the next such time after [saidAt]. A day that cannot be worked out
     * ("someday", 31 February) gives null.
     *
     * Never a time already past when he said it: a weekday moves on by weeks, a date to its next occurrence, anything
     * else to the next day with that time to come. A date in a year he named has no next occurrence: null.
     */
    fun remindAt(expr: DateExpr?, saidAt: Long, zone: ZoneId): Long? {
        val time = expr?.time?.takeIf { TIME.matches(it) }?.let(LocalTime::parse) ?: return null
        val said = Instant.ofEpochMilli(saidAt).atZone(zone).toLocalDateTime()
        val today = said.toLocalDate()
        val noDay = expr.named == null && expr.weekday == null && expr.n == null && expr.unit == null && expr.month == null && expr.day == null
        fun toCome(d: LocalDate) = d.atTime(time).isAfter(said)
        val nextDay = if (toCome(today)) today else today.plusDays(1)
        if (noDay) return at(nextDay, time, zone)
        // "Around" widens the span a to-do is shown in; the reminder itself is on the day he said.
        val exact = if (expr.strictness == "around") expr.copy(strictness = null) else expr
        fun dayFrom(from: LocalDate): LocalDate? = when (val due = resolveDue(exact, from)) {
            Due.None, Due.Soon -> null
            is Due.On -> due.date
            is Due.By -> due.date
            is Due.Window -> due.from
        }
        var day = dayFrom(today) ?: return null
        if (!toCome(day)) {
            day = when {
                expr.named != null -> nextDay
                expr.weekday != null -> generateSequence(day) { it.plusWeeks(1) }.first(::toCome)
                expr.n != null -> nextDay
                expr.year != null -> return null
                else -> dayFrom(today.plusDays(1)) ?: return null
            }
        }
        return at(day, time, zone)
    }

    private fun at(day: LocalDate, time: LocalTime, zone: ZoneId): Long {
        return day.atTime(time).atZone(zone).toInstant().toEpochMilli()
    }

    private val TIME = Regex("([01]\\d|2[0-3]):[0-5]\\d")

    /** The date a past thing happened: the most recent such date that is not in the future. Null if not a date. */
    fun resolveHappened(expr: DateExpr?, today: LocalDate): LocalDate? {
        if (expr == null) return null
        when (expr.named) {
            "today", "tonight" -> return today
            "yesterday" -> return today.minusDays(1)
            null -> {}
            else -> return null
        }
        val wd = expr.weekday?.let { WEEKDAYS[it] }
        if (wd != null) {
            return if (expr.which == "last") today.with(TemporalAdjusters.previous(wd)) else today.with(TemporalAdjusters.previousOrSame(wd))
        }
        if (expr.n != null && expr.unit != null) {
            val n = expr.n.toLong()
            return when (expr.unit) {
                "day" -> today.minusDays(n)
                "week" -> today.minusWeeks(n)
                "month" -> today.minusMonths(n)
                else -> null
            }
        }
        val month = expr.month
        val day = expr.day
        if (month != null && day != null && month in 1..12) {
            return dayOfYear(month, day, expr.year, today, future = false)
        }
        return null
    }

    /**
     * Whether what he said about time points at a time still to come on [today], the day he said it: a deadline, "next",
     * "in two weeks", a date ahead. A time still to come is never the day a thing happened. A weekday with nothing more
     * ("on Sunday") is not: it is the one gone by (card 56).
     */
    fun toCome(expr: DateExpr, today: LocalDate): Boolean {
        if (expr.strictness == "by" || expr.which == "next" || expr.named in NAMED_TO_COME) return true
        val said = expr.said.trim().lowercase()
        if (WORDS_TO_COME.containsMatchIn(said)) return true
        if (expr.n != null && expr.unit != null && (STARTS_WITH_IN.containsMatchIn(said) || "from now" in said)) return true
        if (expr.named == "this_weekend" && expr.which != "last" && today.dayOfWeek < DayOfWeek.SATURDAY) return true
        val month = expr.month
        val day = expr.day
        val year = expr.year
        if (month == null) return day == null && year != null && year > today.year
        if (month !in 1..12) return false
        if (day != null) return dayToCome(month, day, year, today)
        if (expr.weekday != null || expr.named != null || expr.which == "last") return false
        if (year != null) return year > today.year || (year == today.year && month > today.monthValue)
        if (month == today.monthValue) return false
        // A month alone is ahead only when the coming one is near and the one gone by is long ago.
        val next = nextMonthOccurrence(month, today)
        return ChronoUnit.DAYS.between(today, next.atDay(1)) <= MONTH_NEAR_DAYS &&
            ChronoUnit.DAYS.between(next.minusYears(1).atEndOfMonth(), today) > MONTH_LONG_AGO_DAYS
    }

    /**
     * Card 56: a month and day with no year is to come when the coming such date is nearer to [today] than the past one;
     * with a year, when that date is after [today]. False for a date that does not exist.
     */
    private fun dayToCome(month: Int, day: Int, year: Int?, today: LocalDate): Boolean {
        if (year != null) return dayOfYear(month, day, year, today, future = false)?.isAfter(today) == true
        val past = dayOfYear(month, day, null, today, future = false) ?: return false
        val next = dayOfYear(month, day, null, today.plusDays(1), future = true) ?: return false
        return ChronoUnit.DAYS.between(today, next) < ChronoUnit.DAYS.between(past, today)
    }

    private val NAMED_TO_COME = setOf("tomorrow", "next_weekend", "next_week", "end_of_month", "soon", "someday")
    private val WORDS_TO_COME = Regex("^(by|before|until|till|no later than|within|next|this coming|coming)\\b")
    private val STARTS_WITH_IN = Regex("^in\\b")
    private const val MONTH_NEAR_DAYS = 45L
    private const val MONTH_LONG_AGO_DAYS = 180L

    /** [resolveHappened] for a time said in a note: none for a time [toCome]. */
    fun resolveHappenedInNote(expr: DateExpr?, today: LocalDate): LocalDate? =
        if (expr != null && toCome(expr, today)) null else resolveHappened(expr, today)

    /**
     * Card 52: the day a past thing is put on, never one to come. As [resolveHappenedInNote], and for a loose time the first day
     * of what he said: "last week" is that week's Monday, "in March" the 1st, "about three days ago" the first day it
     * could be. Null when it is no past day ("ages ago", "next Friday").
     */
    fun resolveDay(expr: DateExpr, today: LocalDate): LocalDate? =
        if (toCome(expr, today)) null else (looseDay(expr, today) ?: resolveHappenedInNote(expr, today))?.takeUnless { it.isAfter(today) }

    /**
     * Card 56b: whether a past thing told with a time of day and no day ("at seven thirty", "this morning") is of the day
     * of its note, made at [noteAt] in [zone]. Not when a time is later than the note, nor when the words put it earlier.
     * So is a time of minutes or an hour or so ("five minutes ago"), where "ago" puts it on no other day.
     */
    fun sameDay(expr: DateExpr?, noteAt: Long, zone: ZoneId): Boolean {
        if (expr == null) return false
        if (listOf(expr.named, expr.weekday, expr.which, expr.n, expr.unit, expr.month, expr.day, expr.year).any { it != null }) return false
        val said = expr.said.lowercase()
        if (expr.time == null && SHORT_TIME.containsMatchIn(said) && !ANOTHER_DAY.containsMatchIn(said.replace(AGO, ""))) return true
        if (ANOTHER_DAY.containsMatchIn(said)) return false
        val time = expr.time ?: return said.trim().trimEnd('.', ',', '!') in OF_THE_DAY
        if (!TIME.matches(time)) return false
        return !LocalTime.parse(time).isAfter(Instant.ofEpochMilli(noteAt).atZone(zone).toLocalTime())
    }

    private val OF_THE_DAY = setOf("this morning", "this afternoon", "this evening", "earlier today", "today", "earlier", "just now")

    /** A time so short, before or after, that it is still the day of the note. */
    private val SHORT_TIME = Regex("\\b(seconds?|minutes?|moments?|(an|one|half an|a couple of|a few|two|three) hours?)\\b")
    private val AGO = Regex("\\bago\\b")

    /** Words that put a time on another day, or on no single one. */
    private val ANOTHER_DAY = Regex(
        "\\b(last|yesterday|ago|before|(week|weekend|month|year|monday|tuesday|wednesday|thursday|friday|saturday|sunday)s?|" +
            "january|february|march|april|may|june|july|august|september|october|november|december)\\b",
    )

    private fun looseDay(e: DateExpr, today: LocalDate): LocalDate? {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        when (e.named) {
            "this_week" -> return if (e.which == "last") monday.minusWeeks(1) else monday
            "this_weekend" -> {
                val saturday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))
                // Said during a weekend, "last weekend" is the one before.
                return if (e.which == "last" && today.dayOfWeek >= DayOfWeek.SATURDAY) saturday.minusWeeks(1) else saturday
            }
            null -> {}
            else -> return null
        }
        if (e.weekday != null) return null
        if (e.which != null && e.unit == "week") return if (e.which == "last") monday.minusWeeks(1) else monday
        if (e.which != null && e.unit == "month") return today.withDayOfMonth(1).minusMonths(if (e.which == "last") 1 else 0)
        if (e.n != null && e.unit != null) {
            return if (e.strictness == "around") resolveHappened(e, today)?.minusDays(slack(e.unit)) else null
        }
        val year = e.year
        if (year != null && year !in 1900..today.year) return null
        val month = e.month
        val day = e.day
        return when {
            month != null && month !in 1..12 -> null
            month != null && day == null -> LocalDate.of(year ?: if (month <= today.monthValue) today.year else today.year - 1, month, 1)
            month == null && day == null && year != null -> LocalDate.of(year, 1, 1)
            month == null && day != null && day in 1..31 ->
                generateSequence(YearMonth.from(today)) { it.minusMonths(1) }.first { day <= it.lengthOfMonth() && !it.atDay(day).isAfter(today) }.atDay(day)
            else -> null
        }
    }

    /** How many days "around" adds on each side. */
    private fun slack(unit: String) = when (unit) { "day" -> 1L; "week" -> 3L; else -> 7L }

    private fun nextMonthOccurrence(month: Int, today: LocalDate): YearMonth {
        val this_ = YearMonth.of(today.year, month)
        return if (this_.isBefore(YearMonth.from(today))) this_.plusYears(1) else this_
    }

    /** [future]: the next such date today or later; otherwise the latest such date today or earlier. Null if no such date exists. */
    private fun dayOfYear(month: Int, day: Int, year: Int?, today: LocalDate, future: Boolean): LocalDate? {
        fun make(y: Int): LocalDate? = if (day in 1..YearMonth.of(y, month).lengthOfMonth()) LocalDate.of(y, month, day) else null
        if (year != null) return make(year)
        if (future) {
            for (y in today.year..today.year + 8) {
                val d = make(y) ?: continue
                if (!d.isBefore(today)) return d
            }
        } else {
            for (y in today.year downTo today.year - 8) {
                val d = make(y) ?: continue
                if (!d.isAfter(today)) return d
            }
        }
        return null
    }
}
