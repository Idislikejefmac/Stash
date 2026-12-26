package app.stash

import app.stash.ask.AskEngine
import app.stash.ask.AskLoop
import app.stash.ask.AskResult
import app.stash.ask.Filed
import app.stash.ask.Lookups
import app.stash.ask.LoopOutcome
import app.stash.ask.NameRow
import app.stash.ask.NoteRow
import app.stash.ask.PlaceAsked
import app.stash.ask.Router
import app.stash.ask.Walk
import app.stash.ask.WalkFound
import app.stash.ask.WalkRules
import app.stash.ask.WalkWords
import app.stash.ask.Walks
import app.stash.data.*
import app.stash.domain.Attention
import app.stash.domain.NameKind
import app.stash.domain.RecordKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 53 A and B: the walks over filed items, their guards, and the question shapes. Invented words. */
@RunWith(RobolectricTestRunner::class)
class WalksTest {
    private val clock = FakeClock(Instant.parse("2026-12-20T18:00:00Z").toEpochMilli()) // a Sunday
    private val db = TestSupport.memoryDb()
    private val repo = TestSupport.repo(db, clock)
    private val asOf = clock.t

    @After fun close() = db.close()

    private suspend fun name(n: String, type: SubjectType, kinds: List<NameKind> = emptyList(), private: Boolean = false, aliases: String = "[]", into: String? = null): String {
        db.subjects().all().firstOrNull { it.name == n && it.type == type }?.let { return it.id }
        db.subjects().insert(SubjectEntity("$type-$n", type, n, n.lowercase(), aliases, sensitive = private, mergedIntoId = into, createdAt = 1, updatedAt = 1, kinds = NameKind.toJson(kinds)))
        return "$type-$n"
    }

    private var n = 0

    /** A note made on [on] (December 2026, or [month]) at [hour], filed as given; `filed = false` leaves it as the phone's rules would. */
    private suspend fun note(
        text: String, on: Int, place: String? = null, things: List<String> = emptyList(), act: Act? = Act.BOUGHT, filed: Boolean = true, kind: RecordKind = RecordKind.EVENT,
        hour: Int = 12, private: Boolean = false, month: Int = 12, minute: Int = 0, change: (RecordEntity) -> RecordEntity = { it },
    ): String {
        val id = "r${++n}"
        val at = Instant.parse("2026-%02d-%02dT%02d:%02d:00Z".format(month, on, hour, minute)).toEpochMilli()
        val c = repo.captures.insertCapture(text, text, createdAt = at, zone = "UTC", sensitive = private)
        val placeId = place?.let { name(it, SubjectType.PLACE) }
        val r = RecordEntity(id, c.id, "", 0, kind, text, text, createdAt = at, updatedAt = at, placeSubjectId = placeId.takeIf { kind != RecordKind.TASK }).let {
            if (filed) it.copy(act = act, day = LocalDate.of(2026, month, on).toEpochDay(), saidNow = false) else it
        }
        repo.records.replaceRecordsFor(
            c.id, ExtractionEntity("x$id", c.id, at, "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(
                RecordBundle(
                    change(r), task = if (kind == RecordKind.TASK) TaskEntity(id, atPlaceSubjectId = placeId, atPlaceText = place, lastActiveAt = at, createdAt = at, updatedAt = at) else null,
                    things = if (filed) things.map { name(it, SubjectType.THING) } else emptyList(),
                ),
            ),
        )
        return id
    }

    private class Loop : AskLoop {
        var asked = 0
        override fun usable() = true
        override suspend fun answer(question: String): LoopOutcome { asked++; return LoopOutcome.NoNote(emptyList(), emptyList(), "a") }
    }

    /** [earlier]: card 62's rule, off as in the app or on. */
    private suspend fun ask(q: String, loop: AskLoop? = null, earlier: Boolean = false): AskResult {
        clock.t = asOf
        return AskEngine(Lookups(repo.ask, clock::now, { ZoneOffset.UTC }).also { it.earlierPlaceLeads = earlier }, repo.traces, clock::now, { ZoneOffset.UTC }, "test", loop).ask(q)
    }

    private suspend fun route(r: AskResult) = repo.traces.get(r.traceId)!!.routeName

    private val lastAtCostco = "What was the last thing I purchased at Costco?"
    private val lastChicken = "When was the last time I purchased chicken at Costco?"

    /** The notes A to D of the design. */
    private suspend fun design() {
        note("I am at Costco and I just picked up some chicken breasts and maple syrup", 15, "Costco", listOf("chicken breasts", "maple syrup"))
        note("yesterday I bought syrup at Sprouts", 16, "Sprouts", listOf("syrup")) { it.copy(day = it.day!! - 1, happenedText = "yesterday", happenedOn = "2026-12-15") }
        note("Costco run, got bin bags and coffee", 19, "Costco", listOf("bin bags", "coffee"))
        note("need chicken thighs next time I'm at Costco", 20, "Costco", listOf("chicken thighs"), kind = RecordKind.TASK)
    }

    // ---------------------------------------------------------------- the two questions

    @Test fun theLastPurchaseAtAPlaceIsTheNewestDayAndNotTheToDo() = runBlocking {
        design()
        val loop = Loop()
        val r = ask(lastAtCostco, loop)
        assertEquals("The last purchase you noted at Costco: bin bags, coffee. Saturday 19 December.", r.text)
        assertEquals(listOf("Costco run, got bin bags and coffee"), r.sources.map { it.quote }); assertTrue(r.extras.toString(), r.extras.isEmpty())
        assertEquals(0, loop.asked); assertEquals("last_at", route(r)); assertEquals(WrittenBy.CODE, r.writtenBy)
    }

    @Test fun theLastOfAThingWalksBackToTheVisitThatHadIt() = runBlocking {
        design()
        val r = ask(lastChicken)
        assertEquals("The last time you noted buying chicken at Costco: Tuesday 15 December: chicken breasts.", r.text)
        assertEquals(1, r.sources.size); assertTrue(r.extras.toString(), r.extras.isEmpty())
        assertEquals("The last time you noted buying syrup: Tuesday 15 December (you said \"yesterday\", on Wednesday 16 December): syrup, maple syrup, at Sprouts and Costco.", ask("When did I last buy syrup?").text)
    }

    @Test fun everyNoteOfOneVisitIsKept() = runBlocking {
        note("Got rope at Costco", 18, "Costco", listOf("rope"), hour = 9); note("Got tape at Costco", 18, "Costco", listOf("tape"), hour = 10)
        val r = ask(lastAtCostco)
        assertEquals("The last purchase you noted at Costco: tape, rope. Friday 18 December.", r.text); assertEquals(2, r.sources.size)
    }

    @Test fun whenNoNoteSaysItTheNewestPurchaseAndTheToDoAreNamedAsWhatTheyAre() = runBlocking {
        note("Got bin bags at Costco", 19, "Costco", listOf("bin bags"))
        note("need chicken thighs next time I'm at Costco", 20, "Costco", listOf("chicken thighs"), kind = RecordKind.TASK)
        val r = ask(lastChicken)
        assertEquals("No note says you bought chicken at Costco.", r.text); assertTrue(r.sources.isEmpty())
        assertEquals(
            listOf("The last purchase you noted at Costco: \"Got bin bags at Costco\" \u00b7 yesterday", "On your list: \"need chicken thighs next time I'm at Costco\" \u00b7 6 hours ago"), r.extras.map { it.text },
        )
    }

    // ---------------------------------------------------------------- card 53c: "Same as" and Separate

    private fun names() = NamesRepository(db, clock)

    private suspend fun said(q: String) = ask(q).let { r -> listOf(r.text) + r.extras.map { it.text } }

    @Test fun twoNamesNoLikenessFindsAreOnePlaceOnlyOnceHeJoinsThem() = runBlocking {
        val gate = note("Got twine at Garden Gate", 10, "Garden Gate", listOf("twine"))
        note("Got pears at garden eight", 18, "garden eight", listOf("pears"))
        note("Got jam at garden eight", 18, "garden eight", listOf("jam"), hour = 13)
        val q = "What did I last buy at Garden Gate?"
        val alone = listOf("The last purchase you noted at Garden Gate: twine. Thursday 10 December.")
        assertEquals(alone, said(q))
        assertTrue(names().join("PLACE-garden eight", "PLACE-Garden Gate"))
        val joined = listOf("The last purchase you noted at Garden Gate: jam, pears. Friday 18 December.")
        assertEquals(joined, said(q))
        assertEquals(joined, said("What did I last buy at garden eight?"))
        assertEquals("The last time you noted buying twine at Garden Gate: Thursday 10 December: twine.", said("When did I last buy twine at garden eight?").first())
        clock.advance()
        assertTrue(names().separate("PLACE-garden eight"))
        assertEquals(alone, said(q))
        assertTrue(db.records().get(gate) != null)
    }

    @Test fun twoNamesALetterApartAreAtMostPointedOutUntilJoined() = runBlocking {
        note("Got rope at Dunmore", 10, "Dunmore", listOf("rope"))
        note("Got tape at Dunmoor", 18, "Dunmoor", listOf("tape"))
        val q = "What did I last buy at Dunmore?"
        val before = said(q)
        assertEquals(WalkWords.MAY_CHANGE + " The last purchase you noted at Dunmore: rope. Thursday 10 December.", before.first())
        assertEquals(2, before.size)
        names().join("PLACE-Dunmoor", "PLACE-Dunmore")
        for (place in listOf("Dunmore", "Dunmoor")) {
            assertEquals(listOf("The last purchase you noted at Dunmore: tape. Friday 18 December."), said("What did I last buy at $place?"))
        }
        clock.advance(); names().separate("PLACE-Dunmoor")
        assertEquals(before, said(q))
    }

    @Test fun twoNamesOfAThingAreOneThingOnceJoinedInFiledAndUnsortedNotes() = runBlocking {
        note("Got washing liquid at Costco", 10, "Costco", listOf("washing liquid"))
        note("Got detergent at Costco", 18, "Costco", listOf("detergent"))
        val q = "When did I last buy washing liquid?"
        val before = said(q)
        assertTrue(before.toString(), "Thursday 10 December" in before.first())
        names().join("THING-detergent", "THING-washing liquid")
        for (thing in listOf("washing liquid", "detergent")) {
            val now = said("When did I last buy $thing?").first()
            assertTrue(now, "Friday 18 December" in now)
        }
        note("more detergent today", 19, filed = false)
        assertEquals(2, said(q).size)
        clock.advance(); names().separate("THING-detergent")
        assertEquals(before, said(q))
    }

    @Test fun onlyAnAnswerThatSaysWhatItCountedOffersToChangeIt() = runBlocking {
        shops(); design()
        assertTrue(ask("What did I last buy at a grocery store?").counted)
        assertFalse(ask(lastAtCostco).counted)
    }

    // ---------------------------------------------------------------- nothing filed: as before

    @Test fun withNothingFiledEveryShapeIsAnsweredAsBefore() = runBlocking {
        note("I bought chicken at Costco", 18, "Costco", filed = false); note("I went to the grocery store", 17, filed = false)
        for (q in listOf(lastAtCostco, lastChicken, "When did I last buy chicken?", "When was I last at Costco?", "What did I buy at any grocery store?", "Which grocery stores have I been to?")) {
            val r = ask(q)
            assertFalse(q, route(r) in listOf("last_at", "last_of", "by_kind"))
            assertFalse(q, repo.traces.get(r.traceId)!!.stepsJson.contains("filed_items"))
        }
        assertEquals("You bought chicken at Costco 2 days ago.", ask("When did I last buy chicken at Costco?").text)
        for ((q, _) in moreWays()) {
            val r = ask(q)
            assertFalse(q, route(r) in listOf("last_at", "last_of", "by_kind"))
            assertFalse(q, repo.traces.get(r.traceId)!!.stepsJson.contains("filed_items"))
        }
    }

    @Test fun aPlaceOrThingNothingIsFiledForGoesOnAsBefore() = runBlocking {
        design()
        for (q in listOf("What did I last buy at Zupans?", "When did I last buy chicken at Zupans?", "When did I last buy a kayak?", "When did I last take the trash out?", "What did I last eat at Costco?", "When did I last get sick at Costco?")) {
            val loop = Loop()
            val r = ask(q, loop)
            assertFalse(q, route(r) in listOf("last_at", "last_of", "by_kind")); assertEquals(q, 1, loop.asked)
        }
    }

    // ---------------------------------------------------------------- guard 1: unfiled notes

    @Test fun aNewerUnsortedNoteIsShownFirst() = runBlocking {
        design()
        note("picked up batteries at Costco", 20, filed = false)
        for (q in listOf(lastAtCostco, lastChicken)) {
            val r = ask(q)
            assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE))
            assertEquals("A newer note mentions Costco and is not sorted yet: \"picked up batteries at Costco\" \u00b7 6 hours ago", r.extras.single().text)
        }
    }

    @Test fun anUnsortedNoteIsAlsoFoundByTheThingAndAnOlderOneIsNotShown() = runBlocking {
        design()
        note("Costco was closed", 10, filed = false)
        assertTrue(ask(lastAtCostco).extras.isEmpty())
        note("got more chicken today", 20, filed = false)
        assertEquals("A newer note mentions it and is not sorted yet: \"got more chicken today\" \u00b7 6 hours ago", ask(lastChicken).extras.single().text)
    }

    @Test fun aNameThatIsAnOrdinaryWordIsNotMentionedByAccident() = runBlocking {
        note("Got socks at Target", 10, "Target", listOf("socks"))
        note("my target weight is 70", 18, filed = false)
        val q = "What did I last buy at Target?"
        assertEquals("The last purchase you noted at Target: socks. Thursday 10 December.", ask(q).text)
        note("got gloves at the Target", 19, filed = false)
        assertEquals(1, ask(q).extras.size)
    }

    @Test fun noNoteSaysIsNeverSaidWhileAnythingLeavesRoomForOne() = runBlocking {
        note("Got bin bags at Costco", 12, "Costco", listOf("bin bags"))
        suspend fun denied() = ask(lastChicken).text.startsWith("No note says")
        assertTrue(denied())
        // Each of these alone takes the sentence away.
        val room: List<suspend () -> String> = listOf(
            { note("the chicken was good", 2, filed = false) },
            { note("Costco had chicken", 2, "Costco", act = null) },
            { note("Ages ago I got chicken at Costco", 2, "Costco", listOf("chicken")) { it.copy(day = null, happenedText = "ages ago") } },
            { note("Maybe got chicken at Costco", 2, "Costco", listOf("chicken")) { it.copy(confidence = Confidence.LOW) } },
            { note("Got chicken at Cosco", 2, "Cosco", listOf("chicken")) },
            { note("secret chicken", 2, filed = false, private = true) },
        )
        for ((i, make) in room.withIndex()) {
            val id = make()
            assertFalse("$i", denied())
            repo.captures.purge(db.records().get(id)!!.captureId)
            assertTrue("$i", denied())
        }
        note("Got chicken", 13, things = listOf("chicken"))
        val r = ask(lastChicken)
        assertEquals("No note says you bought chicken at Costco.", r.text); assertTrue(r.extras.first().text.startsWith("This note does not say where:"))
    }

    // ---------------------------------------------------------------- guard 2: guessed places

    @Test fun aGuessedPlaceNeverHeadsAnAnswer() = runBlocking {
        design()
        for (from in listOf(PlaceFrom.EARLIER_NOTE, PlaceFrom.NEARBY)) {
            val id = note("picked up some chicken wings", 20, "Costco", listOf("chicken wings")) { it.copy(placeFrom = from) }
            for ((q, head) in listOf(lastAtCostco to "bin bags, coffee", lastChicken to "chicken breasts")) {
                val r = ask(q)
                assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE) && head in r.text && "wings" !in r.text)
                assertEquals("Probably at Costco (you did not name the place): \"picked up some chicken wings\" \u00b7 6 hours ago", r.extras.single().text)
            }
            assertFalse("Costco" in ask("When did I last buy chicken wings?").text)
            repo.captures.purge(db.records().get(id)!!.captureId)
        }
        note("picked up string", 20, "Ace", listOf("string")) { it.copy(placeFrom = PlaceFrom.NEARBY) }
        assertNotEquals("nothing but a guess", "last_at", route(ask("What did I last buy at Ace?")))
    }

    @Test fun aCorrectionThatNamedThePlaceCountsAsSaid() = runBlocking {
        val old = note("Got string at Costco", 18, "Costco", listOf("string"))
        note("No, that was Sprouts", 19, "Sprouts", listOf("string")) { it.copy(day = it.day!! - 1, placeFrom = PlaceFrom.CORRECTED, supersedesRecordId = old) }
        assertEquals("The last purchase you noted at Sprouts: string. Friday 18 December.", ask("What did I last buy at Sprouts?").text)
        assertNotEquals("the corrected one is not counted", "last_at", route(ask(lastAtCostco)))
    }

    @Test fun aCorrectionThatNamesNoPlaceIsPointedOut() = runBlocking {
        note("Got rope at Costco", 10, "Costco", listOf("rope"))
        val old = note("Got chicken at Costco", 18, "Costco", listOf("chicken"))
        note("No, it was turkey", 19, null, listOf("turkey")) { it.copy(supersedesRecordId = old) }
        val r = ask(lastAtCostco)
        assertEquals(WalkWords.MAY_CHANGE + " The last purchase you noted at Costco: rope. Thursday 10 December.", r.text)
        assertEquals("A later note may correct this: \"No, it was turkey\" \u00b7 yesterday", r.extras.single().text)
        assertEquals("it was not chicken", "No note says you bought chicken at Costco.", ask(lastChicken).text)
    }

    @Test fun anUnansweredCorrectionOfTheAnswerIsPointedOut() = runBlocking {
        val old = note("Got string at Costco", 18, "Costco", listOf("string"))
        note("Maybe that was from Sprouts", 19, "Sprouts", act = null) { it.copy(linkKind = LinkKind.CORRECTS, linkRecordId = old, linkState = LinkState.ASKED) }
        assertTrue(ask(lastAtCostco).extras.any { it.text.startsWith("A later note may correct this:") })
    }

    // ---------------------------------------------------------------- guard 3: days

    @Test fun theDaySaidOrdersTheWalkNotTheDayItWasNoted() = runBlocking {
        note("Got rope at Costco", 14, "Costco", listOf("rope"))
        note("Ten days ago I got tape at Costco", 18, "Costco", listOf("tape")) { it.copy(day = it.day!! - 10, happenedText = "ten days ago", happenedOn = "2026-12-08") }
        val r = ask(lastAtCostco)
        assertEquals("The last purchase you noted at Costco: rope. Monday 14 December.", r.text); assertTrue(r.extras.isEmpty())
    }

    @Test fun aLooseOrImpossibleDayIsNeverStated() = runBlocking {
        note("Last week I got tape at Costco", 18, "Costco", listOf("tape")) { it.copy(day = LocalDate.of(2026, 12, 7).toEpochDay(), happenedText = "last week") }
        assertEquals("The last purchase you noted at Costco: tape. You said \"last week\", on Friday 18 December.", ask(lastAtCostco).text)
        note("Got rope at Costco", 9, "Costco", listOf("rope"))
        val r = ask(lastAtCostco)
        assertTrue(r.text, r.text.endsWith("rope. Wednesday 9 December.")); assertTrue(r.extras.single().text.startsWith("This note gives no clear day:"))
        for ((i, bad) in listOf(Long.MAX_VALUE, Long.MIN_VALUE, LocalDate.of(2031, 1, 1).toEpochDay(), -900_000L).withIndex()) {
            note("Got glue number $i at Costco", 1, "Costco", listOf("glue")) { it.copy(day = bad) }
        }
        assertEquals(r.text, ask(lastAtCostco).text)
    }

    // ---------------------------------------------------------------- other doubts

    @Test fun whatTheFilerWasUnsureOfOrMissedIsPointedOutNotCounted() = runBlocking {
        design()
        note("Costco I think, got foil", 20, "Costco", listOf("foil"), hour = 8) { it.copy(confidence = Confidence.LOW) }
        note("Costco again, grabbed ice", 20, "Costco", act = null, hour = 9)
        val r = ask(lastAtCostco)
        assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE) && "bin bags" in r.text); assertEquals(2, r.extras.size)
        note("bought chicken", 20, things = listOf("chicken"))
        assertTrue(ask(lastChicken).extras.any { it.text.startsWith("This note does not say where:") })
    }

    // ---------------------------------------------------------------- card 55: words of a filed note that no item quotes

    private val longTrip = "at Costco we got bread walnuts soup and detergent and then later some chicken"

    /** Chicken on the 5th, and a longer trip on the 12th whose item stops quoting before the chicken. */
    private suspend fun shortQuote(change: (RecordEntity) -> RecordEntity = { it }) {
        note("got chicken at Costco", 5, "Costco", listOf("chicken"))
        note(longTrip, 12, "Costco", listOf("bread", "walnuts", "soup", "detergent")) {
            change(it.copy(title = "Costco shopping", quote = "at Costco we got bread walnuts soup and detergent"))
        }
    }

    private suspend fun chickenOnTheFifthMayChange() {
        for ((q, head) in listOf(
            "When did I last buy chicken at Costco?" to "The last time you noted buying chicken at Costco: Saturday 5 December: chicken.",
            "When did I last buy chicken" to "The last time you noted buying chicken: Saturday 5 December: chicken, at Costco.",
        )) {
            val r = ask(q)
            assertEquals("${WalkWords.MAY_CHANGE} $head", r.text)
            assertEquals("A newer note also mentions it: \"$longTrip\" \u00b7 8 days ago", r.extras.single().text)
        }
    }

    @Test fun aNewerFiledNoteThatSaysTheThingOutsideItsQuoteIsPointedOut() = runBlocking {
        shortQuote()
        chickenOnTheFifthMayChange()
    }

    @Test fun aNewerFiledNoteThatSaysThePlaceOutsideItsQuoteIsPointedOut() = runBlocking {
        shops()
        note("Got rope at Costco", 12, "Costco", listOf("rope"))
        val text = "picked up a prescription and then stopped at Costco for coffee"
        note(text, 13, "Walgreens", listOf("prescription")) { it.copy(quote = "picked up a prescription") }
        for (q in listOf(lastAtCostco, "What did I last buy at a grocery store?")) {
            val r = ask(q)
            assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE) && "rope" in r.text && "Saturday 12 December" in r.text)
            assertEquals("A newer note also mentions Costco: \"$text\" \u00b7 7 days ago", r.extras.single().text)
        }
    }

    /** A purchase of milk and a to-do for chicken, filed from one note on the 14th. Returns the to-do's id. */
    private suspend fun milkAndToDo(text: String = "Bought milk at Costco, need chicken next time", todoQuote: String = "need chicken next time", privateToDo: Boolean = false): String {
        val at = Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()
        val c = repo.captures.insertCapture(text, text, createdAt = at, zone = "UTC", sensitive = false)
        val costco = name("Costco", SubjectType.PLACE)
        val bought = RecordEntity("bought", c.id, "", 0, RecordKind.EVENT, "Bought milk", "Bought milk at Costco", createdAt = at, updatedAt = at, placeSubjectId = costco)
            .copy(act = Act.BOUGHT, day = LocalDate.of(2026, 12, 14).toEpochDay(), saidNow = false)
        val todo = RecordEntity("todo", c.id, "", 1, RecordKind.TASK, "Buy it next time", todoQuote, createdAt = at, updatedAt = at).copy(saidNow = false)
        repo.records.replaceRecordsFor(
            c.id, ExtractionEntity("xpair", c.id, at, "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(
                RecordBundle(bought, things = listOf(name("milk", SubjectType.THING))),
                RecordBundle(
                    todo, task = TaskEntity("todo", atPlaceSubjectId = costco, atPlaceText = "Costco", lastActiveAt = at, createdAt = at, updatedAt = at),
                    things = listOf(if (privateToDo) name("secret parcel", SubjectType.THING, private = true) else name("chicken", SubjectType.THING)),
                ),
            ),
        )
        return todo.id
    }

    @Test fun wordsAnItemQuotesAreThatItemsBusiness() = runBlocking {
        note("got chicken at Costco", 5, "Costco", listOf("chicken"))
        val without = ask("When did I last buy chicken at Costco?")
        milkAndToDo()
        val r = ask("When did I last buy chicken at Costco?")
        assertEquals("The last time you noted buying chicken at Costco: Saturday 5 December: chicken.", without.text)
        assertEquals(without.text, r.text); assertTrue(r.extras.toString(), r.extras.isEmpty())
    }

    @Test fun wordsOutsideAToDosQuoteAreNotTheToDosWords() = runBlocking {
        note("got chicken at Costco", 5, "Costco", listOf("chicken"))
        val text = "need foil next time, and I got chicken today"
        note(text, 14, "Costco", listOf("foil"), kind = RecordKind.TASK) { it.copy(quote = "need foil next time") }
        val r = ask("When did I last buy chicken at Costco?")
        assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE))
        assertEquals("the age is said once", "A newer note also mentions it: \"$text\" \u00b7 6 days ago", r.extras.single().text)
    }

    @Test fun anOlderNoteOrOneWhoseOtherWordsNameNeitherIsNotShown() = runBlocking {
        note("got soup at Sprouts and then some chicken", 3, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") }
        note("got chicken at Costco", 5, "Costco", listOf("chicken"))
        note("got soup at Sprouts and the car park was full", 12, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") }
        val r = ask("When did I last buy chicken at Costco?")
        assertEquals("The last time you noted buying chicken at Costco: Saturday 5 December: chicken.", r.text); assertTrue(r.extras.toString(), r.extras.isEmpty())
    }

    @Test fun noNoteSaysIsNotSaidWhenOtherWordsOfAFiledNoteNameTheThingOrThePlace() = runBlocking {
        note("Got bin bags at Costco", 12, "Costco", listOf("bin bags"))
        suspend fun denied() = ask("When did I last buy chicken at Costco?").text.startsWith("No note says")
        assertTrue(denied())
        val room: List<suspend () -> String> = listOf(
            { note(longTrip, 10, "Costco", listOf("bread")) { it.copy(title = "Costco shopping", quote = "at Costco we got bread walnuts soup and detergent") } },
            { note("got soup at Sprouts and then went to Costco", 10, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") } },
        )
        for ((i, make) in room.withIndex()) {
            val id = make()
            assertFalse("$i", denied())
            repo.captures.purge(db.records().get(id)!!.captureId)
            assertTrue("$i", denied())
        }
    }

    @Test fun aPartlyFiledNoteNeedsNoRuleOfItsOwn() = runBlocking {
        note("got soup at Sprouts, then a long talk about gardens, fences, paint and weather", 13, "Sprouts", listOf("soup")) {
            it.copy(quote = "got soup at Sprouts", attention = Attention.PARTLY_FILED)
        }
        shortQuote { it.copy(attention = Attention.PARTLY_FILED) }
        chickenOnTheFifthMayChange()
    }

    @Test fun anOrdinaryWordPlaceOutsideTheQuoteCountsOnlyAfterAt() = runBlocking {
        note("Got socks at Target", 10, "Target", listOf("socks"))
        val q = "What did I last buy at Target?"
        note("got soup at Sprouts and my target weight is 70", 18, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") }
        assertEquals("The last purchase you noted at Target: socks. Thursday 10 December.", ask(q).text)
        note("got soup at Sprouts and gloves at the Target", 19, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") }
        assertEquals("A newer note also mentions Target: \"got soup at Sprouts and gloves at the Target\" \u00b7 yesterday", ask(q).extras.single().text)
    }

    @Test fun aQuoteThatIsNotInTheNoteLeavesAllOfItUnquoted() = runBlocking {
        note("got chicken at Costco", 5, "Costco", listOf("chicken"))
        val id = note("GOT soup, and chicken!", 12, "Sprouts", listOf("soup")) { it.copy(title = "Soup", quote = "got soup and chicken") }
        assertTrue("case and punctuation are ignored", ask("When did I last buy chicken at Costco?").extras.isEmpty())
        repo.captures.purge(db.records().get(id)!!.captureId)
        note("got soup and chicken", 12, "Sprouts", listOf("soup")) { it.copy(title = "Soup", quote = "bought soup with chicken") }
        assertEquals("A newer note also mentions it: \"got soup and chicken\" \u00b7 8 days ago", ask("When did I last buy chicken at Costco?").extras.single().text)
    }

    @Test fun aNoteWithAnItemThatIsPrivateIsPointedOutWithoutItsOtherWords() = runBlocking {
        note("got chicken at Costco", 5, "Costco", listOf("chicken"))
        milkAndToDo("Bought milk at Costco, some chicken, and collect the secret parcel", "collect the secret parcel", privateToDo = true)
        val r = ask("When did I last buy chicken at Costco?")
        assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE))
        assertEquals("A newer note also mentions it: \"Bought milk at Costco\" \u00b7 6 days ago", r.extras.single().text)
        assertFalse("secret" in repo.traces.get(r.traceId)!!.stepsJson)
    }

    // ---------------------------------------------------------------- Private, deleted

    @Test fun privateNotesAndNamesAreNeverUsed() = runBlocking {
        design()
        name("zanzibar parcel", SubjectType.THING, private = true)
        note("Costco, got it", 20, "Costco", listOf("zanzibar parcel"))
        note("Got foil at Costco", 20, "Costco", listOf("foil"), private = true)
        val r = ask(lastAtCostco)
        assertTrue(r.text, r.text.startsWith("The last purchase you noted at Costco: bin bags, coffee.")); assertTrue(r.extras.isEmpty())
        assertTrue("counted only", r.privateCount > 0)
        name("Hideout", SubjectType.PLACE, listOf(NameKind.RESTAURANT), private = true)
        note("ate there", 19, "Hideout", listOf("soup"), Act.ATE_OR_DRANK)
        for (q in listOf("What did I last eat at Hideout?", "Which restaurants have I been to?")) assertFalse(q, "Hideout" in ask(q).text)
    }

    @Test fun aCorrectionThatIsPrivateLeavesTheQuestionToTheOldWay() = runBlocking {
        note("Got rope at Costco", 10, "Costco", listOf("rope"))
        val old = note("Got tape at Costco", 18, "Costco", listOf("tape"))
        note("No, foil", 19, "Costco", listOf("foil"), private = true) { it.copy(supersedesRecordId = old) }
        assertNotEquals("last_at", route(ask(lastAtCostco)))
    }

    @Test fun aDeletedNoteIsNotCountedAndTakesItsWordsOutOfTheTrace() = runBlocking {
        design()
        val r = ask(lastAtCostco)
        repo.captures.purge(r.sources.single().captureId)
        assertEquals("", repo.traces.get(r.traceId)!!.answerText)
        assertTrue(ask(lastAtCostco).text.contains("chicken breasts, maple syrup. Tuesday 15 December"))
    }

    // ---------------------------------------------------------------- names

    @Test fun otherSpellingsMergedNamesAndSoundAlikes() = runBlocking {
        val main = name("Fernley's", SubjectType.PLACE, aliases = "[\"the big shop\"]")
        name("Fernleys Market", SubjectType.PLACE, into = main)
        note("Got rope at Fernleys Market", 10, "Fernleys Market", listOf("rope"))
        for (p in listOf("Fernley's", "Fernleys", "the big shop", "Fernleys Market")) {
            assertEquals(p, "The last purchase you noted at Fernley's: rope. Thursday 10 December.", ask("What did I last buy at $p?").text)
        }
        note("Got rope at Costco", 10, "Costco", listOf("rope"))
        assertEquals("I took \"cosco\" as Costco. The last purchase you noted at Costco: rope. Thursday 10 December.", ask("What did I last buy at Cosco?").text)
        note("Got tape at Cosco", 12, "Cosco", listOf("tape"))
        val r = ask(lastAtCostco)
        assertTrue(r.text, r.text.endsWith("rope. Thursday 10 December."))
        assertEquals("A newer note also mentions Cosco: \"Got tape at Cosco\" \u00b7 8 days ago", r.extras.single().text)
    }

    /** A shop's name as it is written, heard as a plural, or bare. "Finch" is also an ordinary word (a bird). */
    private val finch = listOf("Finch's", "Finch\u2019s", "Finches", "finches", "Finchs", "Finch")

    @Test fun aPossessiveAPluralAndABareNameAreOnePlace() = runBlocking {
        note("Picked up salmon at Finch's", 10, "Finch's", listOf("salmon"))
        note("We ran over to finches after lunch and got limes", 18, "finches", listOf("limes"))
        for (p in finch) {
            val r = ask("What did I get the last time I went to $p?")
            assertTrue("$p: ${r.text}", Regex("The last purchase you noted at (Finch's|finches): limes\\. Friday 18 December\\.").matches(r.text))
            assertTrue(p, r.extras.isEmpty())
        }
        assertEquals("The last purchase you noted at Finch's: limes. Friday 18 December.", ask("What did I last buy at Finch's?").text)
        assertEquals("The last time you noted buying salmon at Finch's: Thursday 10 December: salmon.", ask("When did I last buy salmon at Finch's?").text)
    }

    @Test fun eachFormStoredIsFoundByEachFormAsked() {
        for (stored in finch + listOf("Max's", "Maxes", "Ross's", "Ross", "Marsh's Market", "Marshes Market")) {
            val asked = when { stored.startsWith("Ma") && stored.endsWith("Market") -> listOf("Marsh's Market", "Marshes Market", "Marsh Market")
                stored.startsWith("Max") -> listOf("Max's", "Maxes", "Max"); stored.startsWith("Ross") -> listOf("Ross's", "Rosses", "Ross"); else -> finch }
            for (p in asked) assertTrue("$stored asked as $p", oneNote(stored, p, "Got rope") is WalkFound.Last && (oneNote(stored, p, "Got rope") as WalkFound.Last).tookAs == null)
        }
    }

    @Test fun aNewerNoteThatSaysThePlaceInAnotherFormIsPointedOut() = runBlocking {
        for (stored in finch) for (said in finch) {
            val found = oneNote(stored, "Finch's", "Got rope", "Quiet day. We went to $said and it was busy") as WalkFound.Last
            assertEquals("$stored, said as $said", 1, found.doubts.size)
        }
    }

    @Test fun otherNamesStayOtherPlaces() = runBlocking {
        for ((stored, asked) in listOf("Finley's" to "Finch's", "Finch's" to "Finley's", "Finch Lane Market" to "Finch's", "Finches" to "Finch Lane Market", "Prince's" to "Princess", "Birch's" to "Finches")) {
            assertNull("$stored asked as $asked", oneNote(stored, asked, "Got rope"))
        }
        // The birds, not the shop: an ordinary word is a place only after "at", "to" and the like.
        for (said in listOf("Watched the finches on the feeder", "Two finches again today", "We went to Finley's")) {
            val found = oneNote("Finch's", "Finch's", "Got rope", said) as WalkFound.Last
            assertTrue(said, found.doubts.isEmpty())
            assertEquals("Finch's", found.place)
        }
    }

    /** One purchase filed at [stored], then a newer note no model has filed; [asked] is what the question calls the place. */
    private fun oneNote(stored: String, asked: String, text: String, newer: String? = null): WalkFound? {
        val today = LocalDate.of(2026, 12, 20)
        fun row(id: String, words: String, day: Int, filed: Filed?) = NoteRow(
            recordId = id, captureId = "c$id", kind = RecordKind.EVENT, title = words, quote = words, captureText = words,
            capturedAt = Instant.parse("2026-12-%02dT12:00:00Z".format(day)).toEpochMilli(), filed = filed,
        )
        val rows = listOfNotNull(
            row("a", text, 10, Filed(true, Act.BOUGHT, LocalDate.of(2026, 12, 10).toEpochDay(), placeId = "p")), newer?.let { row("b", it, 18, null) },
        )
        return Walks(rows, listOf(NameRow("p", "p", true, stored, listOf(stored), emptyList())), emptyList(), today, ZoneOffset.UTC).run(Router.walk("What did I last buy at $asked?")!!)
    }

    // ---------------------------------------------------------------- card 56b

    @Test fun aPillTakenAtATimeWithNoDayIsAnsweredWithTheNotesDay() = runBlocking {
        // Stored as the projector stores a time with no day (FilerFillsTest): the note's day, and his words for it.
        val text = "Took the allergy pill at seven thirty"
        note(text, 11, things = listOf("allergy pill"), act = Act.TOOK, hour = 9, month = 11) { it.copy(happenedText = "at seven thirty", happenedOn = "2026-11-11") }
        val r = ask("How long ago did I take the allergy pill?")
        assertEquals("The last time you noted taking allergy pill: Wednesday 11 November: allergy pill.", r.text)
        assertTrue(r.extras.toString(), r.extras.isEmpty()); assertFalse("you said" in r.text)
    }

    // ---------------------------------------------------------------- card 62: a place he said minutes before

    private val lastAtDunmores = "What did I last buy at Dunmore's?"

    /** A note that names no place, linked by the filer to [to], whose place it was given. */
    private suspend fun more(text: String, on: Int, to: String, things: List<String>, hour: Int = 12, minute: Int = 12, place: String = "Dunmore's", change: (RecordEntity) -> RecordEntity = { it }) =
        note(text, on, place, things, hour = hour, minute = minute) { change(it.copy(placeFrom = PlaceFrom.EARLIER_NOTE, linkKind = LinkKind.ADDS_TO, linkRecordId = to)) }

    private suspend fun both(q: String) = ask(q) to ask(q, earlier = true)

    /** As the filer marks "I'm at ...": he speaks as being there. */
    private val there: (RecordEntity) -> RecordEntity = { it.copy(saidNow = true) }

    private suspend fun screws(minute: Int = 0) = note("I'm at Dunmore's getting wood screws", 19, "Dunmore's", listOf("wood screws"), minute = minute, change = there)
    private val bladeText = "And a new blade for the hacksaw"
    private val probably = "Probably at Dunmore's (you did not name the place): \"$bladeText\" \u00b7 yesterday"

    @Test fun whatHeAddsMinutesLaterIsOfTheSamePlace() = runBlocking {
        val first = screws()
        more(bladeText, 19, first, listOf("blade"))
        val (off, on) = both(lastAtDunmores)
        assertEquals(WalkWords.MAY_CHANGE + " The last purchase you noted at Dunmore's: wood screws. Saturday 19 December.", off.text)
        assertEquals(listOf(probably), off.extras.map { it.text })
        assertEquals("The last purchase you noted at Dunmore's: blade, wood screws. Saturday 19 December. You named Dunmore's 12 minutes earlier, in another note.", on.text)
        assertTrue(on.extras.toString(), on.extras.isEmpty())
        assertEquals("the earlier note is there once", listOf(bladeText, "I'm at Dunmore's getting wood screws"), on.sources.map { it.quote })
    }

    @Test fun theAppAnswersWithTheRuleOn() = runBlocking {
        more(bladeText, 19, screws(), listOf("blade"))
        val app = AskEngine(Lookups(repo.ask, clock::now, { ZoneOffset.UTC }), repo.traces, clock::now, { ZoneOffset.UTC }, "test").ask(lastAtDunmores)
        assertTrue(WalkRules.EARLIER_PLACE_LEADS)
        assertEquals("The last purchase you noted at Dunmore's: blade, wood screws. Saturday 19 December. You named Dunmore's 12 minutes earlier, in another note.", app.text)
        assertTrue(app.extras.toString(), app.extras.isEmpty())
    }

    /** The guard: only a note in which he says he is there, or has just been, that same day, gives its place as said. */
    @Test fun aShopMentionedOrSaidOfAnotherDayDoesNotLead() = runBlocking {
        note("Got glue at Dunmore's", 2, "Dunmore's", listOf("glue"))
        fun day(on: Int) = java.time.LocalDate.of(2026, 12, on).toEpochDay()
        /** Whether the blade leads over the earlier visit, after a note of [words] filed as given. */
        suspend fun leads(
            words: String, kind: RecordKind = RecordKind.EVENT, act: Act? = Act.VISITED, minute: Int = 12, hour: Int = 12,
            item: (RecordEntity) -> RecordEntity = { it }, change: (RecordEntity) -> RecordEntity,
        ): Boolean {
            val first = note(words, 19, "Dunmore's", act = act, kind = kind, change = change)
            val blade = more(bladeText, 19, first, listOf("blade"), hour = hour, minute = minute, change = item)
            val (off, on) = both(lastAtDunmores)
            val led = "blade" in on.text
            if (!led) { assertEquals(words, off.text, on.text); assertEquals(words, off.extras.map { it.text }, on.extras.map { it.text }) }
            for (id in listOf(blade, first)) repo.captures.purge(db.records().get(id)!!.captureId)
            return led
        }
        assertTrue("there now", leads("I'm at Dunmore's", change = there))
        assertTrue("sixty minutes", leads("I'm at Dunmore's", hour = 13, minute = 0, change = there))
        assertFalse("over sixty minutes", leads("I'm at Dunmore's", hour = 13, minute = 1, change = there))
        assertFalse("only its hours", leads("Dunmore's closes at nine", kind = RecordKind.REFERENCE, act = null) { it })
        assertFalse("yesterday", leads("Yesterday I was at Dunmore's") { it.copy(day = day(18)) })
        assertFalse("another day, whatever else is said", leads("Yesterday I was at Dunmore's") { it.copy(day = day(18), saidNow = true) })
        assertFalse("tomorrow", leads("Tomorrow I'm going to Dunmore's", act = null) { it.copy(day = null) })
        assertFalse("earlier, not there now", leads("I was at Dunmore's") { it })
        assertFalse("not filed by the model", leads("I'm at Dunmore's") { it.copy(day = null, saidNow = null) })
        assertFalse("what was added is of another day", leads("I'm at Dunmore's", item = { it.copy(day = day(18)) }, change = there))
    }

    @Test fun aVisitWhoseFirstNoteBuysNothingIsStillTheNewest() = runBlocking {
        note("Got glue at Dunmore's", 5, "Dunmore's", listOf("glue"))
        val here = note("I'm at Dunmore's", 19, "Dunmore's", act = Act.VISITED, change = there)
        more(bladeText, 19, here, listOf("blade"))
        val (off, on) = both(lastAtDunmores)
        assertEquals(WalkWords.MAY_CHANGE + " The last purchase you noted at Dunmore's: glue. Saturday 5 December.", off.text)
        assertEquals(listOf(probably), off.extras.map { it.text })
        assertEquals("The last purchase you noted at Dunmore's: blade. Saturday 19 December. You named Dunmore's 12 minutes earlier, in another note.", on.text)
        assertEquals(listOf(bladeText, "I'm at Dunmore's"), on.sources.map { it.quote }); assertTrue(on.extras.isEmpty())
        // "No note says" names that visit as the newest purchase there, and shows the note that names the shop.
        val none = ask("When did I last buy paint at Dunmore's?", earlier = true)
        assertEquals("No note says you bought paint at Dunmore's.", none.text)
        assertEquals(
            listOf("The last purchase you noted at Dunmore's: \"$bladeText\" \u00b7 yesterday", "You named Dunmore's 12 minutes earlier, in another note. \"I'm at Dunmore's\" \u00b7 yesterday"),
            none.extras.map { it.text },
        )
        // Asked for the thing itself, it is found there, and never both found and doubted.
        assertTrue(ask("When did I last buy a blade at Dunmore's?", earlier = true).text.startsWith("The last time you noted buying"))
    }

    @Test fun allThreeNotesOfOneTripAreTheAnswer() = runBlocking {
        val first = screws()
        more(bladeText, 19, first, listOf("blade"))
        note("Still at Dunmore's, got twine", 19, "Dunmore's", listOf("twine"), minute = 30)
        val (off, on) = both(lastAtDunmores)
        assertEquals("The last purchase you noted at Dunmore's: twine, wood screws. Saturday 19 December.", off.text); assertTrue(off.extras.isEmpty())
        assertEquals("The last purchase you noted at Dunmore's: twine, blade, wood screws. Saturday 19 December. You named Dunmore's 12 minutes earlier, in another note.", on.text)
        assertEquals(3, on.sources.size); assertTrue(on.extras.isEmpty())
    }

    @Test fun onlyANoteOfTheLastHourThatStillSaysThePlaceCounts() = runBlocking {
        note("Got glue at Dunmore's", 2, "Dunmore's", listOf("glue"))
        suspend fun leads() = "blade" in ask(lastAtDunmores, earlier = true).text
        /** Whether the blade leads, once [change] has been made to the note before it. */
        suspend fun after(make: suspend () -> String, on: Int = 19, hour: Int = 12, minute: Int = 12, change: suspend (RecordEntity) -> Unit = {}): Boolean {
            val first = make()
            val blade = more(bladeText, on, first, listOf("blade"), hour, minute)
            val capture = db.records().get(first)!!.captureId
            change(db.records().get(first)!!)
            val (off, now) = both(lastAtDunmores)
            val led = leads()
            if (!led) { assertEquals(off.text, now.text); assertEquals(off.extras.map { it.text }, now.extras.map { it.text }) }
            for (id in listOf(db.records().get(blade)!!.captureId, capture)) repo.captures.purge(id)
            return led
        }
        assertTrue("as it is", after({ screws() }))
        assertTrue("60 minutes", after({ screws() }, hour = 13, minute = 0))
        assertFalse("61 minutes", after({ screws() }, hour = 13, minute = 1))
        assertFalse("the day before", after({ note("I'm at Dunmore's", 18, "Dunmore's", act = Act.VISITED, hour = 23, minute = 50, change = there) }, hour = 0, minute = 10))
        assertFalse("a to-do", after({ note("Need screws from Dunmore's", 19, "Dunmore's", listOf("wood screws"), kind = RecordKind.TASK) }))
        assertFalse("deleted", after({ screws() }) { repo.captures.softDelete(it.captureId) })
        assertFalse("Private", after({ screws() }) { r -> db.captures().update(db.captures().get(r.captureId)!!.copy(sensitive = true)) })
        assertFalse("it was only a guess there", after({ screws() }) { db.records().update(it.copy(placeFrom = PlaceFrom.NEARBY)) })
        assertFalse("another place now", after({ screws() }) { db.records().update(it.copy(placeSubjectId = name("Ace", SubjectType.PLACE))) })
        assertFalse("corrected", after({ screws() }) { r -> note("No, that was Ace", 19, "Ace", listOf("wood screws"), minute = 20) { it.copy(supersedesRecordId = r.id) } })
    }

    @Test fun aPlaceFromThePhonesPositionNeverLeads() = runBlocking {
        note("Got glue at Dunmore's", 2, "Dunmore's", listOf("glue"))
        val first = screws()
        more(bladeText, 19, first, listOf("blade")) { it.copy(placeFrom = PlaceFrom.NEARBY) }
        val (off, on) = both(lastAtDunmores)
        for (r in listOf(off, on)) {
            assertEquals(WalkWords.MAY_CHANGE + " The last purchase you noted at Dunmore's: wood screws. Saturday 19 December.", r.text)
            assertEquals(listOf(probably), r.extras.map { it.text })
        }
    }

    @Test fun withNoPlaceAskedThePlaceIsSaidWithTheSentence() = runBlocking {
        val text = "And a hacksaw blade"
        more(text, 19, screws(), listOf("hacksaw blade"))
        val (off, on) = both("When did I last buy a hacksaw blade?")
        assertEquals("The last time you noted buying hacksaw blade: Saturday 19 December: hacksaw blade.", off.text)
        assertEquals(listOf(text), off.sources.map { it.quote })
        assertEquals("The last time you noted buying hacksaw blade: Saturday 19 December: hacksaw blade, at Dunmore's. You named Dunmore's 12 minutes earlier, in another note.", on.text)
        assertEquals(listOf(text, "I'm at Dunmore's getting wood screws"), on.sources.map { it.quote })
    }

    @Test fun theMinutesAreSaidInWords() = runBlocking {
        val first = screws()
        for ((minute, said) in listOf(0 to "just before", 1 to "1 minute earlier", 2 to "2 minutes earlier")) {
            val id = more(bladeText, 19, first, listOf("blade"), minute = minute)
            assertTrue(said, ask(lastAtDunmores, earlier = true).text.endsWith(" You named Dunmore's $said, in another note."))
            repo.captures.purge(db.records().get(id)!!.captureId)
        }
    }

    @Test fun aPossibleCorrectionOfTheEarlierNoteIsPointedOut() = runBlocking {
        val here = note("I'm at Dunmore's", 19, "Dunmore's", act = Act.VISITED, change = there)
        more(bladeText, 19, here, listOf("blade"))
        note("Maybe that was Ace", 19, "Ace", act = null, minute = 40) { it.copy(linkKind = LinkKind.CORRECTS, linkRecordId = here, linkState = LinkState.ASKED) }
        val r = ask(lastAtDunmores, earlier = true)
        assertTrue(r.text, "blade" in r.text && r.text.startsWith(WalkWords.MAY_CHANGE))
        assertEquals("A later note may correct this: \"Maybe that was Ace\" \u00b7 yesterday", r.extras.single().text)
    }

    @Test fun aListOfPurchasesByKindSaysItTooAndTheNamesOfPlacesDoNotCountIt() = runBlocking {
        name("Dunmore's", SubjectType.PLACE, listOf(NameKind.HARDWARE_STORE))
        val here = note("I'm at Dunmore's", 19, "Dunmore's", act = Act.VISITED, change = there)
        more(bladeText, 19, here, listOf("blade"))
        val on = ask("What did I buy at any hardware store?", earlier = true)
        assertEquals("Purchases you noted at hardware stores. Dunmore's: blade (Saturday 19 December). You named Dunmore's 12 minutes earlier, in another note.", on.text)
        assertEquals(listOf(bladeText, "I'm at Dunmore's"), on.sources.map { it.quote })
        val (offNames, onNames) = both("Which hardware stores have I been to?")
        assertEquals(offNames.text, onNames.text); assertEquals(listOf("I'm at Dunmore's"), onNames.sources.map { it.quote })
    }

    // ---------------------------------------------------------------- card 55b: a place in unquoted words

    /** Chicken at Halloran's on the 5th, then bread there on the 12th, its item not quoting the words that name the place. */
    private suspend fun hallorans() {
        note("Got chicken at Halloran's", 5, "Halloran's", listOf("chicken"))
        note("I'm at Halloran's. Got bread", 12, "Halloran's", listOf("bread")) { it.copy(title = "Bread", quote = "Got bread") }
    }

    @Test fun aPlaceInUnquotedWordsRaisesNothingForAnotherThing() = runBlocking {
        hallorans()
        val r = ask("When did I last buy chicken at Halloran's?")
        assertEquals("The last time you noted buying chicken at Halloran's: Saturday 5 December: chicken.", r.text)
        assertTrue(r.extras.toString(), r.extras.isEmpty())
    }

    @Test fun aPlaceInUnquotedWordsDoesNotStopNoNoteSays() = runBlocking {
        hallorans()
        assertEquals("No note says you bought saffron at Halloran's.", ask("When did I buy saffron at Halloran's?").text)
    }

    @Test fun aThingFiledWithNoPlaceMayHaveTheUnquotedOne() = runBlocking {
        note("Got chicken at Halloran's", 5, "Halloran's", listOf("chicken"))
        val text = "Stopped at Halloran's on the way home. Got chicken"
        note(text, 12, things = listOf("chicken")) { it.copy(title = "Chicken", quote = "Got chicken") }
        val r = ask("When did I last buy chicken at Halloran's?")
        assertEquals("A newer note also mentions Halloran's: \"$text\" \u00b7 8 days ago", r.extras.single().text)
    }

    @Test fun withOnlyAPlaceAskedAnItemThereAccountsForTheUnquotedName() = runBlocking {
        note("Got chicken at Halloran's", 5, "Halloran's", listOf("chicken"))
        val q = "What did I last buy at Halloran's?"
        val text = "got soup at Sprouts and then went to Halloran's"
        val elsewhere = note(text, 12, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") }
        assertEquals("A newer note also mentions Halloran's: \"$text\" \u00b7 8 days ago", ask(q).extras.single().text)
        repo.captures.purge(db.records().get(elsewhere)!!.captureId)
        note("I'm at Halloran's. Got bread", 13, "Halloran's", listOf("bread")) { it.copy(title = "Bread", quote = "Got bread", day = null, happenedText = "ages ago") }
        assertEquals("This note gives no clear day: \"Got bread\" \u00b7 7 days ago", ask(q).extras.single().text)
    }

    @Test fun aThingAskedStillHedgesWhenNothingOfTheNoteIsFiledAtThePlace() = runBlocking {
        note("Got chicken at Halloran's", 5, "Halloran's", listOf("chicken"))
        val text = "got soup at Sprouts and then went to Halloran's"
        val elsewhere = note(text, 12, "Sprouts", listOf("soup")) { it.copy(quote = "got soup at Sprouts") }
        suspend fun chicken() = ask("When did I last buy chicken at Halloran's?")
        suspend fun saffron() = ask("When did I buy saffron at Halloran's?").text
        assertEquals("A newer note also mentions Halloran's: \"$text\" \u00b7 8 days ago", chicken().extras.single().text)
        assertFalse(saffron().startsWith("No note says"))
        repo.captures.purge(db.records().get(elsewhere)!!.captureId)
        note("got soup and then went back to Halloran's", 12, "Halloran's", listOf("soup")) { it.copy(quote = "got soup") }
        assertTrue(chicken().extras.toString(), chicken().extras.isEmpty())
        assertEquals("No note says you bought saffron at Halloran's.", saffron())
    }

    @Test fun aReplacedItemAtThePlaceDoesNotAccountForTheUnquotedName() = runBlocking {
        note("Got rope at Costco", 10, "Costco", listOf("rope"))
        val text = "got soup at Sprouts, got string at Costco, went back to Costco after"
        val at = Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()
        val c = repo.captures.insertCapture(text, text, createdAt = at, zone = "UTC", sensitive = false)
        suspend fun item(id: String, seq: Int, quote: String, place: String, thing: String) = RecordBundle(
            RecordEntity(id, c.id, "", seq, RecordKind.EVENT, quote, quote, createdAt = at, updatedAt = at, placeSubjectId = name(place, SubjectType.PLACE))
                .copy(act = Act.BOUGHT, day = LocalDate.of(2026, 12, 14).toEpochDay(), saidNow = false),
            things = listOf(name(thing, SubjectType.THING)),
        )
        repo.records.replaceRecordsFor(
            c.id, ExtractionEntity("xtwo", c.id, at, "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(item("soup", 0, "got soup at Sprouts", "Sprouts", "soup"), item("string", 1, "got string at Costco", "Costco", "string")),
        )
        note("No, the string was from Sprouts", 15, "Sprouts", listOf("string")) { it.copy(placeFrom = PlaceFrom.CORRECTED, supersedesRecordId = "string") }
        assertEquals("A newer note also mentions Costco: \"$text\" \u00b7 6 days ago", ask(lastAtCostco).extras.single().text)
    }

    // ---------------------------------------------------------------- kinds

    private suspend fun shops() {
        name("Costco", SubjectType.PLACE, listOf(NameKind.GENERAL_STORE, NameKind.GROCERY_STORE)); name("Sprouts", SubjectType.PLACE, listOf(NameKind.GROCERY_STORE))
        name("Ace", SubjectType.PLACE, listOf(NameKind.HARDWARE_STORE))
    }

    @Test fun anyPlaceOfAKind() = runBlocking {
        shops(); design()
        note("Got nails at Ace", 20, "Ace", listOf("nails"))
        assertEquals("The last purchase you noted at a grocery store: bin bags, coffee at Costco. Saturday 19 December. Counted as grocery stores: Costco, Sprouts.", ask("What did I last buy at a grocery store?").text)
        assertEquals("The last time you noted buying nails at a store: Sunday 20 December: nails, at Ace. Counted as stores: Ace, Costco, Sprouts.", ask("When did I last buy nails at any store?").text)
        assertEquals(
            "Purchases you noted at grocery stores. Costco: bin bags, coffee (Saturday 19 December), chicken breasts, maple syrup (Tuesday 15 December); " +
                "Sprouts: syrup (Tuesday 15 December (you said \"yesterday\", on Wednesday 16 December)).",
            ask("What did I buy at any grocery store?").text,
        )
        assertEquals("Hardware stores in your notes: Ace.", ask("Which hardware stores have I been to?").text)
        assertNotEquals("a kind no name holds", "by_kind", route(ask("Which pet stores have I been to?")))
    }

    @Test fun aKindQuestionSaysWhatIsNotSortedOrHasNoKind() = runBlocking {
        shops(); design()
        note("Got eggs at Zupans", 20, "Zupans", listOf("eggs")); note("hello there", 20, filed = false)
        val r = ask("What did I last buy at any grocery store?")
        assertTrue(r.text, r.text.startsWith(WalkWords.MAY_CHANGE) && r.text.endsWith(" 1 newer note is not sorted yet."))
        assertEquals("At Zupans, which has no kind yet: \"Got eggs at Zupans\" \u00b7 6 hours ago", r.extras.single().text)
    }

    @Test fun purgingANoteOfACountedNameBlanksTheAnswer() = runBlocking {
        shops(); design()
        val r = ask("What did I last buy at a grocery store?")
        repo.captures.purge(db.records().get("r2")!!.captureId)
        assertEquals("", repo.traces.get(r.traceId)!!.answerText)
    }

    // ---------------------------------------------------------------- the shapes

    private fun at(p: String, act: Act = Act.BOUGHT) = Walk.LastAt(PlaceAsked.Named(p), act)
    private fun of(t: String, p: String? = null, act: Act = Act.BOUGHT, plain: Boolean = true) = Walk.LastOf(t, p?.let(PlaceAsked::Named), act, plain)
    private val grocery = PlaceAsked.OfKind(NameKind.GROCERY_STORE, "grocery store")

    @Test fun theShapes() {
        val table = listOf(
            lastAtCostco to at("costco"), "What did I last buy at Costco?" to at("costco"), "What did I last pick up from the Home Depot" to at("home depot"),
            "What did I buy at Costco last time?" to at("costco"), "What did I get last time I was at Costco" to at("costco"), "What was my last purchase at Fry's?" to at("frys"),
            "When did I last buy something at Costco" to at("costco"), "When did I last shop at Costco" to at("costco"),
            "What was the last thing I ate at Chipotle" to at("chipotle", Act.ATE_OR_DRANK), "When did I last eat at Chipotle" to at("chipotle", Act.ATE_OR_DRANK),
            "When was I last at Costco?" to at("costco", Act.VISITED), "When did I last go to the dentist" to at("dentist", Act.VISITED),
            lastChicken to of("chicken", "costco"), "When did I last buy chicken" to of("chicken"), "When did I buy chicken at Costco last?" to of("chicken", "costco"),
            "When did I last get some eggs at Costco" to of("eggs", "costco", plain = false), "When did I last take ibuprofen?" to of("ibuprofen", act = Act.TOOK, plain = false),
            "What did I last buy at any grocery store?" to Walk.LastAt(grocery, Act.BOUGHT), "When did I last buy eggs at a grocery store" to Walk.LastOf("eggs", grocery, Act.BOUGHT, true),
            "Which hardware stores have I been to?" to Walk.ByKind(PlaceAsked.OfKind(NameKind.HARDWARE_STORE, "hardware store"), null),
            "What have I bought at pharmacies" to Walk.ByKind(PlaceAsked.OfKind(NameKind.PHARMACY, "pharmacy"), Act.BOUGHT), "What did I buy at the supermarket" to
                Walk.ByKind(PlaceAsked.OfKind(NameKind.GROCERY_STORE, "supermarket"), Act.BOUGHT),
        )
        for ((q, want) in table + moreWays()) assertEquals(q, want, Router.walk(q))
    }

    /** Card 57's wordings. */
    private fun moreWays(): List<Pair<String, Walk>> {
        val chicken = of("chicken"); val there = of("chicken", "costco"); val costco = at("costco"); val visit = at("costco", Act.VISITED)
        return listOf(
            "What were the last things I bought at Costco and when" to costco,
            "What were some of the last things I bought at Costco and when" to costco,
            "What were the last few things I got at Costco" to costco,
            "When did I last buy chicken and where" to chicken,
            "When was the last time I purchased chicken and where did I get it" to chicken,
            "What did we buy at Costco last time" to costco,
            "When did we last buy chicken" to chicken,
            "When was the last time we went to Costco" to visit,
            "When were we last at Costco" to visit,
            "When's the last time I got chicken" to of("chicken", plain = false),
            "When is the last time I bought chicken" to chicken,
            "Last time I bought chicken" to chicken,
            "The last time I bought chicken at Costco" to there,
            "Tell me the last time I bought chicken" to chicken,
            "Can you tell me when I last bought chicken" to chicken,
            "Do you know when I last bought chicken at Costco" to there,
            "Do you remember what I last bought at Costco" to costco,
            "Where did I last buy chicken" to chicken,
            "Where did I buy the chicken" to chicken,
            "When did I buy chicken" to chicken,
            "When did I buy chicken at Costco" to there,
            "How long ago did I buy chicken" to chicken,
            "How long has it been since I bought chicken" to chicken,
            "How long since I bought chicken at Costco" to there,
            "How long ago did I take ibuprofen" to of("ibuprofen", act = Act.TOOK, plain = false),
            "How long since I was last at Costco" to visit,
            "What did I get the last time I went to Costco" to costco,
            "What did I pick up at Costco the last time I was there" to costco,
            "When did I last order filters" to of("filters", plain = false),
            "What did I last order from Amazon" to at("amazon"),
            "When was my last Costco trip" to visit,
            "When was my last trip to Costco" to visit,
            "What did I buy on my last Costco run" to costco,
        )
    }

    @Test fun moreWaysToAskGiveTheSameSentences() = runBlocking {
        design()
        assertEquals("The last purchase you noted at Costco: bin bags, coffee. Saturday 19 December.", ask("What were some of the last things I bought at Costco and when").text)
        for (q in listOf("When did we last buy chicken", "Where did I buy the chicken")) {
            assertEquals(q, "The last time you noted buying chicken: Tuesday 15 December: chicken breasts, at Costco.", ask(q).text)
        }
        assertEquals("The last time you noted buying syrup: Tuesday 15 December (you said \"yesterday\", on Wednesday 16 December): syrup, maple syrup, at Sprouts and Costco.", ask("How long ago did I buy syrup").text)
        assertEquals("The last time you noted being at Costco: Saturday 19 December.", ask("When was my last Costco trip").text)
    }

    @Test fun nearMisses() {
        for (q in listOf(
            "", "Did I store the ladder?", "What is my target weight?", "What do I need at Costco?", "What did I buy at Costco?", "What did I buy at Costco last week?", "What groceries do I need",
            "When did I last change the furnace filter?", "What was my pH last time?", "Where did I last see the drill", "Which drill did I buy", "What did I last say about Costco", "Who was last at Costco",
            "When did I last buy something",
            // Card 57.
            "What did I get at Costco", "What did we buy at Costco", "What did I buy yesterday", "What did I buy last Saturday", "What have I bought at Costco this month",
            "When did I buy chicken last week", "When did I buy chicken at Costco in November", "How often do I buy chicken", "Do we have chicken", "Did I buy chicken at Costco",
            "Have I bought chicken recently", "What's the last thing I bought", "What was the last thing I ordered", "When did I get home", "When did I have the flu",
            "When did I take the car in", "Where did I put the chicken", "Where did I get the idea", "How long ago did I call the plumber", "When was my last oil change",
            "When did we last talk to Sam", "What should I get on my next errand", "What do I need to do while I'm out", "Tell me about Costco",
        )) assertNull(q, Router.walk(q))
    }
}
