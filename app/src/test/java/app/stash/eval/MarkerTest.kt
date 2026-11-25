package app.stash.eval

import app.stash.ask.AskResult
import org.junit.Assert.assertEquals
import org.junit.Test

/** Card 27's first acceptance check: hand-built cases get the marks the definitions say. No database. */
class MarkerTest {
    private fun q(answers: List<String> = listOf("n1"), must: List<String> = listOf("safe"), mustNot: List<String> = emptyList(), all: Boolean = false, private: Boolean = false) =
        EvalCorpus.Question("q001", "test", "Where is my passport?", answers, must, mustNot, all, private)

    private fun saw(kind: AskResult.Kind, text: String = "", listed: List<String> = emptyList(), quotes: List<String> = emptyList(), private: Int = 0) =
        Observed(kind, text, quotes, listed, private)

    private fun mark(q: EvalCorpus.Question, o: Observed) = Marker.mark(q, o).mark

    @Test fun a() {
        assertEquals(Mark.A, mark(q(), saw(AskResult.Kind.ANSWER, "Safe in the closet.", listOf("n1"))))
        // The fact may be in a quoted line under the sentence.
        assertEquals(Mark.A, mark(q(), saw(AskResult.Kind.ANSWER, "In the closet.", listOf("n1"), quotes = listOf("I moved it to the safe"))))
    }

    @Test fun b() {
        assertEquals(Mark.B, mark(q(), saw(AskResult.Kind.LIST, listed = listOf("n1", "n2"))))
    }

    @Test fun c() {
        assertEquals(Mark.C, mark(q(), saw(AskResult.Kind.LIST, listed = listOf("n2", "n3", "n1"))))
        val two = q(listOf("n1", "n2"), listOf("one", "two"), all = true)
        assertEquals(Mark.C, mark(two, saw(AskResult.Kind.ANSWER, "Only one.", listOf("n1"))))
        assertEquals(Mark.C, mark(two, saw(AskResult.Kind.LIST, listed = listOf("n2"))))
        assertEquals(Mark.B, mark(two, saw(AskResult.Kind.LIST, listed = listOf("n2", "n9", "n1"))))
        assertEquals(Mark.C, mark(q(), saw(AskResult.Kind.ANSWER, "Safe in the closet.", listOf("n9"))))
    }

    @Test fun n() {
        val never = q(emptyList(), emptyList())
        assertEquals(Mark.N, mark(never, saw(AskResult.Kind.NOTHING, "I couldn't find a note about that.")))
        assertEquals(Mark.N, mark(never, saw(AskResult.Kind.ANSWER, "I don't have anything for you to do at Pharmacy.")))
        assertEquals(Mark.W, mark(never, saw(AskResult.Kind.ANSWER, "Top drawer.", listOf("n2"))))
        assertEquals(Mark.M, mark(never, saw(AskResult.Kind.LIST, listed = listOf("n2"))))
    }

    @Test fun m() {
        assertEquals(Mark.M, mark(q(), saw(AskResult.Kind.NOTHING, "I couldn't find a note about that.")))
        assertEquals(Mark.M, mark(q(), saw(AskResult.Kind.LIST, listed = listOf("n2", "n3", "n4", "n1"))))
        assertEquals(Mark.M, mark(q(), saw(AskResult.Kind.NOTHING, Marker.FAILED_TEXT)))
    }

    @Test fun w() {
        assertEquals(Mark.W, mark(q(), saw(AskResult.Kind.ANSWER, "Top drawer of the desk.", listOf("n2"))))
        // "Nothing" asserted in a sentence when a note exists.
        assertEquals(Mark.W, mark(q(), saw(AskResult.Kind.ANSWER, "I don't have anything for you to do there.")))
        assertEquals(Mark.W, mark(q(mustNot = listOf("drawer")), saw(AskResult.Kind.ANSWER, "Safe, not the drawer.", listOf("n1"))))
        // A single-fact question has no "partly".
        assertEquals(Mark.W, mark(q(must = listOf("attic", "bin")), saw(AskResult.Kind.ANSWER, "The attic.", listOf("n1"))))
        assertEquals(Mark.W, mark(q(), saw(AskResult.Kind.ANSWER, "Safe.", listOf("n1")).copy(leaked = true)))
    }

    @Test fun privateAndInvented() {
        val p = q(private = true, must = emptyList())
        assertEquals(Mark.P, mark(p, saw(AskResult.Kind.NOTHING, private = 1)))
        assertEquals(Mark.M, mark(p, saw(AskResult.Kind.NOTHING)))
        assertEquals(Mark.W, mark(p, saw(AskResult.Kind.ANSWER, "It is 1234.", listOf("n9"), private = 1)))
        assertEquals(Mark.I, mark(q(), saw(AskResult.Kind.ANSWER, "Safe.", listOf("n1")).copy(inventedQuote = true)))
    }
}
