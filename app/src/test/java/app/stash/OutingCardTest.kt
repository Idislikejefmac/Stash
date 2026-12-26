package app.stash

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.stash.data.StashDatabase
import app.stash.data.TaskState
import app.stash.domain.OutingCardView
import app.stash.domain.OutingToDos
import app.stash.domain.RecordKind
import app.stash.domain.StoppingToDo
import app.stash.domain.WeeklyReview
import app.stash.ui.MARKED_DONE
import app.stash.ui.OutingCard
import app.stash.ui.WeeklyReviewContent
import app.stash.ui.undoable
import app.stash.ask.Lookups
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 59 parts 4 and 6, drawn: the card, its Done with Undo, and the review's Keep. */
@RunWith(RobolectricTestRunner::class)
class OutingCardTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private lateinit var seed: AskTestSeed
    private val clock = FakeClock(1_794_398_400_000L)
    private val tapped = mutableListOf<String>()

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
        seed = AskTestSeed(db, repo, clock)
    }

    @After fun tearDown() = db.close()

    private fun toDos(): OutingToDos = runBlocking { Lookups(repo.ask, clock::now) { ZoneOffset.UTC }.outingToDos(null, includeSensitive = false) }
    private fun errand(title: String) = runBlocking { seed.note(title, RecordKind.TASK, atPlace = "on my next errand").recordId }

    /** The change is made on the database's own thread, which the screen's clock does not wait for. */
    private fun await(cond: () -> Boolean) {
        repeat(250) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
            if (cond()) return
            Thread.sleep(20)
        }
        fail("still not so after five seconds")
    }

    @Test fun doneTicksTheToDoAndUndoPutsItBack() {
        val mail = errand("get the mail on my next errand")
        errand("return the library books")
        var view by mutableStateOf(OutingCardView.of(toDos(), locked = false))
        val snackbar = SnackbarHostState()
        compose.setContent {
            MaterialTheme {
                val act = undoable(snackbar) { repo.tasks.restore(it) }
                Column {
                    view?.let { v ->
                        OutingCard(v, onDone = { l -> act(MARKED_DONE) { repo.tasks.markDone(l.recordId) } }, onNotNow = {}, onMore = {})
                    }
                    SnackbarHost(snackbar)
                }
            }
        }
        compose.onNodeWithText("While you're out:").assertExists()
        compose.onNodeWithText("get the mail").assertExists()
        compose.onNodeWithTag("outing-done-$mail").performClick()
        await { compose.onAllNodesWithText("Marked done").fetchSemanticsNodes().isNotEmpty() }
        view = OutingCardView.of(toDos(), locked = false)
        compose.waitForIdle()
        compose.onNodeWithText("get the mail").assertDoesNotExist()
        assertEquals(TaskState.DONE, runBlocking { db.tasks().get(mail)!!.state })
        compose.onNodeWithText("Undo").performClick()
        await { runBlocking { db.tasks().get(mail)!!.state } == TaskState.OPEN }
        view = OutingCardView.of(toDos(), locked = false)
        compose.waitForIdle()
        compose.onNodeWithText("get the mail").assertExists()
    }

    @Test fun atTwiceTheTextSizeEverythingIsThereAndEveryButtonIsBigEnough() {
        val ids = (1..8).map { errand("a rather long errand with a good many words in it, number $it") }
        val view = OutingCardView.of(toDos(), locked = false)!!
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme {
                    Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
                        OutingCard(view, onDone = { tapped += "done" }, onNotNow = { tapped += "not now" }, onMore = { tapped += "more" })
                    }
                }
            }
        }
        val drawn = (view as OutingCardView.ToDos).groups.single().lines
        assertEquals(5, drawn.size); assertEquals(8, ids.size)
        for (l in drawn) compose.onNodeWithTag("outing-done-${l.recordId}").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        compose.onNodeWithText("and 3 more").performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        compose.onNodeWithText("Not now").performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(listOf("more", "not now"), tapped)
    }

    @Test fun aLockedPhoneShowsACountAndNoTitleOrButton() {
        errand("get the mail"); errand("return the library books")
        compose.setContent { MaterialTheme { OutingCard(OutingCardView.of(toDos(), locked = true)!!, {}, {}, {}) } }
        compose.onNodeWithText("2 things to do while you're out. Unlock to see them.").assertExists()
        for (t in listOf("get the mail", "return the library books", "While you're out:", "Done", "Not now")) compose.onNodeWithText(t).assertDoesNotExist()
    }

    @Test fun theWeeklyReviewNamesWhatStopsSoonEachWithKeep() {
        val review = WeeklyReview(
            openCount = 2, doneCount = 0, spokenDoneTitles = emptyList(), stoppingSoonCount = 2, loanCount = 0, attentionCount = 0, pausedNotice = false,
            stopping = listOf(StoppingToDo("a", "get the mail", LocalDate.of(2027, 1, 8)), StoppingToDo("b", "coffee filters", LocalDate.of(2027, 1, 9))),
            stoppingAreForPlaces = true,
        )
        compose.setContent { MaterialTheme { WeeklyReviewContent(review, onTarget = {}, onClose = {}, onKeep = { tapped += it.recordId }) } }
        compose.onNodeWithText("2 things for a place or an outing stop showing in the next two weeks.").assertExists()
        compose.onNodeWithText("get the mail").assertExists()
        compose.onNodeWithText("Stash stops showing this on Friday 8 January.").assertExists()
        compose.onNodeWithTag("keep-b").performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(listOf("b"), tapped)
    }
}
