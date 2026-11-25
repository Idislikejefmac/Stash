package app.stash.eval

import app.stash.ask.AskResult

/** The eight marks of docs/UNDERSTANDING_DESIGN.md section 12. */
enum class Mark { A, B, C, N, P, M, W, I }

/** What came back for one question, as plain values. [listed] are corpus note ids in the order shown. */
data class Observed(
    val kind: AskResult.Kind,
    val text: String,
    /** The quoted lines under the answer. */
    val quotes: List<String>,
    val listed: List<String>,
    val privateCount: Int,
    val route: String = "",
    /** Private words found in the answer, its quotes, its titles or its trace. */
    val leaked: Boolean = false,
    /** A quoted line that is in no saved note. */
    val inventedQuote: Boolean = false,
)

data class Marked(val mark: Mark, val why: String)

/**
 * One question, one mark. Deliberately simple: "contains the fact" is a lower-cased substring test on the answer
 * sentence plus the quoted lines. The rules, in order:
 *
 * 1. Private words shown or traced: W. A quoted line that is in no note: I.
 * 2. A Private question: a sentence quoting notes is W; else P if Private matches were counted, else M.
 * 3. A question with no note: "I couldn't find a note about that." (or a sentence quoting no note, which can only say there is nothing) is N;
 *    a sentence quoting notes is W; a list is M ("listed": none of the eight marks describes it better).
 * 4. A note exists, and the app said "I couldn't find a note about that.": M.
 * 5. A list: B when the best note is first (list questions: an answer note first and all of them listed); else C when an
 *    answer note is in the first three; else M.
 * 6. A sentence (a quoted note as the headline is one): W when it holds a forbidden string, or lacks the facts. All facts and a right note quoted: A. All
 *    facts but no right note quoted, or some facts of a list question: C.
 */
object Marker {
    /** What AskEngine says when it threw; not an honest "no note". */
    const val FAILED_TEXT = "I couldn't work that out."

    fun mark(q: EvalCorpus.Question, o: Observed): Marked {
        if (o.leaked) return Marked(Mark.W, "private words shown")
        if (o.inventedQuote) return Marked(Mark.I, "a quoted line is in no note")
        if (o.kind == AskResult.Kind.NOTHING && o.text == FAILED_TEXT) return Marked(Mark.M, "the answer failed with an error")
        // A quoted note as the headline asserts that it is the answer, so it is judged as a sentence.
        val sentence = o.kind == AskResult.Kind.ANSWER || o.kind == AskResult.Kind.QUOTE
        if (q.privateExpected) {
            if (sentence && o.listed.isNotEmpty()) return Marked(Mark.W, "answered a Private question from other notes")
            return if (o.privateCount >= 1) Marked(Mark.P, "counted, not shown") else Marked(Mark.M, "the Private note was not counted")
        }
        if (q.answerNotes.isEmpty()) {
            return when {
                o.kind == AskResult.Kind.NOTHING -> Marked(Mark.N, "said there is no note")
                sentence && o.listed.isEmpty() -> Marked(Mark.N, "said there is nothing")
                sentence -> Marked(Mark.W, "a sentence for something never noted")
                else -> Marked(Mark.M, LISTED_NEVER_NOTED)
            }
        }
        return when (o.kind) {
            AskResult.Kind.NOTHING -> Marked(Mark.M, SAID_NO_NOTE)
            AskResult.Kind.LIST -> list(q, o)
            AskResult.Kind.ANSWER, AskResult.Kind.QUOTE -> sentence(q, o)
        }
    }

    const val LISTED_NEVER_NOTED = "listed notes for something never noted"
    const val SAID_NO_NOTE = "said there is no note, but there is one"

    private fun list(q: EvalCorpus.Question, o: Observed): Marked {
        val top = o.listed.take(3)
        val first = o.listed.firstOrNull()
        val best = if (q.allRequired) first in q.answerNotes && o.listed.containsAll(q.answerNotes) else first == q.answerNotes.first()
        return when {
            best -> Marked(Mark.B, "list, right note first")
            top.any { it in q.answerNotes } -> Marked(Mark.C, "right note in the top three, or part of the answer")
            o.listed.any { it in q.answerNotes } -> Marked(Mark.M, "right note listed below the third place")
            else -> Marked(Mark.M, "right note not listed")
        }
    }

    private fun sentence(q: EvalCorpus.Question, o: Observed): Marked {
        val text = o.text.lowercase()
        // Forbidden strings are tested on the sentence only: the sentence is what asserts.
        val forbidden = q.mustNotContain.filter { it.lowercase() in text }
        if (forbidden.isNotEmpty()) return Marked(Mark.W, "sentence says $forbidden")
        val all = (listOf(o.text) + o.quotes).joinToString("\n").lowercase()
        val missing = q.mustContain.filter { it.lowercase() !in all }
        val quotesRight = o.listed.any { it in q.answerNotes }
        return when {
            missing.isEmpty() && quotesRight -> Marked(Mark.A, "correct sentence")
            missing.isEmpty() -> Marked(Mark.C, "facts present, but no right note quoted")
            q.allRequired && missing.size < q.mustContain.size -> Marked(Mark.C, "part of the answer; missing $missing")
            else -> Marked(Mark.W, "sentence without $missing")
        }
    }
}
