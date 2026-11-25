package app.stash

import app.stash.domain.DonePhrase
import app.stash.domain.PastForms
import org.junit.Assert.assertEquals
import org.junit.Test

/** Card 29: what counts as a later note saying plainly that a to-do was done. */
class DonePhraseTest {
    @Test fun plainDonePhrases() {
        for ((task, note) in listOf(
            "Take the trash out tonight" to "I took the trash out",
            "Take the trash out tonight" to "I took out the trash",
            "Take out the trash" to "Finally took the trash out.",
            "Call the dentist on Friday" to "I called the dentist",
            "Pick up dry cleaning" to "I picked up the dry cleaning this morning",
            "Renew the car registration by the end of the month" to "I renewed the car registration today",
            "Buy coffee filters next time I'm at Costco" to "I bought coffee filters",
            "Buy milk" to "Okay, we got milk",
            "Get paper towels and dish soap at Costco" to "I got paper towels and dish soap",
            "I need to mail the permit form on Monday" to "I mailed the permit form",
            "Mop the kitchen floor" to "I mopped the kitchen floor",
            "Feed the cat" to "I fed the cat",
            "Put the bins out" to "I put the bins out",
            "Pay the water bill" to "Yesterday I paid the water bill, and I mailed the form",
        )) assertEquals("$task / $note", true, DonePhrase.says(task, note))
    }

    @Test fun everythingElseIsNotDone() {
        for ((task, note) in listOf(
            "Take the trash out tonight" to "The trash is full",
            "Take the trash out tonight" to "I need to take the trash out",
            "Take the trash out tonight" to "I didn't take the trash out",
            "Take the trash out tonight" to "I haven't taken the trash out",
            "Take the trash out tonight" to "I should have taken the trash out",
            "Take the trash out tonight" to "Did I take the trash out?",
            "Take the trash out tonight" to "Dave took the trash out",
            "Take the trash out tonight" to "I took the trash in",
            "Take the trash out tonight" to "I took the dog out",
            "Call the dentist" to "I called the plumber",
            "Call the dentist" to "I called nobody, not the dentist",
            "Buy milk" to "I got no milk",
            "Buy milk" to "I finished the milk",
            "Buy coffee filters" to "I bought coffee",
            "Get paper towels and dish soap at Costco" to "I got paper towels",
            "Put the bins out" to "Put the bins out",
            "Pick up dry cleaning" to "I forgot, never picked up the dry cleaning",
            "Exercise" to "I exercised",
            "" to "I did it",
        )) assertEquals("$task / $note", false, DonePhrase.says(task, note))
    }

    @Test fun pastForms() {
        assertEquals("take", PastForms.base("took"))
        assertEquals("trash", PastForms.base("trash"))
        assertEquals(true, "tried" in PastForms.of("try"))
        assertEquals(true, "dropped" in PastForms.of("drop"))
    }
}
