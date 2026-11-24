package app.stash

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.stash.data.Capabilities
import app.stash.data.MemoryOutboundCounter
import app.stash.data.PermissionCheck
import app.stash.domain.CardLive
import app.stash.domain.Capability
import app.stash.domain.ExplanationTexts
import app.stash.domain.LeavesMyPhone
import app.stash.domain.Outbound
import app.stash.domain.RecordingCard
import app.stash.model.hosted.Providers
import app.stash.ui.CapabilityRow
import app.stash.ui.VoiceRecordingCard
import app.stash.ui.explain.leavesModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 26k: "Keep the recording" as an explanation card, its state line and variants, and what leaves the phone. */
@RunWith(RobolectricTestRunner::class)
class RecordingExplanationTest {
    @get:Rule val compose = createComposeRule()

    private val nov24 = 1_795_521_600_000L // 2026-11-24 12:00 UTC

    /** 214 recordings, 34 MB, Moonshine base added and ready. */
    private val withModel = CardLive(
        recordingRoute = true, recordingKbPerMinute = 90, recordingsCount = 214, recordingsBytes = 34L * 1_048_576,
        modelMegabytes = 141, modelName = "Moonshine base", modelReady = true,
    )
    private val noModel = withModel.copy(recordingRoute = false, modelMegabytes = null, modelName = null, modelReady = false)

    @Test fun everyCapabilityIncludingKeepTheRecordingHasFiveNonEmptyLinesInEveryVariant() {
        val variants = listOf(
            CardLive(), withModel, noModel,
            withModel.copy(lockedMicBlocked = true), withModel.copy(lockedMicBlocked = true, lockedAskUnlock = true),
            withModel.copy(writtenOutOnlyOpenOrCharging = true),
        )
        for (c in Capability.entries) for (l in variants) {
            val t = ExplanationTexts.of(c, l)
            assertEquals(4, t.lines.size)
            assertTrue("$c title", t.title.isNotBlank())
            for ((label, line) in t.lines) assertTrue("$c $label", line.isNotBlank())
        }
        assertEquals("Keep the recording", ExplanationTexts.of(Capability.VOICE_RECORDING).title)
    }

    @Test fun noOutboundKindWasAddedByCards26aTo26j() {
        assertEquals(listOf(Outbound.EXTRACT_NOTE, Outbound.ANSWER_QUESTION), Outbound.entries.toList())
        assertTrue(Outbound.entries.none { it.capability == Capability.VOICE_RECORDING || it.capability == Capability.VOICE_CAPTURE })
        assertFalse(Capability.VOICE_RECORDING in LeavesMyPhone.sendingCapabilities)
    }

    @Test fun theThreeStateLines() {
        assertEquals("On · 214 recordings, 34 MB · Moonshine base", RecordingCard.stateLine(true, true, false, withModel))
        assertEquals(
            "On, but no speech model is added: voice notes are written down by the phone and nothing is recorded",
            RecordingCard.stateLine(true, true, false, noModel),
        )
        assertEquals("Off", RecordingCard.stateLine(false, true, false, withModel))
        assertEquals("Off", RecordingCard.stateLine(false, true, false, noModel))
    }

    @Test fun theStateLineWithSmallOrUnknownFiguresAndThePermission() {
        assertEquals("On · 1 recording, less than 1 MB · Moonshine base", RecordingCard.stateLine(true, true, false, withModel.copy(recordingsCount = 1, recordingsBytes = 90_000)))
        assertEquals("On · no recordings yet · Moonshine base", RecordingCard.stateLine(true, true, false, withModel.copy(recordingsCount = 0, recordingsBytes = 0)))
        assertEquals("On · Moonshine base", RecordingCard.stateLine(true, true, false, withModel.copy(recordingsCount = null)))
        assertEquals("Not working yet: the Microphone permission is not allowed.", RecordingCard.stateLine(true, false, false, withModel))
        assertEquals("The Microphone permission was not allowed, so this stays off.", RecordingCard.stateLine(false, false, true, withModel))
    }

    @Test fun withEverySendingCapabilityOffTheHeaderSaysNothingLeavesWithRecordingOnAndAModel() {
        val switches = MemorySwitches()
        LeavesMyPhone.sendingCapabilities.forEach { switches.setSwitch(it, false) }
        switches.setSwitch(Capability.PICTURE_TEXT, false)
        switches.setSwitch(Capability.VOICE_RECORDING, true)
        switches.setSwitch(Capability.VOICE_CAPTURE, true)
        val caps = Capabilities(switches, PermissionCheck { true })
        assertTrue(caps.isOn(Capability.VOICE_RECORDING))
        val model = leavesModel(caps, MemoryOutboundCounter(), Providers.ANTHROPIC, nov24, ZoneOffset.UTC)
        assertEquals("Nothing leaves your phone.", model.header.bold)
        assertTrue(model.rows.none { it.on })
        // The card that says so, with the model installed.
        assertTrue(ExplanationTexts.of(Capability.VOICE_RECORDING, withModel).sends.startsWith("Nothing leaves your phone."))
    }

    @Test fun theNeverSentParagraphNamesRecordings() {
        assertTrue(LeavesMyPhone.NEVER_SENT.rest.startsWith("your voice and any recording of it · "))
    }

    @Test fun theCostsLineHasItsFiguresAndTheVariantsOnlyWhenTrue() {
        val plain = ExplanationTexts.of(Capability.VOICE_RECORDING, withModel).costs
        assertTrue(plain, plain.startsWith("About 90 KB of storage a minute of speech, kept until you delete the note or the recording; so far 214 recordings, 34 MB."))
        assertTrue(plain.contains("The speech model, 141 MB on the phone."))
        assertFalse(plain.contains("locked"))

        val locked = ExplanationTexts.of(Capability.VOICE_RECORDING, withModel.copy(lockedMicBlocked = true)).costs
        assertTrue(locked.contains(RecordingCard.LOCKED_NOT_RECORDED))
        assertTrue(locked.contains("From a locked phone, a note is written down by the phone as you speak and is not recorded. Unlock first to keep a recording."))
        val ask = ExplanationTexts.of(Capability.VOICE_RECORDING, withModel.copy(lockedMicBlocked = true, lockedAskUnlock = true)).costs
        assertTrue(ask.contains(RecordingCard.LOCKED_ASK_UNLOCK))
        assertFalse(ask.contains(RecordingCard.LOCKED_NOT_RECORDED))

        val later = ExplanationTexts.of(Capability.VOICE_RECORDING, withModel.copy(writtenOutOnlyOpenOrCharging = true)).costs
        assertTrue(later.contains("A note recorded while the phone is locked is sometimes not written out until you next open Stash or charge the phone."))
        // No note is recorded while locked when the locked microphone is blocked, so that sentence is not added then.
        val both = ExplanationTexts.of(Capability.VOICE_RECORDING, withModel.copy(writtenOutOnlyOpenOrCharging = true, lockedMicBlocked = true)).costs
        assertFalse(both.contains(RecordingCard.WRITTEN_OUT_LATER))
        // Whatever the variant, the last two sentences stay.
        for (c in listOf(plain, locked, ask, later, both)) assertTrue(c.endsWith("Whoever is nearby hears a recording if you play it aloud."))
    }

    @Test fun theVoiceNotesCardSaysWhoWritesTheWordsOut() {
        assertTrue(ExplanationTexts.of(Capability.VOICE_CAPTURE, withModel).sends.contains("see \"Keep the recording\""))
        assertTrue(ExplanationTexts.of(Capability.VOICE_CAPTURE, noModel).sends.contains("the sound is not kept"))
    }

    @Test fun theCardIsShownBeforeTheFirstRecordingOnly() {
        assertTrue(RecordingCard.askBeforeRecording(wouldRecord = true, firstUseDue = true, alreadyRecorded = false))
        assertFalse("a quick note records nothing", RecordingCard.askBeforeRecording(false, true, false))
        assertFalse("Turn on, or Not now within the month", RecordingCard.askBeforeRecording(true, false, false))
        assertFalse("a recording was made already", RecordingCard.askBeforeRecording(true, true, true))
    }

    @Test fun theSizeAMinuteIsRoundedAsSettingsRoundsIt() {
        assertEquals(90, CardLive.kbPerMinute(91_000))
        assertEquals(180, CardLive.kbPerMinute(180_000))
        assertEquals(260, CardLive.kbPerMinute(257_000))
    }

    @Test fun theSettingsCardDrawsTheStateLineAndTheFiveParts() {
        val row = CapabilityRow(Capability.VOICE_RECORDING, switchOn = true, permissionGranted = true, on = true)
        compose.setContent {
            androidx.compose.material3.MaterialTheme { VoiceRecordingCard(row, withModel, refusedJustNow = false, onSwitch = {}, onAllow = {}) }
        }
        compose.onNodeWithTag("state-Keep the recording", useUnmergedTree = true).assertTextEquals("On · 214 recordings, 34 MB · Moonshine base")
        for (label in listOf("What you get", "What it sends", "If it's off", "What it costs")) {
            compose.onNodeWithText(label, useUnmergedTree = true).assertExists()
        }
    }
}
