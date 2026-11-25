package app.stash

import app.stash.ask.AskEngine
import app.stash.ask.AskResult
import app.stash.ask.Lookups
import app.stash.ask.TraceJson
import app.stash.data.Repository
import app.stash.data.SearchIndex
import app.stash.data.StashDatabase
import app.stash.domain.RecordKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 28: rare words count for more, a note sharing only a common word is left out, and a date in a question is used. */
@RunWith(RobolectricTestRunner::class)
class AskSearchRepairTest {
    private lateinit var db: StashDatabase
    private lateinit var repo: Repository
    private lateinit var seed: AskTestSeed
    private lateinit var lookups: Lookups
    private val clock = FakeClock(1_794_398_400_000L) // Wednesday 2026-11-11 12:00 UTC

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
        seed = AskTestSeed(db, repo, clock)
        lookups = Lookups(repo.ask, clock::now, { ZoneOffset.UTC })
    }

    @After fun tearDown() = db.close()

    private fun engine() = AskEngine(lookups, repo.traces, clock::now, { ZoneOffset.UTC }, "test")

    private suspend fun note(text: String, daysAgo: Double, sensitive: Boolean = false) =
        seed.note(text, RecordKind.OTHER, daysAgo = daysAgo, sensitive = sensitive)

    private suspend fun search(q: String) = lookups.searchNotes(q, includeSensitive = false).map { it.id }

    @Test fun aSearchReadsTheNotesWordsNotItsIdOrType() = runBlocking {
        val n = note("The kayak paddle is in the shed", 1.0)
        val index = SearchIndex(db)
        assertTrue(index.search("kayak").any { it.captureId == n.captureId })
        // The type column, and the pieces of the random id, are not the note's words.
        assertTrue(index.search("capture").isEmpty())
        assertTrue(index.search("record").isEmpty())
        for (piece in n.captureId.split("-")) assertTrue(piece, index.search(piece).isEmpty())
    }

    @Test fun theSizeNoteOutranksTheHomeDepotNote() = runBlocking {
        val size = note("The furnace filter is 20 by 25 by 1", 40.0)
        val depot = note("I need a new filter wrench from Home Depot, any size will do", 1.0)
        note("The lawn needs mowing", 2.0)
        note("Her ring size is six", 3.0)
        val found = search("What size furnace filter do I need?")
        assertEquals(size.recordId, found.first())
        assertNotEquals(depot.recordId, found.first())
    }

    @Test fun theWineNoteComesFirst() = runBlocking {
        val wine = note("The Rioja is a good cheap red wine", 30.0)
        note("The red hose is cheap", 1.0)
        note("That was a good walk", 2.0)
        assertEquals(wine.recordId, search("What's a good cheap red wine?").first())
    }

    @Test fun aQuestionWhoseOnlySharedWordIsNeedFindsNothing() = runBlocking {
        note("I need to call the plumber", 1.0)
        assertTrue(search("Do I need a passport?").isEmpty())
        assertEquals(AskResult.Kind.NOTHING, engine().ask("Do I need a passport?").kind)
    }

    @Test fun aNoteWithOnlyACommonWordIsLeftOutAndTheTraceSaysHowMany() = runBlocking {
        val kayak = note("The kayak paddle is in the shed", 3.0)
        repeat(6) { note("Sorted box $it in the shed", 4.0 + it) }
        val r = engine().ask("anything on the kayak paddle in the shed")
        assertEquals(listOf(kayak.recordId), r.sources.map { it.id })
        val step = TraceJson.parseSteps(repo.traces.get(r.traceId)!!.stepsJson).single()
        assertEquals("kayak paddle shed", step.args["query"])
        assertEquals("6", step.args["dropped"])
        assertTrue(engine().why(r.traceId)!!.any { it.endsWith("I left out 6 that had too little of your question.") })
    }

    @Test fun aDateInTheQuestionKeepsOnlyThoseDays() = runBlocking {
        val tuesday = note("The weather was foggy", 1.0)
        note("The weather was sunny", 5.0)
        val r = engine().ask("What was the weather like last Tuesday?")
        assertEquals(listOf(tuesday.recordId), r.sources.map { it.id })
        val step = TraceJson.parseSteps(repo.traces.get(r.traceId)!!.stepsJson).single()
        assertEquals("10 November 2026", step.args["dates"])
        assertTrue(engine().why(r.traceId)!!.any { "against your notes from 10 November 2026" in it })
        assertEquals(listOf(tuesday.recordId), engine().markWrong(r.traceId).map { it.id })
    }

    @Test fun aDateAndNoWordsGivesTheNewestNotesOfThoseDays() = runBlocking {
        val early = note("Bought stamps", 1.2)
        val late = note("Fed the neighbour's cat", 1.0)
        note("Old thing", 9.0)
        val r = engine().ask("Anything from yesterday?")
        assertEquals(listOf(late.recordId, early.recordId), r.sources.map { it.id })
    }

    @Test fun recentlyLiftsANewerNoteAndKeepsTheOlderOne() = runBlocking {
        val old = seed.note("Headache again", RecordKind.OTHER, daysAgo = 60.0, title = "Headache again")
        val new = seed.note("Woke with a headache", RecordKind.OTHER, daysAgo = 2.0, title = "Morning")
        assertEquals(listOf(old.recordId, new.recordId), search("headache"))
        assertEquals(listOf(new.recordId, old.recordId), search("headache lately"))
    }

    @Test fun privateMatchesAreCountedByTheSameRule() = runBlocking {
        note("The shed door sticks", 2.0)
        note("The shed key is under the pot", 1.0, sensitive = true)
        assertEquals(1, lookups.privateMatchCount("where is the shed key"))
        assertEquals(0, lookups.privateMatchCount("do I need a passport"))
    }
}
