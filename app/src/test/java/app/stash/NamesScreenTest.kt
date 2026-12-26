package app.stash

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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.stash.ask.AskResult
import app.stash.data.*
import app.stash.domain.NameKind
import app.stash.domain.SubjectResolver
import app.stash.ui.AskAnswer
import app.stash.ui.NamesActions
import app.stash.ui.NamesContent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Card 53c: the Names screen, drawn from a seeded database at twice the text size. Invented names. */
@RunWith(RobolectricTestRunner::class)
class NamesScreenTest {
    @get:Rule val compose = createComposeRule()

    private val clock = FakeClock(1_800_000_000_000)
    private val db = TestSupport.memoryDb()
    private val names = NamesRepository(db, clock)
    private var closed = 0
    private var made = 0L

    @After fun close() = db.close()

    private fun name(s: String, type: SubjectType = SubjectType.PLACE, kinds: List<NameKind> = emptyList(), by: KindsBy? = null, private: Boolean = false) = runBlocking {
        db.subjects().insert(
            SubjectEntity(s, type, s, SubjectResolver.normalise(s), sensitive = private, createdAt = ++made, updatedAt = 1, kinds = NameKind.toJson(kinds), kindsBy = by),
        )
    }

    private fun row(id: String) = runBlocking { db.subjects().all().first { it.id == id } }

    private fun draw() {
        var book by mutableStateOf(runBlocking { names.book() })
        val actions = object : NamesActions {
            private fun <T> done(change: suspend () -> T): T = runBlocking { change() }.also { book = runBlocking { names.book() } }
            override suspend fun setKinds(id: String, kinds: List<NameKind>) { done { names.setKinds(id, kinds) } }
            override suspend fun join(id: String, intoId: String) = done { names.join(id, intoId) }
            override suspend fun separate(id: String) = done { names.separate(id) }
            override suspend fun different(a: String, b: String) { done { names.different(a, b) } }
        }
        val snackbar = SnackbarHostState()
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    androidx.compose.foundation.layout.Column {
                        SnackbarHost(snackbar)
                        NamesContent(book, actions, snackbar, onClose = { closed++ })
                    }
                }
            }
        }
    }

    private fun there(tag: String) = compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(56.dp)
    private fun tap(tag: String) = there(tag).performClick()
    private fun sees(text: String) = compose.onNodeWithText(text).assertExists()
    private fun gone(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    @Test fun placesThenThingsByMainKindAndNoPrivateName() {
        name("Ace", kinds = listOf(NameKind.HARDWARE_STORE)); name("Bend"); name("syrup", SubjectType.THING, listOf(NameKind.FOOD)); name("Juniper", private = true)
        draw()
        for (s in listOf("Names", "Places", "Things", "Hardware store", "No kind yet", "Food")) sees(s)
        for (id in listOf("Ace", "Bend", "syrup")) there("name-$id")
        gone("Juniper")
        tap("namesBack")
        assertEquals(1, closed)
    }

    @Test fun withNoNamesItSaysSo() {
        draw()
        sees("No names yet.")
    }

    @Test fun upToThreeKindsAreTickedTheFirstTickedIsTheMainOne() {
        name("Finch's", kinds = listOf(NameKind.STORE), by = KindsBy.MODEL)
        draw()
        tap("name-Finch's")
        sees("What is Finch's? Tick up to three."); sees("set by the model")
        compose.onNodeWithTag("kind-STORE").assertIsOn()
        tap("kind-STORE")
        sees("set by you")
        for (k in listOf("PHARMACY", "GROCERY_STORE", "PET_STORE")) tap("kind-$k")
        compose.onNodeWithTag("kind-PHARMACY").assertIsOn().assertTextContains("Pharmacy")
        compose.onNodeWithTag("kind-HOME_OR_WORK").performScrollTo().assertIsOff().assertIsNotEnabled()
        assertEquals("[\"PHARMACY\",\"GROCERY_STORE\",\"PET_STORE\"]" to KindsBy.OWNER, row("Finch's").let { it.kinds to it.kindsBy })
        gone("Food")
        tap("namesBack")
        sees("Pharmacy")
    }

    @Test fun sameAsAsksOnceThenJoinsAndUndoTakesItBack() {
        name("garden eight"); name("Garden Gate")
        draw()
        tap("name-garden eight")
        tap("sameAs")
        sees("Which name is this the same as?")
        tap("offer-Garden Gate")
        sees("Count \"garden eight\" and \"Garden Gate\" as the same place? Your notes keep the words you said.")
        compose.onNodeWithText("Cancel").assertHeightIsAtLeast(56.dp).performClick()
        assertNull(row("garden eight").mergedIntoId)
        tap("offer-Garden Gate")
        compose.onNodeWithText("Yes, the same").assertHeightIsAtLeast(56.dp).performClick()
        compose.waitForIdle()
        assertEquals("Garden Gate", row("garden eight").mergedIntoId)
        sees("Joined with Garden Gate."); sees("Also said as: garden eight")
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertNull(row("garden eight").mergedIntoId)
        gone("Also said as: garden eight")
    }

    @Test fun separateOnTheKeptNamesPage() {
        name("garden eight"); name("Garden Gate")
        runBlocking { names.join("garden eight", "Garden Gate") }
        draw()
        sees("Also said as: garden eight")
        compose.onNodeWithTag("name-garden eight").assertDoesNotExist()
        tap("name-Garden Gate")
        compose.onNodeWithContentDescription("Separate. garden eight").assertExists()
        tap("separate-garden eight")
        compose.waitForIdle()
        sees("Separated.")
        assertNull(row("garden eight").mergedIntoId)
    }

    @Test fun aThingIsAskedAboutAsAThing() {
        name("syrup", SubjectType.THING); name("maple syrup", SubjectType.THING)
        draw()
        tap("name-syrup"); tap("sameAs"); tap("offer-maple syrup")
        sees("Count \"syrup\" and \"maple syrup\" as the same thing? Your notes keep the words you said.")
    }

    @Test fun lookAlikesAreCountedAtTheTopAndSaidSameOrDifferent() {
        name("Dunmore's"); name("Dunmoor's"); name("Costco"); name("Cosco") // of a pair, the one made first is kept
        draw()
        sees("4 names look alike. Check")
        tap("lookAlikes")
        sees("\"Dunmoor's\" and \"Dunmore's\"")
        tap("different-Cosco-Costco")
        compose.waitForIdle()
        gone("\"Cosco\" and \"Costco\"")
        tap("same-Dunmoor's-Dunmore's")
        sees("Count \"Dunmoor's\" and \"Dunmore's\" as the same place? Your notes keep the words you said.")
        compose.onNodeWithText("Yes, the same").performClick()
        compose.waitForIdle()
        assertEquals("Dunmore's", row("Dunmoor's").mergedIntoId)
        sees("Places")
        compose.onNodeWithTag("lookAlikes").assertDoesNotExist()
    }

    @Test fun changeIsUnderAnAnswerThatSaysWhatItCounted() {
        var changed = 0
        var counted by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                AskAnswer(AskResult("a", "An answer.", AskResult.Kind.ANSWER, emptyList(), WrittenBy.CODE, 0, counted = counted), null, null, {}, {}, {}, onChange = { changed++ })
            }
        }
        gone("Change")
        counted = true
        compose.onNodeWithText("Change").assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(1, changed)
    }
}
