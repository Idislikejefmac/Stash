package app.stash

import app.stash.ask.AnswerChecks
import app.stash.ask.ModelReply
import app.stash.ask.SendNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Card 42 item 8: each check, both ways. */
class AnswerChecksTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val notes = mapOf(
        1 to note("I moved the spare key to the blue tin, it's on the shelf by the back door", LocalDate.of(2026, 12, 3)), // a Thursday
        2 to note("Lent the drill to Omar for $24.99 a week, and he didn't bring it back", LocalDate.of(2026, 12, 22)),
        3 to note("Pool test: chlorine 5, pH 7.2. Rick the plumber is on 555 0142", LocalDate.of(2025, 11, 2)),
    )

    private fun note(text: String, day: LocalDate) = SendNote("c-$text", 0, day, text, emptyList(), emptyList())
    private fun check(answer: String, vararg quotes: Pair<Int, String>, question: String = "where is the spare key") =
        AnswerChecks.check(ModelReply(true, answer, quotes.map { ModelReply.Quote(it.first, it.second) }), question, today) { notes[it] }
    private fun ok(answer: String, vararg quotes: Pair<Int, String>, question: String = "where is the spare key") {
        val r = check(answer, *quotes, question = question)
        assertTrue("$answer: $r", r is AnswerChecks.Result.Ok)
    }
    private fun fails(code: String, answer: String, vararg quotes: Pair<Int, String>, question: String = "where is the spare key") =
        assertEquals(answer, AnswerChecks.Result.Failed(code), check(answer, *quotes, question = question))

    private val key = 1 to "spare key to the blue tin"
    private val drill = 2 to "Lent the drill to Omar"
    private val pool = 3 to "chlorine 5, pH 7.2"

    @Test fun aSentenceMadeOfTheNotesWordsPasses() {
        ok("The spare key is in the blue tin on the shelf by the back door.", key)
        ok("You said you moved it to a blue tin.", key)
        ok("Omar has it. You lent it to him for $24.99 a week.", drill, question = "who has the drill")
        val r = check("It is in the blue tin.", 1 to "Spare key, to the BLUE tin") as AnswerChecks.Result.Ok
        assertEquals("the words shown are the note's own", "spare key to the blue tin,", r.cited.single().text)
    }

    @Test fun aQuoteMustBeInTheNoteItNames() {
        fails(AnswerChecks.QUOTE_NOT_FOUND, "It is in the blue tin.", 1 to "spare key to the red tin")
        fails(AnswerChecks.QUOTE_NOT_FOUND, "It is in the blue tin.", 2 to "spare key to the blue tin")
        fails(AnswerChecks.QUOTE_NOT_FOUND, "It is in the blue tin.", 9 to "spare key to the blue tin")
        fails(AnswerChecks.QUOTE_NOT_FOUND, "It is in the blue tin.", key, 1 to "to the") // says nothing
        fails(AnswerChecks.QUOTE_NOT_FOUND, "It is in the blue tin.", 1 to "")
        fails(AnswerChecks.QUOTE_NOT_FOUND, "It is in the blue tin.", 1 to "pare key") // whole words
        fails(AnswerChecks.NO_QUOTE, "It is in the blue tin.")
        assertNull(AnswerChecks.find("moved the key", notes.getValue(1).text)) // words left out
    }

    @Test fun aNumberMustBeInANoteOrTheQuestion() {
        ok("The pH was 7.2 and chlorine 5.", pool)
        ok("Chlorine was five.", pool)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "The pH was 2.7.", pool)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "The pH was 7.", pool)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "You said it 3 weeks ago.", key)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "You have two keys.", key)
        ok("The blue tin is the one.", key)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "You have one key.", key)
        ok("Rick is on 555-0142.", 3 to "Rick the plumber is on 555 0142", question = "what is the plumber's number")
        fails(AnswerChecks.NUMBER_NOT_FOUND, "Rick is on 555-0143.", 3 to "Rick the plumber is on 555 0142")
        // A number only an uncited note holds is not enough.
        fails(AnswerChecks.NUMBER_NOT_FOUND, "It is in the blue tin with 5.", key)
    }

    @Test fun aNameOrAContentWordMustBeInANoteOrTheQuestion() {
        fails(AnswerChecks.WORD_NOT_FOUND, "Frank has the drill.", drill)
        fails(AnswerChecks.WORD_NOT_FOUND, "It is in the blue tin in the garage.", key)
        fails(AnswerChecks.WORD_NOT_FOUND, "It is in the blue tin under the shelf.", key)
        fails(AnswerChecks.WORD_NOT_FOUND, "It is probably in the blue tin.", key)
        ok("The key is in the blue tins on the shelf.", key) // by stem
    }

    @Test fun turningANoteRoundNeedsItsOwnNot() {
        ok("Omar did not bring the drill back.", drill)
        fails(AnswerChecks.WORD_NOT_FOUND, "You did not move the spare key.", key)
        fails(AnswerChecks.WORD_NOT_FOUND, "You never moved it.", key)
    }

    @Test fun aDateMustBeTheCitedNotesOrInItsWords() {
        for (d in listOf("on Thursday", "in December", "on December 3", "on 3 December 2026", "on Thursday, December 3rd, 2026", "on 2026-12-03", "on Thu 3 Dec")) {
            ok("You moved it to the blue tin $d.", key)
        }
        fails(AnswerChecks.WORD_NOT_FOUND, "You moved it to the blue tin on Friday.", key)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "You moved it to the blue tin on December 4.", key)
        fails(AnswerChecks.NUMBER_NOT_FOUND, "You moved it to the blue tin on December 3, 2025.", key)
        fails(AnswerChecks.WORD_NOT_FOUND, "You moved it to the blue tin in May.", key)
        ok("You lent the drill to Omar yesterday.", drill)
        fails(AnswerChecks.WORD_NOT_FOUND, "You moved it to the blue tin yesterday.", key)
        fails(AnswerChecks.WORD_NOT_FOUND, "You lent the drill to Omar today.", drill)
    }

    @Test fun wordsQuotedInTheAnswerAreCheckedAsAQuote() {
        ok("You said \u201cLent the drill to Omar\u201d.", drill)
        fails(AnswerChecks.WORD_NOT_FOUND, "You said \"lent the drill to Frank\".", drill)
    }

    @Test fun aReplyOfTheWrongShapeIsNoReply() {
        assertNull(ModelReply.parse("The key is in the tin."))
        assertNull(ModelReply.parse("""{"status":"maybe","answer":"x","quotes":[]}"""))
        assertNull(ModelReply.parse("""{"status":"answered","answer":"x"}"""))
        assertEquals(ModelReply(false, "", emptyList()), ModelReply.parse("""{"status":"No_Note","answer":"","quotes":[]}"""))
        fails(AnswerChecks.BAD_REPLY, "  ", key)
        fails(AnswerChecks.BAD_REPLY, "It is [number 4].", key)
        fails(AnswerChecks.BAD_REPLY, "tin ".repeat(400), key)
    }
}
