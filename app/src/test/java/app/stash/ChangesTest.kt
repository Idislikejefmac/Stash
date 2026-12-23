package app.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.stash.capture.DirectSink
import app.stash.capture.Inbound
import app.stash.capture.InboundSink
import app.stash.data.CaptureEntity
import app.stash.data.CaptureSource
import app.stash.data.Confidence
import app.stash.data.LinkKind
import app.stash.data.LinkState
import app.stash.data.RecordEntity
import app.stash.data.RevisionKind
import app.stash.data.StashDatabase
import app.stash.data.Store
import app.stash.data.TaskEntity
import app.stash.data.TaskState
import app.stash.domain.Change
import app.stash.domain.ChangeSections
import app.stash.domain.ChangesWords
import app.stash.domain.CloseSetting
import app.stash.domain.ExtractedLink
import app.stash.domain.ExtractedRecord
import app.stash.domain.ExtractionJson
import app.stash.domain.LinkDecision
import app.stash.domain.LinkRules
import app.stash.domain.LinkTarget
import app.stash.domain.RecordKind
import app.stash.domain.SendableText
import app.stash.model.ExtractResult
import app.stash.model.Extractor
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.MemoryForceList
import app.stash.pipeline.TaskHook
import app.stash.ui.ChangeActions
import app.stash.ui.ChangesContent
import app.stash.ui.ChangesRow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 47: the rules for links, alone. */
class LinkRulesTest {
    private fun task(state: TaskState, by: String? = null) = TaskEntity("old", state = state, closedByRecordId = by, lastActiveAt = 1, createdAt = 1, updatedAt = 1)
    private fun decide(kind: LinkKind, task: TaskEntity? = null, sure: Confidence = Confidence.HIGH, pinned: Boolean = false, away: Boolean = false, supersedes: String? = null) =
        LinkRules.decide(kind, "new", sure, supersedes, LinkTarget("old", away, pinned, task))

    @Test fun finishes() {
        assertEquals(LinkDecision.APPLY, decide(LinkKind.FINISHES, task(TaskState.DONE, by = "new")))
        assertEquals(LinkDecision.STORE, decide(LinkKind.FINISHES, task(TaskState.DONE, by = "another")))
        assertEquals(LinkDecision.STORE, decide(LinkKind.FINISHES, task(TaskState.DROPPED)))
        assertEquals(LinkDecision.ASK, decide(LinkKind.FINISHES, task(TaskState.OPEN)))
        assertEquals(LinkDecision.ASK, decide(LinkKind.FINISHES, task(TaskState.SNOOZED)))
        assertEquals("not a to-do", LinkDecision.STORE, decide(LinkKind.FINISHES))
    }

    @Test fun corrects() {
        assertEquals(LinkDecision.APPLY, decide(LinkKind.CORRECTS))
        assertEquals("a to-do already done", LinkDecision.APPLY, decide(LinkKind.CORRECTS, task(TaskState.DONE)))
        assertEquals(LinkDecision.ASK, decide(LinkKind.CORRECTS, sure = Confidence.MEDIUM))
        assertEquals(LinkDecision.ASK, decide(LinkKind.CORRECTS, sure = Confidence.LOW))
        assertEquals(LinkDecision.ASK, decide(LinkKind.CORRECTS, pinned = true))
        assertEquals(LinkDecision.ASK, decide(LinkKind.CORRECTS, task(TaskState.OPEN)))
        assertEquals(LinkDecision.ASK, decide(LinkKind.CORRECTS, task(TaskState.SNOOZED)))
        assertEquals("the projector did it", LinkDecision.APPLY, decide(LinkKind.CORRECTS, pinned = true, supersedes = "old"))
        assertEquals("it replaces another", LinkDecision.STORE, decide(LinkKind.CORRECTS, supersedes = "third"))
    }

    @Test fun addsToIsOnlyStoredAndATargetOutOfReachClearsEveryKind() {
        assertEquals(LinkDecision.STORE, decide(LinkKind.ADDS_TO))
        for (k in LinkKind.entries) assertEquals(LinkDecision.CLEAR, decide(k, away = true))
    }

    @Test fun theRowIsAbsentAtZero() {
        assertNull(ChangesWords.row(0, 0))
        assertEquals("Stash changed 1 thing", ChangesWords.row(1, 0))
        assertEquals("Stash changed 2 things", ChangesWords.row(2, 0))
        assertEquals("Stash has 1 question", ChangesWords.row(0, 1))
        assertEquals("Stash changed 2 things and has 1 question", ChangesWords.row(2, 1))
    }
}

/** Card 47 through the real pipeline and database with a pretend filer, and its screen. Every note here is invented. */
@RunWith(RobolectricTestRunner::class)
class ChangesTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: StashDatabase
    private lateinit var repo: app.stash.data.Repository
    private val clock = FakeClock(1_794_398_400_000L) // 11 November 2026
    private val force = MemoryForceList()
    private var setting = CloseSetting.WHEN_SURE

    /** What the pretend filer says about a note, given the label of the earlier item it is offered first. */
    private var filed: (String, String?) -> ExtractedRecord = { text, _ -> ExtractedRecord(RecordKind.REFERENCE, text, text, sure = Confidence.HIGH) }
    private val filer = object : Extractor {
        override val name = "fake-filer"
        override suspend fun extract(text: SendableText): ExtractResult {
            val r = listOf(filed(text.value, text.context.related.firstOrNull()?.label))
            return ExtractResult.Ok(r, ExtractionJson.serialise(r))
        }
    }

    private fun pipeline() = ExtractionPipeline(
        store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { filer }, hostedOn = { true }, hasKey = { true },
        networkAvailable = { true }, force = force, clock = clock, zone = { ZoneOffset.UTC },
        hooks = { listOf(TaskHook({ Store.Ready(db) }, { setting }, clock, zone = { ZoneOffset.UTC }), FilingHook({ Store.Ready(db) }, clock, zone = { ZoneOffset.UTC })) },
    )

    @Before fun setUp() {
        db = TestSupport.memoryDb()
        repo = TestSupport.repo(db, clock)
    }

    @After fun tearDown() = db.close()

    private suspend fun say(text: String, kind: RecordKind, link: LinkKind? = null, sure: Confidence = Confidence.HIGH, title: String = text): RecordEntity {
        filed = { t, label -> ExtractedRecord(kind, title, t, sure = sure, link = if (link != null && label != null) ExtractedLink(link, label) else null) }
        clock.advance(60_000)
        val saved = DirectSink(repo.captures, { emptyList() }).accept(Inbound.Capture.now(text, text, CaptureSource.VOICE, false, null, "test", clock, "UTC"))
        pipeline().runPass()
        return db.records().forCapture((saved as InboundSink.Result.Saved).capture.id).single()
    }

    private suspend fun readAgain(captureId: String) {
        repo.captures.requestReread(captureId)
        force.add(captureId)
        pipeline().runPass()
    }

    private suspend fun rec(r: RecordEntity) = db.records().get(r.id)!!
    private suspend fun state(r: RecordEntity) = db.tasks().get(r.id)!!.state
    private suspend fun list() = repo.changes.changes(includeSensitive = false)
    private suspend fun revision(kind: RevisionKind, from: RecordEntity, to: RecordEntity) =
        db.revisions().forCapture(from.captureId).single { it.what == kind }.also { assertEquals(to.id, it.recordId); assertEquals(from.id, it.newValue) }

    private suspend fun todo() = say("Change the furnace filters", RecordKind.TASK)
    private suspend fun did(sure: Confidence = Confidence.HIGH) = say("I did the furnace filters", RecordKind.EVENT, LinkKind.FINISHES, sure)

    // ---------------------------------------------------------------- finishing

    @Test fun aSureFinishClosesIsListedAndUndoReopensForGood() = runBlocking {
        val task = todo()
        val done = did()
        assertEquals(TaskState.DONE, state(task))
        val c = list().single()
        assertEquals(LinkState.APPLIED, c.state); assertEquals(task.id, c.target.id); assertEquals(done.id, c.record.id)
        revision(RevisionKind.LINK_APPLIED, done, task)
        assertTrue(rec(task).pinned && rec(done).pinned)

        assertTrue(repo.changes.undo(done.id))
        assertFalse("only once", repo.changes.undo(done.id))
        assertEquals(TaskState.OPEN, state(task))
        assertEquals(LinkState.UNDONE, list().single().state)
        revision(RevisionKind.LINK_UNDONE, done, task)

        readAgain(done.captureId)
        assertEquals(TaskState.OPEN, state(task))
        // Even when the filer words the item differently, so that it is stored again.
        filed = { t, label -> ExtractedRecord(RecordKind.EVENT, "Filters are finished", t, sure = Confidence.HIGH, link = ExtractedLink(LinkKind.FINISHES, label!!)) }
        readAgain(done.captureId)
        assertEquals(2, db.records().forCapture(done.captureId).size)
        assertEquals(TaskState.OPEN, state(task))
        assertEquals(listOf(LinkState.UNDONE), list().map { it.state })
        assertTrue(repo.consistency.run().isEmpty())
    }

    @Test fun anAppliedLinkSurvivesReadingTheOlderNoteAgain() = runBlocking {
        val task = todo()
        val done = did()
        filed = { t, _ -> ExtractedRecord(RecordKind.TASK, "Something else entirely", t) }
        readAgain(task.captureId)
        assertEquals(task.id, rec(done).linkRecordId)
        assertEquals(LinkState.APPLIED, list().single().state)
    }

    @Test fun anUnsureFinishAsksAndYesOrNoSettlesIt() = runBlocking {
        for (yes in listOf(true, false)) {
            val task = say("Change the furnace filters number $yes", RecordKind.TASK)
            val done = say("I did the furnace filters number $yes", RecordKind.EVENT, LinkKind.FINISHES, Confidence.MEDIUM)
            assertEquals(task.id, rec(done).linkRecordId)
            assertEquals(TaskState.OPEN, state(task))
            assertEquals(LinkState.ASKED, list().first().state)
            assertEquals("DID_THIS_FINISH:" + task.id, rec(done).attention)
            assertFalse(rec(task).pinned)

            assertTrue(if (yes) repo.changes.yes(done.id) else repo.changes.no(done.id))
            assertEquals(if (yes) TaskState.DONE else TaskState.OPEN, state(task))
            assertEquals(if (yes) LinkState.APPLIED else LinkState.DECLINED, list().first().state)
            assertNull(rec(done).attention)
            assertTrue(rec(task).pinned && rec(done).pinned)
            revision(RevisionKind.LINK_ANSWERED, done, task)
        }
    }

    @Test fun aQuestionFollowsTheOlderNoteWhenItIsReadAgain() = runBlocking {
        val task = todo()
        val done = did(Confidence.MEDIUM)
        filed = { t, _ -> ExtractedRecord(RecordKind.TASK, t, t) }
        readAgain(task.captureId)
        val again = db.records().forCapture(task.captureId).single()
        assertFalse(again.id == task.id)
        assertEquals(LinkState.ASKED, list().single().state)
        assertEquals("DID_THIS_FINISH:" + again.id, rec(done).attention)
        assertTrue(repo.changes.yes(done.id))
        assertEquals(TaskState.DONE, state(again))
        assertEquals("", db.revisions().forCapture(done.captureId).filter { it.what == RevisionKind.LINK_DROPPED }.joinToString())
    }

    @Test fun aQuestionWhoseOlderItemIsGoneIsTakenOffWithARevision() = runBlocking {
        val task = todo()
        val done = did(Confidence.MEDIUM)
        filed = { t, _ -> ExtractedRecord(RecordKind.IDEA, "A new reading", t) }
        readAgain(task.captureId)
        assertTrue(list().isEmpty())
        assertNull(rec(done).linkKind); assertNull(rec(done).attention); assertNull(rec(done).claimsToCloseRecordId)
        assertEquals("FINISHES:ASKED", db.revisions().forCapture(done.captureId).single { it.what == RevisionKind.LINK_DROPPED }.oldValue)
    }

    @Test fun whatHeSettlesOnTheToHandleTabIsNotAskedOrListedAsDone() = runBlocking {
        val task = todo()
        did()
        repo.tasks.reopen(task.id)
        assertEquals(LinkState.UNDONE, list().single().state)

        val other = say("Rake the leaves by the shed", RecordKind.TASK)
        val raked = say("I raked the leaves by the shed", RecordKind.EVENT, LinkKind.FINISHES, Confidence.LOW)
        assertEquals(LinkState.ASKED, list().first().state)
        repo.tasks.markDone(other.id)
        assertEquals(1, list().size)
        assertFalse(repo.changes.yes(raked.id))
    }

    @Test fun theOwnersSettingAlwaysAskHolds() = runBlocking {
        setting = CloseSetting.ALWAYS_ASK
        val task = todo()
        did()
        assertEquals(TaskState.OPEN, state(task))
        assertEquals(LinkState.ASKED, list().single().state)
    }

    // ---------------------------------------------------------------- correcting

    @Test fun aSureCorrectionMakesTheOlderOneHistoryAndUndoBringsItBack() = runBlocking {
        val old = say("The gate code sticker is blue", RecordKind.REFERENCE)
        val new = say("The gate code sticker is green", RecordKind.REFERENCE, LinkKind.CORRECTS)
        assertEquals(old.id, rec(new).supersedesRecordId)
        assertTrue(repo.ask.notes(includeSensitive = false).single { it.recordId == old.id }.superseded)
        assertEquals("Replaced: The gate code sticker is blue", ChangesWords.line(list().single()))
        assertEquals("Because you said: “The gate code sticker is green” (11 Nov)", ChangesWords.quote(list().single(), clock.now(), ZoneOffset.UTC))
        revision(RevisionKind.LINK_APPLIED, new, old)
        assertEquals(mapOf(new.id to listOf("Corrects: The gate code sticker is blue")), repo.changes.linesOnNote(new.captureId, false))
        assertEquals(mapOf(old.id to listOf("Corrected by a later note")), repo.changes.linesOnNote(old.captureId, false))

        assertTrue(repo.changes.undo(new.id))
        assertNull(rec(new).supersedesRecordId)
        assertFalse(repo.ask.notes(includeSensitive = false).single { it.recordId == old.id }.superseded)
        assertTrue(repo.changes.linesOnNote(new.captureId, false).isEmpty())
        assertTrue(repo.changes.linesOnNote(old.captureId, false).isEmpty())
    }

    @Test fun correctingAnOpenToDoOnlyAsksAndYesCanBeUndone() = runBlocking {
        val old = say("Call the vet on Thursday about the cat", RecordKind.TASK)
        val new = say("Call the vet on Friday about the kitten", RecordKind.TASK, LinkKind.CORRECTS)
        assertEquals(TaskState.OPEN, state(old)); assertEquals(TaskState.OPEN, state(new))
        assertNull(rec(new).supersedesRecordId)
        assertEquals("Does this replace “Call the vet on Thursday about the cat”?", ChangesWords.line(list().single()))
        assertTrue(repo.changes.yes(new.id))
        assertEquals(TaskState.DROPPED, state(old)); assertEquals(TaskState.OPEN, state(new))
        assertEquals(old.id, rec(new).supersedesRecordId)
        assertTrue(repo.changes.undo(new.id))
        assertEquals(TaskState.OPEN, state(old))
        assertNull(rec(new).supersedesRecordId)
    }

    @Test fun aCorrectedToDoThatWasFoldedIsNotLostByEitherAnswer() = runBlocking {
        for (yes in listOf(true, false)) {
            val old = say("Ring the vet at 3 on $yes", RecordKind.TASK, title = "Ring the vet $yes")
            val new = say("No, ring the vet at 4 on $yes", RecordKind.TASK, LinkKind.CORRECTS, title = "Ring the vet $yes")
            assertEquals("card 05 folded it", TaskState.DROPPED, state(new))
            assertEquals(LinkState.ASKED, list().first().state)
            if (yes) repo.changes.yes(new.id) else repo.changes.no(new.id)
            assertEquals(TaskState.OPEN, state(new))
            assertEquals(if (yes) TaskState.DROPPED else TaskState.OPEN, state(old))
            assertNull(rec(new).attention)
        }
    }

    @Test fun okAndClearKeepTheChange() = runBlocking {
        val task = todo()
        val done = did()
        assertEquals(1, repo.changes.keep(listOf(done.id)))
        assertEquals(TaskState.DONE, state(task))
        assertEquals(LinkState.KEPT, list().single().state)
        revision(RevisionKind.LINK_KEPT, done, task)
        assertFalse(repo.changes.undo(done.id))
    }

    @Test fun addingToANoteIsShownOnBothAndListedNowhere() = runBlocking {
        val old = say("An idea for a kite with a long tail", RecordKind.IDEA)
        val new = say("The kite could have a red tail", RecordKind.IDEA, LinkKind.ADDS_TO)
        assertTrue(list().isEmpty())
        assertEquals(listOf("Adds to: An idea for a kite with a long tail"), repo.changes.linesOnNote(new.captureId, false)[new.id])
        assertEquals(listOf("Added to by a later note"), repo.changes.linesOnNote(old.captureId, false)[old.id])
    }

    // ---------------------------------------------------------------- Private, the bin

    @Test fun aPrivateNoteOnEitherSideIsNeitherListedNorShown() = runBlocking {
        val task = todo()
        val done = did()
        for (id in listOf(task.captureId, done.captureId)) {
            repo.captures.setSensitive(id, true)
            assertTrue(list().isEmpty())
            assertTrue(repo.changes.linesOnNote(done.captureId, false).isEmpty())
            assertEquals(1, repo.changes.changes(includeSensitive = true).size)
            repo.captures.setSensitive(id, false)
        }
        assertEquals(1, list().size)
        repo.captures.softDelete(task.captureId)
        assertTrue(list().isEmpty())
        assertFalse(repo.changes.undo(done.id))
    }

    @Test fun aTargetThatBecamePrivateOrWentToTheBinTakesTheLinkOff() = runBlocking {
        for (private in listOf(true, false)) {
            val thing = if (private) "shed key" else "bike pump"
            val old = say("The $thing is on a hook", RecordKind.REFERENCE)
            val new = say("The $thing is on a shelf", RecordKind.REFERENCE, LinkKind.CORRECTS, Confidence.LOW)
            assertEquals(old.id, rec(new).linkRecordId)
            db.records().update(rec(new).copy(linkState = null)) // as if the hook had yet to run
            if (private) repo.captures.setSensitive(old.captureId, true) else repo.captures.softDelete(old.captureId)
            FilingHook({ Store.Ready(db) }, clock).afterProjection(new.captureId, listOf(new.id))
            assertNull(rec(new).linkKind); assertNull(rec(new).linkRecordId); assertNull(rec(new).linkState)
            assertNull(rec(new).supersedesRecordId)
        }
    }

    // ---------------------------------------------------------------- the screen

    private val tapped = mutableListOf<String>()
    private val actions = object : ChangeActions {
        override fun undo(c: Change) { tapped += "undo" }
        override fun ok(c: Change) { tapped += "ok" }
        override fun yes(c: Change) { tapped += "yes" }
        override fun no(c: Change) { tapped += "no" }
        override fun clear(all: List<Change>) { tapped += "clear ${all.size}" }
        override fun open(c: Change) { tapped += "open" }
        override fun close() { tapped += "close" }
    }

    private fun change(id: String, kind: LinkKind, state: LinkState, daysAgo: Long = 0): Change {
        val at = clock.now() - daysAgo * 86_400_000
        fun r(rid: String, title: String) = RecordEntity(rid, "c-$rid", "x", 0, RecordKind.EVENT, title, "words of $rid", linkKind = kind, linkState = state, createdAt = at, updatedAt = at)
        fun c(rid: String) = CaptureEntity("c-$rid", at, at, rawText = "w", text = "w")
        return Change(kind, state, r(id, "new $id"), c(id), r("old-$id", "older $id"), c("old-$id"))
    }

    @Test fun theThreeSectionsAndTheirButtons() {
        val all = listOf(
            change("a", LinkKind.FINISHES, LinkState.APPLIED), change("q", LinkKind.CORRECTS, LinkState.ASKED),
            change("k", LinkKind.CORRECTS, LinkState.KEPT), change("u", LinkKind.FINISHES, LinkState.UNDONE),
            change("n", LinkKind.FINISHES, LinkState.DECLINED), change("x", LinkKind.FINISHES, LinkState.KEPT, daysAgo = 31),
        )
        compose.setContent { MaterialTheme { ChangesContent(ChangeSections.build(all, clock.now()), "Put back.", clock.now(), ZoneOffset.UTC, actions) } }
        val shown = listOf("Does this replace “older q”?", "Marked done: older a", "Earlier", "Replaced: older k", "Put back: older u", "Not finished: older n")
        val tops = shown.map { compose.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Put back.").assertExists()
        compose.onNodeWithText("Marked done: older x").assertDoesNotExist()
        for (b in listOf("Yes, replace it", "No, keep both", "Undo", "OK", "Clear the list", "Close")) {
            assertEquals(b, 1, compose.onAllNodesWithText(b).fetchSemanticsNodes().size)
            compose.onNodeWithText(b).performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        }
        compose.onNodeWithText("Because you said: “words of a” (11 Nov)").performScrollTo().assert(hasClickAction()).performClick()
        assertEquals(listOf("yes", "no", "undo", "ok", "clear 1", "close", "open"), tapped)
    }

    @Test fun anEmptyListSaysSoAndTheRowIsNotDrawn() {
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { ChangesRow(ChangeSections()) {}; ChangesContent(ChangeSections(), null, clock.now(), ZoneOffset.UTC, actions) } } }
        compose.onNodeWithTag("changesRow").assertDoesNotExist()
        compose.onNodeWithText("Nothing has been changed.").assertExists()
        compose.onNodeWithText("Clear the list").assertDoesNotExist()
    }

    @Test fun theRowCountsAndOpens() {
        val s = ChangeSections.build(listOf(change("a", LinkKind.FINISHES, LinkState.APPLIED), change("q", LinkKind.CORRECTS, LinkState.ASKED)), clock.now())
        compose.setContent { MaterialTheme { ChangesRow(s) { tapped += "row" } } }
        compose.onNodeWithText("Stash changed 1 thing and has 1 question").performClick()
        assertEquals(listOf("row"), tapped)
    }
}
