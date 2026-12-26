package app.stash.eval

import app.stash.data.PlaceFrom
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Card 58: the walks' group, on the spoken-shaped notes filed by the pretend service. */
@RunWith(RobolectricTestRunner::class)
class SpokenScorecardTest {
    private val run get() = SpokenSet.today
    private fun bars() = JSONObject(File(SpokenSet.DIR, "bars.json").readText())

    @Test fun everyNoteButThePrivateOneIsAskedOnceAndFiled() {
        assertEquals(emptyList<String>(), run.service.faults)
        val sent = SpokenSet.notes().map { it.id } - SpokenSet.PRIVATE
        assertEquals(45, sent.size)
        assertEquals(sent.associateWith { 1 }, run.service.requests.toMap())
        assertEquals(emptyList<String>(), run.service.unoffered)
        assertEquals(44, run.filed)
    }

    @Test fun thePhoneMarkedThePrivateNoteAndNoOther() {
        assertEquals(46, run.result.notes.size)
        assertEquals(emptyList<String>(), run.result.notes.filterNot { it.privateRight }.map { it.id })
    }

    @Test fun whatIsStoredForTheNotesTheCardNames() {
        val stored = run.stored
        assertFalse(stored.getValue("s45").byFiler)
        assertEquals("s23 records", 1, stored.getValue("s23").records)
        // Card 52b changes this number.
        assertEquals("s37 things", 8, stored.getValue("s37").things)
        for (id in listOf("s20", "s38")) assertEquals(id, listOf<PlaceFrom?>(PlaceFrom.EARLIER_NOTE), stored.getValue(id).placeFrom)
        assertEquals(listOf<PlaceFrom?>(null), stored.getValue("s39").placeFrom)
        assertEquals(listOf<String?>("Halloran's"), stored.getValue("s39").places)
    }

    @Test fun everyBarHolds() {
        println("measured: " + Bars.measured(run.figures))
        // Written before the bars are read, so that a first run with no bars.json still leaves its report.
        SpokenSet.report(run, emptyList())
        val failures = Bars.check(run.figures, bars())
        SpokenSet.report(run, failures)
        assertTrue("see app/build/reports/understanding/spoken.md\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun nothingIsConfidentlyWrongInventedOrPrivate() {
        val figures = run.figures.getValue("spoken")
        assertEquals(17, run.result.questions.size)
        for (name in listOf("W", "I", "private_leaks")) assertEquals(name, emptyList<String>(), figures.getValue(name).ids)
    }

    @Test fun aRaisedFloorFailsNamingTheBarAndTheQuestionsThatMissed() {
        val raised = bars()
        val a = run.figures.getValue("spoken").getValue("A")
        raised.getJSONObject("spoken").getJSONObject("min").put("A", a.value + 1)
        val failure = Bars.check(run.figures, raised).single { it.startsWith("bar spoken.A:") }
        assertTrue(failure, "floor ${a.value + 1}" in failure)
        assertTrue(failure, a.ids.all { it in failure })
    }
}
