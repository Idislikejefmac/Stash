package app.stash

import app.stash.ask.AnswerWriter
import app.stash.ask.AskEngine
import app.stash.ask.AskResult
import app.stash.ask.Lookups
import app.stash.data.CaptureSource
import app.stash.data.ExtractionEntity
import app.stash.data.ExtractionStatus
import app.stash.data.Ids
import app.stash.data.RecordBundle
import app.stash.data.RecordEntity
import app.stash.data.Repository
import app.stash.data.StashDatabase
import app.stash.domain.RecordKind
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** A word a note holds only among the filer's added words (card 45) is searched, but is not the note's own word. */
@RunWith(RobolectricTestRunner::class)
class AddedWordsSearchTest {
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

    /** A note, with [added] stored on its record and indexed as the app indexes a filed one. */
    private suspend fun note(text: String, vararg added: String, daysAgo: Double = 1.0): AskTestSeed.Made {
        val made = seed.note(text, RecordKind.OTHER, daysAgo = daysAgo)
        if (added.isNotEmpty()) {
            val record = db.records().get(made.recordId)!!.copy(otherWords = JSONArray(added.toList()).toString())
            db.records().update(record)
            repo.index.indexRecord(record)
        }
        return made
    }

    private suspend fun found(q: String) = lookups.search(q, includeSensitive = false)

    @Test fun aPlaceOnlyInAddedWordsIsNotMentionedByANote() = runBlocking {
        note("Get more cough drops", "pharmacy")
        val r = engine().ask("What do I need at the pharmacy?")
        assertEquals(AnswerWriter.NOTHING, r.text)
        assertTrue(r.sources.isEmpty())
    }

    @Test fun onlyTheNoteThatSaysThePlaceIsListedAsMentioningIt() = runBlocking {
        note("Get more cough drops", "pharmacy")
        val own = note("The pharmacy closes at six")
        val r = engine().ask("What do I need at the pharmacy?")
        assertEquals(AnswerWriter.nothingFiledAt("pharmacy"), r.text)
        assertEquals(listOf(own.captureId), r.sources.map { it.captureId })
    }

    @Test fun aWordInNoNoteAndAnAddedWordFindNothing() = runBlocking {
        note("The mower is due at the shop", "service")
        note("Change the oil in the van", "service")
        assertEquals(AskResult.Kind.NOTHING, engine().ask("When did I last service the boiler?").kind)
    }

    @Test fun didIAsksOfAThingToo() = runBlocking {
        note("The mower is due at the shop", "service")
        note("Change the oil in the van", "service")
        assertEquals(AskResult.Kind.NOTHING, engine().ask("Did I service the boiler?").kind)
    }

    /** The filer's guess for the thing itself is what the added words are for. */
    @Test fun anAddedWordForTheThingAskedOfStillFindsTheNote() = runBlocking {
        val n = note("The heating man came and checked everything", "boiler", "service")
        note("Change the oil in the van", "service")
        val r = engine().ask("When did I last service the boiler?")
        assertEquals(listOf(n.captureId), r.sources.map { it.captureId })
    }

    @Test fun aNoteThatSaysAWordOfTheQuestionItselfIsStillAmongTheClosest() = runBlocking {
        val own = note("Booked a service for the van")
        note("The mower is due at the shop", "service")
        val r = engine().ask("When did I last service the boiler?")
        assertEquals(listOf(own.captureId), r.sources.map { it.captureId })
    }

    /** Outside those questions, and when choosing the earlier notes that go with a new one, an added word is read as before. */
    @Test fun aPlainSearchAndTheNotesThatGoWithANewOneStillReadAnAddedWord() = runBlocking {
        val a = note("The mower is due at the shop", "service")
        val b = note("Change the oil in the van", "service")
        assertEquals(setOf(a.recordId, b.recordId), found("service the boiler").let { it.hits + it.near }.map { it.id }.toSet())
        assertEquals(setOf(a.captureId, b.captureId), lookups.matching("service the boiler").toSet())
    }

    @Test fun aNoteHoldingEveryWordOnlyAsAddedWordsIsStillFound() = runBlocking {
        val n = note("Get more cough drops", "pharmacy", "medicine")
        val s = found("pharmacy medicine")
        assertEquals(listOf(n.recordId), s.hits.map { it.id })
        assertTrue(s.covers)
    }

    @Test fun anOwnWordWithAnAddedOneRanksAboveTheAddedWordAlone() = runBlocking {
        val mixed = note("The kayak is in the shed", "varnish", daysAgo = 3.0)
        val only = note("Sand the old bench", "varnish", daysAgo = 1.0)
        repeat(3) { note("Kayak trip number ${it + 1}") }
        repeat(3) { note("Water the fern on shelf ${it + 1}") }
        val ids = found("kayak varnish").hits.map { it.id }
        assertEquals(mixed.recordId, ids.first())
        assertTrue(only.recordId in ids)
    }

    @Test fun anotherRecordOfTheSameNoteDoesNotSayAnAddedWordEither() = runBlocking {
        val text = "Get more cough drops and water the fern"
        val c = repo.captures.insertCapture(text, text, CaptureSource.VOICE, createdAt = clock.now())
        val x = ExtractionEntity(Ids.new(), c.id, clock.now(), "test", 1, "h", "{}", ExtractionStatus.CURRENT)
        fun record(seq: Int, quote: String, added: String) = RecordEntity(
            Ids.new(), c.id, x.id, seq, RecordKind.OTHER, quote, quote, otherWords = added, createdAt = clock.now(), updatedAt = clock.now(),
        )
        repo.records.replaceRecordsFor(
            c.id, x,
            listOf(RecordBundle(record(0, "Get more cough drops", "[\"pharmacy\"]")), RecordBundle(record(1, "water the fern", "[]"))),
        )
        assertEquals(AnswerWriter.NOTHING, engine().ask("What do I need at the pharmacy?").text)
    }

    @Test fun ownSharesLeaveOutAnAddedWord() = runBlocking {
        val n = note("The kayak is in the shed", "varnish")
        val s = found("kayak varnish")
        assertEquals(listOf(n.recordId), s.hits.map { it.id })
        assertTrue(s.covers)
        // Both words are in the one note alone, so they weigh the same: only the kayak is its own.
        assertEquals(0.5, s.ownShares.single(), 1e-9)
    }
}
