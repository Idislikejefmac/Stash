package app.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import app.stash.domain.EarlierFacts
import app.stash.domain.EarlierReview
import app.stash.domain.EarlierRun
import app.stash.domain.EarlierScreenState
import app.stash.domain.EarlierWords
import app.stash.domain.FilingWords
import app.stash.ui.EarlierActions
import app.stash.ui.EarlierSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Card 50, items 7 to 11: what "Sort earlier notes" says in each state, and that it is drawn so. */
@RunWith(RobolectricTestRunner::class)
class EarlierScreenTest {
    @get:Rule val compose = createComposeRule()

    private val note = EarlierReview("c1", "The ladder is in the shed", listOf("where it is: The ladder"), listOf("fact, Home: Ladder, at Costco"), false, true)

    @Test fun beforeTheFirstTapTheNumberIsTheRealOne() {
        val s = EarlierScreenState.of(EarlierFacts(unsorted = 40, firstBatch = 12))
        assertEquals(
            "Your earlier notes were sorted by the phone. The model can sort them again. Start with the newest few and see what you think. " +
                "This sends those 12 notes.",
            s.first!!.text,
        )
        assertEquals("Sort 12 notes", s.first!!.button)
        assertNull(s.rest)
        assertNull(s.nothing)
        val one = EarlierScreenState.of(EarlierFacts(unsorted = 1, firstBatch = 1)).first!!
        assertEquals("Sort 1 note", one.button)
        assertEquals(true, one.text.endsWith("This sends that 1 note."))
    }

    @Test fun nothingToSort() {
        val s = EarlierScreenState.of(EarlierFacts())
        assertEquals("There are no earlier notes to sort.", s.nothing)
        assertNull(s.first)
    }

    @Test fun theFirstBatchIsShownAndThenTheOffer() {
        val facts = EarlierFacts(
            run = EarlierRun.FIRST, tapped = 12, tappedSorted = 12, sorted = 12, costCents = 1, review = listOf(note), unsorted = 480,
            private = 12, changed = 30, restCents = 25, leftCents = 160,
        )
        val s = EarlierScreenState.of(facts)
        assertEquals("Done. 12 notes sorted for about $0.01.", s.finished)
        assertEquals(listOf(note), s.review)
        assertEquals("480 more notes can be sorted. About $0.25. You have about $1.60 left this month.", s.rest!!.text)
        assertEquals("Left out: 12 Private notes, and 30 notes you have changed, which stay as they are.", s.rest!!.leftOut)
        assertEquals(EarlierWords.UNDER_OFFER, s.rest!!.under)
        assertNull(s.rest!!.overLimit)
        assertNull(s.first)
        assertNull(EarlierScreenState.of(facts, notNowRest = true).rest)
        assertEquals(EarlierWords.OVER_LIMIT, EarlierScreenState.of(facts.copy(restOver = true)).rest!!.overLimit)
        assertEquals("Left out: 1 note you have changed, which stays as it is.", EarlierWords.leftOut(0, 1))
        assertEquals("Left out: 1 Private note.", EarlierWords.leftOut(1, 0))
        assertNull(EarlierWords.leftOut(0, 0))
        assertEquals("Done. 12 notes sorted for about $0.01. 3 put back.", EarlierScreenState.of(facts.copy(putBack = 3)).finished)
    }

    @Test fun aFirstBatchTheModelSortedNoneOfIsOfferedAgain() {
        val s = EarlierScreenState.of(EarlierFacts(run = EarlierRun.FIRST, unsorted = 3, firstBatch = 3))
        assertNull(s.finished)
        assertNull(s.rest)
        assertEquals("Sort 3 notes", s.first!!.button)
    }

    @Test fun whileItRunsThereIsOnlyStop() {
        val facts = EarlierFacts(run = EarlierRun.REST, queued = 360, tapped = 480, tappedSorted = 120, unsorted = 2, again = 4, review = listOf(note))
        val s = EarlierScreenState.of(facts)
        assertEquals("Sorted 120 of 480.", s.running)
        assertNull(s.first); assertNull(s.rest); assertNull(s.again); assertNull(s.finished)
        assertEquals(emptyList<EarlierReview>(), s.review)
        for (why in FilingWords.Why.entries) {
            assertEquals("Sorted 120 of 480. Waiting (${why.words}).", EarlierScreenState.of(facts.copy(why = why)).running)
        }
        assertEquals("Sorted again 40 of 118.", EarlierScreenState.of(EarlierFacts(run = EarlierRun.AGAIN, queued = 78, tapped = 118, tappedSorted = 40)).running)
    }

    @Test fun doneAndStopped() {
        val done = EarlierFacts(run = EarlierRun.REST, sorted = 480, costCents = 22, putBack = 3)
        assertEquals("Done. 480 notes sorted for about $0.22. 3 put back.", EarlierScreenState.of(done).finished)
        assertEquals("Stopped. 120 notes sorted for about $0.06.", EarlierScreenState.of(EarlierFacts(run = EarlierRun.REST, sorted = 120, costCents = 6, stopped = true)).finished)
        assertEquals("Done. 118 notes sorted again for about $0.08.", EarlierScreenState.of(EarlierFacts(run = EarlierRun.AGAIN, sorted = 118, costCents = 8)).finished)
        assertEquals(
            "Stopped. 1 note sorted again for about $0.01.",
            EarlierScreenState.of(EarlierFacts(run = EarlierRun.AGAIN, sorted = 1, costCents = 1, stopped = true)).finished,
        )
    }

    @Test fun sortAgainAndThePhoneLine() {
        val facts = EarlierFacts(again = 118, againCents = 8, againChanged = 6, leftCents = 160, phoneNotes = true)
        val s = EarlierScreenState.of(facts)
        assertEquals(
            "The way notes are sorted has changed. 118 notes the model sorted before can be sorted again. About $0.08. " +
                "You have about $1.60 left this month.",
            s.again!!.text,
        )
        assertEquals("Left out: 6 notes you have changed, which stay as they are.", s.again!!.leftOut)
        assertEquals("Some notes are Private only because they hold a phone number. Review them", s.phoneLine)
        assertNull(s.nothing)
        assertNull(EarlierScreenState.of(facts, notNowAgain = true).again)
    }

    @Test fun drawnWithItsButtons() {
        val tapped = mutableListOf<String>()
        val actions = EarlierActions(
            sortFirst = { tapped += "first" }, sortRest = { tapped += "rest" }, sortAgain = { tapped += "again" },
            notNowRest = { tapped += "not now" }, stop = { tapped += "stop" }, putBack = { tapped += "back $it" },
            reviewPhoneNotes = { tapped += "phones" },
        )
        val state = androidx.compose.runtime.mutableStateOf(
            EarlierScreenState.of(
                EarlierFacts(run = EarlierRun.FIRST, sorted = 2, review = listOf(note, note.copy(captureId = "c2", putBack = true, has = emptyList())), unsorted = 5, again = 1, phoneNotes = true),
            ),
        )
        compose.setContent {
            MaterialTheme { EarlierSection(state.value, actions, Modifier.verticalScroll(rememberScrollState())) }
        }
        compose.onNodeWithText("The model has: fact, Home: Ladder, at Costco").assertExists()
        compose.onAllNodesWithTag("earlier-put-back").assertCountEquals(1)
        compose.onNodeWithText("Put back.").assertExists()
        for (tag in listOf("earlier-put-back", "earlier-sort-rest", "earlier-not-now-rest", "earlier-sort-again", "earlier-phone")) {
            compose.onNodeWithTag(tag).performScrollTo().performClick()
        }
        state.value = EarlierScreenState.of(EarlierFacts(queued = 2, tapped = 2))
        compose.onAllNodesWithTag("earlier-sort-rest").assertCountEquals(0)
        compose.onNodeWithTag("earlier-stop").performClick()
        state.value = EarlierScreenState.of(EarlierFacts(unsorted = 2, firstBatch = 2))
        compose.onNodeWithTag("earlier-sort-first").performClick()
        assertEquals(listOf("back c1", "rest", "not now", "again", "phones", "stop", "first"), tapped)
    }
}
