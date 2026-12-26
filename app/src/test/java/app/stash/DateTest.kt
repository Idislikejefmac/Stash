package app.stash

import app.stash.domain.DateExpr
import app.stash.domain.DatePhrases
import app.stash.domain.DateResolver
import app.stash.domain.Due
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DateResolverTest {
    private val wed = LocalDate.of(2026, 11, 11) // a Wednesday
    private val sat = LocalDate.of(2026, 11, 14)
    private val sun = LocalDate.of(2026, 11, 15)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private fun due(e: DateExpr?, today: LocalDate = wed) = DateResolver.resolveDue(e, today)
    private fun named(n: String, s: String? = null) = DateExpr(n, named = n, strictness = s)

    @Test fun theDayOfAPastThingIsTheFirstOfALooseSpanAndNeverToCome() {
        fun day(e: DateExpr, today: LocalDate = wed) = DateResolver.resolveDay(e, today)
        assertEquals(wed, day(named("today"))); assertEquals(d(2026, 11, 10), day(named("yesterday")))
        assertEquals(d(2026, 11, 9), day(DateExpr("on Monday", weekday = "mon")))
        assertEquals(d(2026, 11, 8), day(DateExpr("three days ago", n = 3, unit = "day")))
        assertEquals(d(2026, 11, 7), day(DateExpr("about three days ago", n = 3, unit = "day", strictness = "around")))
        assertEquals("Monday of last week", d(2026, 11, 2), day(DateExpr("last week", which = "last", unit = "week")))
        assertEquals(d(2026, 11, 2), day(DateExpr("last week", which = "last", n = 1, unit = "week")))
        assertEquals(d(2026, 11, 9), day(named("this_week"))); assertEquals(d(2026, 11, 9), day(named("this_week"), sun))
        assertEquals(d(2026, 10, 1), day(DateExpr("last month", which = "last", unit = "month")))
        // On a weekday "this weekend" is the coming one.
        assertNull(day(named("this_weekend"))); assertEquals(sat, day(named("this_weekend"), sun))
        assertEquals(d(2026, 11, 7), day(DateExpr("last weekend", named = "this_weekend", which = "last"), sun))
        assertEquals(d(2026, 11, 7), day(DateExpr("last weekend", named = "this_weekend", which = "last")))
        assertEquals(d(2026, 3, 1), day(DateExpr("in March", month = 3))); assertEquals(d(2025, 12, 1), day(DateExpr("in December", month = 12), d(2026, 6, 15)))
        assertEquals(d(2024, 12, 1), day(DateExpr("in December 2024", month = 12, year = 2024))); assertEquals(d(2019, 1, 1), day(DateExpr("in 2019", year = 2019)))
        assertEquals(d(2026, 11, 3), day(DateExpr("on the 3rd", day = 3))); assertEquals(d(2026, 10, 14), day(DateExpr("on the 14th", day = 14)))
        assertEquals("not every month has one", d(2026, 1, 31), day(DateExpr("the 31st", day = 31), d(2026, 3, 5)))
        for (no in listOf(
            DateExpr("ages ago"), named("tomorrow"), named("soon"), named("next_week"), DateExpr("next Friday", weekday = "fri", which = "next"),
            DateExpr("in 2030", year = 2030), DateExpr("5 May 2030", month = 5, day = 5, year = 2030), DateExpr("x", month = 13), DateExpr("x", day = 45),
            DateExpr("x", year = Int.MAX_VALUE),
        )) assertEquals(no.toString(), null, day(no))
        // Card 56: a month and day, with and without a year.
        for ((today, e, want) in monthAndDayInNotes) assertEquals("$today ${e.said}", want, day(e, today))
    }

    /** Card 56's table: the day the note was made, what he said, and the day the note gets. */
    private val monthAndDayInNotes: List<Triple<LocalDate, DateExpr, LocalDate?>> by lazy {
        fun md(said: String, month: Int, day: Int, year: Int? = null) = DateExpr(said, month = month, day = day, year = year)
        listOf(
            Triple(wed, md("November 9", 11, 9), d(2026, 11, 9)),
            Triple(wed, md("November 11", 11, 11), wed),
            Triple(wed, md("November 13", 11, 13), null),
            Triple(wed, md("January 5", 1, 5), null),
            Triple(wed, md("June 1", 6, 1), d(2026, 6, 1)),
            Triple(d(2026, 12, 28), md("January 3", 1, 3), null),
            Triple(d(2027, 1, 3), md("December 28", 12, 28), d(2026, 12, 28)),
            Triple(d(2027, 1, 1), md("December 31", 12, 31), d(2026, 12, 31)),
            Triple(d(2026, 6, 15), md("December 14", 12, 14), null),
            Triple(d(2026, 6, 15), md("December 16", 12, 16), d(2025, 12, 16)),
            Triple(wed, md("June 1 2020", 6, 1, 2020), d(2020, 6, 1)),
            Triple(wed, md("5 May 2030", 5, 5, 2030), null),
            Triple(wed, md("February 29", 2, 29), null),
            Triple(wed, md("February 30", 2, 30), null),
        )
    }

    @Test fun aMonthAndDayInANoteGivesNoDateWhenTheComingOneIsNearer() {
        for ((today, e, want) in monthAndDayInNotes) assertEquals("$today ${e.said}", want, DateResolver.resolveHappenedInNote(e, today))
        // Everything else is as for a question.
        assertNull(DateResolver.resolveHappenedInNote(null, wed))
        for (e in listOf(named("yesterday"), DateExpr("Saturday", weekday = "sat"), DateExpr("3 days ago", n = 3, unit = "day")))
            assertEquals(e.said, DateResolver.resolveHappened(e, wed), DateResolver.resolveHappenedInNote(e, wed))
    }

    @Test fun aTimeStillToComeIsToldFromWhatHeSaid() {
        val nov = wed
        val dec = d(2026, 12, 18)
        fun t(said: String, today: LocalDate = nov, e: DateExpr = DateExpr(said)) = Triple(e.copy(said = said), today, said)
        fun x(said: String, today: LocalDate = nov, make: (DateExpr) -> DateExpr) = t(said, today, make(DateExpr(said)))
        val yes = listOf(
            // 1 to 3: a deadline, "next", a named time ahead.
            x("Saturday") { it.copy(weekday = "sat", strictness = "by") },
            x("Friday") { it.copy(weekday = "fri", which = "next") },
            x("a") { it.copy(named = "tomorrow") }, x("b") { it.copy(named = "next_weekend") }, x("c") { it.copy(named = "next_week") },
            x("d") { it.copy(named = "end_of_month") }, x("e") { it.copy(named = "soon") }, x("f") { it.copy(named = "someday") },
            // 4: the words it starts with.
            t("by Friday"), t("Before the party"), t("until May"), t("till then"), t("no later than noon"), t("within a week"),
            t("next spring"), t(" This coming Monday "), t("coming weeks"),
            // 5: a count ahead.
            x("in two weeks") { it.copy(n = 2, unit = "week") }, x("a week from now") { it.copy(n = 1, unit = "week") },
            // 6: this weekend, told on a weekday.
            x("this weekend") { it.copy(named = "this_weekend") },
            // 7: a month and day ahead.
            x("November 13") { it.copy(month = 11, day = 13) }, x("5 May 2030") { it.copy(month = 5, day = 5, year = 2030) },
            // 8: a month alone, near ahead and long gone.
            x("sometime in January", dec) { it.copy(month = 1) }, x("in December") { it.copy(month = 12) },
            x("in December 2026") { it.copy(month = 12, year = 2026) },
            x("in March 2027") { it.copy(month = 3, year = 2027) },
            // 9: a year ahead.
            x("in 2030") { it.copy(year = 2030) },
        )
        val no = listOf(
            x("Saturday") { it.copy(weekday = "sat", strictness = "on") },
            x("last Friday") { it.copy(weekday = "fri", which = "last") },
            x("a") { it.copy(named = "today") }, x("b") { it.copy(named = "yesterday") }, x("c") { it.copy(named = "this_week") },
            t("byron's day"), t("nearby"), t("beforehand"), t("the next day"), t("ages ago"),
            x("two weeks ago") { it.copy(n = 2, unit = "week") }, x("inside two weeks") { it.copy(n = 2, unit = "week") },
            t("in a bit"),
            x("this weekend", sat) { it.copy(named = "this_weekend") }, x("this weekend", sun) { it.copy(named = "this_weekend") },
            x("last weekend") { it.copy(named = "this_weekend", which = "last") },
            x("November 9") { it.copy(month = 11, day = 9) }, x("June 1") { it.copy(month = 6, day = 1) },
            x("5 May 2020") { it.copy(month = 5, day = 5, year = 2020) }, x("February 30 2030") { it.copy(month = 2, day = 30, year = 2030) },
            x("in March") { it.copy(month = 3) }, x("in November") { it.copy(month = 11) },
            x("in January") { it.copy(month = 1) }, x("in November 2026") { it.copy(month = 11, year = 2026) },
            x("in June", dec) { it.copy(month = 6) }, x("in January", dec) { it.copy(month = 1, which = "last") },
            x("a Monday in January", dec) { it.copy(month = 1, weekday = "mon") }, x("x") { it.copy(month = 13, year = 2030) },
            x("in 2019") { it.copy(year = 2019) }, x("in 2026") { it.copy(year = 2026) },
            x("on the 14th") { it.copy(day = 14) }, x("Sunday") { it.copy(weekday = "sun") },
        )
        for ((e, today, said) in yes) assertEquals("$today $said $e", true, DateResolver.toCome(e, today))
        for ((e, today, said) in no) assertEquals("$today $said $e", false, DateResolver.toCome(e, today))
    }

    @Test fun aTimeWithNoDayIsOfTheNotesDay() {
        val zone = java.time.ZoneId.of("America/Phoenix")
        val nine = wed.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        fun same(e: DateExpr?) = DateResolver.sameDay(e, nine, zone)
        // Card 56b's rows.
        assertEquals(true, same(DateExpr("at seven thirty", time = "07:30")))
        assertEquals("not later than the note", true, same(DateExpr("at nine", time = "09:00")))
        assertEquals("later than the note", false, same(DateExpr("at seven thirty", time = "19:30")))
        assertEquals(false, DateResolver.sameDay(DateExpr("at seven thirty", time = "07:30"), wed.atTime(6, 0).atZone(zone).toInstant().toEpochMilli(), zone))
        assertEquals(false, same(DateExpr("at eleven last night", time = "23:00")))
        assertEquals(false, same(DateExpr("ages ago")))
        assertEquals(false, same(null))
        assertEquals(false, same(DateExpr("at seven", time = "7:00")))
        // Each word that puts it on another day, though the time alone would do.
        for (w in listOf(
            "last", "yesterday", "ago", "before", "earlier this week", "week", "month", "year", "weekend",
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday", "Mondays",
            "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
        )) assertEquals(w, false, same(DateExpr("at seven $w", time = "07:00")))
        assertEquals("a whole word only", true, same(DateExpr("at seven, everlasting", time = "07:00")))
        // With no time, only these words.
        for (s in listOf("this morning", "This Morning.", "this afternoon", "this evening", "earlier today", "today", "earlier", "just now"))
            assertEquals(s, true, same(DateExpr(s)))
        for (s in listOf("tonight", "in the morning", "at night", "a while back", "earlier this week")) assertEquals(s, false, same(DateExpr(s)))
        // Minutes or an hour or so, before or after.
        for (s in listOf("about five minutes ago", "in a few minutes", "an hour ago", "a second ago", "a moment ago", "half an hour ago", "a couple of hours ago"))
            assertEquals(s, true, same(DateExpr(s)))
        for (s in listOf("five minutes ago last Tuesday", "ages ago", "two weeks ago", "hours ago", "a few minutes before Monday"))
            assertEquals(s, false, same(DateExpr(s)))
        // Any day part, and it is not this rule's business.
        for (e in listOf(
            DateExpr("x", named = "today"), DateExpr("x", weekday = "mon"), DateExpr("x", which = "this"), DateExpr("x", n = 1),
            DateExpr("x", unit = "day"), DateExpr("x", month = 11), DateExpr("x", day = 11), DateExpr("x", year = 2026),
        )) assertEquals(e.toString(), false, same(e.copy(time = "07:00")))
    }

    @Test fun nothingSaidIsNone() {
        assertEquals(Due.None, due(null))
        assertEquals(Due.None, due(DateExpr("sometime-ish")))
        assertEquals(Due.None, due(named("someday")))
    }

    @Test fun soon() = assertEquals(Due.Soon, due(named("soon")))

    @Test fun everyNamedValueFromAWednesday() {
        assertEquals(Due.On(wed), due(named("today")))
        assertEquals(Due.On(wed), due(named("tonight")))
        assertEquals(Due.On(d(2026, 11, 12)), due(named("tomorrow")))
        assertEquals(Due.On(d(2026, 11, 10)), due(named("yesterday")))
        assertEquals(Due.Window(sat, sun), due(named("this_weekend")))
        assertEquals(Due.Window(d(2026, 11, 21), d(2026, 11, 22)), due(named("next_weekend")))
        assertEquals(Due.Window(wed, sun), due(named("this_week")))
        assertEquals(Due.Window(d(2026, 11, 16), d(2026, 11, 22)), due(named("next_week")))
        assertEquals(Due.On(d(2026, 11, 30)), due(named("end_of_month")))
    }

    @Test fun thisWeekendOnASaturdayIsTodayAndTomorrow() {
        assertEquals(Due.Window(sat, sun), due(named("this_weekend"), sat))
        assertEquals(Due.Window(d(2026, 11, 21), d(2026, 11, 22)), due(named("next_weekend"), sat))
    }

    @Test fun thisWeekendOnASundayIsToday() {
        assertEquals(Due.Window(sun, sun), due(named("this_weekend"), sun))
        assertEquals(Due.Window(d(2026, 11, 21), d(2026, 11, 22)), due(named("next_weekend"), sun))
    }

    @Test fun endOfMonthOnTheLastDayIsToday() {
        assertEquals(Due.On(d(2026, 11, 30)), due(named("end_of_month"), d(2026, 11, 30)))
        assertEquals(Due.On(d(2028, 2, 29)), due(named("end_of_month"), d(2028, 2, 3)))
    }

    @Test fun weekdaysAcrossAWeekBoundary() {
        fun wd(day: String, which: String? = null, today: LocalDate = wed) = due(DateExpr(day, weekday = day, which = which), today)
        assertEquals(Due.On(d(2026, 11, 13)), wd("fri"))
        assertEquals(Due.On(d(2026, 11, 16)), wd("mon")) // across the weekend
        assertEquals(Due.On(d(2026, 11, 18)), wd("wed")) // today does not count unless "this"
        assertEquals(Due.On(wed), wd("wed", "this"))
        assertEquals(Due.On(d(2026, 11, 13)), wd("fri", "this"))
        assertEquals(Due.On(d(2026, 11, 16)), wd("mon", "this")) // "this Monday" said on Wednesday: the coming one
        assertEquals(Due.On(d(2026, 11, 20)), wd("fri", "next")) // Friday of next week
        assertEquals(Due.On(d(2026, 11, 16)), wd("mon", "next"))
        assertEquals(Due.On(d(2026, 11, 6)), wd("fri", "last"))
        assertEquals(Due.On(d(2026, 11, 16)), wd("mon", today = sat))
        assertEquals(Due.On(d(2026, 11, 21)), wd("sat", today = sat))
        assertEquals(Due.On(d(2026, 11, 16)), wd("mon", today = sun))
    }

    @Test fun strictnessByTurnsADateIntoBy() {
        assertEquals(Due.By(d(2026, 11, 13)), due(DateExpr("by Friday", weekday = "fri", strictness = "by")))
        assertEquals(Due.By(d(2026, 11, 12)), due(named("tomorrow", "by")))
        assertEquals(Due.By(sun), due(named("this_weekend", "by")))
        assertEquals(Due.By(d(2026, 11, 30)), due(named("end_of_month", "by")))
        assertEquals(Due.Soon, due(named("soon", "by")))
    }

    @Test fun nAndUnitCountFromToday() {
        assertEquals(Due.On(d(2026, 11, 14)), due(DateExpr("in 3 days", n = 3, unit = "day")))
        assertEquals(Due.On(d(2026, 11, 25)), due(DateExpr("in 2 weeks", n = 2, unit = "week")))
        assertEquals(Due.On(d(2027, 1, 11)), due(DateExpr("in 2 months", n = 2, unit = "month")))
        assertEquals(Due.Window(d(2026, 11, 22), d(2026, 11, 28)), due(DateExpr("around 2 weeks", n = 2, unit = "week", strictness = "around")))
        assertEquals(Due.None, due(DateExpr("in 2 fortnights", n = 2, unit = "fortnight")))
    }

    @Test fun monthAndDayWithNoYearIsTheNextSuchDate() {
        assertEquals(Due.On(d(2027, 1, 5)), due(DateExpr("January 5th", month = 1, day = 5)))
        assertEquals(Due.On(d(2026, 12, 25)), due(DateExpr("Christmas", month = 12, day = 25)))
        assertEquals(Due.On(wed), due(DateExpr("today", month = 11, day = 11)))
        assertEquals(Due.On(d(2027, 11, 5)), due(DateExpr("Nov 5", month = 11, day = 5)))
        assertEquals(Due.On(d(2028, 2, 29)), due(DateExpr("Feb 29", month = 2, day = 29)))
        assertEquals(Due.None, due(DateExpr("Feb 30", month = 2, day = 30)))
        assertEquals(Due.By(d(2027, 1, 5)), due(DateExpr("by Jan 5", month = 1, day = 5, strictness = "by")))
        assertEquals(Due.On(d(2026, 3, 1)), due(DateExpr("Mar 1 2026", month = 3, day = 1, year = 2026)))
    }

    @Test fun dayOfMonthAloneIsTheNextSuchDay() {
        assertEquals(Due.By(d(2026, 11, 15)), due(DateExpr("by the 15th", day = 15, strictness = "by")))
        assertEquals(Due.On(d(2026, 12, 5)), due(DateExpr("the 5th", day = 5)))
        assertEquals(Due.On(d(2026, 11, 11)), due(DateExpr("the 11th", day = 11)))
        assertEquals(Due.On(d(2026, 12, 31)), due(DateExpr("the 31st", day = 31), d(2026, 12, 1)))
        assertEquals(Due.On(d(2026, 12, 31)), due(DateExpr("the 31st", day = 31))) // November has no 31st
    }

    @Test fun monthAloneIsAWindow() {
        assertEquals(Due.Window(d(2026, 12, 1), d(2026, 12, 31)), due(DateExpr("in December", month = 12)))
        assertEquals(Due.Window(wed, d(2026, 11, 30)), due(DateExpr("in November", month = 11)))
        assertEquals(Due.Window(d(2027, 3, 1), d(2027, 3, 31)), due(DateExpr("in March", month = 3)))
    }

    // ---- when something happened ----

    private fun happened(e: DateExpr?, today: LocalDate = wed) = DateResolver.resolveHappened(e, today)

    @Test fun happenedFromWords() {
        assertEquals(d(2026, 11, 10), happened(DateExpr("yesterday", named = "yesterday")))
        assertEquals(wed, happened(DateExpr("today", named = "today")))
        assertNull(happened(DateExpr("soon", named = "soon")))
        assertNull(happened(null))
        assertNull(happened(DateExpr("a while")))
    }

    @Test fun happenedOnAWeekdayIsTheMostRecentOneNotInTheFuture() {
        assertEquals(d(2026, 11, 10), happened(DateExpr("Tuesday", weekday = "tue")))
        assertEquals(wed, happened(DateExpr("Wednesday", weekday = "wed")))
        assertEquals(d(2026, 11, 4), happened(DateExpr("last Wednesday", weekday = "wed", which = "last")))
        assertEquals(d(2026, 11, 9), happened(DateExpr("Monday", weekday = "mon")))
        assertEquals(d(2026, 11, 7), happened(DateExpr("Saturday", weekday = "sat"))) // across the week boundary
    }

    @Test fun happenedOnAMonthAndDayIsTheMostRecentPastOne() {
        assertEquals(d(2026, 1, 5), happened(DateExpr("January fifth", month = 1, day = 5)))
        assertEquals(d(2025, 12, 25), happened(DateExpr("Christmas", month = 12, day = 25)))
        assertEquals(wed, happened(DateExpr("today", month = 11, day = 11)))
        assertEquals(d(2025, 11, 12), happened(DateExpr("Nov 12", month = 11, day = 12)))
        assertEquals(d(2024, 2, 29), happened(DateExpr("Feb 29", month = 2, day = 29)))
        assertEquals(d(2020, 6, 1), happened(DateExpr("June 1 2020", month = 6, day = 1, year = 2020)))
        assertNull(happened(DateExpr("Feb 30", month = 2, day = 30)))
    }

    @Test fun happenedNAgo() {
        assertEquals(d(2026, 11, 8), happened(DateExpr("3 days ago", n = 3, unit = "day")))
        assertEquals(d(2026, 11, 4), happened(DateExpr("a week ago", n = 1, unit = "week")))
        assertEquals(d(2026, 9, 11), happened(DateExpr("2 months ago", n = 2, unit = "month")))
    }
}

class DatePhrasesTest {
    private fun due(s: String) = DatePhrases.findDue(s)?.expr

    @Test fun dueNamedPhrases() {
        assertEquals("soon", due("clean out the car soon")?.named)
        assertEquals("soon", due("do it one of these days")?.named)
        assertEquals("tomorrow", due("call the dentist tomorrow")?.named)
        assertEquals("tonight", due("take out the trash tonight")?.named)
        assertEquals("this_weekend", due("mow the lawn this weekend")?.named)
        assertEquals("this_weekend", due("mow the lawn on the weekend")?.named)
        assertEquals("next_weekend", due("go next weekend")?.named)
        assertEquals("next_week", due("send it next week")?.named)
        assertEquals("this_week", due("finish this week")?.named)
        assertEquals("end_of_month", due("pay it at the end of the month")?.named)
        assertEquals("by", due("pay it by the end of the month")?.strictness)
    }

    @Test fun dueWeekdaysAndCounts() {
        val fri = due("pay the bill by Friday")!!
        assertEquals("fri", fri.weekday); assertEquals("by", fri.strictness); assertEquals("by Friday", fri.said)
        assertEquals("by", due("finish before Monday")!!.strictness)
        assertEquals("on", due("dentist on Tuesday")!!.strictness)
        assertEquals("this", due("do it this Saturday")!!.which)
        assertEquals("next", due("do it next Sunday")!!.which)
        val n = due("renew in two weeks")!!
        assertEquals(2, n.n); assertEquals("week", n.unit); assertEquals("around", n.strictness)
        assertEquals(3, due("renew in 3 days")!!.n)
        val day = due("pay by the 15th")!!
        assertEquals(15, day.day); assertEquals("by", day.strictness)
        assertEquals(5, due("pay by the fifth")!!.day)
    }

    @Test fun dueIgnoresWhatIsNotADate() {
        assertNull(due("buy one the next time I go to Ross"))
        assertNull(due("pick up the kids by 5"))
        assertNull(due("clean the garage"))
        assertNull(DatePhrases.findDue(""))
    }

    @Test fun earliestPhraseWins() {
        val f = DatePhrases.findDue("call mom tomorrow and pay on Friday")!!
        assertEquals("tomorrow", f.expr.named)
    }

    @Test fun whenPhrases() {
        assertEquals(1, DatePhrases.parseWhen("January fifth").month)
        assertEquals(5, DatePhrases.parseWhen("January fifth").day)
        assertEquals("January fifth", DatePhrases.parseWhen("January fifth").said)
        assertEquals(5, DatePhrases.parseWhen("January 5th").day)
        assertEquals(25, DatePhrases.parseWhen("December twenty fifth").day)
        assertEquals(2024, DatePhrases.parseWhen("March 3 2024").year)
        assertEquals("tue", DatePhrases.parseWhen("Tuesday").weekday)
        assertEquals("tue", DatePhrases.parseWhen("last Tuesday").weekday)
        assertEquals("last", DatePhrases.parseWhen("last Tuesday").which)
        assertEquals("yesterday", DatePhrases.parseWhen("yesterday").named)
        assertEquals(3, DatePhrases.parseWhen("three days ago").n)
        val unknown = DatePhrases.parseWhen("a while back")
        assertEquals("a while back", unknown.said)
        assertNull(unknown.named); assertNull(unknown.month)
    }

    @Test fun findWhenInASentence() {
        assertEquals("today", DatePhrases.findWhen("I changed the filter today")?.expr?.named)
        assertEquals("yesterday", DatePhrases.findWhen("I mowed yesterday")?.expr?.named)
        assertEquals("yesterday", DatePhrases.findWhen("I mowed last night")?.expr?.named)
        assertNull(DatePhrases.findWhen("Sunday school was fun"))
        assertEquals("tue", DatePhrases.findWhen("I painted on Tuesday")?.expr?.weekday)
    }

    @Test fun dayNumbers() {
        assertEquals(1, DatePhrases.parseDayNum("first"))
        assertEquals(22, DatePhrases.parseDayNum("twenty-second"))
        assertEquals(31, DatePhrases.parseDayNum("31st"))
        assertNull(DatePhrases.parseDayNum("32nd"))
        assertNull(DatePhrases.parseDayNum("banana"))
    }
}
