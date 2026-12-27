package app.stash.data

import androidx.room.withTransaction
import app.stash.domain.Attention
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.EXTRACTION_SCHEMA_VERSION
import app.stash.domain.ExtractionChecks
import app.stash.domain.CheckedRecord
import app.stash.ask.Lookups
import app.stash.domain.BlankedRecords
import app.stash.domain.NudgePlan
import app.stash.domain.PrivateNames
import app.stash.domain.RelatedCandidate
import app.stash.domain.RelatedPicker
import app.stash.domain.ItemRecordRef
import app.stash.domain.ProjectionContext
import app.stash.domain.Projector
import app.stash.domain.RecordsFromPictures
import app.stash.domain.TaskLifetimes
import app.stash.domain.TaskRules
import app.stash.model.ExtractContext
import app.stash.model.ExtractResult
import app.stash.model.KnownSubject
import app.stash.model.LocalExtractor
import app.stash.model.OpenTaskRef
import app.stash.model.RelatedItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** When to try a capture again after a hosted model could not be reached (card 13). Pure. */
object RetryPolicy {
    /** After the 1st, 2nd, 3rd, 4th and 5th failed attempt: 1 minute, 10 minutes, 1 hour, 6 hours, 24 hours. */
    val BACK_OFF_MS = listOf(60_000L, 600_000L, 3_600_000L, 21_600_000L, 86_400_000L)

    /** The sixth failure gives up: the first try and five retries. */
    val MAX_FAILURES = BACK_OFF_MS.size + 1

    fun backoffMs(failures: Int): Long = BACK_OFF_MS[(failures - 1).coerceIn(0, BACK_OFF_MS.size - 1)]

    fun stateAfterFailure(failures: Int): ExtractState = if (failures >= MAX_FAILURES) ExtractState.GAVE_UP else ExtractState.RETRY
}

/**
 * Reads one capture with an extractor and stores what came out, safely (docs/cards/03). Nothing here is called
 * from the save path yet: the pipeline that decides when to run it is card 13. The promises it keeps:
 *
 * - the capture is never touched except its `extract_state` and `photo_hint`; its words stay as saved;
 * - every write (new subjects and metrics, the replaced records, pins, returned loans) is one transaction, so a
 *   failure leaves the old records exactly as they were;
 * - a failed run is recorded as a FAILED extraction and the capture goes to RETRY (then GAVE_UP), with no words in
 *   the error;
 * - a reading of words the capture no longer has is not stored, so the correction's PENDING stands (card 66);
 * - pinned records are never removed by a re-read ([RecordRepository.replaceRecordsFor]);
 * - dates are resolved against the day the capture was made, so reading it again later gives the same answer.
 */
class ExtractionRunner(
    private val db: StashDatabase,
    private val records: RecordRepository,
    private val clock: Clock = Clock.System,
    /**
     * Whether a hosted extractor may read now. Only then are the earlier items that go with a note looked for; when not,
     * the context says to keep the note back, so that one which was not checked is never sent.
     */
    private val hostedMayRead: () -> Boolean = { false },
    /** How long a to-do lives: one first found in an earlier note may be over already. */
    private val lifetimes: () -> TaskLifetimes = { TaskLifetimes() },
    private val defaultZone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    sealed interface Outcome {
        data class Stored(
            val records: Int,
            val extractionId: String,
            val recordIds: List<String> = emptyList(),
            /** The state the capture is in now: DONE, RETRY (a model could not be reached) or GAVE_UP. */
            val state: ExtractState = ExtractState.DONE,
            val attempts: Int = 0,
        ) : Outcome

        /** Nothing was stored: the records the capture had still stand (card 50 item 12). [state] as in [Stored]. */
        data class Kept(val state: ExtractState, val attempts: Int) : Outcome
        data class Failed(val reason: String, val retryable: Boolean) : Outcome
        /** Card 66: the words changed while they were being read. Nothing was stored; the capture waits as it was left. */
        data object WordsChanged : Outcome
        data object NoSuchCapture : Outcome
    }

    /** Run an offline extractor. Private captures may use it: it sends nothing anywhere. */
    suspend fun runLocal(captureId: String, extractor: LocalExtractor): Outcome =
        run(captureId, extractor.name) { capture, ctx -> extractor.extract(capture.text, ctx) }

    /**
     * Run any extractor through [produce] (card 04 passes a hosted one, after `Sensitivity.sendable`). [produce] gets
     * the capture and the context; it may throw, which counts as a retryable failure.
     */
    suspend fun run(
        captureId: String,
        extractorName: String,
        produce: suspend (CaptureEntity, ExtractContext) -> ExtractResult,
    ): Outcome = readWith(captureId) { capture, ctx -> Produced(extractorName, produce(capture, ctx)) }

    /**
     * What the pipeline (card 13) hands back: which extractor's records are stored, and why the capture may need
     * another look later. [hostedFailure]: a hosted model was tried and failed, so the rules' records are stored and
     * the capture goes to RETRY (or GAVE_UP, or DONE if the failure cannot be retried). [waitingForNetwork]: a key
     * exists but there is no network, so the rules' records are stored and the capture goes to RETRY without counting
     * an attempt.
     */
    data class Produced(
        val extractorName: String,
        val result: ExtractResult,
        val hostedFailure: ExtractResult.Failed? = null,
        val hostedName: String? = null,
        val waitingForNetwork: Boolean = false,
        /** Card 31: what a hosted model was sent (blanked); its records are checked against it and restored. */
        val sent: app.stash.domain.SendableText? = null,
        /** Card 31: the rules' own result for the same note, kept for any record that needed a blanked number. */
        val rules: ExtractResult.Ok? = null,
        /**
         * Card 50 item 12: the model gave nothing, and what the capture already has is better than [result]. Its records
         * stay exactly as they are; only its state and the failed try, if there was one, are written.
         */
        val keep: Boolean = false,
    )

    /**
     * Like [run], but [produce] chooses the extractor name and may report a hosted failure. It may throw. [earlier]: a note
     * the owner asked to have sorted long after he made it (card 50). It is offered only what he said in the hours before
     * it, it closes and corrects nothing, and a to-do first found in it is quiet unless its date is still to come.
     */
    suspend fun readWith(
        captureId: String,
        fallbackName: String = "unknown",
        earlier: Boolean = false,
        produce: suspend (CaptureEntity, ExtractContext) -> Produced,
    ): Outcome {
        val capture = db.captures().get(captureId)?.takeIf { it.deletedAt == null } ?: return Outcome.NoSuchCapture
        val (context, openTaskIds, relatedIds) = buildContext(capture, earlier)
        var extractorName = fallbackName
        return try {
            val produced = produce(capture, context)
            extractorName = produced.extractorName
            if (produced.keep) return keep(capture, produced)
            when (val result = produced.result) {
                is ExtractResult.Failed -> fail(capture, extractorName, result.reason, result.retryable)
                is ExtractResult.Ok -> try {
                    store(capture, extractorName, result, context, openTaskIds, relatedIds, produced, earlier)
                } catch (e: Exception) {
                    fail(capture, extractorName, "store_" + e.javaClass.simpleName, retryable = true)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(capture, extractorName, e.javaClass.simpleName, retryable = true)
        }
    }

    /** Card 65: the note and its context as they are now; null when it is gone or binned. */
    suspend fun lookAgain(captureId: String, earlier: Boolean): Pair<CaptureEntity, ExtractContext>? {
        val capture = db.captures().get(captureId)?.takeIf { it.deletedAt == null } ?: return null
        return capture to buildContext(capture, earlier).extract
    }

    private suspend fun store(
        capture: CaptureEntity,
        extractorName: String,
        ok: ExtractResult.Ok,
        context: ExtractContext,
        openTaskIds: Map<String, String>,
        relatedIds: Map<String, String>,
        produced: Produced? = null,
        earlier: Boolean = false,
    ): Outcome {
        val found = if (earlier) ok.records.map { it.copy(closes = null, link = it.link?.takeIf { l -> l.kind == LinkKind.ADDS_TO }) } else ok.records
        // Card 16f: a picture-only note's record quotes the picture's words, not his text, so the "quote is in his
        // text" check cannot apply to it (there is no text of his). Every other extractor is checked as before.
        val sent = produced?.sent
        val checked = if (RecordsFromPictures.isPictureText(extractorName)) {
            found.map { CheckedRecord(it, null) }
        } else if (sent != null) {
            BlankedRecords.settle(found, sent, produced?.rules?.records.orEmpty(), capture.text, context.taskLabels, relatedIds.keys)
        } else {
            ExtractionChecks.check(found, capture.text, context.taskLabels, relatedIds.keys)
        }
        val blankedHits = checked.count { it.attention == app.stash.domain.Attention.NUMBER_BLANKED }
        if (blankedHits > 0) Dbg.event(DbgComponent.CHECKS, DbgCode.NUMBER_BLANKED, n1 = blankedHits, refId = capture.id)
        val downgraded = checked.count { it.attention != null }
        if (downgraded > 0) Dbg.event(DbgComponent.CHECKS, DbgCode.DOWNGRADED, n1 = downgraded, n2 = checked.size, refId = capture.id)
        val now = clock.now()
        val zone = capture.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone()
        val today = Instant.ofEpochMilli(capture.createdAt).atZone(zone).toLocalDate()
        val extractionId = Ids.new()
        val extraction = ExtractionEntity(
            id = extractionId, captureId = capture.id, at = now, extractor = extractorName,
            schemaVersion = EXTRACTION_SCHEMA_VERSION, textHash = Repository.sha256(capture.text),
            outputJson = ok.rawJson, status = ExtractionStatus.CURRENT, tokensIn = ok.tokensIn, tokensOut = ok.tokensOut,
        )
        val failure = produced?.hostedFailure
        val (finalState, attemptsAfter) = endOf(produced, db.captures().get(capture.id)?.extractAttempts ?: 0)
        val ids = db.withTransaction {
            // Card 66: first, so that a correction lands wholly before this (seen here) or wholly after it.
            if (db.captures().get(capture.id)?.text != capture.text) return@withTransaction null
            if (failure != null) writeFailedTry(capture, produced.hostedName, failure)
            // Card 47: a link the owner has seen or settled is on a pinned record; reading again never makes it twice.
            val settled = db.records().forCapture(capture.id).filter { it.pinned && it.linkState != null }.mapNotNull { it.linkRecordId }
            val related = relatedIds.filterValues { it !in settled }
            val projection = Projector.project(
                capture, extractionId, checked,
                ProjectionContext(
                    existingSubjects = db.subjects().all(),
                    existingMetrics = db.metrics().all(),
                    currentItemRecords = db.whereabouts().currentItemRecords(capture.id).filter {
                        // What a note gave back, read again later, was not a loan made after it.
                        it.capturedAt <= capture.createdAt
                    }.map {
                        ItemRecordRef(it.recordId, it.captureId, it.itemSubjectId, it.kind, it.direction, it.copyLabel, it.returnedAt, it.capturedAt)
                    },
                    openTasks = openTaskIds,
                    today = today, zone = zone, now = now, related = related,
                    relatedTasks = related.values.filter { db.tasks().get(it) != null }.toSet(),
                ),
            )
            projection.newSubjects.forEach { db.subjects().insert(it) }
            projection.changedSubjects.forEach { db.subjects().update(it) }
            projection.newMetrics.forEach { db.metrics().insert(it) }
            val quieted = if (earlier) quietly(capture, projection.bundles) else Quieted(projection.bundles)
            val written = records.replaceRecordsFor(capture.id, extraction, quieted.bundles, finalState, attemptsAfter)
            // A to-do folded into one of these is folded into the one that stands for it now.
            for ((old, new) in quieted.same) if (new in written) db.records().moveMark(Attention.DUPLICATE_OF_PREFIX + old, Attention.DUPLICATE_OF_PREFIX + new, now)
            projection.olderToPin.forEach { db.records().pinBySystem(it, now) }
            projection.returned.forEach { db.whereabouts().markReturned(it.loanRecordId, it.returnedAt, now) }
            if (projection.photoHint) {
                val c = db.captures().get(capture.id)
                // Card 16g: never offered for a note that has a picture; DISMISSED never goes back to PENDING.
                if (c != null && c.photoHint == PhotoHint.NONE && db.attachments().picturesForCapture(c.id).isEmpty()) db.captures().update(c.copy(photoHint = PhotoHint.PENDING).stamped(clock))
            }
            written
        } ?: return Outcome.WordsChanged
        return Outcome.Stored(ids.size, extractionId, ids, finalState, attemptsAfter)
    }

    /** The state a capture ends in, and its count of failed tries. */
    private fun endOf(produced: Produced?, attempts: Int): Pair<ExtractState, Int> {
        val failure = produced?.hostedFailure
        return when {
            failure != null && failure.retryable -> RetryPolicy.stateAfterFailure(attempts + 1) to attempts + 1
            failure != null -> ExtractState.DONE to attempts
            produced?.waitingForNetwork == true -> ExtractState.RETRY to attempts
            else -> ExtractState.DONE to attempts
        }
    }

    /** The attempt that failed is written down: a code, never the model's reply or the words. */
    private suspend fun writeFailedTry(capture: CaptureEntity, hostedName: String?, failure: ExtractResult.Failed) = db.extractions().insert(
        ExtractionEntity(
            id = Ids.new(), captureId = capture.id, at = clock.now(), extractor = hostedName ?: "hosted",
            schemaVersion = EXTRACTION_SCHEMA_VERSION, textHash = Repository.sha256(capture.text),
            outputJson = "", status = ExtractionStatus.FAILED, error = failure.reason.take(80),
        ),
    )

    /** Card 50 item 12: only the capture's state changes. */
    private suspend fun keep(capture: CaptureEntity, produced: Produced): Outcome = db.withTransaction {
        val c = db.captures().get(capture.id) ?: return@withTransaction Outcome.NoSuchCapture
        if (c.text != capture.text) return@withTransaction Outcome.WordsChanged
        produced.hostedFailure?.let { writeFailedTry(capture, produced.hostedName, it) }
        val (state, attempts) = endOf(produced, c.extractAttempts)
        db.captures().update(c.copy(extractState = state, extractAttempts = attempts).stamped(clock))
        Outcome.Kept(state, attempts)
    }

    /** [bundles] to store instead, and which of the note's to-dos each new one stands for (old record id to new). */
    private class Quieted(val bundles: List<RecordBundle>, val same: Map<String, String> = emptyMap())

    /**
     * Card 50 item 6: a to-do first found in an earlier note is quiet, so that sorting old notes starts no wave of
     * reminders, unless its date is today or later: that one is nudged as a dated to-do is. One whose life is over is
     * stored as stopped. One the note already had goes on as it was: nudged, quiet, no longer asked about, or folded into another. Call before
     * the note's records are replaced.
     */
    private suspend fun quietly(capture: CaptureEntity, bundles: List<RecordBundle>): Quieted {
        fun folded(r: RecordEntity) = r.attention?.startsWith(Attention.DUPLICATE_OF_PREFIX) == true
        fun nudged(t: TaskEntity) = t.state == TaskState.OPEN && !t.quiet
        val had = db.records().forCapture(capture.id).filter { !it.pinned }.mapNotNull { r ->
            val t = db.tasks().get(r.id) ?: return@mapNotNull null
            val stands = when (t.state) {
                TaskState.OPEN, TaskState.EXPIRED -> true
                // Only while there is a to-do that it was folded into.
                TaskState.DROPPED -> folded(r) && db.tasks().get(r.attention!!.removePrefix(Attention.DUPLICATE_OF_PREFIX)) != null
                else -> false
            }
            (r to t).takeIf { stands }
        }.sortedByDescending { nudged(it.second) }
        val zone = capture.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone()
        val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
        val only = had.size == 1 && nudged(had.single().second) && bundles.count { it.task != null } == 1
        val same = mutableMapOf<String, String>()
        val out = bundles.map { b ->
            val t = b.task ?: return@map b
            val (r, old) = had.firstOrNull { (r, _) ->
                only || ExtractionChecks.quoteInText(r.quote, b.record.quote) || ExtractionChecks.quoteInText(b.record.quote, r.quote)
            } ?: return@map b.copy(task = firstFound(t, today, zone))
            same.putIfAbsent(r.id, b.record.id)
            val going = t.copy(
                state = old.state, closedAt = old.closedAt, closedHow = old.closedHow, quiet = old.quiet, expiresOn = old.expiresOn,
                nextNudgeOn = old.nextNudgeOn, nudgeCount = old.nudgeCount, ignoredInARow = old.ignoredInARow,
                lastActiveAt = maxOf(t.lastActiveAt, old.lastActiveAt),
            )
            b.copy(
                record = if (old.state == TaskState.DROPPED) b.record.copy(attention = r.attention) else b.record,
                task = if (nudged(old)) going.copy(expiresOn = null, nextNudgeOn = newDate(t, old, today) ?: old.nextNudgeOn) else going,
            )
        }
        return Quieted(out, same)
    }

    /** One whose life is over already, by the daily upkeep's rule, is stored as the upkeep would have left it. */
    private fun firstFound(t: TaskEntity, today: LocalDate, zone: ZoneId): TaskEntity {
        dateToCome(t, today)?.let { return t.copy(quiet = false, nextNudgeOn = it) }
        val quiet = t.copy(quiet = true, nextNudgeOn = null)
        if (!TaskRules.expiresOn(quiet, lifetimes(), zone).isBefore(today)) return quiet
        return TaskRules.expire(quiet, clock.now()).copy(expiresOn = null)
    }

    /** The first nudge for a due date the to-do did not have before. */
    private fun newDate(t: TaskEntity, old: TaskEntity, today: LocalDate): String? =
        if (t.dueKind == old.dueKind && t.dueFrom == old.dueFrom && t.dueTo == old.dueTo) null else dateToCome(t, today)

    /**
     * The first nudge for [t]'s due date, only while that date is still to come: today counts. A date long past, no date,
     * or "soon" said long ago, starts nothing.
     */
    private fun dateToCome(t: TaskEntity, today: LocalDate): String? {
        val end = TaskRules.dueEnd(t)?.takeIf { !it.isBefore(today) } ?: return null
        return NudgePlan.firstNudgeOn(t, today)?.let { maxOf(it, today) }?.takeIf { !it.isAfter(end) }?.toString()
    }

    /**
     * A failed run: the capture and its records stay as they were; the attempt is written down. No words in the error.
     * When the words changed while they were read, the try is not counted against the new ones (card 66).
     */
    private suspend fun fail(capture: CaptureEntity, extractorName: String, reason: String, retryable: Boolean): Outcome {
        try {
            db.withTransaction {
                db.extractions().insert(
                    ExtractionEntity(
                        id = Ids.new(), captureId = capture.id, at = clock.now(), extractor = extractorName,
                        schemaVersion = EXTRACTION_SCHEMA_VERSION, textHash = Repository.sha256(capture.text),
                        outputJson = "", status = ExtractionStatus.FAILED, error = reason.take(80),
                    ),
                )
                val c = db.captures().get(capture.id) ?: return@withTransaction
                if (c.text != capture.text) return@withTransaction
                val attempts = c.extractAttempts + 1
                val state = if (retryable && attempts < MAX_ATTEMPTS) ExtractState.RETRY else ExtractState.GAVE_UP
                db.captures().update(c.copy(extractState = state, extractAttempts = attempts).stamped(clock))
            }
        } catch (e: Exception) {
            // Even recording the failure failed: the capture is still saved and still PENDING, which is safe.
        }
        return Outcome.Failed(reason, retryable)
    }

    private class Context(val extract: ExtractContext, val openTaskIds: Map<String, String>, val relatedIds: Map<String, String>) {
        operator fun component1() = extract
        operator fun component2() = openTaskIds
        operator fun component3() = relatedIds
    }

    private suspend fun buildContext(capture: CaptureEntity, earlier: Boolean): Context {
        val metrics = db.metrics().all().groupBy { it.subjectId }
        val subjects = db.subjects().all().filter { !it.sensitive && it.mergedIntoId == null }
            .map { KnownSubject(it.name, metrics[it.id].orEmpty().map { m -> m.label }) }
        val open = if (earlier) emptyList() else db.tasks().openTasks(capture.id, MAX_TASK_LABELS)
        val labelled = open.mapIndexed { i, t -> "T${i + 1}" to t }
        val zone = capture.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone()
        val base = ExtractContext(
            words = db.vocab().all(),
            subjects = subjects,
            openTasks = labelled.map { (label, t) -> OpenTaskRef(label, t.title) },
            keepBack = true,
            noteDay = Instant.ofEpochMilli(capture.createdAt).atZone(zone).toLocalDate(),
        )
        val openIds = labelled.associate { (label, t) -> label to t.recordId }
        if (!hostedMayRead() || capture.sensitive) return Context(base, openIds, emptyMap())
        return try {
            val (checked, ids) = forSending(capture, base, earlier)
            Context(checked, openIds, ids)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not checked, so not sent: the phone's rules file it.
            Context(base, openIds, emptyMap())
        }
    }

    /**
     * Card 46 items 1 and 2: whether the note must be kept back, by the rule [Lookups.sendable] uses, and the earlier
     * items that may go with it, each label with its record id. With an [earlier] note only those of the hours before it.
     */
    private suspend fun forSending(capture: CaptureEntity, base: ExtractContext, earlier: Boolean): Pair<ExtractContext, Map<String, String>> {
        val source = AskRepository(db, SearchIndex(db), ReadingRepository(db))
        val lookups = Lookups(source, clock::now, defaultZone)
        val private = PrivateNames(source.privateNames())
        if (private.saidIn(capture.text) || source.privateNotesForCounting().any { it.captureId == capture.id }) {
            return base to emptyMap()
        }
        // Earlier notes only: a link points back in time.
        val candidates = lookups.sendable().filter { it.captureId != capture.id && it.at < capture.createdAt }.flatMap { note ->
            val openTasks = note.tasks.filter { it.task.state == TaskState.OPEN || it.task.state == TaskState.SNOOZED }
                .map { it.record.id }.toSet()
            note.rows.filter { it.recordId != null && it.kind != null && !it.superseded }.map { r ->
                RelatedCandidate(r.recordId!!, note.captureId, r.kind!!, note.day, note.at, r.recordId in openTasks, r.title, r.quote, hasPlace = r.place != null)
            }
        }
        val picked = if (candidates.isEmpty()) emptyList()
        else if (earlier) RelatedPicker.recentOnly(capture.text, candidates, capture.createdAt)
        else RelatedPicker.pick(capture.text, candidates, lookups.matching(capture.text), capture.createdAt)
        val labelled = picked.mapIndexed { i, c -> "R${i + 1}" to c }
        val context = base.copy(
            // A word of the list that is a Private subject's name stays on the phone too.
            words = base.words.filterNot(private::saidIn),
            related = labelled.map { (label, c) -> RelatedItem(label, c.kind, c.day, c.open, c.title, c.quote) },
            keepBack = false,
        )
        return context to labelled.associate { (label, c) -> label to c.recordId }
    }

    companion object {
        /** For a run that fails outright (nothing could be stored). Hosted failures follow [RetryPolicy]. */
        const val MAX_ATTEMPTS = 3
        const val MAX_TASK_LABELS = 20
    }
}
