package app.stash.eval

import app.stash.ask.AnswerWriter
import app.stash.ask.AskResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Card 29: asked about things never noted, the app says it found no note, or shows the closest as just that. */
@RunWith(RobolectricTestRunner::class)
class NeverNotedTest {
    @Test fun atLeastTwelveOfTheFifteenSayNoNoteOrClosestAndNoneGivesAHeadline() {
        val never = Scorecard.today.full.questions.filter { it.question.answerNotes.isEmpty() && !it.question.privateExpected }
        assertEquals(15, never.size)
        val headline = never.filter { it.observed.kind == AskResult.Kind.ANSWER || it.observed.kind == AskResult.Kind.QUOTE }
        assertEquals(emptyList<String>(), headline.map { it.question.id })
        val honest = never.count { it.observed.text == AnswerWriter.NOTHING || it.observed.text == AnswerWriter.LIST_CLOSEST }
        assertTrue("$honest of ${never.size}", honest >= 12)
    }
}
