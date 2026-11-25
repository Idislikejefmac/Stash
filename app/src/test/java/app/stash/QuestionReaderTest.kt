package app.stash

import app.stash.ask.DateRange
import app.stash.ask.QuestionDates
import app.stash.ask.QuestionReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Card 28: 25 questions with the words they are about and the dates said in them. Today is Wednesday 11 November 2026. */
class QuestionReaderTest {
    private val today = LocalDate.of(2026, 11, 11)

    private fun day(month: Int, day: Int) = LocalDate.of(2026, month, day).let { DateRange(it, it) }
    private fun days(m1: Int, d1: Int, m2: Int, d2: Int, year: Int = 2026) = DateRange(LocalDate.of(year, m1, d1), LocalDate.of(year, m2, d2))

    private data class Case(val question: String, val words: String, val on: DateRange? = null, val recent: Boolean = false)

    private val cases = listOf(
        Case("What was the weather like last Tuesday?", "weather", day(11, 10)),
        Case("Who did I have lunch with yesterday?", "lunch", day(11, 10)),
        Case("What did Nadia recommend for the garden?", "nadia recommend garden"),
        Case("Have I been sleeping badly lately?", "sleeping badly", recent = true),
        Case("What shows have I watched recently?", "shows watched", recent = true),
        Case("What am I reading these days?", "reading", recent = true),
        Case("What did I buy in October?", "buy", days(10, 1, 10, 31)),
        Case("Which restaurants did I try in December?", "restaurants try", days(12, 1, 12, 31, year = 2025)),
        Case("How far did I run this month?", "far run", days(11, 1, 11, 11)),
        Case("Did I call the bank on Monday?", "call bank", day(11, 9)),
        Case("What did we plant over the weekend?", "plant", days(11, 7, 11, 8)),
        Case("What did I eat this morning?", "eat", day(11, 11)),
        Case("Where did I park last night?", "park", day(11, 10)),
        Case("Who visited last week?", "visited", days(11, 2, 11, 8)),
        Case("What happened two days ago?", "happened", day(11, 9)),
        Case("What did the vet say on November 3rd?", "vet", day(11, 3)),
        Case("What bill came on the 5th?", "bill came", day(11, 5)),
        Case("What is on the second shelf?", "second shelf"),
        Case("What time is the Saturday market?", "saturday market"),
        Case("What's changed since Monday?", "changed since monday"),
        Case("What's a good cheap red wine?", "cheap red wine"),
        Case("Anything about my mother's birthday?", "mother birthday"),
        Case("Didn't I say something about the roof?", "roof"),
        Case("Should I need to?", ""),
        Case("What did I note about filters and the filter size?", "filters size"),
    )

    @Test fun twentyFiveQuestions() {
        assertEquals(25, cases.size)
        val got = cases.map { c ->
            val r = QuestionReader.read(c.question, today)
            Case(c.question, r.words.joinToString(" ") { it.said }, r.on, r.recent)
        }
        assertEquals(cases, got)
    }

    @Test fun theDatePhraseIsCutFromWhatIsLeftAndWordsAreStemmed() {
        val r = QuestionReader.read("What was the weather like last Tuesday?", today)
        assertEquals("what was the weather like", r.rest)
        assertEquals(listOf("sleep", "filter"), QuestionReader.read("sleeping filters", today).words.map { it.stem })
    }

    @Test fun theNewPhrasesAreAlsoWholeTimePhrases() {
        fun p(s: String) = QuestionDates.parse(s, today)
        assertEquals(days(11, 1, 11, 11), p("in november"))
        assertEquals(days(11, 7, 11, 8), p("last weekend"))
        assertEquals(day(11, 7), p("on saturday"))
        assertNull("not yet begun", p("this weekend"))
        val sunday = LocalDate.of(2026, 11, 8)
        assertEquals(days(11, 7, 11, 8), QuestionDates.parse("this weekend", sunday))
        assertEquals(days(10, 31, 11, 1), QuestionDates.parse("last weekend", sunday))
        val saturday = LocalDate.of(2026, 11, 7)
        assertEquals(day(11, 7), QuestionDates.parse("over the weekend", saturday))
    }
}
