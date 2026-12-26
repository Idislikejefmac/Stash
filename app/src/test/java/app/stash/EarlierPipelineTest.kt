package app.stash

import app.stash.ask.AskEngine
import app.stash.ask.Lookups
import app.stash.data.CaptureEntity
import app.stash.data.EarlierNotes
import app.stash.data.ExtractState
import app.stash.data.ExtractionStatus
import app.stash.data.LinkKind
import app.stash.data.MemoryCaptureIdList
import app.stash.data.PlaceFrom
import app.stash.data.Store
import app.stash.data.SubjectEntity
import app.stash.data.SubjectType
import app.stash.data.TaskEntity
import app.stash.data.TaskState
import app.stash.domain.Attention
import app.stash.domain.CloseSetting
import app.stash.domain.OutboundGate
import app.stash.domain.RecordKind
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.hosted.anthropic.AnthropicFiler
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.MemoryForceList
import app.stash.pipeline.PassResult
import app.stash.pipeline.TaskHook
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 50, pass 1 part 2: earlier notes through the real pipeline, hooks and filer, with a pretend service. */
@RunWith(RobolectricTestRunner::class)
class EarlierPipelineTest {
    private lateinit var db: app.stash.data.StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private val clock = FakeClock(1_794_398_400_000L) // 11 November 2026, noon
    private val force = MemoryForceList()
    private val queue = MemoryCaptureIdList()
    private val stopped = MemoryCaptureIdList()

    private var from: Long? = Long.MAX_VALUE
    private var switchOn = true
    private var hasKey = true
    private var online = true
    private var canSpend = true
    private var status = 200
    private var resend = false
    private var closing = CloseSetting.WHEN_SURE

    /** What was asked, and what is said of a note: by default one fact holding all of it. */
    private val asked = mutableListOf<JSONObject>()
    private var answer: (JSONObject) -> List<JSONObject> = { listOf(item(it.getString("note"))) }

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
    }

    @After fun tearDown() = db.close()

    private val filer = AnthropicFiler(
        GatedPoster(
            OutboundGate { },
            HttpPoster { r ->
                val a = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
                asked += a
                val reply = JSONObject().put("items", JSONArray(answer(a))).toString()
                HttpReply(
                    status, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", reply))).put("stop_reason", "end_turn")
                        .put("usage", JSONObject().put("input_tokens", 10).put("output_tokens", 5)).toString(),
                )
            },
        ),
        { "k" }, { }, io = { it.run() },
    )

    private fun item(quote: String, type: String = "fact", title: String = "Filed: $quote", link: String? = null, to: Int = 1, place: String = "", thing: String = "", where: String = "") =
        JSONObject(
            """{"type":"$type","topic":null,"tags":[],"people":[],"direction":null,"when":null,"readings":[],"other_words":[],"link":null,
               "sure":"high","act":"none","things":[],"place_kinds":[],"now":false}""",
        ).put("title", title).put("quote", quote).put("place", place).put("thing", thing).put("where", where)
            .apply { if (link != null) put("link", JSONObject().put("kind", link).put("to", to)) }

    private val earlier get() =
        EarlierNotes(db, repo.captures, queue, stopped, MemoryCaptureIdList(), AnthropicApi.PRICES, { from }, clock::now, { ZoneOffset.UTC }, resend)

    private suspend fun pass(): PassResult = ExtractionPipeline(
        store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { filer }, hostedOn = { switchOn }, hasKey = { hasKey },
        networkAvailable = { online }, clock = clock, zone = { ZoneOffset.UTC }, canSpend = { canSpend }, force = force, sendFrom = { from },
        earlier = earlier,
        hooks = {
            listOf(
                TaskHook({ Store.Ready(db) }, { closing }, clock, zone = { ZoneOffset.UTC }),
                FilingHook({ Store.Ready(db) }, clock, zone = { ZoneOffset.UTC }),
            )
        },
    ).runPass()

    /** Said [after] the note before it, and filed by the phone's rules: it is older than the switch. */
    private suspend fun old(text: String, after: Long = DAY, private: Boolean = false): CaptureEntity {
        clock.advance(after)
        val c = repo.captures.insertCapture(text, text, sensitive = private, zone = "UTC")
        pass()
        assertEquals("rules-2", current(c).extractor)
        return c
    }

    /** The owner had [notes] sorted, and the instruction has changed since. */
    private suspend fun sortedBefore(vararg notes: CaptureEntity) {
        earlier.queueRest()
        pass()
        notes.forEach { assertTrue(byModel(it)) }
        db.openHelper.writableDatabase.execSQL("UPDATE extraction SET extractor = 'anthropic-filer-f1' WHERE extractor LIKE 'anthropic-filer-%'")
        asked.clear()
    }

    private suspend fun current(c: CaptureEntity) = db.extractions().forCapture(c.id).single { it.status == ExtractionStatus.CURRENT }
    private suspend fun byModel(c: CaptureEntity) = current(c).extractor.startsWith("anthropic-filer-")
    private suspend fun state(c: CaptureEntity) = db.captures().get(c.id)!!.extractState
    private suspend fun records(c: CaptureEntity) = db.records().forCapture(c.id)
    private suspend fun record(c: CaptureEntity) = records(c).single()
    private suspend fun task(c: CaptureEntity): TaskEntity = db.tasks().get(record(c).id)!!
    private fun askedNotes() = asked.map { it.getString("note") }
    private fun related(i: Int) = asked[i].getJSONArray("related").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    // ---------------------------------------------------------------- item 12, written first

    @Test fun aNoteBeingSortedAgainKeepsTheModelsSortingWhateverGoesWrong() = runBlocking {
        val c = old("The ladder is in the shed")
        sortedBefore(c)
        val before = records(c)
        suspend fun unchanged(why: String) {
            assertEquals(why, before, records(c))
            assertEquals(why, "anthropic-filer-f1", current(c).extractor)
        }
        suspend fun again() { assertEquals(listOf(c.id), earlier.queueAgain()) }

        again()
        online = false
        assertTrue(pass().needsNetwork)
        unchanged("no network")
        online = true
        canSpend = false
        assertTrue(pass().waitingForLimit)
        unchanged("the limit")
        assertTrue(earlier.isQueued(c.id))
        assertTrue(asked.isEmpty())
        canSpend = true

        status = 500
        val failed = pass()
        unchanged("a failed try")
        assertEquals(60_000L, failed.nextDelayMs)
        assertEquals(ExtractState.RETRY, state(c))
        assertTrue(earlier.isQueued(c.id))
        repeat(5) { clock.advance(DAY + 1); pass() }
        unchanged("given up")
        assertEquals(6, asked.size)
        assertEquals(ExtractState.GAVE_UP, state(c))
        assertFalse(earlier.isQueued(c.id))
        status = 200

        again()
        answer = { emptyList() }
        pass()
        unchanged("no items")
        assertEquals(ExtractState.DONE, state(c))
        assertFalse(earlier.isQueued(c.id))

        // Stop, before its turn and after a failed try.
        val sent = asked.size
        again()
        earlier.stop()
        pass()
        unchanged("Stop")
        assertEquals(ExtractState.DONE, state(c))
        assertEquals(sent, asked.size)
        again()
        status = 500
        pass()
        earlier.stop()
        clock.advance(DAY)
        pass()
        unchanged("Stop after a failed try")
        assertEquals(ExtractState.DONE, state(c))
        assertEquals(sent + 1, asked.size)
        status = 200

        for (turnOff in listOf({ switchOn = false; from = null }, { hasKey = false })) {
            again()
            turnOff()
            if (from == null) earlier.stop()
            pass()
            unchanged("switched off, or no key")
            assertEquals(ExtractState.DONE, state(c))
            assertTrue(earlier.queued().isEmpty())
            switchOn = true; hasKey = true; from = Long.MAX_VALUE
        }
        again()
        repo.captures.setSensitive(c.id, true)
        pass()
        unchanged("made Private")
        assertEquals(sent + 1, asked.size)
        assertFalse(earlier.isQueued(c.id))

        // The control: when the model answers, its new sorting is stored.
        repo.captures.setSensitive(c.id, false)
        answer = { listOf(item(it.getString("note"), title = "Sorted anew")) }
        again()
        pass()
        assertEquals("Sorted anew", record(c).title)
        assertEquals(filer.name, current(c).extractor)
    }

    @Test fun aNewNoteReadAgainWithNoNetworkKeepsTheModelsSortingToo() = runBlocking {
        from = 0
        clock.advance(DAY)
        val c = repo.captures.insertCapture("The ladder is in the shed", "The ladder is in the shed", zone = "UTC")
        pass()
        val before = records(c)
        assertTrue(byModel(c))
        online = false
        force.add(c.id)
        repo.captures.requestReread(c.id)
        assertTrue(pass().needsNetwork)
        assertEquals(before, records(c))
        // Filing is turned off while it waits: it is settled as it is, not by the rules.
        switchOn = false; from = null
        pass()
        assertEquals(before, records(c))
        assertEquals(ExtractState.DONE, state(c))
    }

    /** A sorting that quotes words the note no longer holds is wrong, not better. */
    @Test fun aSortingOfOtherWordsIsNotKept() = runBlocking {
        val c = old("The ladder is in the shed")
        sortedBefore(c)
        earlier.queueAgain()
        repo.captures.updateText(c.id, "The kayak hangs behind the boiler")
        answer = { emptyList() }
        pass()
        assertEquals("rules-2", current(c).extractor)
        assertEquals("The kayak hangs behind the boiler", record(c).quote)
    }

    // ---------------------------------------------------------------- item 4, which notes go

    @Test fun aQueuedNoteOlderThanTheSwitchIsSentOnceAndOneNotQueuedIsNot() = runBlocking {
        val a = old("The ladder is in the shed")
        val b = old("The rake is by the gate")
        repo.captures.requestReread(b.id)
        queue.add(a.id)
        repo.captures.requestReread(a.id)
        pass()
        pass()
        assertEquals(listOf("The ladder is in the shed"), askedNotes())
        assertTrue(byModel(a))
        assertFalse(byModel(b))
        assertTrue(earlier.queued().isEmpty())
    }

    @Test fun withTheSwitchOffNoKeyOrPrivateAQueuedNoteStaysWithTheRules() = runBlocking {
        val c = old("The ladder is in the shed")
        val before = records(c)
        for (change in listOf({ switchOn = false }, { from = null }, { hasKey = false })) {
            earlier.queueRest()
            change()
            pass()
            assertTrue(asked.isEmpty())
            assertEquals(before, records(c))
            assertEquals(ExtractState.DONE, state(c))
            assertTrue(earlier.queued().isEmpty())
            switchOn = true; from = Long.MAX_VALUE; hasKey = true
        }
        // Private, or naming somebody Private, since it was queued.
        val named = old("Quillon borrowed the drill")
        earlier.queueRest()
        repo.captures.setSensitive(c.id, true)
        val quillon = db.subjects().all().singleOrNull { it.normName == "quillon" }
        if (quillon != null) db.subjects().update(quillon.copy(sensitive = true))
        else db.subjects().insert(SubjectEntity(id = "s", type = SubjectType.PERSON, name = "Quillon", normName = "quillon", sensitive = true, createdAt = 0, updatedAt = 0))
        pass()
        assertTrue(asked.isEmpty())
        assertTrue(earlier.queued().isEmpty())
        assertFalse(byModel(named))
        assertEquals(ExtractState.DONE, state(named))
    }

    @Test fun aNoteTheOwnerActedOnSinceItWasQueuedIsLeftAsItIs() = runBlocking {
        val c = old("I need to remember to buy lamp oil soon")
        earlier.queueRest()
        repo.records.pin(record(c).id)
        val before = records(c)
        pass()
        assertTrue(asked.isEmpty())
        assertEquals(before, records(c))
        assertTrue(earlier.queued().isEmpty())
        assertEquals(ExtractState.DONE, state(c))
    }

    /** Item 4's second case, for both settings of [EarlierNotes.RESEND_SORTED_NOTES]. */
    @Test fun aSortedNoteReadAgainIsSentAgainOnlyIfTheOwnerSaysSo() = runBlocking {
        assertFalse("the owner has not answered", EarlierNotes.RESEND_SORTED_NOTES)
        val sorted = old("The ladder is in the shed")
        sortedBefore(sorted)
        val never = old("The rake is by the gate")
        var word = "shed"
        suspend fun correctBoth(place: String) {
            repo.correctWord(sorted.id, word, place)
            word = place
            repo.captures.updateText(never.id, "The rake is by the $place")
            pass()
        }

        correctBoth("barn")
        assertTrue(asked.isEmpty())

        // Sorted by the model once, though the rules' records stand now.
        resend = true
        correctBoth("loft")
        assertEquals(listOf("The ladder is in the loft"), askedNotes())
        assertTrue(byModel(sorted))
        assertFalse(byModel(never))
        force.add(sorted.id)
        repo.captures.requestReread(sorted.id)
        pass()
        assertEquals(2, asked.size)

        // With no network the model's sorting stays until it can go.
        online = false
        val before = records(sorted).map { it.id }
        correctBoth("barn")
        assertEquals(before, records(sorted).map { it.id })
        online = true
        pass()
        assertEquals("The ladder is in the barn", askedNotes().last())

        resend = false
        force.add(sorted.id)
        repo.captures.requestReread(sorted.id)
        pass()
        assertEquals(3, asked.size)
    }

    // ---------------------------------------------------------------- items 3 and 5

    @Test fun onlyWhatWasSaidInTheThreeHoursBeforeGoesWithIt() = runBlocking {
        old("I need to remember to buy a ladder for the shed")
        old("The ladder is in the shed")
        val near = listOf("The rake is by the gate", "The tent is in the loft", "The paint is on the top shelf", "The drill is in the attic")
        near.forEach { old(it, after = if (it == near[0]) DAY else MINUTE) }
        val c = old("The shed ladder has a broken rung", after = MINUTE)
        queue.add(c.id)
        repo.captures.requestReread(c.id)
        answer = { a -> (1..3).map { item(a.getString("note"), link = listOf("finishes", "corrects", "adds_to")[it - 1], to = it) } }
        pass()
        assertEquals(near.drop(1).reversed(), related(0).map { it.getString("words") })
        assertEquals(listOf(null, null, LinkKind.ADDS_TO), records(c).sortedBy { it.seq }.map { it.linkKind })
        assertTrue(records(c).all { it.linkState == null && it.supersedesRecordId == null })
    }

    @Test fun aContinuationTakesItsPlaceFromTheNoteBeforeItWhicheverWasQueuedFirst() = runBlocking {
        answer = { a ->
            val note = a.getString("note")
            if (note.startsWith("I'm at")) listOf(item(note, "happened", place = "Costco")) else listOf(item(note, "happened", link = "adds_to"))
        }
        for (reversed in listOf(false, true)) {
            asked.clear()
            val first = old("I'm at Costco getting paper towels")
            val second = old("and also the big bag of rice", after = 12 * MINUTE)
            val ids = listOf(first, second).let { if (reversed) it.reversed() else it }
            ids.forEach { queue.add(it.id); repo.captures.requestReread(it.id) }
            pass()
            assertEquals(listOf(first.text, second.text), askedNotes())
            val r = record(second)
            assertEquals(PlaceFrom.EARLIER_NOTE, r.placeFrom)
            assertEquals("Costco", db.subjects().nameOf(r.placeSubjectId!!))
        }
    }

    /** The first of two is sorted again with another title, and then nothing can be sent: the second has lost nothing. */
    @Test fun aCarriedPlaceIsNotLostWhenOnlyTheNoteItCameFromIsSortedAgain() = runBlocking {
        var title = "At Costco"
        answer = { a ->
            val note = a.getString("note")
            if (note.startsWith("I'm at")) listOf(item(note, "happened", title = title, place = "Costco")) else listOf(item(note, "happened", link = "adds_to"))
        }
        val first = old("I'm at Costco getting paper towels")
        val second = old("and also the big bag of rice", after = 12 * MINUTE)
        sortedBefore(first, second)
        title = "Paper towels from Costco"
        queue.add(first.id)
        repo.captures.requestReread(first.id)
        pass()
        assertEquals(title, record(first).title)
        assertEquals(record(first).id, record(second).linkRecordId)
        assertEquals(PlaceFrom.EARLIER_NOTE, record(second).placeFrom)
    }

    @Test fun twentyFiveInOnePassAndTheRestInTheNextOldestFirst() = runBlocking {
        val notes = (1..30).map { old("Invented thought number $it") }
        earlier.queueRest()
        from = clock.now() + 1
        clock.advance(DAY)
        val new = repo.captures.insertCapture("The ladder is in the shed", "The ladder is in the shed", zone = "UTC")
        val first = pass()
        assertTrue(first.moreWaiting)
        assertEquals("a new note is never held up", notes.take(25).map { it.text } + new.text, askedNotes())
        assertFalse(pass().moreWaiting)
        assertEquals(notes.drop(25).map { it.text }, askedNotes().drop(26))
        assertTrue(earlier.queued().isEmpty())
        assertTrue(notes.all { byModel(it) })
    }

    @Test fun theLimitStopAndTheSwitchMidWay() = runBlocking {
        val notes = (1..6).map { old("Invented thought number $it") }
        val rules = notes.associate { it.id to records(it) }
        earlier.queueRest()
        answer = { a -> if (asked.size == 2) canSpend = false; listOf(item(a.getString("note"))) }
        assertTrue(pass().waitingForLimit)
        assertEquals(notes.drop(2).map { it.id }.toSet(), earlier.queued())
        assertEquals(rules[notes[2].id], records(notes[2]))

        // Stop while the third is being sorted: that one is stored, the others stay as they were.
        canSpend = true
        answer = { a -> earlier.stop(); listOf(item(a.getString("note"))) }
        pass()
        assertEquals(3, asked.size)
        assertTrue(byModel(notes[2]))
        assertTrue(notes.drop(3).all { records(it) == rules[it.id] && state(it) == ExtractState.DONE })
        assertTrue(earlier.queued().isEmpty())

        // The switch goes off while the fourth is being sorted.
        earlier.queueRest()
        answer = { a -> switchOn = false; from = null; earlier.stop(); listOf(item(a.getString("note"))) }
        pass()
        assertEquals(4, asked.size)
        assertTrue(notes.drop(4).all { records(it) == rules[it.id] && state(it) == ExtractState.DONE })
        switchOn = true
        from = Long.MAX_VALUE
        pass()
        assertEquals("turned on again, nothing is left to send", 4, asked.size)
        assertTrue(stopped.all().isEmpty())
    }

    // ---------------------------------------------------------------- item 6

    @Test fun whatAnEarlierNoteSaysFinishesNothing() = runBlocking {
        closing = CloseSetting.ANY_MATCH
        val did = old("Something about the furnace")
        repo.captures.updateText(did.id, "I changed the furnace filter")
        db.records().forCapture(did.id).forEach { db.records().delete(listOf(it.id)) }
        repo.captures.markDone(did.id)
        val todo = old("I need to remember to change the furnace filter soon")
        val before = task(todo)
        queue.add(did.id)
        repo.captures.requestReread(did.id)
        answer = { listOf(item(it.getString("note"), "happened", title = "Changed the furnace filter")) }
        pass()
        assertEquals(RecordKind.EVENT, record(did).kind)
        assertNull(record(did).attention)
        assertEquals(before, task(todo))
        assertFalse(record(todo).pinned)

        // The control: said now, it does finish it.
        from = clock.now() + 1
        clock.advance(DAY)
        repo.captures.insertCapture("I changed the furnace filter", "I changed the furnace filter", zone = "UTC")
        pass()
        assertEquals(TaskState.DONE, task(todo).state)
    }

    @Test fun aToDoFirstFoundInAnEarlierNoteIsQuietAndOneAlreadyThereGoesOn() = runBlocking {
        val missed = old("The hedge is getting tall again")
        val known = old("I need to remember to buy lamp oil soon")
        assertEquals(RecordKind.TASK, record(known).kind)
        db.tasks().update(task(known).copy(nudgeCount = 2, nextNudgeOn = "2027-01-05"))
        assertFalse(record(missed).kind == RecordKind.TASK)
        answer = { listOf(item(it.getString("note"), "to_do")) }
        earlier.queueRest()
        pass()
        val quiet = task(missed)
        assertTrue(quiet.quiet)
        assertNull(quiet.nextNudgeOn)
        assertEquals(TaskState.OPEN, quiet.state)
        val went = task(known)
        assertFalse(went.quiet)
        assertEquals(2, went.nudgeCount)
        assertTrue(byModel(known))

        // Said again in a new note: folded into the quiet one, which is nudged from now on.
        from = clock.now() + 1
        clock.advance(DAY)
        val new = repo.captures.insertCapture("The hedge is getting tall again", "The hedge is getting tall again", zone = "UTC")
        answer = { a -> listOf(item(a.getString("note"), "to_do", title = "Filed: The hedge is getting tall again").put("when", JSONObject("""{"said":"","named":"soon","weekday":"","which":"","n":null,"unit":"","month":null,"day":null,"year":null,"strictness":"","time":""}"""))) }
        pass()
        assertEquals(Attention.DUPLICATE_OF_PREFIX + record(missed).id, record(new).attention)
        assertFalse(task(missed).quiet)
    }

    @Test fun aRepeatedToDoIsStillFoldedIntoTheOlderOne() = runBlocking {
        val a = old("Something about the gutters")
        val b = old("Something else about gutters")
        answer = { listOf(item(it.getString("note"), "to_do", title = "Clean the gutters")) }
        earlier.queueRest()
        pass()
        assertEquals(Attention.DUPLICATE_OF_PREFIX + record(a).id, record(b).attention)
        assertEquals(TaskState.DROPPED, task(b).state)
        assertEquals(TaskState.OPEN, task(a).state)
        assertTrue(task(a).quiet)
    }

    @Test fun anOlderPlaceSortedAgainDoesNotComeBack() = runBlocking {
        val engine = AskEngine(Lookups(repo.ask, clock::now, { ZoneOffset.UTC }), repo.traces, clock::now, { ZoneOffset.UTC }, "test")
        // Filed as a placement by the rules, and so replaced by the next; then one they could not read as one.
        val safe = old("I put my passport in the safe")
        val desk = old("I put my passport in the desk")
        val before = engine.ask("Where is my passport?").text
        assertTrue(before, before.startsWith("Desk."))
        answer = { a ->
            val note = a.getString("note")
            listOf(item(note, "where_it_is", thing = "passport", where = if ("safe" in note) "in the safe" else "in the desk"))
        }
        earlier.queueRest()
        pass()
        assertEquals("the one replaced is pinned, and is not sent", listOf(desk.text), askedNotes())
        assertEquals(record(safe).id, record(desk).supersedesRecordId)
        assertEquals(before, engine.ask("Where is my passport?").text)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
    }
}
