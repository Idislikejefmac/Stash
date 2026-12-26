package app.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.stash.ask.AskTools
import app.stash.ask.ListKind
import app.stash.ask.Lookups
import app.stash.ask.ToolCall
import app.stash.data.DueKind
import app.stash.data.ExtractionEntity
import app.stash.data.ExtractionStatus
import app.stash.data.RecordBundle
import app.stash.data.RecordEntity
import app.stash.data.StashDatabase
import app.stash.data.SubjectEntity
import app.stash.data.SubjectType
import app.stash.data.TaskEntity
import app.stash.data.TaskItem
import app.stash.data.TaskState
import app.stash.domain.ListsWords
import app.stash.model.hosted.anthropic.Rendered
import app.stash.domain.RecordKind
import app.stash.domain.SnoozePreset
import app.stash.ui.ListsContent
import app.stash.ui.TaskActions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 48: the lists' queries, the screen and the assistant's types. Every note here is invented. */
@RunWith(RobolectricTestRunner::class)
class ListsTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private val clock = FakeClock(1_794_398_400_000L) // 11 November 2026, noon UTC
    private val DAY = 86_400_000L
    private var n = 0
    private val tapped = mutableListOf<String>()

    private val actions = object : TaskActions {
        override fun done(item: TaskItem) { tapped += "done:" + item.record.title }
        override fun later(item: TaskItem, preset: SnoozePreset) { tapped += "later" }
        override fun dontNeed(item: TaskItem) { tapped += "drop:" + item.record.title }
        override fun notDone(item: TaskItem) { tapped += "back:" + item.record.title }
        override fun bringBack(item: TaskItem) {}
        override fun keep(item: TaskItem) { tapped += "keep:" + item.record.title }
        override fun open(item: TaskItem) {}
    }

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
    }

    @After fun tearDown() = db.close()

    private fun lookups() = Lookups(repo.ask, clock::now, { ZoneOffset.UTC })

    private fun subject(name: String, sensitive: Boolean): SubjectEntity {
        val s = SubjectEntity("s-$name", SubjectType.THING, name, name.lowercase(), "[]", null, sensitive, null, clock.now(), clock.now())
        runBlocking { db.subjects().insert(s) }
        return s
    }

    private fun task() = TaskEntity("x", lastActiveAt = clock.now(), createdAt = clock.now(), updatedAt = clock.now())

    /** Returns the record's id. */
    private fun note(
        title: String, kind: RecordKind, daysAgo: Int = 1, topic: String? = null, sensitive: Boolean = false,
        task: TaskEntity? = null, subjectId: String? = null, supersedes: String? = null,
    ): String = runBlocking {
        val c = repo.captures.insertCapture(title, title, sensitive = sensitive, createdAt = clock.now() - daysAgo * DAY + n++)
        val x = ExtractionEntity("x-${c.id}", c.id, clock.now(), "rules-2", 1, "h", "{}", ExtractionStatus.CURRENT)
        val r = RecordEntity(
            "r$n", c.id, x.id, 0, kind, title, title, subjectId = subjectId, supersedesRecordId = supersedes, topic = topic,
            createdAt = clock.now(), updatedAt = clock.now(),
        )
        val t = if (kind == RecordKind.TASK) (task ?: task()).copy(recordId = r.id) else null
        repo.records.replaceRecordsFor(c.id, x, listOf(RecordBundle(r, task = t)))
        r.id
    }

    private fun titles(kind: ListKind, topic: String? = null, includeSensitive: Boolean = false) =
        runBlocking { lookups().listOf(kind, topic, includeSensitive).map { it.title } }

    @Test fun eachListHoldsItsOwnKindNewestFirstAndNarrowsByTopic() {
        note("Old idea", RecordKind.IDEA, daysAgo = 9, topic = "home")
        note("New idea", RecordKind.IDEA, daysAgo = 1, topic = "car")
        note("A musing", RecordKind.MUSING)
        note("Opinion on soup", RecordKind.OPINION)
        note("See the lighthouse", RecordKind.SOMEDAY)
        note("Sweep the porch", RecordKind.TASK)
        note("Put off chore", RecordKind.TASK, task = task().copy(state = TaskState.SNOOZED, snoozedUntil = "2026-11-20"))
        note("Finished chore", RecordKind.TASK, task = task().copy(state = TaskState.DONE))
        assertEquals(listOf("New idea", "Old idea"), titles(ListKind.IDEAS))
        assertEquals(listOf("Old idea"), titles(ListKind.IDEAS, "home"))
        assertEquals(listOf("A musing"), titles(ListKind.MUSINGS))
        assertEquals(listOf("See the lighthouse"), titles(ListKind.SOMEDAY))
        assertEquals(listOf("Put off chore", "Sweep the porch"), titles(ListKind.TO_DO))
        assertEquals(emptyList<String>(), titles(ListKind.REMINDERS))
    }

    @Test fun remindersAreSoonestFirstWithNoDateLast() {
        fun remind(title: String, change: TaskEntity.() -> TaskEntity) = note(title, RecordKind.TASK, task = task().copy(remind = true).change())
        remind("No date") { this }
        remind("Next week") { copy(dueKind = DueKind.ON, dueFrom = "2026-11-18") }
        remind("Friday late") { copy(dueKind = DueKind.ON, dueFrom = "2026-11-13", remindAt = 1_794_398_400_000L + 2 * DAY + 3_600_000L) }
        remind("Friday noon") { copy(dueKind = DueKind.ON, dueFrom = "2026-11-13", remindAt = 1_794_398_400_000L + 2 * DAY) }
        remind("Time only") { copy(remindAt = 1_794_398_400_000L + 3_600_000L) }
        remind("Put off far") { copy(state = TaskState.SNOOZED, snoozedUntil = "2026-12-01", dueKind = DueKind.ON, dueFrom = "2026-11-12") }
        remind("Dropped") { copy(state = TaskState.DROPPED) }
        assertEquals(listOf("Time only", "Friday noon", "Friday late", "Next week", "Put off far", "No date"), titles(ListKind.REMINDERS))
        assertEquals(emptyList<String>(), titles(ListKind.TO_DO))
    }

    @Test fun privateBinnedAndReplacedItemsAreOnNoList() {
        val hidden = subject("Juniper", sensitive = true)
        note("Private idea", RecordKind.IDEA, sensitive = true)
        note("Idea about a private thing", RecordKind.IDEA, subjectId = hidden.id)
        note("Private reminder", RecordKind.TASK, sensitive = true, task = task().copy(remind = true))
        note("Chore about a private thing", RecordKind.TASK, subjectId = hidden.id)
        val binned = note("Binned idea", RecordKind.IDEA)
        val old = note("Earlier idea", RecordKind.IDEA, daysAgo = 5)
        note("Later idea", RecordKind.IDEA, supersedes = old)
        val oldChore = note("Earlier chore", RecordKind.TASK, daysAgo = 5)
        note("Later chore", RecordKind.TASK, supersedes = oldChore)
        db.openHelper.writableDatabase.execSQL("UPDATE capture SET deleted_at = 1 WHERE id = (SELECT capture_id FROM record WHERE id = ?)", arrayOf<Any>(binned))
        assertEquals(listOf("Later idea"), titles(ListKind.IDEAS))
        assertEquals(listOf("Later chore"), titles(ListKind.TO_DO))
        assertEquals(emptyList<String>(), titles(ListKind.REMINDERS))
        assertTrue("Private idea" in titles(ListKind.IDEAS, includeSensitive = true))
    }

    // ---- the screen

    private fun show(toDoCount: Int? = null) {
        val lists = runBlocking { lookups().allLists(includeSensitive = false) }
        compose.setContent {
            MaterialTheme {
                ListsContent(lists, toDoCount ?: lists[ListKind.TO_DO].orEmpty().size, clock.now(), ZoneOffset.UTC, actions, openNote = { tapped += "note:$it" }, onToHandle = { tapped += "tohandle" }, onClose = {})
            }
        }
    }

    @Test fun theToDoRowSaysWhatTheToDoScreenHolds() {
        // A reminder is on the "To do" screen although it is not on the lists' own to-do list.
        note("Ring the dentist", RecordKind.TASK, task = task().copy(remind = true))
        show(toDoCount = 1)
        compose.onNodeWithText("To do (1)").assertExists()
    }

    @Test fun withNothingThereIsOneSentence() {
        show()
        compose.onNodeWithText(ListsWords.EMPTY).assertExists()
        for (k in ListKind.entries) compose.onNodeWithTag("list-$k").assertDoesNotExist()
    }

    @Test fun emptyListsAreNotDrawnChipsNeedTwoTopicsAndARowOpensItsNote() {
        val a = note("Paint the shed green", RecordKind.IDEA, topic = "home")
        val b = note("Roof rack for the car", RecordKind.IDEA, topic = "car")
        note("Read more poetry", RecordKind.SOMEDAY, topic = "book")
        note("Sweep the porch", RecordKind.TASK)
        show()
        compose.onNodeWithText(ListsWords.EMPTY).assertDoesNotExist()
        compose.onNodeWithTag("list-MUSINGS").assertDoesNotExist()
        compose.onNodeWithTag("list-REMINDERS").assertDoesNotExist()
        compose.onNodeWithText("To do (1)").performClick()
        compose.onNodeWithText("Ideas (2)").performClick()
        compose.onNodeWithTag("chip-car").performClick()
        compose.onNodeWithTag("row-$a").assertDoesNotExist()
        compose.onNodeWithTag("row-$b").performClick()
        compose.onNodeWithTag("chip-car").performClick()
        compose.onNodeWithTag("row-$a").assertExists()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNodeWithText(ListsWords.APPROXIMATE).assertDoesNotExist()
        compose.onNodeWithText(ListsWords.BACK).performScrollTo().performClick()
        compose.onNodeWithTag("list-SOMEDAY").performClick()
        compose.onNodeWithTag("chip-book").assertDoesNotExist()
        assertEquals("tohandle", tapped[0])
        assertEquals(2, tapped.size)
        assertTrue(tapped[1].startsWith("note:"))
    }

    @Test fun remindersSayWhenAndHaveTheTasksActions() {
        note(
            "Water the fern", RecordKind.TASK,
            task = task().copy(remind = true, dueKind = DueKind.ON, dueFrom = "2026-11-13", dueText = "Friday at 3", remindAt = 1_794_398_400_000L + 2 * DAY + 3 * 3_600_000L),
        )
        show()
        compose.onNodeWithText("Reminders (1)").performClick()
        compose.onNodeWithText(ListsWords.APPROXIMATE).assertExists()
        compose.onNodeWithText("Friday at 3").assertExists()
        compose.onNodeWithText("Fri 13 Nov at 3:00 PM").assertExists()
        compose.onNodeWithContentDescription("Done. Water the fern").performClick()
        compose.onNodeWithContentDescription("Don't need. Water the fern").performClick()
        assertEquals(listOf("done:Water the fern", "drop:Water the fern"), tapped)
    }

    // ---- the assistant's types

    @Test fun theListAndSearchToolsTakeTheNewTypesAndReminder() = runBlocking {
        note("Wonder why tides differ", RecordKind.MUSING)
        note("Mustard is overrated", RecordKind.OPINION)
        note("Learn to juggle", RecordKind.SOMEDAY)
        note("Remind me about the fern", RecordKind.TASK, task = task().copy(remind = true))
        note("Old fern reminder", RecordKind.TASK, task = task().copy(remind = true, state = TaskState.DONE))
        note("Sweep the porch", RecordKind.TASK)
        note("Secret musing", RecordKind.MUSING, sensitive = true)
        note("Secret reminder", RecordKind.TASK, sensitive = true, task = task().copy(remind = true))
        val tools = AskTools(lookups(), LocalDate.of(2026, 11, 11))
        suspend fun texts(tool: String, input: String): List<String> {
            val out = JSONObject(Rendered.text(tools.run(ToolCall("t", tool, JSONObject(input))).content))
            val notes = out.getJSONArray("notes")
            return (0 until notes.length()).map { notes.getJSONObject(it).getString("text") }
        }
        for ((kind, text) in listOf("musing" to "Wonder why tides differ", "opinion" to "Mustard is overrated", "someday" to "Learn to juggle")) {
            assertEquals(listOf(text), texts(AskTools.LIST, """{"kind":"$kind"}"""))
            assertEquals(listOf(text), texts(AskTools.SEARCH, """{"words":[],"kind":"$kind"}"""))
        }
        assertEquals(setOf("Remind me about the fern", "Old fern reminder"), texts(AskTools.LIST, """{"kind":"reminder"}""").toSet())
        assertEquals(listOf("Remind me about the fern"), texts(AskTools.LIST, """{"kind":"reminder","status":"open"}"""))
        assertEquals(listOf("Old fern reminder"), texts(AskTools.SEARCH, """{"words":["fern"],"kind":"reminder","status":"done"}"""))
        // A reminder is still a to-do.
        assertEquals(3, texts(AskTools.LIST, """{"kind":"to_do"}""").size)
    }
}
