package app.stash.pipeline

import app.stash.data.CaptureEntity
import app.stash.data.CaptureRepository
import app.stash.data.Clock
import app.stash.data.ExtractState
import app.stash.data.ExtractionEntity
import app.stash.data.ExtractionRunner
import app.stash.data.RecordRepository
import app.stash.data.Repository
import app.stash.data.RetryPolicy
import app.stash.data.SearchIndex
import app.stash.data.StashDatabase
import app.stash.data.Store
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.ExtractionChecks
import app.stash.domain.FilingWords
import app.stash.domain.Sensitivity
import app.stash.model.ExtractResult
import app.stash.model.Extractor
import app.stash.model.FilerScript
import app.stash.model.LocalExtractor
import app.stash.model.PictureOnlyExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.stash.domain.TaskLifetimes
import java.time.ZoneId

/** A later card's work that follows a stored extraction (card 05's task closer, 07's outlier check, 17's trip builder). */
fun interface AfterProjection {
    suspend fun afterProjection(captureId: String, recordIds: List<String>)

    /** The same, for a note the owner asked to have sorted long after he made it (card 50). */
    suspend fun afterEarlier(captureId: String, recordIds: List<String>) = afterProjection(captureId, recordIds)
}

/** Card 50: the notes made before filing was turned on that may be sent after all, because the owner asked. */
interface EarlierQueue {
    fun isQueued(captureId: String): Boolean

    /** Whether a note older than the switch may go: it is queued, or it is one the model sorted before. */
    suspend fun asked(captureId: String): Boolean

    /** True once for a note that was queued when he stopped the sorting. */
    fun takeStopped(captureId: String): Boolean

    /** The note is settled, whatever came of it. */
    fun leave(captureId: String)

    /** Forgets notes that no longer wait, such as one stored just before the process ended. */
    suspend fun tidy()
}

object NoEarlierNotes : EarlierQueue {
    override fun isQueued(captureId: String) = false
    override suspend fun asked(captureId: String) = false
    override fun takeStopped(captureId: String) = false
    override fun leave(captureId: String) = Unit
    override suspend fun tidy() = Unit
}

/** Captures the owner asked to have read again even though some of their records are pinned. */
interface ForceList {
    fun add(captureId: String)

    /** True once, if the capture was asked for. */
    fun take(captureId: String): Boolean
}

class MemoryForceList : ForceList {
    private val ids = mutableSetOf<String>()

    @Synchronized override fun add(captureId: String) { ids += captureId }

    @Synchronized override fun take(captureId: String): Boolean = ids.remove(captureId)
}

/** What one pass over the waiting captures found, so the worker can decide what to schedule next. */
data class PassResult(
    val storeAvailable: Boolean = true,
    val processed: Int = 0,
    /** Shortest wait until a capture that failed is due again, or null. */
    val nextDelayMs: Long? = null,
    /** A capture is waiting for a network. */
    val needsNetwork: Boolean = false,
    /** A capture is waiting for the monthly spending limit to lift (card 46). Nothing is scheduled for it. */
    val waitingForLimit: Boolean = false,
    /**
     * Run again now: earlier notes are left over from this pass ([ExtractionPipeline.MAX_REQUESTS], card 50), or a
     * note's words changed while they were read (card 66).
     */
    val moreWaiting: Boolean = false,
)

/**
 * The background half of capture (docs/cards/13 section B). One pass reads every capture that is PENDING or due for
 * a retry, oldest first. Plain Kotlin over [ExtractionRunner], so it is tested without WorkManager.
 *
 * - Rules always run; they are the floor and the only thing a Private capture ever meets.
 * - A hosted extractor runs too, only if the capture is not Private ([Sensitivity.sendable]), the hosted capability
 *   is on, an extractor is registered, a key exists and there is a network.
 * - The database is reached only through [store]; "not available" ends the pass so the worker can ask to be retried.
 */
class ExtractionPipeline(
    private val store: () -> Store,
    private val rules: LocalExtractor,
    private val hostedExtractor: () -> Extractor?,
    private val hostedOn: () -> Boolean,
    private val hasKey: () -> Boolean,
    private val networkAvailable: () -> Boolean,
    private val hooks: () -> List<AfterProjection> = { emptyList() },
    private val force: ForceList = MemoryForceList(),
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** False at the monthly spending limit: a note is then treated as it is with no network (card 46). */
    private val canSpend: () -> Boolean = { true },
    /**
     * Only a note made at or after this may go to the model (card 49): turning filing on never sends an earlier note,
     * even one read again, unless [earlier] says that he asked. Null: nothing may go.
     */
    private val sendFrom: () -> Long? = { Long.MIN_VALUE },
    private val earlier: EarlierQueue = NoEarlierNotes,
    /** One pass at a time in the process: the worker runs under two work names, and both would send the same note. */
    private val lock: Mutex = PROCESS_LOCK,
    private val lifetimes: () -> TaskLifetimes = { TaskLifetimes() },
) {
    /** One note's turn. [earlier]: it is read as card 50 says. [current]: the extraction whose records it has now. */
    private class Turn(val c: CaptureEntity, val forced: Boolean, val earlier: Boolean, val current: ExtractionEntity?) {
        val sameWords = current?.textHash == Repository.sha256(c.text)
        val byModel = FilerScript.isFiler(current?.extractor)
    }

    /** What became of this pass's requests to the model. */
    private class Requests {
        var made = 0
        private var failedInARow = 0
        private var refused = false

        fun ended(failure: ExtractResult.Failed?) {
            if (failure?.retryable != true) { failedInARow = 0; return }
            failedInARow++
            if (FilingWords.keyRefused(failure.reason)) refused = true
        }

        /** The service is not answering, or the key was refused: earlier notes, which can wait, are not tried one after another. */
        val hopeless get() = refused || failedInARow >= MAX_FAILED_IN_A_ROW
    }

    suspend fun runPass(): PassResult = lock.withLock { pass() }

    private suspend fun pass(): PassResult {
        val db = (store() as? Store.Ready)?.db ?: run {
            Dbg.event(DbgComponent.WORKER, DbgCode.STORE_UNAVAILABLE)
            return PassResult(storeAvailable = false)
        }
        val index = SearchIndex(db)
        val captures = CaptureRepository(db, index, clock)
        val runner = ExtractionRunner(db, RecordRepository(db, index, clock), clock, { hostedExtractor() != null && hostedOn() }, lifetimes, zone)

        var processed = 0
        var nextDelay: Long? = null
        var needsNetwork = false
        var waitingForLimit = false
        var moreWaiting = false
        var heldBack = false
        val requests = Requests()
        earlier.tidy()
        fun atLimit() = hostedExtractor() != null && hostedOn() && !canSpend()
        fun later(ms: Long) { nextDelay = nextDelay?.let { minOf(it, ms) } ?: ms }

        val online = networkAvailable()
        for (seen in captures.toRead()) {
            // The list is as old as the pass: since then he may have stopped the sorting, or changed or binned the note.
            val c = captures.get(seen.id)?.takeIf { it.deletedAt == null && it.waits() } ?: continue
            val forced = force.take(c.id)
            val stopped = earlier.takeStopped(c.id)
            val queued = earlier.isQueued(c.id)
            val from = sendFrom()
            val turn = Turn(c, forced, queued || (from != null && c.createdAt < from && earlier.asked(c.id)), captures.currentExtraction(c.id))
            // Card 50: he stopped the sorting before this one's turn. It is as well sorted as it was.
            if (stopped && !queued && !forced && turn.sameWords) {
                captures.markDone(c.id)
                Dbg.event(DbgComponent.EXTRACT, DbgCode.SKIPPED, refId = c.id)
                continue
            }
            if (!forced && c.extractState == ExtractState.RETRY) {
                // Already filed by the rules; reading it again before the limit lifts would change nothing.
                if (atLimit()) { waitingForLimit = true; continue }
                if (c.extractAttempts == 0) {
                    // Only worth waiting for while the model may still read it; otherwise the rules settle it now.
                    if (!online && hostedOn()) { needsNetwork = true; continue }
                } else {
                    val wait = c.updatedAt + RetryPolicy.backoffMs(c.extractAttempts) - clock.now()
                    if (wait > 0) { later(wait); continue }
                }
            }
            // Nothing new to learn: the owner has acted on this capture and its words are the ones already read.
            if (!forced && captures.hasPinnedRecord(c.id) && turn.sameWords) {
                captures.markDone(c.id)
                earlier.leave(c.id)
                Dbg.event(DbgComponent.EXTRACT, DbgCode.SKIPPED, refId = c.id)
                continue
            }
            if (queued && !c.sensitive && from != null && hostedExtractor() != null && hostedOn() && hasKey()) {
                // It is sorted already, so while it cannot be sent there is nothing to do for it.
                if (turn.current != null && atLimit()) { waitingForLimit = true; continue }
                if (turn.current != null && !online) { needsNetwork = true; continue }
                // No [moreWaiting]: that would run again at once. The notes that failed set the time, or else this does.
                if (requests.hopeless) { heldBack = true; continue }
                if (requests.made >= MAX_REQUESTS) { moreWaiting = true; continue }
            }
            val outcome = readOne(db, runner, turn, online, requests)
            val (state, attempts) = when (outcome) {
                is ExtractionRunner.Outcome.Stored -> outcome.state to outcome.attempts
                is ExtractionRunner.Outcome.Kept -> outcome.state to outcome.attempts
                else -> null to 0
            }
            if (outcome === ExtractionRunner.Outcome.WordsChanged) moreWaiting = true
            if (state != null) processed++
            if (state == ExtractState.RETRY) {
                if (atLimit()) waitingForLimit = true
                else if (attempts == 0) needsNetwork = true else later(RetryPolicy.backoffMs(attempts))
            }
            if (outcome is ExtractionRunner.Outcome.Stored) runHooks(c.id, outcome.recordIds, turn.earlier)
            val now = captures.get(c.id)
            // The reply could not be stored: the note waits, so say when it is due.
            if (outcome is ExtractionRunner.Outcome.Failed && now?.extractState == ExtractState.RETRY) later(RetryPolicy.backoffMs(now.extractAttempts))
            if (queued && now?.waits() != true) earlier.leave(c.id)
        }
        if (heldBack && nextDelay == null) later(HELD_BACK_MS)
        if (nextDelay != null || needsNetwork) Dbg.event(DbgComponent.WORKER, DbgCode.RESCHEDULED, n1 = nextDelay ?: 0L, n2 = if (needsNetwork) 1 else 0)
        return PassResult(true, processed, nextDelay, needsNetwork, waitingForLimit, moreWaiting)
    }

    private fun CaptureEntity.waits() = extractState == ExtractState.PENDING || extractState == ExtractState.RETRY

    /**
     * Card 50 item 12: whether the records a note has are kept when the model gives none. [tried]: the note went, or
     * waits to go. A note he asked to have sorted again keeps whatever sorting it has; any other keeps the model's, but
     * not when he asked for a reading ("Read it again", a corrected word) that only the phone can do. Records that quote
     * words the note no longer holds are never kept.
     */
    private suspend fun keeps(db: StashDatabase, t: Turn, tried: Boolean): Boolean = when {
        t.current == null -> false
        t.earlier || (tried && t.byModel) ->
            t.sameWords || db.records().forCapture(t.c.id).all { it.pinned || ExtractionChecks.quoteInText(it.quote, t.c.text) }
        else -> t.byModel && !t.forced && t.sameWords
    }

    private suspend fun readOne(db: StashDatabase, runner: ExtractionRunner, turn: Turn, online: Boolean, requests: Requests): ExtractionRunner.Outcome {
        val c = turn.c
        val started = clock.now()
        Dbg.event(DbgComponent.EXTRACT, DbgCode.STARTED, n1 = c.extractAttempts, refId = c.id)
        var tokens: Pair<Int?, Int?>? = null
        val outcome = runner.readWith(c.id, fallbackName = rules.name, earlier = turn.earlier) { capture, ctx ->
            // Card 16f: a note that is only a picture is filed by the small local extractor; no rules, no model. The
            // picture's words never enter any other extraction.
            if (capture.text.isBlank()) {
                val pictures = db.attachments().pictureInfoForCapture(capture.id)
                if (pictures.isNotEmpty()) {
                    return@readWith ExtractionRunner.Produced(PictureOnlyExtractor.name, PictureOnlyExtractor.extract(pictures.first().ocrText))
                }
            }
            val local = rules.extract(capture.text, ctx)
            // Card 31: the note and its context, with every long number blanked. Null for a Private note.
            val sendable = Sensitivity.sendable(capture, ctx)
            val hosted = hostedExtractor()
            // Card 50: the switch is on, and this note is one that is to be sorted (he may have stopped the earlier ones).
            suspend fun switchedOnFor(note: CaptureEntity): Boolean {
                val from = sendFrom()
                return hostedOn() && from != null && (note.createdAt >= from || earlier.asked(note.id))
            }
            if (local !is ExtractResult.Ok) return@readWith ExtractionRunner.Produced(rules.name, local)
            suspend fun byRules() = ExtractionRunner.Produced(rules.name, local, keep = keeps(db, turn, tried = false))
            // Asked again here: he may have stopped the sorting since this note's turn began.
            if (sendable == null || hosted == null || !switchedOnFor(capture)) {
                return@readWith byRules()
            }
            // A hosted read is possible. Without a key nothing more can be done; without a network, wait for one.
            if (!hasKey()) return@readWith byRules()
            if (!online || !canSpend()) return@readWith ExtractionRunner.Produced(rules.name, local, waitingForNetwork = true, keep = keeps(db, turn, tried = true))
            requests.made++
            val remote = try {
                hosted.extract(sendable) {
                    // Card 65: before the same words go a second time, the note as it is now must pass what it passed,
                    // and what would go with it now (word list, related items, day) must be what went: an earlier
                    // note made Private or binned meanwhile is not sent again as a related item.
                    val now = runner.lookAgain(capture.id, turn.earlier)
                    val fresh = now?.let { Sensitivity.sendable(it.first, it.second) }
                    now != null && fresh != null && now.first.text == capture.text && fresh.value == sendable.value &&
                        fresh.context.words == sendable.context.words && fresh.context.related == sendable.context.related &&
                        fresh.context.noteDay == sendable.context.noteDay && switchedOnFor(now.first) && hasKey()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ExtractResult.Failed(e.javaClass.simpleName, retryable = true)
            }
            requests.ended(remote as? ExtractResult.Failed)
            when (remote) {
                is ExtractResult.Ok -> {
                    tokens = remote.tokensIn to remote.tokensOut
                    // The model saw blanked words: its quotes are checked against those, then the numbers go back in.
                    ExtractionRunner.Produced(hosted.name, remote, sent = sendable, rules = local)
                }
                is ExtractResult.Failed ->
                    ExtractionRunner.Produced(rules.name, local, hostedFailure = remote, hostedName = hosted.name, keep = keeps(db, turn, tried = true))
            }
        }
        val ms = clock.now() - started
        when (outcome) {
            is ExtractionRunner.Outcome.Stored -> {
                Dbg.event(DbgComponent.EXTRACT, DbgCode.OK, n1 = tokens?.first, n2 = tokens?.second, refId = c.id, ms = ms)
                Dbg.event(DbgComponent.PROJECT, DbgCode.WRITTEN, n1 = outcome.records, refId = c.id)
                if (outcome.state == ExtractState.GAVE_UP) Dbg.event(DbgComponent.EXTRACT, DbgCode.GAVE_UP, n1 = outcome.attempts, refId = c.id)
            }
            is ExtractionRunner.Outcome.Kept -> {
                Dbg.event(DbgComponent.EXTRACT, DbgCode.SKIPPED, refId = c.id, ms = ms)
                if (outcome.state == ExtractState.GAVE_UP) Dbg.event(DbgComponent.EXTRACT, DbgCode.GAVE_UP, n1 = outcome.attempts, refId = c.id)
            }
            is ExtractionRunner.Outcome.Failed ->
                Dbg.event(DbgComponent.EXTRACT, DbgCode.FAILED, n1 = if (outcome.retryable) 1 else 0, refId = c.id, ms = ms)
            ExtractionRunner.Outcome.WordsChanged ->
                Dbg.event(DbgComponent.EXTRACT, DbgCode.WORDS_CHANGED, n1 = tokens?.first, n2 = tokens?.second, refId = c.id, ms = ms)
            ExtractionRunner.Outcome.NoSuchCapture -> Unit
        }
        return outcome
    }

    private suspend fun runHooks(captureId: String, recordIds: List<String>, earlier: Boolean) {
        for (hook in hooks()) {
            try {
                if (earlier) hook.afterEarlier(captureId, recordIds) else hook.afterProjection(captureId, recordIds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The records are already written; the hook's failure is an event, nothing more.
                Dbg.event(DbgComponent.HOOK, DbgCode.THREW, refId = captureId)
            }
        }
    }

    companion object {
        /** Card 50 item 5: with this many requests made in one pass, earlier notes wait for the next one. A new note never does. */
        const val MAX_REQUESTS = 25

        /** After so many failed tries one after another, no more earlier notes are tried in the pass. */
        const val MAX_FAILED_IN_A_ROW = 3
        private const val HELD_BACK_MS = 3_600_000L

        private val PROCESS_LOCK = Mutex()
    }
}
