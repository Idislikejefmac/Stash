package app.stash

import app.stash.ask.Lookups
import app.stash.data.CaptureSource
import app.stash.data.ExtractionEntity
import app.stash.data.ExtractionStatus
import app.stash.data.Ids
import app.stash.data.MemoryOutingStore
import app.stash.data.Outings
import app.stash.data.PlaceFrom
import app.stash.data.PrefsOutingStore
import app.stash.data.RecordBundle
import app.stash.data.RecordEntity
import app.stash.data.Store
import app.stash.data.SubjectEntity
import app.stash.data.SubjectType
import app.stash.data.TaskEntity
import app.stash.data.TaskState
import app.stash.domain.OutingCardView
import app.stash.domain.OutingState
import app.stash.domain.RecordKind
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.OutingHook
import kotlinx.coroutines.runBlocking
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
import java.time.ZoneOffset

/** Card 59 parts 3 and 4 over a real database: which notes start an outing, and what is then shown, when and once. */
@RunWith(RobolectricTestRunner::class)
class OutingHookTest {
    private lateinit var db: app.stash.data.StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private lateinit var seed: AskTestSeed
    private val clock = FakeClock(1_794_398_400_000L) // 11 November 2026, noon UTC
    private val store = MemoryOutingStore()
    private var on = true
    private val HOUR = 3_600_000L
    private val hook by lazy { OutingHook({ Store.Ready(db) }, store, { on }, { ZoneOffset.UTC }) }
    private val outings by lazy {
        Outings({ db }, { Lookups(repo.ask, clock::now) { ZoneOffset.UTC } }, store, { on }, clock) { ZoneOffset.UTC }
    }

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
        seed = AskTestSeed(db, repo, clock)
    }

    @After fun tearDown() = db.close()

    private fun place(name: String, sensitive: Boolean = false) = seed.subject(name, SubjectType.PLACE, sensitive = sensitive)

    /** A note as the model files it, then the hook. */
    private suspend fun says(
        text: String, at: SubjectEntity? = null, now: Boolean? = true, private: Boolean = false, from: PlaceFrom? = null, kind: RecordKind = RecordKind.EVENT,
        subject: SubjectEntity? = null, hooked: Boolean = true,
    ): String {
        clock.advance(1_000)
        val c = repo.captures.insertCapture(text, text, CaptureSource.VOICE, sensitive = private, createdAt = clock.now())
        val x = ExtractionEntity(Ids.new(), c.id, clock.now(), "test", 1, "h", "{}", ExtractionStatus.CURRENT)
        val toDo = kind == RecordKind.TASK
        val r = RecordEntity(
            Ids.new(), c.id, x.id, 0, kind, text, text, subjectId = subject?.id, placeSubjectId = at?.id.takeUnless { toDo }, placeText = at?.name.takeUnless { toDo },
            createdAt = clock.now(), updatedAt = clock.now(), saidNow = now, placeFrom = from,
        )
        val t = if (toDo) TaskEntity(r.id, atPlaceSubjectId = at?.id, atPlaceText = at?.name, lastActiveAt = clock.now(), createdAt = clock.now(), updatedAt = clock.now()) else null
        repo.records.replaceRecordsFor(c.id, x, listOf(RecordBundle(r, task = t)))
        if (hooked) hook.afterProjection(c.id, listOf(r.id))
        return c.id
    }

    private suspend fun toDo(title: String, at: String?, sensitive: Boolean = false, subject: SubjectEntity? = null) =
        seed.note(title, RecordKind.TASK, daysAgo = 2.0, sensitive = sensitive, atPlace = at, subject = subject).recordId

    private suspend fun shown() = OutingCardView.of(outings.now(), locked = false) as OutingCardView.ToDos?
    private suspend fun titles() = shown()?.groups.orEmpty().associate { g -> g.heading to g.lines.map { it.title } }

    @Test fun aNoteAtAShopStartsAnOutingAndShowsWhatIsForItAndForAnyOuting() = runBlocking {
        toDo("get the mail on my next errand", "on my next errand")
        toDo("coffee filters", "Halloran's")
        toDo("tape", "Brindle Hardware")
        toDo("sort the garage", null)
        val id = says("The filters are on offer at Halloran's", place("Halloran's"))
        assertEquals(mapOf("At Halloran's:" to listOf("coffee filters"), "While you're out:" to listOf("get the mail")), titles())
        assertEquals(outings.now(), outings.forSaved(id))
    }

    @Test fun eachWayANoteStartsNone() = runBlocking {
        val shop = place("Halloran's")
        toDo("get the mail", "on my next errand")
        says("Tide is on offer at Halloran's", shop, private = true)
        says("I'm heading out", private = true)
        says("get milk at Halloran's", shop, kind = RecordKind.TASK)
        says("I was at Halloran's in May", shop, now = false)
        says("Tide is on offer", shop, from = PlaceFrom.NEARBY)
        says("Tide is on offer at the quiet clinic", place("quiet clinic", sensitive = true))
        says("Heading out with a friend", subject = seed.subject("Osric", SubjectType.PERSON, sensitive = true))
        assertNull(store.state.value)
        assertNull(shown())
        says("I'm heading out")
        assertNotNull(shown())
    }

    @Test fun aNoteThePhonesRulesSortedStartsOneByItsWords() = runBlocking {
        toDo("get the mail", "on my next errand")
        val pipeline = ExtractionPipeline(
            store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { null }, hostedOn = { false }, hasKey = { false },
            networkAvailable = { false }, hooks = { listOf(hook) }, clock = clock, zone = { ZoneOffset.UTC },
        )
        repo.captures.insertCapture("I'm going to call the vet", "I'm going to call the vet", CaptureSource.TYPED)
        repo.captures.insertCapture("Get the mail next time I'm out and about", "Get the mail next time I'm out and about", CaptureSource.TYPED)
        pipeline.runPass()
        assertNull(store.state.value)
        repo.captures.insertCapture("Running errands this morning", "Running errands this morning", CaptureSource.TYPED)
        pipeline.runPass()
        assertNotNull(shown())
    }

    @Test fun anEarlierNoteThatIsSortedStartsNone() = runBlocking {
        val id = says("I'm heading out", hooked = false)
        hook.afterEarlier(id, emptyList())
        assertNull(store.state.value)
    }

    @Test fun itEndsAfterThreeHours() = runBlocking {
        toDo("get the mail", "on my next errand")
        says("I'm heading out")
        clock.advance(3 * HOUR - 1); assertNotNull(shown())
        clock.advance(1); assertNull(shown())
    }

    @Test fun itEndsAtMidnight() = runBlocking {
        toDo("get the mail", "on my next errand")
        clock.advance(11 * HOUR)
        says("I'm heading out")
        assertNotNull(shown())
        clock.advance(HOUR); assertNull(shown())
    }

    /** Nothing nags: one Saved screen for the outing, one more for each new place, and none after "Not now". */
    @Test fun theSavedScreenShowsItOncePerOutingAndPerNewPlace() = runBlocking {
        toDo("get the mail", "on my next errand")
        val a = place("Halloran's"); val b = place("Brindle Hardware")
        suspend fun saved(id: String) = outings.forSaved(id) != null
        assertTrue(saved(says("I'm heading out")))
        assertFalse(saved(says("Still out and about")))
        assertTrue(saved(says("At Halloran's", a)))
        assertFalse(saved(says("Tide is on offer at Halloran's", a)))
        assertFalse(saved(says("Osric likes tea", now = false)))
        assertTrue(saved(says("Now at Brindle Hardware", b)))
        outings.notNow()
        assertNull(shown())
        assertFalse(saved(says("Back at Halloran's", a)))
        assertNull(shown())
        clock.advance(4 * HOUR)
        assertTrue(saved(says("At Halloran's", a)))
        assertNotNull(shown())
    }

    @Test fun nothingPrivateIsShownOrCounted() = runBlocking {
        val secret = seed.subject("Osric", SubjectType.PERSON, sensitive = true)
        toDo("ring the clinic on my next errand", "on my next errand", sensitive = true)
        toDo("a gift for Osric next time I'm out", "next time I'm out", subject = secret)
        says("I'm heading out")
        assertNull(shown())
        assertNull(OutingCardView.of(outings.now(), locked = true))
        toDo("get the mail on my next errand", "on my next errand")
        assertEquals(mapOf("While you're out:" to listOf("get the mail")), titles())
        assertEquals(OutingCardView.Locked("1 thing to do while you're out. Unlock to see it."), OutingCardView.of(outings.now(), locked = true))
    }

    @Test fun aNoteMadePrivateOrDeletedLaterEndsTheOuting() = runBlocking {
        toDo("get the mail", "on my next errand")
        val a = says("At Halloran's", place("Halloran's"))
        repo.captures.setSensitive(a, true, "said")
        assertNull(shown())
        val b = says("I'm heading out")
        assertNotNull(shown())
        repo.captures.softDelete(b)
        assertNull(shown())
    }

    @Test fun putOffFoldedAndDoneToDosAreLeftOutAndShowingChangesNothing() = runBlocking {
        val mail = toDo("get the mail", "on my next errand")
        val books = toDo("return the books", "when I'm out")
        val folded = toDo("mail", "when I'm out")
        repo.tasks.foldDuplicate(folded, mail)
        repo.tasks.snooze(books, java.time.LocalDate.of(2026, 11, 20))
        says("I'm heading out")
        val before = db.tasks().get(mail)
        assertEquals(mapOf("While you're out:" to listOf("get the mail")), titles())
        assertEquals(before, db.tasks().get(mail))
        repo.tasks.markDone(mail)
        assertNull("nothing to list, no card", shown())
        repo.tasks.restore(before!!)
        assertEquals(TaskState.OPEN, db.tasks().get(mail)!!.state)
        assertNotNull(shown())
    }

    @Test fun fiveOfEachAndTheRestCounted() = runBlocking {
        repeat(8) { toDo("errand thing $it", "on my next errand") }
        repeat(6) { toDo("shop thing $it", "Halloran's") }
        says("At Halloran's", place("Halloran's"))
        assertEquals(listOf(5 to "and 1 more", 5 to "and 3 more"), shown()!!.groups.map { it.lines.size to it.more })
        assertEquals("14 things to do while you're out. Unlock to see them.", (OutingCardView.of(outings.now(), true) as OutingCardView.Locked).line)
    }

    @Test fun aPlaceIsKnownByEveryNameMergedWithItAndAnOutingIsNoPlace() = runBlocking {
        val shop = place("Halloran's")
        val heard = place("Holler Inns").let { it.copy(mergedIntoId = shop.id).also { m -> db.subjects().update(m) } }
        toDo("coffee filters", "Holler Inns")
        toDo("get the mail", "when I leave the house")
        says("At Holler Inns", heard)
        assertEquals(mapOf("At Halloran's:" to listOf("coffee filters"), "While you're out:" to listOf("get the mail")), titles())
        val house = Lookups(repo.ask, clock::now) { ZoneOffset.UTC }.openTasks(null, "the house", includeSensitive = false)
        assertEquals(emptyList<Any>(), house.items)
    }

    @Test fun withTheSwitchOffNothingIsKeptOrShown() = runBlocking {
        toDo("get the mail", "on my next errand")
        on = false
        says("I'm heading out")
        assertNull(store.state.value)
        on = true
        says("I'm heading out")
        on = false
        assertNull(shown())
    }

    @Test fun whatIsKeptIsIdsAndATimeAndIsForgotten() {
        val kept = PrefsOutingStore(TestSupport.context)
        val s = OutingState("note-id", 5L, "place-id", news = true, hidden = true)
        kept.update { s }
        assertEquals(s, PrefsOutingStore(TestSupport.context).state.value)
        val prefs = TestSupport.context.getSharedPreferences(PrefsOutingStore.NAME, 0)
        assertEquals(setOf("note", "at", "place", "news", "hidden"), prefs.all.keys)
        kept.update { null }
        assertTrue(prefs.all.isEmpty())
    }
}
