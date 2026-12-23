package app.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.stash.capture.DirectSink
import app.stash.capture.Inbound
import app.stash.capture.InboundSink
import app.stash.data.CaptureEntity
import app.stash.data.CaptureSource
import app.stash.data.RevisionKind
import app.stash.data.StashDatabase
import app.stash.data.Store
import app.stash.domain.Attention
import app.stash.domain.ExtractedReading
import app.stash.domain.ExtractedRecord
import app.stash.domain.ExtractionJson
import app.stash.domain.NumberBlanking
import app.stash.domain.Outbound
import app.stash.domain.OutboundGate
import app.stash.domain.PhoneNumberReview
import app.stash.domain.RecordKind
import app.stash.domain.SendableText
import app.stash.domain.SensitiveReason
import app.stash.model.ExtractResult
import app.stash.model.Extractor
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.OutBody
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.ui.PhoneReviewNote
import app.stash.ui.PhoneReviewScreen
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 31 on a real (in-memory) database: what is sent, what comes back, and the one-time list. */
@RunWith(RobolectricTestRunner::class)
class PrivateNumbersTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private val clock = FakeClock(1_794_398_400_000L)

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
    }

    @After fun tearDown() = db.close()

    private val sink get() = DirectSink(repo.captures, { emptyList() })

    private suspend fun say(text: String, markPrivate: Boolean = false): CaptureEntity {
        clock.advance(60_000)
        val r = sink.accept(Inbound.Capture.now(text, text, CaptureSource.VOICE, false, null, "test", clock, "UTC", markPrivate = markPrivate))
        return (r as InboundSink.Result.Saved).capture
    }

    /** A hosted extractor that sends what it was given through the app's gate to a recorder. */
    private inner class RecordingModel(private val reply: (SendableText) -> List<ExtractedRecord>) : Extractor {
        override val name = "recorded-model"
        val bodies = mutableListOf<String>()
        private val poster = GatedPoster(OutboundGate { }, HttpPoster { r -> bodies += r.body; HttpReply(200, "{}") })

        override suspend fun extract(text: SendableText): ExtractResult {
            val ctx = text.context
            val words = ctx.words + ctx.subjects.flatMap { listOf(it.name) + it.metrics } + ctx.openTasks.map { "${it.label} ${it.title}" }
            val texts = app.stash.domain.OutTexts()
            val sent = listOf(texts.words(text.value)) + words.map { texts.words(it) }
            assertEquals("already blanked by Sensitivity", 0, texts.blanked)
            poster.post(Outbound.EXTRACT_NOTE, "https://example.invalid", emptyMap(), OutBody(sent.joinToString(" | ") { it.value }, sent))
            val recs = reply(text)
            return ExtractResult.Ok(recs, ExtractionJson.serialise(recs))
        }
    }

    private fun pipeline(model: Extractor) = ExtractionPipeline(
        store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { model }, hostedOn = { true },
        hasKey = { true }, networkAvailable = { true }, clock = clock, zone = { ZoneOffset.UTC },
    )

    @Test fun thePlumberNoteIsOrdinaryAndItsRequestHoldsNoLongNumber() = runBlocking {
        db.vocab().add(app.stash.data.WordEntity("Rick 5550199"))
        val model = RecordingModel { s ->
            listOf(ExtractedRecord(RecordKind.REFERENCE, "Rick the plumber, [number 1]", s.value, person = "Rick"))
        }
        val c = say("The plumber's name is Rick and his number is 555 0142")
        assertFalse(db.captures().get(c.id)!!.sensitive)
        pipeline(model).runPass()
        val body = model.bodies.single()
        assertFalse(NumberBlanking.holdsLongNumber(body))
        assertFalse(Regex("\\d{6}").containsMatchIn(body))
        assertFalse(body.contains("0142"))
        assertFalse(body.contains("5550199"))
        assertTrue(body.contains("[number 1]"))
        // What is stored has the number back.
        val r = db.records().forCapture(c.id).single()
        assertEquals("The plumber's name is Rick and his number is 555 0142", r.quote)
        assertTrue(r.title, r.title.contains("555 0142") && !NumberBlanking.holdsPlaceholder(r.title))
        assertEquals(null, r.attention)
    }

    @Test fun aReadingThatNeededABlankedNumberKeepsTheRulesReading() = runBlocking {
        val model = RecordingModel { s ->
            listOf(ExtractedRecord(RecordKind.READING, "House price", s.value, subject = "house",
                readings = listOf(ExtractedReading("price", "\$[number 1]", null))))
        }
        val c = say("The house sold for \$1,250,000")
        assertFalse(db.captures().get(c.id)!!.sensitive)
        pipeline(model).runPass()
        assertFalse(NumberBlanking.holdsLongNumber(model.bodies.single()))
        val recs = db.records().forCapture(c.id)
        assertTrue(recs.isNotEmpty())
        assertEquals(Attention.NUMBER_BLANKED, recs.first().attention)
        assertTrue(recs.none { NumberBlanking.holdsPlaceholder(it.quote) || NumberBlanking.holdsPlaceholder(it.title) })
    }

    @Test fun aPrivateCaptureStillNeverReachesTheTransport() = runBlocking {
        val model = RecordingModel { emptyList() }
        for (t in listOf("the gate code is 555 0142", "my locker is 482913", "private note Rick is 555 0142")) say(t)
        pipeline(model).runPass()
        assertTrue(model.bodies.isEmpty())
    }

    // ------------------------------------------------------------------ the button, and his word

    @Test fun hisPrivateButtonIsStoredAsHisEvenWhenTheNoteHoldsANumber() = runBlocking {
        val c = say("my locker is 482913", markPrivate = true)
        assertEquals(SensitiveReason.SAID.code, db.captures().get(c.id)!!.sensitiveReason)
        // Marked by the rule, then by him: his word replaces the rule's and is written down.
        val d = say("my locker is 482914")
        assertEquals(SensitiveReason.PERSONAL_CODE.code, db.captures().get(d.id)!!.sensitiveReason)
        repo.captures.setSensitive(d.id, true, SensitiveReason.SAID.code)
        assertEquals(SensitiveReason.SAID.code, db.captures().get(d.id)!!.sensitiveReason)
        assertEquals(listOf(RevisionKind.MADE_PRIVATE), db.revisions().forCapture(d.id).map { it.what })
    }

    // ------------------------------------------------------------------ item 5: the one-time list

    private suspend fun stored(text: String, reason: SensitiveReason?, raw: String = text, deleted: Boolean = false): String {
        clock.advance(60_000)
        val c = repo.captures.insertCapture(raw, text, sensitive = reason != null, sensitiveReason = reason?.code)
        if (deleted) repo.captures.softDelete(c.id)
        return c.id
    }

    @Test fun theListOffersOnlyAutomaticPhoneNumberNotesAndChangesNothingUntilTapped() = runBlocking {
        val phone = "The plumber's name is Rick and his number is 555 0142"
        val offered = stored(phone, SensitiveReason.PERSONAL_CODE) // marked by today's rule
        val offered2 = stored("Call the vet at 503-555-0199", SensitiveReason.PERSONAL_CODE)
        val locker = stored("the locker is 482913", SensitiveReason.PERSONAL_CODE)
        val account = stored("his account number is 555 0142", SensitiveReason.PERSONAL_CODE)
        val said = stored(phone, SensitiveReason.SAID)
        val secret = stored("Rick's number is 555 0142 and the password is hunter2", SensitiveReason.AUTO_SECRET)
        val markerInRaw = stored(phone, SensitiveReason.PERSONAL_CODE, raw = "private note $phone")
        val gone = stored(phone, SensitiveReason.PERSONAL_CODE, deleted = true)
        val ordinary = stored("Call Rick at 555 0142", null)
        val toggled = stored(phone, SensitiveReason.PERSONAL_CODE)
        repo.captures.setSensitive(toggled, false); repo.captures.setSensitive(toggled, true, SensitiveReason.PERSONAL_CODE.code)
        val tapped = stored(phone, SensitiveReason.PERSONAL_CODE)
        repo.captures.setSensitive(tapped, true, SensitiveReason.SAID.code) // he tapped Private on it after the rule
        val hisWord = stored("Rick from Stargate, phone 555 0142", SensitiveReason.PERSONAL_CODE)

        val before = db.captures().live().map { it.capture }.sortedBy { it.id }
        val revisionsBefore = before.associate { it.id to db.revisions().forCapture(it.id).size }
        val list = repo.captures.phoneNumberNotes(listOf("Stargate")).map { it.id }
        assertEquals(listOf(offered, offered2), list)
        // Listing changed nothing.
        assertEquals(before, db.captures().live().map { it.capture }.sortedBy { it.id })
        assertEquals(revisionsBefore, before.associate { it.id to db.revisions().forCapture(it.id).size })

        // He ticks one, plus (as if from a stale screen) every other note: only the ticked candidate changes.
        val everything = listOf(offered, locker, account, said, secret, markerInRaw, gone, ordinary, toggled, tapped, hisWord)
        assertEquals(1, repo.captures.makeOrdinary(everything, listOf("Stargate")))
        val now = db.captures().get(offered)!!
        assertFalse(now.sensitive)
        assertEquals(null, now.sensitiveReason)
        assertEquals(listOf(RevisionKind.MADE_PUBLIC), db.revisions().forCapture(offered).map { it.what })
        for (id in listOf(offered2, locker, account, said, secret, markerInRaw, gone, toggled, tapped, hisWord)) {
            assertTrue(id, db.captures().get(id)!!.sensitive)
        }
        assertEquals(listOf(offered2), repo.captures.phoneNumberNotes(listOf("Stargate")).map { it.id })
    }

    @Test fun theScreenTicksNothingByItselfAndSendsOnlyWhatWasTicked() {
        val notes = listOf(PhoneReviewNote("a", "Call the vet at 503-555-0199", "3 weeks ago"), PhoneReviewNote("b", "Rick is on 555 0142, call him", "2 days ago"))
        var answered: Set<String>? = null
        var later = 0
        compose.setContent { MaterialTheme { PhoneReviewScreen(notes, onAnswer = { answered = it }, onNotNow = { later++ }) } }
        compose.onNodeWithText(PhoneNumberReview.heading(2)).assertIsDisplayed()
        compose.onNodeWithText("These 2 notes were marked private because they hold a long number. They look like phone numbers. Make them ordinary notes?").assertIsDisplayed()
        compose.onNodeWithTag("phoneReviewMake").assertIsNotEnabled()
        compose.onNodeWithTag("phoneReview-b").performClick()
        compose.onNodeWithTag("phoneReviewMake").assertIsEnabled().performClick()
        assertEquals(setOf("b"), answered)
        compose.onNodeWithTag("phoneReviewKeep").performClick()
        assertEquals(emptySet<String>(), answered)
        compose.onNodeWithTag("phoneReviewLater").performClick()
        assertEquals(1, later)
        assertEquals("This note was marked private because it holds a long number. It looks like a phone number. Make it an ordinary note?", PhoneNumberReview.heading(1))
    }
}
