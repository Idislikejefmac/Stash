package app.stash

import app.stash.data.CaptureEntity
import app.stash.data.EarlierNotes
import app.stash.data.EarlierSorting
import app.stash.data.ExtractionStatus
import app.stash.data.MemoryCaptureIdList
import app.stash.data.MemoryEarlierRunStore
import app.stash.data.PrefsEarlierRunStore
import app.stash.data.EarlierRunRecord
import app.stash.data.Store
import app.stash.data.TaskState
import app.stash.domain.CloseSetting
import app.stash.domain.EarlierRun
import app.stash.domain.FilingWords
import app.stash.domain.MemorySpendStore
import app.stash.domain.NudgePlan
import app.stash.domain.OutboundGate
import app.stash.domain.SpendGuard
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.hosted.anthropic.AnthropicFiler
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.TaskHook
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 50, pass 2: what the buttons do, through the real pipeline and filer with a pretend service. */
@RunWith(RobolectricTestRunner::class)
class EarlierSortingTest {
    private lateinit var db: app.stash.data.StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private val clock = FakeClock(1_794_398_400_000L) // 11 November 2026, noon
    private val queue = MemoryCaptureIdList()
    private val stopped = MemoryCaptureIdList()
    private val putBack = MemoryCaptureIdList()
    private val runs = MemoryEarlierRunStore()

    private var from: Long? = Long.MAX_VALUE
    private var allowed = true
    private var online = true
    private var status = 200
    private var passesAsked = 0
    private var posted = 0
    private val spend = SpendGuard(MemorySpendStore(), AnthropicApi.PRICES, clock::now, { ZoneOffset.UTC })
    private var answer: (String) -> List<JSONObject> = { listOf(item(it)) }

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
    }

    @After fun tearDown() = db.close()

    private val filer = AnthropicFiler(
        GatedPoster(
            OutboundGate { },
            HttpPoster { r ->
                posted++
                val a = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
                val reply = JSONObject().put("items", JSONArray(answer(a.getString("note")))).toString()
                HttpReply(
                    status, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", reply))).put("stop_reason", "end_turn")
                        .put("usage", JSONObject().put("input_tokens", 1000).put("output_tokens", 100)).toString(),
                )
            },
        ),
        { "k" }, spend::add, io = { it.run() },
    )

    private fun item(quote: String, type: String = "fact", title: String = "Filed: $quote", link: String? = null, place: String = "") =
        JSONObject(
            """{"type":"$type","topic":null,"tags":[],"people":[],"direction":null,"when":null,"readings":[],"other_words":[],"link":null,
               "sure":"high","act":"none","things":[],"place_kinds":[],"now":false,"thing":"","where":""}""",
        ).put("title", title).put("quote", quote).put("place", place)
            .apply { if (link != null) put("link", JSONObject().put("kind", link).put("to", 1)) }

    private val notes get() =
        EarlierNotes(db, repo.captures, queue, stopped, putBack, AnthropicApi.PRICES, { from }, clock::now, { ZoneOffset.UTC })

    private val hooks get() = listOf(
        TaskHook({ Store.Ready(db) }, { CloseSetting.WHEN_SURE }, clock, zone = { ZoneOffset.UTC }),
        FilingHook({ Store.Ready(db) }, clock, zone = { ZoneOffset.UTC }),
    )

    private val sorting by lazy {
        EarlierSorting(
            db, repo.captures, repo.records, notes, runs, RulesExtractor(), { hooks }, spend,
            allowed = { allowed }, online = { online }, askForPass = { passesAsked++ }, clock = clock,
        )
    }

    private suspend fun pass() = ExtractionPipeline(
        store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { filer }, hostedOn = { true }, hasKey = { true },
        networkAvailable = { online }, clock = clock, zone = { ZoneOffset.UTC }, canSpend = { !spend.atLimit() }, sendFrom = { from },
        earlier = notes, hooks = { hooks },
    ).runPass()

    private suspend fun old(text: String, after: Long = DAY): CaptureEntity {
        clock.advance(after)
        val c = repo.captures.insertCapture(text, text, zone = "UTC")
        pass()
        return c
    }

    private suspend fun facts() = sorting.facts()!!
    private suspend fun extractor(c: CaptureEntity) = db.extractions().forCapture(c.id).single { it.status == ExtractionStatus.CURRENT }.extractor
    private suspend fun records(c: CaptureEntity) = db.records().forCapture(c.id)
    private suspend fun task(c: CaptureEntity) = records(c).firstNotNullOfOrNull { db.tasks().get(it.id) }
    private fun today() = Instant.ofEpochMilli(clock.now()).atZone(ZoneOffset.UTC).toLocalDate()

    @Test fun tenFirstThenTheRestThenTheCountsAndThePrice() = runBlocking {
        val all = (1..13).map { old("Invented thought number $it") }
        var f = facts()
        assertNull(f.run)
        assertEquals(13, f.unsorted)
        assertEquals(10, f.firstBatch)

        sorting.sortFirst()
        sorting.sortFirst() // a second tap queues nothing more
        assertEquals(10, queue.all().size)
        assertEquals(1, passesAsked)
        f = facts()
        assertEquals(10, f.queued)
        assertEquals(10, f.tapped)
        assertEquals(0, f.tappedSorted)
        assertNull(f.why)
        pass()
        f = facts()
        assertEquals(0, f.queued)
        assertEquals(10, f.sorted)
        assertEquals(3, f.unsorted)
        assertEquals(10, f.review.size)
        assertEquals("fact: Filed: Invented thought number 4", f.review.first().has.single())
        assertTrue(f.review.first().had.single().endsWith("Invented thought number 4"))
        val mean = notes.meanNoteNanos(all.drop(3).map { it.id })
        assertEquals(app.stash.data.EarlierRules.estimateCents(mean, 3), f.restCents)
        assertEquals(app.stash.data.EarlierRules.estimateCents(mean, 10), f.costCents)

        sorting.sortRest()
        assertEquals(EarlierRun.REST, runs.read()!!.kind)
        assertEquals(3, facts().tapped)
        pass()
        f = facts()
        assertEquals(13, f.sorted)
        assertEquals(0, f.unsorted)
        assertTrue(f.review.isEmpty())
        assertFalse(f.stopped)
        assertEquals(13, posted)
    }

    @Test fun nothingIsQueuedOrShownWhileTheSwitchOrTheKeyIsMissing() = runBlocking {
        old("The ladder is in the shed")
        allowed = false
        assertNull(sorting.facts())
        sorting.sortFirst(); sorting.sortRest(); sorting.sortAgain()
        assertTrue(queue.all().isEmpty())
        assertNull(runs.read())
        assertEquals(0, passesAsked)
        assertEquals(0, posted)
    }

    @Test fun stopSaysSoAndAsksForAPass() = runBlocking {
        old("The ladder is in the shed")
        old("The rake is by the gate")
        sorting.sortFirst()
        sorting.stop()
        assertEquals(2, passesAsked)
        pass()
        val f = facts()
        assertTrue(f.stopped)
        assertEquals(0, f.sorted)
        assertEquals(0, f.costCents)
        assertEquals(0, posted)
    }

    @Test fun whyItIsWaiting() = runBlocking {
        old("The ladder is in the shed")
        old("The rake is by the gate")
        sorting.sortFirst()
        online = false
        pass()
        assertEquals(FilingWords.Why.NO_NETWORK, facts().why)
        online = true
        status = 401
        pass()
        assertEquals("one tried, the other left untried", 1, posted)
        assertEquals(FilingWords.Why.KEY_REFUSED, facts().why)
        status = 500
        clock.advance(DAY)
        pass()
        assertEquals(FilingWords.Why.LATER, facts().why)
        spend.add(app.stash.domain.ModelUsage(10_000_000, 0))
        assertEquals(FilingWords.Why.LIMIT, facts().why)
    }

    @Test fun putItBackRestoresThePhonesSortingAndStartsNoOldReminder() = runBlocking {
        answer = { listOf(item(it, "fact")) }
        val c = old("I have to remember to clean out the back of the car soon")
        assertNotNull(task(c))
        sorting.sortFirst()
        pass()
        assertNull("the model saw no to-do here", task(c))
        clock.advance(200 * DAY)
        val had = facts().review.single().had
        assertTrue(had.single(), had.single().startsWith("to-do: "))

        val sent = posted
        sorting.putBack(c.id)
        assertEquals("rules-2", extractor(c))
        val t = task(c)!!
        assertEquals("two hundred days old: its life is over", TaskState.EXPIRED, t.state)
        assertTrue("it comes back quiet", t.quiet)
        assertNull(t.nextNudgeOn)
        assertFalse(NudgePlan.isDue(t, today()))
        assertFalse(NudgePlan.isDue(t, today().plusYears(1)))
        pass()
        assertEquals("nothing more is sent", sent, posted)
        val f = facts()
        assertEquals(1, f.putBack)
        assertTrue(f.review.single().putBack)
        assertEquals(1, f.sorted)
        assertEquals("not offered again", 0, f.unsorted)
    }

    @Test fun putItBackLeavesAToDoNudgedAsItWas() = runBlocking {
        answer = { listOf(item(it, "to_do")) }
        val c = old("I have to remember to clean out the back of the car soon")
        sorting.sortFirst()
        pass()
        val before = task(c)!!
        clock.advance(200 * DAY)
        sorting.putBack(c.id)
        val after = task(c)!!
        assertEquals(before.nextNudgeOn, after.nextNudgeOn)
        assertEquals(before.nudgeCount, after.nudgeCount)
        assertEquals(before.quiet, after.quiet)
    }

    @Test fun putItBackOnTheNoteAPlaceCameFromLeavesNothingPointingAtARecordThatIsGone() = runBlocking {
        answer = { if (it.startsWith("I'm at")) listOf(item(it, "happened", place = "Costco")) else listOf(item(it, "happened", link = "adds_to")) }
        val first = old("I'm at Costco getting paper towels")
        val second = old("and also the big bag of rice", after = 12 * MINUTE)
        sorting.sortFirst()
        pass()
        assertTrue(facts().review.last().has.single().endsWith(", at Costco"))
        sorting.putBack(first.id)
        val later = records(second).single()
        later.linkRecordId?.let { assertNotNull("the linked record exists", db.records().get(it)) }
        val place = later.placeSubjectId?.let { db.subjects().nameOf(it) }
        assertTrue("$place", place == null || place == "Costco")
    }

    @Test fun aNoteHeHasChangedSinceHasNoPutItBack() = runBlocking {
        val c = old("The ladder is in the shed")
        sorting.sortFirst()
        pass()
        repo.records.pin(records(c).single().id)
        assertFalse(facts().review.single().canPutBack)
        val before = records(c)
        sorting.putBack(c.id)
        assertEquals(before, records(c))
        assertTrue(putBack.all().isEmpty())
    }

    @Test fun sortAgainIsOfferedOnlyForAnOlderInstruction() = runBlocking {
        old("The ladder is in the shed")
        sorting.sortFirst()
        pass()
        assertEquals(0, facts().again)
        db.openHelper.writableDatabase.execSQL("UPDATE extraction SET extractor = 'anthropic-filer-f1' WHERE extractor LIKE 'anthropic-filer-%'")
        assertEquals(1, facts().again)
        clock.advance(DAY)
        sorting.sortAgain()
        assertEquals(EarlierRun.AGAIN, runs.read()!!.kind)
        assertEquals("only this run's sorting counts", 0, facts().tappedSorted)
        pass()
        val f = facts()
        assertEquals(1, f.sorted)
        assertEquals(0, f.again)
    }

    @Test fun theRunOutlivesTheProcess() {
        val record = EarlierRunRecord(EarlierRun.REST, 5, setOf("b"), setOf("a", "b"), setOf("a"), true)
        PrefsEarlierRunStore(TestSupport.context, "t_run").write(record)
        assertEquals(record, PrefsEarlierRunStore(TestSupport.context, "t_run").read())
        PrefsEarlierRunStore(TestSupport.context, "t_run").write(null)
        assertNull(PrefsEarlierRunStore(TestSupport.context, "t_run").read())
    }

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
    }
}
