package app.stash.eval

import app.stash.ask.Router
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.math.abs

/** Card 27: the scorecard itself. It fails when any score is under its floor, or W is above its ceiling. */
@RunWith(RobolectricTestRunner::class)
class UnderstandingScorecardTest {
    private val card get() = Scorecard.today
    private fun bars() = JSONObject(File(EvalCorpus.DIR, "bars.json").readText())

    @Test fun everyBarHolds() {
        val failures = Bars.check(card.sets, bars())
        ScorecardReport.write(card, failures)
        assertTrue("see app/build/reports/understanding/scorecard.md\n" + failures.joinToString("\n"), failures.isEmpty())
        assertTrue(File(ScorecardReport.DIR, "scorecard.md").isFile)
        assertTrue(File(ScorecardReport.DIR, "scorecard.json").isFile)
    }

    /**
     * A check of the scorer against the audit, which was of router r1. The first card that changes finding bumps
     * [Router.VERSION], and from then on this is skipped: the probe floors in bars.json hold the line instead.
     */
    @Test fun theProbeReproducesTheAuditWithinTwoQuestionsPerMark() {
        assumeTrue("the audit was of router r1", Router.VERSION == "r1")
        val marks = card.marks(card.probe.questions)
        for ((mark, audit) in Scorecard.AUDIT) {
            val got = marks.getValue(mark)
            assertTrue("$mark: audit $audit, today $got (all: $marks)", abs(got - audit) <= 2)
        }
        assertEquals(60, card.probe.questions.size)
    }

    @Test fun aRaisedFloorFailsNamingTheBarAndTheQuestionsThatMissed() {
        val raised = bars()
        val a = card.sets.getValue(TOTAL).getValue("A")
        raised.getJSONObject(TOTAL).getJSONObject("min").put("A", a.value + 1)
        val failure = Bars.check(card.sets, raised).single { it.startsWith("bar total.A:") }
        assertTrue(failure, "floor ${a.value + 1}" in failure)
        assertTrue(failure, a.ids.isNotEmpty() && a.ids.all { it in failure })
    }

    @Test fun aLoweredCeilingOrADroppedBarOrAnUnnamedWrongAnswerFails() {
        // Made-up figures, so that this still tests something once the real W is 0.
        val figures = (FLOORS + CEILINGS).associateWith { Figure(0, 5, emptyList()) } + ("W" to Figure(2, 5, listOf("q001", "q002")))
        val sets = mapOf(TOTAL to figures)
        fun made(ceiling: Int = 2, named: List<String> = listOf("q001", "q002")): JSONObject {
            val zero = { names: List<String> -> JSONObject().apply { names.forEach { put(it, 0) } } }
            val set = JSONObject().put("min", zero(FLOORS)).put("max", zero(CEILINGS).put("W", ceiling)).put("w", JSONArray(named))
            return JSONObject().put(TOTAL, set)
        }
        assertEquals(emptyList<String>(), Bars.check(sets, made()))
        assertTrue(Bars.check(sets, made(ceiling = 1)).single().let { it.startsWith("bar total.W:") && "q001" in it && "q002" in it })
        assertTrue(Bars.check(sets, made(named = listOf("q001"))).single().let { it.startsWith("bar total.w:") && "q002" in it })
        val dropped = made().apply { getJSONObject(TOTAL).getJSONObject("min").remove("AB") }
        assertTrue(Bars.check(sets, dropped).single().startsWith("bar total.AB: missing"))
    }

    @Test fun noPrivateWordsAndNothingInventedToday() {
        for (set in card.sets.values) {
            assertEquals(0, set.getValue("private_leaks").value)
            assertEquals(0, set.getValue("I").value)
        }
    }
}
