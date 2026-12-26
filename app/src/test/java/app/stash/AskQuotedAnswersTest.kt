package app.stash

import app.stash.ask.Answer
import app.stash.ask.AnswerWriter
import app.stash.ask.AskEngine
import app.stash.ask.AskLoop
import app.stash.ask.AskResult
import app.stash.ask.DateRange
import app.stash.ask.LoopOutcome
import app.stash.ask.Lookups
import app.stash.ask.TraceJson
import app.stash.data.Direction
import app.stash.data.MissReason
import app.stash.data.Repository
import app.stash.data.StashDatabase
import app.stash.data.SubjectType
import app.stash.data.TaskState
import app.stash.data.TraceOutcome
import app.stash.data.TraceRoute
import app.stash.domain.Dbg
import app.stash.domain.EventSink
import app.stash.domain.RecordKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Card 29: quoted answers with their dates, newer notes under a typed answer, to-dos a newer note says are done, an
 * honest "I couldn't find a note", and nothing Private in any of it.
 */
@RunWith(RobolectricTestRunner::class)
class AskQuotedAnswersTest {
    private lateinit var db: StashDatabase
    private lateinit var repo: Repository
    private lateinit var seed: AskTestSeed
    private lateinit var lookups: Lookups
    private val clock = FakeClock(1_794_398_400_000L) // Wednesday 2026-11-11 12:00 UTC
    private val events = mutableListOf<String>()

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
        seed = AskTestSeed(db, repo, clock)
        lookups = Lookups(repo.ask, clock::now, { ZoneOffset.UTC })
        Dbg.sink = EventSink { c, code, n1, n2, ref, ms -> synchronized(events) { events += listOf(c, code, n1, n2, ref, ms).toString() } }
    }

    @After fun tearDown() {
        Dbg.sink = null
        db.close()
    }

    private fun engine(loop: AskLoop? = null) = AskEngine(lookups, repo.traces, clock::now, { ZoneOffset.UTC }, "test", loop)
    private suspend fun ask(q: String) = engine().ask(q)
    private suspend fun trace(r: AskResult) = repo.traces.get(r.traceId)!!

    private suspend fun other(text: String, daysAgo: Double, sensitive: Boolean = false) =
        seed.note(text, RecordKind.OTHER, daysAgo = daysAgo, sensitive = sensitive)

    private suspend fun task(text: String, daysAgo: Double, title: String = text, atPlace: String? = null, sensitive: Boolean = false) =
        seed.note(text, RecordKind.TASK, daysAgo = daysAgo, title = title, atPlace = atPlace, sensitive = sensitive)

    private suspend fun drawer() = seed.note(
        "I put my passport in the top drawer of the desk", RecordKind.PLACED, daysAgo = 30.0,
        item = "passport", where = "in the top drawer of the desk", direction = Direction.PLACED,
    )

    // ---- the passport case

    @Test fun anOlderPlaceComesWithTheNewerNoteThatMovedIt() = runBlocking {
        val old = drawer()
        val moved = other("I moved my passport to the safe in the closet", 5.0)
        val r = ask("Where is my passport?")
        assertEquals("Top drawer of the desk. You said so 4 weeks ago.", r.text)
        assertEquals(AskResult.Kind.ANSWER, r.kind)
        assertEquals(listOf(old.recordId), r.sources.map { it.id })
        val line = r.extras.single()
        assertEquals("A newer note also mentions your passport: \"I moved my passport to the safe in the closet\" · 5 days ago", line.text)
        assertEquals(moved.captureId, line.source.captureId)
        assertEquals("Fri 6 Nov", line.source.date)
        val t = trace(r)
        assertEquals(r.text + "\n" + line.text, t.answerText)
        assertTrue(moved.captureId in t.sourceIds)
        assertEquals(listOf("where_is", "newer_notes"), TraceJson.parseSteps(t.stepsJson).map { it.lookup })
        assertTrue(engine().why(r.traceId)!!.contains("I checked for newer notes that mention the same thing and found 1 note."))
        // purging the newer note takes its words out of the trace
        repo.captures.softDelete(moved.captureId)
        assertTrue(repo.captures.purge(moved.captureId))
        assertEquals("", trace(r).answerText)
    }

    @Test fun aMoveThatWasUnderstoodIsTheAnswerAndNeedsNoNewerLine() = runBlocking {
        val old = drawer()
        val safe = seed.note(
            "I moved my passport to the safe in the closet", RecordKind.PLACED, daysAgo = 5.0,
            item = "passport", where = "in the safe in the closet", direction = Direction.PLACED, supersedes = old.recordId,
        )
        val r = ask("Where is my passport?")
        assertEquals("Safe in the closet. You said so 5 days ago. Before that: top drawer of the desk, 4 weeks ago.", r.text)
        assertEquals(listOf(safe.recordId, old.recordId), r.sources.map { it.id })
        assertTrue(r.extras.isEmpty())
    }

    @Test fun anOlderOrUnrelatedNoteIsNotANewerMention() = runBlocking {
        other("My passport photo was ugly", 60.0)
        drawer()
        other("The desk drawer sticks", 2.0)
        assertTrue(ask("Where is my passport?").extras.isEmpty())
    }

    @Test fun loansAndLastEventsGetTheNewerNoteToo() = runBlocking {
        seed.note("I loaned my drill to Frank", RecordKind.LOAN, daysAgo = 20.0, item = "drill", person = "Frank", direction = Direction.LENT)
        other("Frank dropped the drill off this morning", 1.0)
        seed.note("I changed the furnace filter", RecordKind.EVENT, daysAgo = 14.0)
        other("New furnace filter went in", 2.0)
        val loan = ask("Who has my drill?")
        assertTrue(loan.text.startsWith("Frank has your drill"))
        assertEquals("A newer note also mentions your drill: \"Frank dropped the drill off this morning\" · yesterday", loan.extras.single().text)
        val event = ask("When did I last change the furnace filter?")
        assertEquals("You changed the furnace filter 2 weeks ago.", event.text)
        assertEquals("A newer note also mentions your furnace filter: \"New furnace filter went in\" · 2 days ago", event.extras.single().text)
    }

    // ---- an empty to-do list for a place

    @Test fun anEmptyPlaceListNeverSaysNothingAndShowsWhatMentionsThePlace() = runBlocking {
        val filter = other("When I'm at Home Depot I need to get furnace filters", 3.0)
        other("I painted the shed at home", 1.0)
        val r = ask("What do I need from Home Depot?")
        assertFalse(r.text.contains("I don't have anything for you to do at"))
        assertEquals("I have nothing filed as a to-do for Home Depot. Notes that mention it:", r.text)
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals(listOf(filter.recordId), r.sources.map { it.id })
        assertEquals("When I'm at Home Depot I need to get furnace filters", r.sources.single().quote)
        assertEquals("Sun 8 Nov", r.sources.single().date)
        assertEquals("open_tasks_at_place", trace(r).routeName)

        val none = ask("What do I need at the pharmacy?")
        assertEquals(AnswerWriter.NOTHING, none.text)
        assertEquals("I couldn't find a note about that.", none.text)
        assertEquals(AskResult.Kind.NOTHING, none.kind)
        assertEquals(TraceRoute.NONE, trace(none).route)
        // the unqualified list may still say it is empty
        assertEquals("You have nothing on your list.", ask("What do I need to do?").text)
    }

    // ---- to-dos a newer note says are done

    @Test fun aTaskANewerNoteSaysIsDoneLeavesTheSentenceAndStaysOpen() = runBlocking {
        val trash = task("I need to take the trash out tonight", 2.0, title = "Take the trash out tonight")
        task("Call the dentist", 3.0)
        val done = other("I took out the trash", 1.0)
        val r = ask("What do I need to do?")
        assertEquals("You have 1 thing. It is: Call the dentist (you said that 3 days ago).", r.text)
        assertEquals("May be done: Take the trash out tonight. A newer note says: \"I took out the trash\" · yesterday", r.extras.single().text)
        assertEquals(done.captureId, r.extras.single().source.captureId)
        assertEquals(TaskState.OPEN, repo.ask.tasks(includeSensitive = false).single { it.record.id == trash.recordId }.task.state)
        assertTrue(engine().why(r.traceId)!!.contains("I checked newer notes for to-dos they say are done and found 1 note."))
    }

    @Test fun aMentionThatDoesNotSayItWasDoneLeavesTheTaskInTheSentence() = runBlocking {
        task("I need to take the trash out tonight", 2.0, title = "Take the trash out tonight")
        other("The trash cans are out of bags", 1.0)
        val r = ask("What do I need to do?")
        assertTrue(r.text, r.text.contains("Take the trash out tonight"))
        assertTrue(r.extras.isEmpty())
    }

    @Test fun anOlderDoneNoteDoesNotCountAndAListOfOnlyDoneTasksSaysSo() = runBlocking {
        other("I bought coffee filters", 9.0)
        task("Buy coffee filters at Costco", 5.0, atPlace = "Costco")
        assertTrue(ask("What do I need at Costco?").extras.isEmpty())
        other("I got the coffee filters", 1.0)
        val r = ask("What do I need at Costco?")
        assertEquals("Everything on your list for Costco may be done.", r.text)
        assertTrue(r.sources.isEmpty())
        assertEquals(1, r.extras.size)
        assertEquals("Everything on your list may be done.", ask("What do I need to do?").text)
    }

    // ---- Private notes never appear

    @Test fun aPrivateNewerNoteIsNeverInALineAQuoteOrATrace() = runBlocking {
        drawer()
        task("Take the trash out", 4.0)
        seed.note("I loaned my drill to Frank", RecordKind.LOAN, daysAgo = 20.0, item = "drill", person = "Frank", direction = Direction.LENT)
        seed.note("I changed the furnace filter", RecordKind.EVENT, daysAgo = 14.0)
        other("My passport is now with zebra", 1.0, sensitive = true)
        other("I took out the trash with zebra", 1.0, sensitive = true)
        other("Frank returned the drill to zebra", 1.0, sensitive = true)
        other("The furnace filter is at zebra", 1.0, sensitive = true)
        // not Private itself, but about a Private subject
        val secret = seed.subject("zebra", SubjectType.PERSON, sensitive = true)
        seed.note("I took out the trash and moved the passport", RecordKind.OTHER, daysAgo = 0.5, subject = secret)
        for (q in listOf("Where is my passport?", "What do I need to do?", "Who has my drill?", "When did I last change the furnace filter?", "Did I change the furnace filter?")) {
            val r = ask(q)
            assertTrue(q, r.extras.isEmpty())
            val t = trace(r)
            val seen = r.toString() + t.answerText + t.stepsJson + t.sourceIds + engine().why(r.traceId)
            assertFalse(q, seen.contains("zebra"))
            assertFalse(q, seen.contains("moved the passport"))
        }
        assertTrue(ask("What do I need to do?").text.contains("Take the trash out"))
        assertFalse(events.any { "zebra" in it })
    }

    @Test fun aNoteIsNotQuotedAsTheAnswerWhenAPrivateOneAlsoMatches() = runBlocking {
        other("The wifi password is on the fridge", 3.0)
        assertEquals(AskResult.Kind.QUOTE, ask("What is the wifi password?").kind)
        other("The wifi password is zebra", 1.0, sensitive = true)
        val r = ask("What is the wifi password?")
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals(1, r.privateCount)
        assertFalse((r.toString() + trace(r).toString()).contains("zebra"))
    }

    // ---- quote, list, closest, nothing

    @Test fun oneClearNoteIsQuotedAndTheTraceSaysSo() = runBlocking {
        val g = other("Black Doves is a really good show on Netflix", 6.0)
        other("The doves came back to the feeder", 2.0)
        val r = ask("What did I think of Black Doves?")
        assertEquals(AskResult.Kind.QUOTE, r.kind)
        assertEquals("Black Doves is a really good show on Netflix", r.text)
        assertEquals(g.recordId, r.sources.first().id)
        assertEquals("You said: \"Black Doves is a really good show on Netflix\" · 6 days ago, Thu 5 Nov", AnswerWriter.line(r.sources.first()))
        assertEquals("opinion", trace(r).routeName)
        assertEquals(TraceOutcome.ANSWERED, trace(r).outcome)
        assertEquals("The answer quotes the one note that matched best, chosen by the app, not the model.", engine().why(r.traceId)!!.last())
    }

    @Test fun aQuoteShowsAtMostTwoOtherNotes() = runBlocking {
        other("The kayak paddle is red", 1.0)
        repeat(4) { other("The kayak trip number $it was fun", 2.0 + it) }
        repeat(8) { other("Unrelated thing $it about gardening", 10.0 + it) }
        val r = ask("What colour is the kayak paddle?")
        assertTrue(r.sources.size <= AnswerWriter.QUOTED)
    }

    @Test fun notesThatTieAreAList() = runBlocking {
        other("Olive oil is at Costco", 1.0)
        other("Olive oil is at Safeway", 2.0)
        val r = ask("What about olive oil?")
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals("Notes that match:", r.text)
    }

    @Test fun aWeakMatchIsOnlyTheClosestAndGoesToTheMissLog() = runBlocking {
        repeat(5) { other("The camping trip $it was lovely", 1.0 + it) }
        repeat(8) { other("Unrelated thing $it about gardening", 10.0 + it) }
        val r = ask("Where did I put the camping stove?")
        assertEquals("I couldn't find a note that clearly answers that. Closest:", r.text)
        assertEquals(AskResult.Kind.LIST, r.kind)
        assertEquals(AskEngine.CLOSEST, r.sources.size)
        assertEquals(TraceOutcome.NO_MATCH, trace(r).outcome)
        assertEquals(MissReason.NO_MATCH, db.missLog().all().single().reason)
        assertEquals("No note clearly answered it, so the app showed the closest ones.", engine().why(r.traceId)!!.last())
    }

    @Test fun didIOnlyEverSaysYesAndOnlyFromAnEventThatHoldsEveryWord() = runBlocking {
        seed.note("I took the trash out", RecordKind.EVENT, daysAgo = 1.0)
        seed.note("I paid the water bill", RecordKind.EVENT, daysAgo = 3.0)
        seed.note("I didn't water the ferns", RecordKind.EVENT, daysAgo = 2.0)
        val yes = ask("Did I take the trash out?")
        assertEquals("Yes. You took the trash out yesterday.", yes.text)
        assertEquals("did_i", trace(yes).routeName)
        assertEquals("Yes. You took the trash out yesterday.", ask("Have I taken the trash out yet?").text)
        for (q in listOf("Did I pay the electricity bill?", "Did I ever water the ferns?", "Did I take the trash out today?", "Have I paid the gas bill?")) {
            val r = ask(q)
            assertFalse(q, r.text.startsWith("Yes"))
            assertFalse(q, r.text.startsWith("No."))
        }
    }

    @Test fun theDateIsTheDayInTheZoneTheNoteWasMadeIn() = runBlocking {
        // 2026-11-10 23:30 in UTC is already the 11th in Auckland.
        val c = repo.captures.insertCapture("a kayak", "a kayak", app.stash.data.CaptureSource.VOICE, createdAt = clock.t - 45_000_000L, zone = "Pacific/Auckland")
        assertEquals("Wed 11 Nov", ask("anything on the kayak").sources.single { it.captureId == c.id }.date)
        seed.note("an old canoe", RecordKind.OTHER, daysAgo = 400.0)
        assertTrue(ask("anything on the canoe").sources.single().date.endsWith(" 2025"))
    }

    // ---- every answer kind

    /** Card 29: every answer carries a source with a quote and a date, or is the "no note" line. */
    private fun checkSourced(label: String, r: AskResult) {
        if (r.kind == AskResult.Kind.NOTHING) {
            assertEquals(label, AnswerWriter.NOTHING, r.text)
            return
        }
        assertTrue("$label has no source: ${r.text}", r.quoted.isNotEmpty())
        for (s in r.quoted) {
            assertTrue("$label: no quote", s.quote.isNotBlank())
            assertTrue("$label: no age", s.age.isNotBlank())
            assertTrue("$label: date '${s.date}'", Regex("^[A-Z][a-z]{2} \\d{1,2} [A-Z][a-z]{2}( \\d{4})?$").matches(s.date))
        }
    }

    @Test fun everyAnswerWriterOutputCarriesAQuotedDatedSource() = runBlocking {
        drawer()
        seed.note("I loaned my guitar to Sid", RecordKind.LOAN, daysAgo = 13.0, item = "guitar", person = "Sid", direction = Direction.LENT)
        task("Buy milk at Costco", 2.0, atPlace = "Costco")
        seed.note("I changed the furnace filter", RecordKind.EVENT, daysAgo = 14.0)
        seed.said("Pool test: free chlorine 5, pH 7.2, alkalinity 70", daysAgo = 2)
        val pool = seed.subject("shed", SubjectType.THING)
        seed.note("The shed roof leaks", RecordKind.REFERENCE, daysAgo = 4.0, subject = pool)
        val today = LocalDate.of(2026, 11, 11)
        val cat = lookups.catalog(includeSensitive = false)
        val ph = cat.metrics.first { it.label == "pH" }
        val hits = lookups.searchNotes("passport", includeSensitive = false)
        val outputs: Map<String, Answer?> = mapOf(
            "whereIs" to AnswerWriter.whereIs(lookups.whereIs("passport", includeSensitive = false)),
            "loans" to AnswerWriter.loans(lookups.loans(null, includeSensitive = false)),
            "openTasks" to AnswerWriter.openTasks(lookups.openTasks(null, null, includeSensitive = false), null, today, clock.now()),
            "errands" to AnswerWriter.errands(lookups.openTasks(null, null, includeSensitive = false).items, clock.now(), emptyMap()),
            "lastValue" to AnswerWriter.lastValue(lookups.metricReadings(ph.metricId, 2, includeSensitive = false), clock.now(), true),
            "readingList" to AnswerWriter.readingList(lookups.metricReadings(ph.metricId, 2, includeSensitive = false), clock.now()),
            "lastSession" to AnswerWriter.lastSession("Pool", lookups.lastSession(ph.subjectId!!, includeSensitive = false), clock.now()),
            "lastEvent" to AnswerWriter.lastEvent(lookups.lastEvent("furnace filter", includeSensitive = false)),
            "didI" to AnswerWriter.didI(lookups.didEvent("change the furnace filter", null, includeSensitive = false)),
            "onDate" to AnswerWriter.onDate("this month", lookups.capturesOn(DateRange(today.minusDays(40), today), includeSensitive = false)),
            "about" to AnswerWriter.about(lookups.aboutSubject("shed", includeSensitive = false)),
            "quote" to AnswerWriter.quote(hits),
        )
        for ((name, a) in outputs) {
            assertNotNull(name, a)
            val stamped = lookups.stamp(a!!.sources + a.extras.map { it.source }, includeSensitive = false)
            checkSourced(name, AskResult("t", a.text, AskResult.Kind.ANSWER, stamped, app.stash.data.WrittenBy.CODE, 0))
        }
        // Every writer that returns an Answer is in the map above.
        val writers = AnswerWriter::class.java.declaredMethods
            .filter { it.returnType == Answer::class.java && !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(writers, outputs.keys)
    }

    @Test fun everyRouteThroughTheEngineCarriesAQuotedDatedSourceOrSaysNoNote() = runBlocking {
        drawer()
        seed.note("I loaned my guitar to Sid", RecordKind.LOAN, daysAgo = 13.0, item = "guitar", person = "Sid", direction = Direction.LENT)
        task("Buy milk at Costco", 2.0, atPlace = "Costco")
        seed.note("I changed the furnace filter", RecordKind.EVENT, daysAgo = 14.0)
        seed.said("Pool test: free chlorine 5, pH 7.2, alkalinity 70", daysAgo = 2)
        val seen = mutableSetOf<AskResult.Kind>()
        for (q in listOf(
            "Where is my passport?", "Who has my guitar?", "What do I need at Costco?", "What do I need to do?", "What was my pH last time?",
            "How is the pool?", "When did I last change the furnace filter?", "Did I change the furnace filter?", "What did I say this week?",
            "anything about the passport drawer", "What did I think of the furnace filter?", "Where is my kayak?", "What do I need from Home Depot?",
        )) {
            val r = ask(q)
            seen += r.kind
            checkSourced(q, r)
            for (s in engine().markWrong(r.traceId)) assertTrue(q, s.date.isNotBlank())
        }
        assertTrue(seen.toString(), seen.containsAll(listOf(AskResult.Kind.ANSWER, AskResult.Kind.QUOTE, AskResult.Kind.NOTHING)))
    }

    @Test fun aModelsAnswerHasDatedSourcesToo() = runBlocking {
        val g = drawer()
        val loop = object : AskLoop {
            override fun usable() = true
            override suspend fun answer(question: String) = LoopOutcome.Answered("In the desk.", listOf(g.recordId), emptyList(), "a1")
        }
        val r = engine(loop).ask("anything odd")
        assertNotEquals("", r.sources.single().date)
    }
}
