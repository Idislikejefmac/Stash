package app.stash

import app.stash.domain.Outing
import app.stash.domain.OutingCardView
import app.stash.domain.OutingItem
import app.stash.domain.OutingRules
import app.stash.domain.OutingState
import app.stash.domain.OutingWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 59 parts 1 and 3: the outing words, and when an outing starts and ends. Pure. */
class OutingTest {
    @Test fun everyPhraseOfTheTableIsFoundAsHeSaidIt() {
        for (p in listOf(
            "on my next errand", "on your next errand", "during our next errand", "for my next errand", "on the next errand",
            "when you go on your next errand", "next time I run errands", "the next time we do errands", "whenever I'm on an errand", "while I am on errands",
            "next time I'm out", "while we're out", "when you are out and about", "the next time I am out", "whenever you're out", "Next time I\u2019m out",
            "when I go out", "next time we head out", "whenever I'm going out", "the next time you go out",
            "when I leave the house", "next time we leave the house", "while I leave the house", "on my next trip out", "next trip out",
        )) {
            assertEquals(p, Outing.phrase("Remember to get the mail $p"))
            assertEquals(p, Outing.phrase("$p, get the mail"))
            assertTrue(p, Outing.isAny(p))
            assertEquals("get the mail", Outing.shown("get the mail $p"))
        }
    }

    @Test fun nearMissesAreNotOutings() {
        for (w in listOf(
            "buy some when I'm out of oat milk", "call the office when I go out of town", "bring cash when we go out to dinner",
            "take the dog when I'm out for a walk", "ask when I'm out with Tobin", "ask while we're out and about with Tobin",
            "find the torch when the power is out", "figure out the bins", "check when the bins go out", "the errand list is long",
            "get the mail", "tell Tobin when he goes out", "buy an outlet next time I'm at Halloran's",
        )) {
            assertNull(w, Outing.phrase(w))
            assertFalse(w, Outing.isAny(w))
        }
    }

    @Test fun isAnyIsForTheWholeStoredText() {
        assertTrue(Outing.isAny("my next errand")); assertTrue(Outing.isAny(" On my next errand. "))
        for (p in listOf(null, "", "Halloran's", "Halloran's when I'm out", "the errand shop")) assertFalse("$p", Outing.isAny(p))
    }

    @Test fun theTitleIsShownWithoutThePhrase() {
        assertEquals("Get the mail", Outing.shown("Get the mail on my next errand"))
        assertEquals("get stamps", Outing.shown("When I'm out, get stamps"))
        assertEquals("get stamps and tape", Outing.shown("get stamps next time I'm out and tape"))
        assertEquals("return the library books", Outing.shown("return the library books"))
        assertEquals("a title that is only the phrase stays", "on my next errand", Outing.shown("on my next errand"))
    }

    // ---- what a note says

    private fun item(toDo: Boolean = false, id: String? = "p", text: String? = "Halloran's", said: Boolean = true, now: Boolean? = true) =
        OutingItem(toDo, id, text, said, now)
    private val none = item(id = null, text = null, now = null)

    @Test fun aNoteTheModelSortedSaysHeIsOutByItsPlaceAndNow() {
        assertEquals("p", OutingRules.signOf("Tide is five dollars here", listOf(item()))!!.placeId)
        assertNull("not now", OutingRules.signOf("I'm at Halloran's most Fridays", listOf(item(now = false))))
        assertNull("the place came from another note", OutingRules.signOf("Tide is five dollars", listOf(item(said = false))))
        assertNull("a to-do at a place", OutingRules.signOf("get milk at Halloran's", listOf(item(toDo = true))))
        assertNull("home is no outing", OutingRules.signOf("I'm at home", listOf(item(text = "home"))))
    }

    @Test fun aNoteThePhonesRulesSortedNeedsTheWordsAndAPlace() {
        val rules = listOf(item(now = null))
        for (w in listOf(
            "I'm at", "I am at", "we're at", "I just got to", "pulled in at", "heading to", "headed to", "going to", "on my way to", "off to",
            "stopping at", "stopping by", "leaving for",
        )) assertEquals(w, "p", OutingRules.signOf("$w Halloran's", rules)?.placeId)
        assertNull(OutingRules.signOf("I bought tape at Halloran's", rules))
        assertNull("a plan with no place", OutingRules.signOf("I'm going to call the vet", listOf(none)))
        assertNull("a to-do's place", OutingRules.signOf("I'm going to need milk at Halloran's", listOf(item(toDo = true, now = null))))
    }

    @Test fun aNoteWithNoPlaceNeedsTheWordsForBeingOut() {
        for (w in listOf("Running errands this morning", "I'm heading out", "on my way out now", "we're out and about")) {
            assertEquals(w, OutingRules.Sign(null), OutingRules.signOf(w, listOf(none)))
        }
        assertEquals(OutingRules.Sign(null), OutingRules.signOf("Out and about today, the sky is lovely", listOf(none)))
        assertNull("the place is a to-do's", OutingRules.signOf("Heading out, need milk at Halloran's", listOf(item(toDo = true))))
        for (w in listOf("get the mail next time I'm out and about", "lock the shed before heading out", "take a coat when I'm heading out")) {
            assertNull(w, OutingRules.signOf(w, listOf(none)))
        }
    }

    // ---- how long

    private val noon = LocalDate.of(2026, 11, 11).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val hour = 3_600_000L
    private fun after(old: OutingState?, note: String, at: Long, place: String? = null) = OutingRules.after(old, note, at, OutingRules.Sign(place), ZoneOffset.UTC)
    private fun lasts(s: OutingState?, at: Long) = OutingRules.lasts(s!!, at, ZoneOffset.UTC)

    @Test fun anOutingLastsThreeHoursAfterItsNewestNoteAndEndsAtMidnight() {
        val a = after(null, "a", noon)
        assertTrue(lasts(a, noon + 3 * hour - 1)); assertFalse(lasts(a, noon + 3 * hour))
        assertTrue(lasts(after(a, "b", noon + 2 * hour), noon + 4 * hour))
        val late = after(null, "c", noon + 11 * hour)
        assertTrue(lasts(late, noon + 12 * hour - 1)); assertFalse(lasts(late, noon + 12 * hour))
    }

    @Test fun onlyTheNoteThatStartsItOrNamesANewPlaceIsNews() {
        val a = after(null, "a", noon)!!
        assertTrue(a.news)
        assertFalse(after(a, "b", noon + hour)!!.news)
        val shop = after(a, "c", noon + hour, "p")!!
        assertTrue(shop.news)
        assertFalse(after(shop, "d", noon + 2 * hour, "p")!!.news)
        assertTrue(after(shop, "e", noon + 2 * hour, "q")!!.news)
    }

    @Test fun notNowHoldsForTheOutingAndNotForTheNext() {
        val put = after(null, "a", noon)!!.copy(hidden = true)
        assertTrue(after(put, "b", noon + hour, "p")!!.hidden)
        assertFalse(after(put, "b", noon + 5 * hour, "p")!!.hidden)
    }

    @Test fun aNoteSortedAgainIsTheSameNoteAndAnOlderOneSaysNothing() {
        val a = after(null, "a", noon, "p")!!
        assertEquals(a.copy(placeId = "q"), after(a, "a", noon, "q"))
        assertNull("it does not say so after all", OutingRules.after(a, "a", noon, null, ZoneOffset.UTC))
        assertEquals(a, OutingRules.after(a, "b", noon + 1, null, ZoneOffset.UTC))
        assertEquals(a, after(a, "old", noon - hour, "q"))
    }

    @Test fun theWords() {
        assertEquals("2 things to do while you're out. Unlock to see them.", OutingWords.locked(2))
        assertEquals("1 thing to do while you're out. Unlock to see it.", OutingWords.locked(1))
        assertEquals("Stash stops showing this on Friday 8 January.", OutingWords.stops(LocalDate.of(2027, 1, 8)))
        assertEquals("While you're out: get the mail; return the library books.", OutingWords.answer(listOf("get the mail", "return the library books")))
        assertEquals("Also while you're out: get the mail.", OutingWords.also(listOf("get the mail")))
        assertEquals("While you're out: 1; 2; 3; 4; 5; and 2 more.", OutingWords.answer((1..7).map { "$it" }))
        assertNull(OutingCardView.of(null, locked = false))
    }
}
