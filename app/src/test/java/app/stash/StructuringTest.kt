package app.stash

import app.stash.domain.NoteKind
import app.stash.domain.Structured
import app.stash.model.rules.RulesStructurer
import org.junit.Assert.assertEquals
import org.junit.Test

class RulesStructurerTest {
    private val r = RulesStructurer()

    @Test fun puttingInto() = assertEquals(
        Structured(NoteKind.STORED_ITEM, "reading glasses", "in the nightstand drawer"),
        r.parse("I'm putting my reading glasses in the nightstand drawer."),
    )
    @Test fun putOn() = assertEquals(
        Structured(NoteKind.STORED_ITEM, "keys", "on the hook by the door"),
        r.parse("I put my keys on the hook by the door"),
    )
    @Test fun putAt() = assertEquals(
        Structured(NoteKind.STORED_ITEM, "spare tire", "in the frunk"),
        r.parse("I'm putting the spare tire in the frunk"),
    )
    @Test fun loanWithDate() = assertEquals(
        Structured(NoteKind.LOAN, "guitar", person = "Frank", eventDate = "Tuesday"),
        r.parse("I loaned my guitar to Frank on Tuesday"),
    )
    @Test fun loanWithoutDate() = assertEquals(
        Structured(NoteKind.LOAN, "drill", person = "Syd"),
        r.parse("I lent the drill to Syd"),
    )
    @Test fun borrowed() = assertEquals(
        Structured(NoteKind.LOAN, "ladder", person = "Frank"),
        r.parse("I borrowed a ladder from Frank"),
    )
    @Test fun rememberToBuyAt() = assertEquals(
        Structured(NoteKind.REMINDER, "milk", "at Costco"),
        r.parse("I need to remember to buy milk at Costco"),
    )
    @Test fun rememberToBuyNoPlace() = assertEquals(
        Structured(NoteKind.REMINDER, "milk"),
        r.parse("Remember to buy milk"),
    )
    @Test fun rememberOtherTask() = assertEquals(
        Structured(NoteKind.REMINDER, "call the dentist"),
        r.parse("I need to remember to call the dentist"),
    )
    @Test fun myXIsInY() = assertEquals(
        Structured(NoteKind.STORED_ITEM, "passport", "in the top drawer"),
        r.parse("My passport is in the top drawer"),
    )
    @Test fun otherText() = assertEquals(Structured(NoteKind.OTHER), r.parse("The wifi password is hunter2"))
    @Test fun meetingIsAtIsNotAStoredItem() = assertEquals(NoteKind.OTHER, r.parse("Meeting is at 3").kind)
    @Test fun emptyText() = assertEquals(NoteKind.OTHER, r.parse("").kind)
}
