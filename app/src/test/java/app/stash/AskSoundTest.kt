package app.stash

import app.stash.ask.AnswerWriter
import app.stash.ask.AskEngine
import app.stash.ask.AskResult
import app.stash.ask.Lookups
import app.stash.ask.QuestionNames
import app.stash.ask.QuestionReader
import app.stash.ask.TraceJson
import app.stash.data.Repository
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
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 30: a name written down wrongly is found by its sound, offered as a list, and never from a Private note. */
@RunWith(RobolectricTestRunner::class)
class AskSoundTest {
    private lateinit var db: StashDatabase
    private lateinit var repo: Repository
    private lateinit var seed: AskTestSeed
    private val clock = FakeClock(1_794_398_400_000L) // Wednesday 2026-11-11 12:00 UTC
    private lateinit var engine: AskEngine

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
        seed = AskTestSeed(db, repo, clock)
        val lookups = Lookups(repo.ask, clock::now, { ZoneOffset.UTC })
        engine = AskEngine(lookups, repo.traces, clock::now, { ZoneOffset.UTC }, "test")
    }

    @After fun tearDown() = db.close()

    private suspend fun note(text: String, daysAgo: Double = 1.0, sensitive: Boolean = false, kind: RecordKind = RecordKind.OTHER) =
        seed.note(text, kind, daysAgo = daysAgo, sensitive = sensitive)

    private suspend fun ask(q: String) = engine.ask(q)
    private suspend fun trace(r: AskResult) = repo.traces.get(r.traceId)!!
    private suspend fun soundArg(r: AskResult) =
        TraceJson.parseSteps(trace(r).stepsJson).firstOrNull { it.lookup == "search_notes" }?.args?.get("sound")

    private suspend fun heard(question: String, text: String): List<String> {
        val made = note(text)
        val r = ask(question)
        val labels = r.sounds.filter { it.captureId == made.captureId }.map { it.label }
        repo.captures.softDelete(made.captureId)
        return labels
    }

    @Test fun aMisheardNameIsFoundAndTheTraceSaysItWasBySound() = runBlocking {
        val doon = note("I should watch the movie doon part two")
        note("I want to see the dentist about my tooth")
        note("I need to buy milk")
        val r = ask("Did I want to see Dune?")
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertTrue(r.sources.any { it.captureId == doon.captureId })
        assertEquals("dune ~ doon", soundArg(r))
        assertEquals("doon", r.sounds.single().heard)
        assertEquals("Dune", r.sounds.single().asked)
        assertTrue(engine.why(r.traceId)!!.any { "Matched by sound: dune ~ doon." in it })
        // The list "That's not it" brings back finds it too.
        assertTrue(engine.markWrong(r.traceId).any { it.captureId == doon.captureId })
        // Purging the note takes the heard word out of the trace.
        repo.captures.softDelete(doon.captureId)
        assertTrue(repo.captures.purge(doon.captureId))
        assertFalse("doon" in trace(r).stepsJson)
    }

    @Test fun aNameNeverNotedStillHasNoNote() = runBlocking {
        note("I should watch the movie doon part two")
        val r = ask("Did I want to visit Zanzibar?")
        assertEquals(AskResult.Kind.NOTHING, r.kind)
        assertEquals(AnswerWriter.NOTHING, r.text)
        assertTrue(r.sounds.isEmpty())
    }

    @Test fun oneNoteMatchedBySoundIsNeverQuotedAsTheAnswer() = runBlocking {
        note("Coach Zavier moved practice")
        val r = ask("Xavier?")
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals(AnswerWriter.LIST_CLOSEST, r.text)
        assertEquals("xavier ~ zavier", soundArg(r))
    }

    @Test fun aTypedLookupDoesNotAnswerBySound() = runBlocking {
        seed.note(
            "I put the katan box in the hall closet", RecordKind.PLACED, daysAgo = 3.0, item = "katan box",
            where = "in the hall closet", direction = app.stash.data.Direction.PLACED,
        )
        val r = ask("Where is Catan?")
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals("catan ~ katan", soundArg(r))
    }

    @Test fun anEmptyPlaceListDoesNotSayANoteMentionsAPlaceItOnlySoundsLike() = runBlocking {
        note("Zavier sells good bread")
        val r = ask("What do I need from Xavier?")
        assertFalse(r.text.startsWith("I have nothing filed"))
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals(AnswerWriter.LIST_CLOSEST, r.text)
    }

    @Test fun anExactWordInAnyNoteStopsTheSoundSearch() = runBlocking {
        note("I should watch the movie doon part two")
        val dune = note("The Dune books are on the shelf")
        val r = ask("Did I want to see Dune?")
        assertEquals(listOf(dune.captureId), r.sources.map { it.captureId })
        assertTrue(r.sounds.isEmpty())
    }

    @Test fun ordinaryWordsAreNeverListenedFor() {
        fun names(q: String) = QuestionNames.of(q, QuestionReader.read(q, LocalDate.of(2026, 11, 11)).words)
        for (q in listOf(
            "What did I need to watch in the car?", "Watch the car?", "Where is the nightstand key?", "what size is the furnace filter",
            "Did I need a new tyre?", "Need Car Watch Please",
        )) assertEquals(q, emptyList<Any>(), names(q))
        assertEquals(listOf(listOf("Bon", "Iver")), names("What did I want to hear by Bon Iver?").map { n -> n.words.map { it.typed } })
        assertEquals(listOf("Dune"), names("Did I want to see Dune?").flatMap { n -> n.words.map { it.typed } })
        assertEquals(listOf("zavier"), names("where did coach zavier go").flatMap { n -> n.words.map { it.typed } })
        assertEquals(listOf("Sarah"), names("What is Sarah's present?").flatMap { n -> n.words.map { it.typed } })
        // Two names with a word between them, or a comma, are two.
        assertEquals(2, names("Did Frank, Sarah go?").size)
    }

    @Test fun anOrdinaryWordInANoteIsNeverTakenForAName() = runBlocking {
        for ((q, text) in listOf(
            "Who is Dane?" to "The dishes are done",
            "What did Hale say?" to "It started to hail",
            "Who is Pat?" to "I bought a new pet bed",
            "What about Carr?" to "The car needs washing",
            "Tell me about Knott" to "I did not sleep",
            "Did I see Bill?" to "I rang the bell",
        )) assertEquals(q, emptyList<String>(), heard(q, text))
    }

    @Test fun ordinaryWordsRunTogetherAreNoNameUnlessWrittenAsOne() = runBlocking {
        for ((q, text) in listOf(
            "Who is Morton?" to "It took more than an hour",
            "Who is Morton?" to "More than an hour went by",
            "Who is Brandon?" to "The brand on the box is new",
            "Did I want to try Celadon?" to "Put the salad on the shelf",
        )) assertEquals("$q $text", emptyList<String>(), heard(q, text))
    }

    /** Where a wrong name can still be offered (as a closest note, never as the answer). */
    @Test fun twoDifferentNamesThatSoundAlikeAreOfferedOnlyAsTheClosestNote() = runBlocking {
        note("Dina borrowed my ladder")
        val r = ask("What about Tina?")
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals(AnswerWriter.LIST_CLOSEST, r.text)
        assertEquals("tina ~ dina", soundArg(r))
    }

    @Test fun soundsThatDifferByTheFirstVowelOrAreTooShortAreNotMatched() = runBlocking {
        for ((q, text) in listOf(
            "Who is Timm?" to "Tomm came over",
            "What did Dana want?" to "Dann wants a kite",
            "Where is Lee?" to "Leigh came over",
            "What about Frank?" to "Fredd came over",
        )) assertEquals(q, emptyList<String>(), heard(q, text))
    }

    @Test fun severalNamesMatchTogetherAndInOrder() = runBlocking {
        assertEquals(listOf("mike ~ mic"), heard("What did I think of Liquid Mike?", "I discovered the band liquid mic today"))
        assertEquals(emptyList<String>(), heard("What did I think of Liquid Mike?", "The mic is liquid damaged"))
        assertEquals(emptyList<String>(), heard("What did I think of Liquid Mike?", "I need a new mic"))
        assertEquals(listOf("hail ~ hale"), heard("Who likes Hail Zorvath?", "Sarah likes hale zorvath a lot").map { it })
        assertEquals(listOf("bon iver ~ boney vair"), heard("What did I want to hear by Bon Iver?", "Listen to the new Boney Vair album"))
        // Not across a full stop or a comma.
        assertEquals(emptyList<String>(), heard("What did I want to hear by Bon Iver?", "I ate the boney. Vair was there"))
    }

    @Test fun aNameSplitIntoWordsIsFound() = runBlocking {
        assertEquals(listOf("caitlin ~ kate lynn"), heard("What was the present for Caitlin?", "Gift idea for Kate Lynn is a class"))
        assertEquals(listOf("celadon ~ sell a don"), heard("Did I want to try Celadon?", "I want to try the place called Sell A Don"))
        // Not for a word that was not typed as a name.
        assertEquals(emptyList<String>(), heard("did i want to try celadon", "I want to try the place called Sell A Don"))
    }

    @Test fun aPrivateNoteIsNeitherShownCountedNorTracedBySound() = runBlocking {
        val private = note("I should watch the movie doon part two", sensitive = true)
        val r = ask("Did I want to see Dune?")
        assertEquals(AskResult.Kind.NOTHING, r.kind)
        assertEquals(0, r.privateCount)
        val t = trace(r)
        assertFalse("doon" in (t.stepsJson + t.answerText + t.sourceIds).lowercase())
        assertFalse(private.captureId in t.sourceIds)
    }

    @Test fun aNoteAboutAPrivateSubjectIsNotHeard() = runBlocking {
        val secret = seed.subject("Zavier", sensitive = true)
        seed.note("Zavier owes me", RecordKind.OTHER, subject = secret)
        assertEquals(AskResult.Kind.NOTHING, ask("What about Xavier?").kind)
    }

    @Test fun aChangedNoteIsHeardAsItNowIs() = runBlocking {
        val made = note("Coach Zavier moved practice")
        assertEquals(1, ask("Xavier?").sounds.size)
        repo.correctWord(made.captureId, "Zavier", "Xavier")
        val r = ask("Xavier?")
        assertTrue(r.sounds.isEmpty())
        assertEquals(listOf(made.captureId), r.sources.map { it.captureId })
    }
}
