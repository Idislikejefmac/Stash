package app.stash

import app.stash.data.TranscribeState
import app.stash.domain.AgainOffer
import app.stash.domain.AgainRules
import app.stash.domain.HistoryRules
import app.stash.domain.HowWritten
import app.stash.domain.ListenWords
import app.stash.domain.RecordedRowRules
import app.stash.domain.RememberRules
import app.stash.domain.RemoveRules
import app.stash.domain.WritingOut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

/** Card 26h: the words and rules of listening and fixing, as plain Kotlin (no Android). */
class ListenFixRulesTest {
    private val utc = ZoneId.of("UTC")
    private val en = Locale.ENGLISH
    private fun at(day: Int, month: Int) = java.time.LocalDate.of(2026, month, day).atStartOfDay(utc).toInstant().toEpochMilli() + 3_600_000

    private val base = "moonshine-base-en-2026-02-27/sherpa-2.0.1"
    private val tiny = "moonshine-tiny-en-2026-02-27/sherpa-2.0.1"

    // ---- the control's words ----

    @Test fun theListenLabelAndTheClocks() {
        assertEquals("Listen · 0:12", ListenWords.listen(12_000))
        assertEquals("Listen", ListenWords.listen(null))
        assertEquals("Pause · 0:05 / 0:12", ListenWords.playing(5_400, 12_000))
        assertEquals("Resume · 1:05 / 3:00", ListenWords.paused(65_000, 180_000))
        assertEquals("Back 5 s", ListenWords.BACK)
        assertEquals("Recording missing", ListenWords.MISSING)
    }

    @Test fun backFiveSecondsNeverGoesBeforeTheStart() {
        assertEquals(7_000L, ListenWords.seekBack(12_000))
        assertEquals(0L, ListenWords.seekBack(3_000))
        assertEquals(0f, ListenWords.fraction(0, 0), 0f)
        assertEquals(0.5f, ListenWords.fraction(6_000, 12_000), 0f)
        assertEquals(1f, ListenWords.fraction(20_000, 12_000), 0f)
    }

    @Test fun aPrivateRecordingIsDrawnOnlyAfterShow() {
        assertTrue(ListenWords.mayDraw(sensitive = false, shown = false))
        assertFalse(ListenWords.mayDraw(sensitive = true, shown = false))
        assertTrue(ListenWords.mayDraw(sensitive = true, shown = true))
        assertEquals("Private recording · Show", ListenWords.PRIVATE_ROW)
    }

    // ---- write it out again (item 6) ----

    @Test fun theButtonIsAbsentWhenTheSameModelWouldWriteTheSameWords() {
        val p = AgainRules.plan(TranscribeState.DONE, base, base, installedPacks = 1)
        assertNull(p.offer)
        assertEquals("The same model would write the same words. Listen and fix them here.", p.sentence)
    }

    @Test fun theButtonIsOfferedWhenSomethingChanged() {
        assertEquals(AgainOffer.TRY_AGAIN, AgainRules.plan(TranscribeState.GAVE_UP, null, base, 1).offer)
        assertEquals("Try again", AgainOffer.TRY_AGAIN.label)
        assertEquals(AgainOffer.WRITE_AGAIN, AgainRules.plan(TranscribeState.DONE, tiny, base, 1).offer)
        assertEquals("Write it out again", AgainOffer.WRITE_AGAIN.label)
        assertEquals(AgainOffer.TRY_OTHER, AgainRules.plan(TranscribeState.DONE, base, base, 2).offer)
        assertEquals("Try the other model", AgainOffer.TRY_OTHER.label)
        assertNull(AgainRules.plan(TranscribeState.GAVE_UP, null, base, 1).sentence)
    }

    @Test fun whileItIsBeingWrittenOutNothingIsOffered() {
        for (s in listOf(TranscribeState.PENDING, TranscribeState.RETRY)) {
            val p = AgainRules.plan(s, base, base, 2)
            assertNull(p.offer); assertNull(p.sentence)
        }
    }

    @Test fun withNoModelThereIsNothingToWriteAgainWith() {
        val p = AgainRules.plan(TranscribeState.DONE, base, null, 0)
        assertNull(p.offer)
        assertEquals(AgainRules.NO_MODEL, p.sentence)
    }

    // ---- removing ----

    @Test fun theRemoveQuestionDependsOnWhetherThereAreWords() {
        val w = RemoveRules.question(hasWords = true)
        assertEquals("Remove this recording? The words stay. It can't be brought back.", w.text)
        assertEquals("Remove", w.confirm); assertEquals("Keep", w.keep); assertFalse(w.removesNote)
        val n = RemoveRules.question(hasWords = false)
        assertEquals("This note is only this recording. Remove the note?", n.text)
        assertTrue(n.removesNote)
    }

    // ---- remembering ----

    @Test fun aSingleWordChangeBecomesARememberLine() {
        val found = RememberRules.found("Total Wine has the Cabot Pinot Grigio", "Total Wine has the Cavit Pinot Grigio")
        assertEquals(listOf("cabot" to "Cavit"), found)
        assertEquals("Remember: cabot → Cavit", RememberRules.line("cabot", "Cavit"))
        assertTrue(RememberRules.found("same words", "same words").isEmpty())
        assertTrue("a change of capitals only is no rule", RememberRules.found("cabot", "Cabot").isEmpty())
    }

    // ---- how it was written, and the history ----

    @Test fun theHowWrittenLineNamesTheModelAndTheDate() {
        assertEquals("Written out by Stash (Moonshine base) on 12 Nov", HowWritten.line(base, at(12, 11), utc, en))
        assertEquals("Written out by Stash (Moonshine tiny) on 3 Dec", HowWritten.line(tiny, at(3, 12), utc, en))
        assertEquals("Written out by Stash on 3 Dec", HowWritten.line("something-unknown/x", at(3, 12), utc, en))
        assertEquals("Recording removed on 3 Dec", HowWritten.removedLine(at(3, 12), utc, en))
    }

    @Test fun theHistoryListsTheFirstWritingOutAndTheLaterOnesOldestFirst() {
        val rows = listOf(
            WritingOut("c", at(20, 11), tiny, "the new words", inUse = true),
            WritingOut("f", at(15, 11), base, "", inUse = false), // a failed try has no words
            WritingOut("a", at(12, 11), base, "the first words", inUse = false),
        )
        val lines = HistoryRules.lines(rows, utc, en)
        assertEquals(listOf("a", "c"), lines.map { it.id })
        assertEquals("First writing-out, 12 Nov · Moonshine base", lines[0].title)
        assertEquals("Written again, 20 Nov · Moonshine tiny (in use)", lines[1].title)
        assertEquals("the first words", lines[0].text)
    }

    // ---- the row (item 10) ----

    @Test fun aNoteWithNoRecordingDrawsNothing() {
        assertNull(RecordedRowRules.of(false, TranscribeState.DONE, true, true, 1_000))
    }

    @Test fun theRowStatesOfARecordedNote() {
        // Writing it out: nothing to press yet
        val writing = RecordedRowRules.of(true, TranscribeState.PENDING, false, true, 12_000)!!
        assertEquals("Voice note, 0:12 · Writing it out…", writing.statusLine)
        assertFalse(writing.showListen); assertFalse(writing.showTryAgain); assertFalse(writing.showRemove); assertFalse(writing.showLooksWrong)
        // Not written out yet · Listen
        val waiting = RecordedRowRules.of(true, TranscribeState.RETRY, false, true, 12_000)!!
        assertTrue(waiting.showListen); assertFalse(waiting.showTryAgain); assertFalse(waiting.showRemove)
        val noModel = RecordedRowRules.of(true, TranscribeState.PENDING, false, false, 12_000)!!
        assertTrue(noModel.showListen)
        // I couldn't write this one out · Listen · Try again
        val gaveUp = RecordedRowRules.of(true, TranscribeState.GAVE_UP, false, true, 12_000)!!
        assertEquals("Voice note, 0:12 · I couldn't write this one out", gaveUp.statusLine)
        assertTrue(gaveUp.showListen); assertTrue(gaveUp.showTryAgain); assertFalse(gaveUp.showRemove)
        // No words heard · Listen · Remove
        val none = RecordedRowRules.of(true, TranscribeState.DONE, false, true, 12_000)!!
        assertEquals("Voice note, 0:12 · No words heard", none.statusLine)
        assertTrue(none.showListen); assertTrue(none.showRemove); assertFalse(none.showTryAgain); assertFalse(none.showLooksWrong)
        // A note with words: its words are its row; Listen and Looks wrong follow
        val words = RecordedRowRules.of(true, TranscribeState.DONE, true, true, 12_000)!!
        assertNull(words.statusLine)
        assertTrue(words.showListen); assertTrue(words.showLooksWrong); assertFalse(words.showRemove); assertFalse(words.showTryAgain)
    }
}
