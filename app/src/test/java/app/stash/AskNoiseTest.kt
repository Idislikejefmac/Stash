package app.stash

import app.stash.ask.AnswerWriter
import app.stash.ask.AskEngine
import app.stash.ask.AskResult
import app.stash.ask.Lookups
import app.stash.data.AttachmentEntity
import app.stash.data.AttachmentKind
import app.stash.data.AttachmentSource
import app.stash.data.Direction
import app.stash.data.Ids
import app.stash.data.Repository
import app.stash.data.SearchIndex
import app.stash.data.StashDatabase
import app.stash.domain.RecordKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** The three problems the 2026-11-24 phone check found: picture matches, "glass" for "glasses", weak "Also:" lines. */
@RunWith(RobolectricTestRunner::class)
class AskNoiseTest {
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

    private suspend fun note(text: String, daysAgo: Double) = seed.note(text, RecordKind.OTHER, daysAgo = daysAgo)

    private suspend fun placed(item: String, where: String) = seed.note(
        "My $item are on the $where", RecordKind.PLACED, daysAgo = 10.0, item = item, where = where, direction = Direction.PLACED,
    )

    /** Gives a note a picture whose printed words are [words], and indexes them. */
    private suspend fun picture(captureId: String, words: String) {
        db.attachments().insert(
            AttachmentEntity(
                Ids.new(), captureId, AttachmentKind.SCREENSHOT, 0, "image/webp", Ids.new(), ByteArray(32), 1, 100, "00", 10, 10, null,
                words, "test", AttachmentSource.CAMERA, 0, 0,
            ),
        )
        SearchIndex(db).indexCapture(db.captures().get(captureId)!!)
    }

    @Test fun aWordFoundOnlyInAPictureIsSaidAndTheNoteIsNotTheHeadline() = runBlocking {
        val kayak = note("The kayak paddle is dry", 2.0)
        picture(kayak.captureId, "Submarine network settings")
        note("Buy stamps", 1.0)
        val r = engine().ask("submarine")
        assertEquals(AskResult.Kind.LIST, r.kind)
        val s = r.sources.single()
        assertEquals(listOf("submarine"), s.inPicture)
        assertTrue(AnswerWriter.line(s).endsWith("Found in its picture: submarine"))
    }

    @Test fun aWordHeSaidIsNotPutDownToThePicture() = runBlocking {
        val kayak = note("The kayak paddle is dry", 2.0)
        picture(kayak.captureId, "Kayak paddle receipt")
        val r = engine().ask("kayak paddle")
        assertEquals(AskResult.Kind.QUOTE, r.kind)
        assertTrue(r.sources.first().inPicture.isEmpty())
        assertFalse(AnswerWriter.line(r.sources.first()).contains("picture"))
    }

    @Test fun aNoteSayingGlassIsNotANewerMentionOfGlasses() = runBlocking {
        placed("glasses", "nightstand drawer")
        note("The glass on the shower door is cracked", 3.0)
        val mine = note("I might need new glasses", 2.0)
        val r = engine().ask("Where are my glasses?")
        assertEquals(listOf(mine.captureId), r.extras.map { it.source.captureId })
    }

    @Test fun anOrdinaryPluralStillMeetsItsSingular() = runBlocking {
        placed("keys", "hall table")
        val newer = note("The spare key went to the shed", 2.0)
        val r = engine().ask("Where are my keys?")
        assertEquals(listOf(newer.captureId), r.extras.map { it.source.captureId })
    }

    @Test fun aShortNoteWithPartOfTheQuestionKeepsItsAlsoLine() = runBlocking {
        val plumber = note("The plumber's number is on the fridge", 5.0)
        val gate = note("The gate has a number on it", 1.0)
        // Other notes, so that "number" is rare enough for the gate note to be found at all.
        repeat(8) { note("Watered the plants on shelf $it", 2.0 + it) }
        val r = engine().ask("What is the plumber's number?")
        assertEquals(listOf(plumber.captureId, gate.captureId), r.sources.map { it.captureId })
    }

    @Test fun aLongNoteWithLittleOfTheQuestionGetsNoAlsoLine() = runBlocking {
        val plumber = note("The plumber's number is on the fridge", 5.0)
        note(
            "A long ramble about the garden and the weather and the neighbours and the fence we talked about painting " +
                "last spring but never did and also a number of other things I want to get round to", 1.0,
        )
        val r = engine().ask("What is the plumber's number?")
        assertEquals(AskResult.Kind.QUOTE, r.kind)
        assertEquals(listOf(plumber.captureId), r.sources.map { it.captureId })
    }
}
