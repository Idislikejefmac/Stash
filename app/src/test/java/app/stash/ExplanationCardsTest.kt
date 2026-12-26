package app.stash

import app.stash.domain.FilingWords
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import app.stash.data.Capabilities
import app.stash.data.CapabilityGate
import app.stash.data.MemoryFirstUseStore
import app.stash.data.MemoryOutboundCounter
import app.stash.data.PermissionCheck
import app.stash.data.PrefsOutboundCounter
import app.stash.domain.CardLive
import app.stash.domain.CardState
import app.stash.domain.Capability
import app.stash.domain.ExplanationTexts
import app.stash.domain.FirstUse
import app.stash.domain.LeavesMyPhone
import app.stash.domain.Outbound
import app.stash.domain.OutboundRefused
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.OutBody
import app.stash.model.hosted.Providers
import app.stash.ui.explain.LeavesMyPhoneContent
import app.stash.ui.explain.leavesModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Card 23: the cards cannot be missing or blank, the screen is drawn from the register, and it cannot lie. */
@RunWith(RobolectricTestRunner::class)
class ExplanationCardsTest {
    @get:Rule val compose = createComposeRule()

    private val utc: ZoneId = ZoneOffset.UTC
    private val nov24 = 1_795_521_600_000L // 2026-11-24 12:00 UTC
    private fun live(recording: Boolean = false, firstTask: Boolean = false) = CardLive(
        provider = "Anthropic", termsLink = "https://example.invalid/terms", recordingRoute = recording,
        recordingsCount = 3, recordingsBytes = 1_500_000, modelMegabytes = 141, lockScreenFirstTask = firstTask,
    )

    // ------------------------------------------------------------------ every capability and kind has its text

    @Test fun everyCapabilityHasACardWithFiveNonEmptyLinesInEveryLiveState() {
        val states = listOf(CardLive(), live(), live(recording = true, firstTask = true), live().copy(recordingsCount = null, modelMegabytes = null))
        for (c in Capability.entries) for (l in states) {
            val t = ExplanationTexts.of(c, l)
            for ((name, v) in listOf("title" to t.title, "youGet" to t.youGet, "sends" to t.sends, "ifOff" to t.ifOff, "costs" to t.costs)) {
                assertTrue("$c $name is blank", v.isNotBlank())
            }
            assertFalse("$c has an unfilled slot", (t.lines.map { it.second } + t.title).any { '<' in it && '>' in it })
            assertEquals(listOf("What you get", "What it sends", "If it's off", "What it costs"), t.lines.map { it.first })
        }
        assertEquals("one title per capability", Capability.entries.size, Capability.entries.map { ExplanationTexts.of(it).title }.toSet().size)
    }

    @Test fun everyOutboundKindHasARowDescription() {
        for (k in Outbound.entries) {
            val r = ExplanationTexts.row(k)
            assertTrue(k.name, r.title.isNotBlank() && r.sent.isNotBlank())
            assertTrue(ExplanationTexts.destination(k, "Anthropic").isNotBlank())
        }
    }

    /** "Adding an enum value without text fails": the text is an exhaustive `when` with no `else`, so it does not compile. */
    @Test fun theTextsAreExhaustiveWhensWithNoElse() {
        val src = File("src/main/java/app/stash/domain/ExplanationTexts.kt").readText()
        val of = src.substringAfter("fun of(c: Capability").substringBefore("private fun recordings")
        val row = src.substringAfter("fun row(kind: Outbound)").substringBefore("fun destination")
        assertFalse("else in ExplanationTexts.of", Regex("\\belse\\s*->").containsMatchIn(of))
        assertFalse("else in ExplanationTexts.row", Regex("\\belse\\s*->").containsMatchIn(row))
        for (c in Capability.entries) assertTrue(c.name, "Capability.${c.name} ->" in of)
        for (k in Outbound.entries) assertTrue(k.name, "Outbound.${k.name} ->" in row)
    }

    @Test fun nothingLeavesAndNothingAreSaidInFullNeverBlank() {
        val t = ExplanationTexts.of(Capability.CAMERA)
        assertEquals("Nothing leaves your phone.", t.sends)
        assertTrue(ExplanationTexts.of(Capability.PICTURE_TEXT).costs.contains("Nothing in money"))
    }

    @Test fun voiceNotesSayWhoWritesTheWordsOutAndThatAeroplaneModeIsNotYetChecked() {
        val quick = ExplanationTexts.of(Capability.VOICE_CAPTURE, live(recording = false)).sends
        val rec = ExplanationTexts.of(Capability.VOICE_CAPTURE, live(recording = true)).sends
        assertTrue(quick.contains("the phone's own speech recogniser and the sound is not kept"))
        assertTrue(rec.contains("recorded and turned into words by Stash itself"))
        assertTrue(rec.endsWith("We have not yet confirmed this on your phone model."))
    }

    @Test fun keepTheRecordingFillsItsFiguresAndLeavesOutWhatIsUnknown() {
        val full = ExplanationTexts.of(Capability.VOICE_RECORDING, live()).costs
        assertTrue(full, full.startsWith("About 90 KB of storage a minute of speech, kept until you delete the note or the recording; so far 3 recordings, "))
        assertTrue(full.contains("The speech model, 141 MB on the phone."))
        val bare = ExplanationTexts.of(Capability.VOICE_RECORDING, live().copy(recordingsCount = null, modelMegabytes = null)).costs
        assertFalse(bare.contains("so far") || bare.contains("speech model"))
    }

    @Test fun theRemindersLineFollowsTheLockScreenSetting() {
        assertTrue(ExplanationTexts.of(Capability.REMINDERS, live()).sends.endsWith("shows a count, not your words."))
        assertTrue(ExplanationTexts.of(Capability.REMINDERS, live(firstTask = true)).sends.contains("and your first task"))
    }

    /** Card 42 (D95 to D98): what a question sends, on the card, in the register and beside the key in Settings. */
    @Test fun theHostedCardSaysWhatAQuestionSendsAndNeverPrivate() {
        val t = ExplanationTexts.of(Capability.HOSTED_MODEL, live())
        for (said in listOf("the question, today's date, your notes of the last 30 days, your open to-dos", "each with its date", "deletes them within 30 days",
            "health and money", "or anything marked Private", "Anthropic, under that company's terms (https://example.invalid/terms)")) assertTrue(said, t.sends.contains(said))
        assertFalse("filing is built: the card must not say notes are not sorted", t.youGet.contains("does not sort"))
        assertTrue(t.costs.contains("$" + app.stash.domain.SpendGuard.LIMIT_CENTS / 100))
        for (s in listOf(ExplanationTexts.row(Outbound.ANSWER_QUESTION).sent, ExplanationTexts.HOSTED_SETTINGS, Outbound.ANSWER_QUESTION.sends)) {
            assertTrue(s, s.contains("last 30 days") && s.contains("open to-dos"))
        }
        // Dates of notes are sent now (D97), so nothing may promise that they are not.
        assertFalse(app.stash.domain.LeavesMyPhone.NEVER_SENT.rest.contains("date"))
        assertFalse(ExplanationTexts.HOSTED_SETTINGS.contains("or dates"))
    }

    @Test fun featureCodeHereNamesNeitherTheEngineNorTheNetwork() {
        val files = listOf("domain/ExplanationTexts.kt", "domain/LeavesMyPhone.kt", "domain/FirstUse.kt", "ui/explain/ExplanationCard.kt", "ui/explain/LeavesMyPhoneScreen.kt")
            .map { File("src/main/java/app/stash/$it") }
        for (f in files) {
            val t = f.readText()
            for (bad in listOf("moonshine", "sherpa")) assertFalse("${f.name}: $bad", t.contains(bad, ignoreCase = true))
            for (bad in listOf("java.net.", "HttpURLConnection", "URL(", "android.util.Log", "println(")) assertFalse("${f.name}: $bad", t.contains(bad))
        }
    }

    // ------------------------------------------------------------------ card 49: filing

    @Test fun theFilingCardAndRowSayWhatIsSentInTheApprovedWords() {
        val t = ExplanationTexts.of(Capability.MODEL_FILING, live())
        assertEquals("Let the model sort new notes", t.title)
        assertEquals(t.title, Capability.MODEL_FILING.plainName)
        val sent = "The words of each new note, the day you made it, your word list, and up to ten of your earlier notes that look related " +
            "(your words and their dates). An earlier note goes the same way only when you ask for earlier notes to be sorted, with up to " +
            "three notes from the three hours before it. Never a Private note, never audio, pictures or your location. Numbers of six or " +
            "more digits are blanked first."
        assertEquals(sent, ExplanationTexts.row(Outbound.EXTRACT_NOTE).sent)
        assertEquals(sent, Outbound.EXTRACT_NOTE.sends)
        assertTrue(t.sends, t.sends.startsWith(sent))
        val kept = "It deletes them within 30 days, or keeps them for up to 2 years if it flags them as breaking its rules."
        assertTrue(t.sends, t.sends.endsWith(kept))
        assertTrue(ExplanationTexts.of(Capability.HOSTED_MODEL, live()).sends.contains(kept))
        assertTrue(t.costs, t.costs.startsWith("About a fifteenth of a cent a note") && "$" + app.stash.domain.SpendGuard.LIMIT_CENTS / 100 + " monthly" in t.costs)
        assertEquals("Sorting a note", ExplanationTexts.row(Outbound.EXTRACT_NOTE).title)
        assertEquals("Anthropic", ExplanationTexts.destination(Outbound.EXTRACT_NOTE, "Anthropic"))
        assertFalse(Capability.MODEL_FILING.defaultOn)
    }

    @Test fun theFilingStateLineSaysWhyNothingIsSent() {
        fun line(on: Boolean = true, model: Boolean = true, key: Boolean = true, limit: Boolean = false, n: Int = 14) =
            FilingWords.stateLine(on, model, key, limit, n)
        assertEquals("Off.", line(on = false, model = false, key = false, limit = true))
        assertEquals("On, but the model switch is off, so nothing is sent.", line(model = false, key = false))
        assertEquals("On, but there is no key, so nothing is sent.", line(key = false, limit = true))
        assertEquals("This month's limit is reached. New notes are sorted by the phone until next month.", line(limit = true))
        assertEquals("On. 14 notes sorted this month.", line())
        assertEquals("On. 1 note sorted this month.", line(n = 1))
        assertEquals("On. 0 notes sorted this month.", line(n = 0))
    }

    @Test fun theWaitingLineGivesTheReasonAndZeroDrawsNothing() {
        assertNull(FilingWords.waiting(0, FilingWords.Why.NO_NETWORK))
        assertNull(FilingWords.waiting(-1, FilingWords.Why.LIMIT))
        assertEquals("3 notes are waiting for the model (no network).", FilingWords.waiting(3, FilingWords.why(false, false, listOf("HTTP_401"))))
        assertEquals("3 notes are waiting for the model (this month's limit is reached).", FilingWords.waiting(3, FilingWords.why(true, false, emptyList())))
        for (e in listOf("HTTP_401", "HTTP_403", "BAD_KEY")) {
            assertEquals("3 notes are waiting for the model (the key was refused).", FilingWords.waiting(3, FilingWords.why(false, true, listOf(e))))
        }
        for (errors in listOf(emptyList(), listOf("HTTP_500"), listOf("TIMEOUT"), listOf("HTTP_429"))) {
            assertEquals(FilingWords.Why.LATER, FilingWords.why(false, true, errors))
        }
    }

    @Test fun theFilingRowNeedsBothSwitchesAndAKey() {
        fun row(model: Boolean, key: Boolean): LeavesMyPhone.Row {
            val switches = MemorySwitches().also { it.setSwitch(Capability.MODEL_FILING, true); it.setSwitch(Capability.HOSTED_MODEL, model) }
            return leavesModel(Capabilities(switches, PermissionCheck { true }), MemoryOutboundCounter(), Providers.ANTHROPIC, nov24, utc, keyAdded = key)
                .rows.first { it.kind == Outbound.EXTRACT_NOTE }
        }
        assertTrue(row(model = true, key = true).on)
        assertEquals(FilingWords.MODEL_OFF, row(model = false, key = true).state)
        assertFalse(row(model = false, key = true).on)
        assertEquals(LeavesMyPhone.NO_KEY_STATE, row(model = true, key = false).state)
    }

    // ------------------------------------------------------------------ the header and "Turn everything off"

    @Test fun withTheSwitchOnButNoKeyNothingIsSaidToLeave() {
        val switches = MemorySwitches()
        LeavesMyPhone.sendingCapabilities.forEach { switches.setSwitch(it, true) }
        switches.setSwitch(Capability.PICTURE_TEXT, false)
        val caps = Capabilities(switches, PermissionCheck { true })
        val noKey = leavesModel(caps, MemoryOutboundCounter(), Providers.ANTHROPIC, nov24, utc, keyAdded = false)
        assertEquals("Nothing leaves your phone.", noKey.header.bold)
        assertTrue(noKey.rows.none { it.on })
        assertTrue(noKey.rows.all { it.state == LeavesMyPhone.NO_KEY_STATE })
        val withKey = leavesModel(caps, MemoryOutboundCounter(), Providers.ANTHROPIC, nov24, utc, keyAdded = true)
        assertTrue(withKey.rows.all { it.on })
    }

    @Test fun withEverySendingCapabilityOffTheHeaderSaysNothingLeavesAndThePosterRefusesEveryKind() {
        val switches = MemorySwitches()
        LeavesMyPhone.sendingCapabilities.forEach { switches.setSwitch(it, false) }
        switches.setSwitch(Capability.PICTURE_TEXT, false)
        val caps = Capabilities(switches, PermissionCheck { true })
        val model = leavesModel(caps, MemoryOutboundCounter(), Providers.ANTHROPIC, nov24, utc)
        assertEquals("Nothing leaves your phone.", model.header.bold)
        assertEquals("Every option that sends anything is off.", model.header.rest)
        assertTrue(model.rows.none { it.on })
        assertTrue(model.rows.all { it.state == "Off" })
        var connected = false
        val counter = MemoryOutboundCounter()
        val poster = GatedPoster(CapabilityGate(caps, counter, FakeClock()), HttpPoster { connected = true; HttpReply(200, "x") })
        for (k in Outbound.entries) {
            try {
                poster.post(k, "https://example.invalid", emptyMap(), OutBody("{}", emptyList()))
                fail("$k should be refused")
            } catch (e: OutboundRefused) {
                assertEquals(k, e.kind)
            }
            assertNull(counter.stats(k))
        }
        assertFalse(connected)
    }

    @Test fun theHeaderRule() {
        assertEquals("Nothing leaves your phone.", LeavesMyPhone.header(0, readerOn = false).bold)
        assertEquals("Nothing you chose to send leaves your phone.", LeavesMyPhone.header(0, readerOn = true).bold)
        assertEquals("1 thing can leave your phone.", LeavesMyPhone.header(1, readerOn = true).bold)
        assertEquals("2 things can leave your phone.", LeavesMyPhone.header(2, readerOn = false).bold)
        assertEquals("They are listed first.", LeavesMyPhone.header(2, readerOn = false).rest)
    }

    @Test fun turnEverythingOffSetsEachSendingCapabilityOffAndNothingElse() {
        val switches = MemorySwitches(default = true)
        LeavesMyPhone.turnEverythingOff { c, on -> switches.setSwitch(c, on) }
        for (c in Capability.entries) assertEquals(c.name, c !in LeavesMyPhone.sendingCapabilities, switches.isSwitchOn(c))
        assertEquals(Outbound.entries.map { it.capability }.toSet(), LeavesMyPhone.sendingCapabilities)
        assertTrue(Capability.HOSTED_MODEL in LeavesMyPhone.sendingCapabilities)
        // Card 19 (watches) is not built: there is no watch worker to cancel yet.
    }

    @Test fun rowsThatAreOnComeFirstAndSayTheirCounts() {
        val stats = mapOf(Outbound.ANSWER_QUESTION to app.stash.domain.OutboundStats("2026-11", 6, nov24 - 3 * 86_400_000L))
        val rows = LeavesMyPhone.rows({ true }, { stats[it] }, "Anthropic", nov24, utc)
        assertEquals("On · 0 this month", rows.first { it.kind == Outbound.EXTRACT_NOTE }.state)
        assertEquals("On · 6 this month · last 21 Nov", rows.first { it.kind == Outbound.ANSWER_QUESTION }.state)
        assertTrue(rows.all { it.goesTo == "Anthropic" })
        val old = app.stash.domain.OutboundStats("2026-10", 9, nov24 - 40 * 86_400_000L)
        assertEquals("a count from last month is not this month's", "On · 0 this month · last 15 Oct", LeavesMyPhone.state(true, old, nov24, utc))
    }

    // ------------------------------------------------------------------ the provider facts

    @Test fun theProviderLineAndItsAge() {
        val p = Providers.ANTHROPIC
        assertEquals(
            "Anthropic: claude-haiku-5-5. Says it does not train on what you send and keeps it for up to 30 days. " +
                "If it flags a request as breaking its usage rules, it can keep it for up to 2 years. Checked 11 Nov 2026.",
            p.line(),
        )
        assertFalse(p.needsRecheck(LocalDate.of(2027, 11, 11)))
        assertTrue(p.needsRecheck(LocalDate.of(2027, 11, 12)))
        assertEquals("Check Anthropic's current terms", p.recheckLine())
    }

    // ------------------------------------------------------------------ first use and the state line

    @Test fun notNowIsRememberedForAMonthAndTurnOnForGood() {
        val s = MemoryFirstUseStore()
        val c = Capability.CAMERA
        assertTrue(FirstUse.shouldShow(s.turnedOnAt(c), s.notNowAt(c), nov24))
        s.notNow(c, nov24)
        assertFalse(FirstUse.shouldShow(s.turnedOnAt(c), s.notNowAt(c), nov24 + 29L * 86_400_000L))
        assertTrue(FirstUse.shouldShow(s.turnedOnAt(c), s.notNowAt(c), nov24 + 30L * 86_400_000L))
        s.turnedOn(c, nov24 + 31L * 86_400_000L)
        assertFalse(FirstUse.shouldShow(s.turnedOnAt(c), s.notNowAt(c), nov24 + 400L * 86_400_000L))
    }

    @Test fun theStateLineSaysWhenAPermissionWasRefused() {
        val cam = "android.permission.CAMERA"
        assertEquals("On", CardState.line(true, true, cam, true, false))
        assertEquals("Off", CardState.line(false, false, cam, false, false))
        assertEquals("The Camera permission was not allowed, so this stays off.", CardState.line(false, false, cam, false, true))
        assertEquals("Not working yet: the Microphone permission is not allowed.", CardState.line(true, false, "android.permission.RECORD_AUDIO", false, false))
    }

    // ------------------------------------------------------------------ the screen (Robolectric)

    @Test fun theScreenRendersCountsFromASeededOutboundCountAndAnOldCheckShowsTheRecheckLine() {
        val ctx = TestSupport.context
        val counter = PrefsOutboundCounter(ctx) { utc }
        val nineFourteen = java.time.ZonedDateTime.of(2026, 11, 24, 9, 14, 0, 0, utc).toInstant().toEpochMilli()
        repeat(3) { counter.record(Outbound.EXTRACT_NOTE, nineFourteen) }
        val caps = Capabilities(MemorySwitches().also { it.setSwitch(Capability.MODEL_FILING, true) }, PermissionCheck { true })
        val oldFacts = Providers.ANTHROPIC.copy(checkedOn = LocalDate.of(2025, 1, 1))
        val model = leavesModel(caps, counter, oldFacts, nineFourteen + 60_000, utc)
        compose.setContent { androidx.compose.material3.MaterialTheme { LeavesMyPhoneContent(model, {}, {}) } }
        compose.onNodeWithTag("leaves-header").assertTextContains("2 things can leave your phone.", substring = true)
        compose.onNodeWithTag("row-state-EXTRACT_NOTE", useUnmergedTree = true).assertTextEquals("On · 3 this month · last today 9:14")
        compose.onNodeWithTag("row-state-ANSWER_QUESTION", useUnmergedTree = true).assertTextEquals("On · 0 this month")
        compose.onNodeWithTag("leaves-my-phone").performScrollToNode(hasTestTag("provider-recheck"))
        compose.onNodeWithTag("provider-recheck").assertTextEquals("Check Anthropic's current terms")
        // The picture reader is on by default, so its paragraph is there.
        compose.onNodeWithTag("leaves-my-phone").performScrollToNode(hasTestTag("reader-paragraph"))
        // A row opens its card.
        compose.onNodeWithTag("leaves-my-phone").performScrollToNode(hasTestTag("row-EXTRACT_NOTE"))
        compose.onNodeWithTag("row-EXTRACT_NOTE").performClick()
        compose.onNodeWithText("Let the model sort new notes", useUnmergedTree = true).assertExists()
    }

    @Test fun aFreshCheckShowsNoRecheckLineAndHostedOffShowsTheRowOff() {
        val switches = MemorySwitches().also { it.setSwitch(Capability.HOSTED_MODEL, false); it.setSwitch(Capability.MODEL_FILING, false) }
        val model = leavesModel(Capabilities(switches, PermissionCheck { true }), MemoryOutboundCounter(), Providers.ANTHROPIC, nov24, utc)
        assertNull(model.recheckLine)
        assertTrue(model.rows.all { it.state == "Off" })
        assertEquals("Nothing you chose to send leaves your phone.", model.header.bold)
    }
}
