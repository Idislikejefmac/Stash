package app.stash.data

import android.content.Context
import androidx.room.withTransaction
import app.stash.ask.Lookups
import app.stash.domain.ModelPrices
import app.stash.domain.ModelUsage
import app.stash.domain.RelatedPicker
import app.stash.domain.SpendGuard
import app.stash.model.FilerScript
import app.stash.pipeline.EarlierQueue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId

/** A list of capture ids that can be read whole and emptied: card 50's queue, and the notes the owner put back. */
interface CaptureIdList : CaptureIdSet {
    fun all(): Set<String>
    fun clear()

    /** Adds them in one write, which is on disk when this returns. */
    fun addAll(captureIds: Collection<String>)
}

class MemoryCaptureIdList : CaptureIdList {
    private val ids = mutableSetOf<String>()
    @Synchronized override fun add(captureId: String) { ids += captureId }
    @Synchronized override fun remove(captureId: String) = ids.remove(captureId)
    @Synchronized override fun contains(captureId: String) = captureId in ids
    @Synchronized override fun all(): Set<String> = ids.toSet()
    @Synchronized override fun clear() = ids.clear()
    @Synchronized override fun addAll(captureIds: Collection<String>) { ids += captureIds }
}

/** A [CaptureIdList] in one small preferences file, so that it outlives the worker and the process. Ids only. */
class PrefsCaptureIdList(context: Context, name: String) : CaptureIdList {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Synchronized override fun add(captureId: String) {
        prefs.edit().putStringSet("ids", all() + captureId).apply()
    }

    @Synchronized override fun addAll(captureIds: Collection<String>) {
        prefs.edit().putStringSet("ids", all() + captureIds).commit()
    }

    @Synchronized override fun remove(captureId: String): Boolean {
        val ids = all()
        if (captureId !in ids) return false
        prefs.edit().putStringSet("ids", ids - captureId).apply()
        return true
    }

    @Synchronized override fun contains(captureId: String): Boolean = captureId in all()

    @Synchronized override fun all(): Set<String> = prefs.getStringSet("ids", emptySet()).orEmpty().toSet()

    @Synchronized override fun clear() {
        prefs.edit().remove("ids").apply()
    }
}

/** A note that could be queued: its id and when it was made. */
data class EarlierNote(val id: String, val at: Long)

/**
 * What a button of card 50 would queue, oldest first, and what it leaves out, each note counted once: [private], then
 * [putBack] (he had it put back to the phone's sorting), then [pinned] (he, or a later note, acted on it).
 */
data class EarlierSurvey(val notes: List<EarlierNote>, val private: Int, val pinned: Int, val putBack: Int)

/** Card 50's sums and its first batch. Pure. */
object EarlierRules {
    const val FIRST_BATCH = 10

    /** What one note is taken to cost, in billionths of a dollar, when none has been measured: $0.00065. */
    const val DEFAULT_NOTE_NANOS = 650_000L

    /**
     * Item 7: the [FIRST_BATCH] newest of [eligible], and each older one made within three hours of the oldest taken,
     * until there is none, so that a trip said in several notes is not cut in two. Oldest first.
     */
    fun firstBatch(eligible: List<EarlierNote>): List<EarlierNote> {
        val newest = eligible.sortedByDescending { it.at }
        var taken = minOf(FIRST_BATCH, newest.size)
        while (taken in 1 until newest.size && newest[taken - 1].at - newest[taken].at <= RelatedPicker.RECENT_MS) taken++
        return newest.take(taken).asReversed()
    }

    /** The mean of measured costs, rounded up; [DEFAULT_NOTE_NANOS] when there are none. */
    fun meanNanos(costs: List<Long>): Long =
        if (costs.isEmpty()) DEFAULT_NOTE_NANOS else (costs.sum() + costs.size - 1) / costs.size

    /** What [count] notes are expected to cost, in cents, rounded up. */
    fun estimateCents(meanNanos: Long, count: Int): Long =
        (meanNanos * count + SpendGuard.NANOS_PER_CENT - 1) / SpendGuard.NANOS_PER_CENT

    /** What is left of the month's limit, in billionths of a dollar; never below nothing. */
    fun leftNanos(limitCents: Int, spentNanos: Long): Long = (limitCents * SpendGuard.NANOS_PER_CENT - spentNanos).coerceAtLeast(0)

    /** True when the estimate is above what remains: sorting would stop at the limit. */
    fun overLimit(meanNanos: Long, count: Int, leftNanos: Long): Boolean = meanNanos * count > leftNanos
}

/**
 * Card 50, items 1, 2, 7 and 11: which earlier notes the model may be asked to sort, and the queue of those the owner
 * asked for. It sends nothing and decides nothing about a request: a queued note is set to PENDING and the ordinary
 * pipeline reads it, asking this class ([EarlierQueue]) which notes those are.
 */
class EarlierNotes(
    private val db: StashDatabase,
    private val captures: CaptureRepository,
    private val queue: CaptureIdList,
    /** Notes that were in the queue when he stopped the sorting, until the pipeline has settled them. */
    private val stopped: CaptureIdList,
    private val putBack: CaptureIdList,
    private val prices: ModelPrices,
    /** When filing was turned on (`Settings.filingFrom`); null while it is off. */
    private val from: () -> Long?,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val resendSorted: Boolean = RESEND_SORTED_NOTES,
) : EarlierQueue {
    /** So that [tidy] never sees a note between its place in the queue and its PENDING. */
    private val changing = Mutex()

    /** Item 1: the notes the model has not sorted. Notes already queued are neither offered nor counted. */
    suspend fun unsorted(): EarlierSurvey = survey { current -> !FilerScript.isFiler(current?.extractor) }

    /** Item 11: the notes the model sorted under an instruction other than today's. */
    suspend fun sortedUnderAnOlderInstruction(): EarlierSurvey = survey { current ->
        FilerScript.isFiler(current?.extractor) && current?.extractor != FilerScript.SIGNED + FilerScript.VERSION
    }

    private suspend fun survey(wanted: (current: ExtractionEntity?) -> Boolean): EarlierSurvey {
        val source = AskRepository(db, SearchIndex(db), ReadingRepository(db))
        // The rule of what may be sent at all: not Private, not naming a Private subject, words of its own.
        val sendable = Lookups(source, now, zone).sendable().map { it.captureId }.toSet()
        val queued = queue.all()
        val since = from()
        val notes = mutableListOf<EarlierNote>()
        var private = 0
        var pinned = 0
        var back = 0
        for (c in db.captures().live().map { it.capture }) {
            if (c.text.isBlank() || c.id in queued) continue
            val current = captures.currentExtraction(c.id)
            if (!wanted(current)) continue
            // A new note still waiting for the model gets its full treatment from the pipeline; it is not an earlier note.
            val waits = c.extractState == ExtractState.PENDING || c.extractState == ExtractState.RETRY
            if (waits && since != null && c.createdAt >= since && !FilerScript.isFiler(current?.extractor)) continue
            when {
                c.sensitive || c.id !in sendable -> private++
                c.id in putBack -> back++
                captures.hasPinnedRecord(c.id) -> pinned++
                else -> notes += EarlierNote(c.id, c.createdAt)
            }
        }
        return EarlierSurvey(notes.sortedBy { it.at }, private, pinned, back)
    }

    /** Item 7: the first tap. Returns what was queued, oldest first. */
    suspend fun queueFirst(): List<String> = enqueue(EarlierRules.firstBatch(unsorted().notes))

    /** Item 8: "the rest". */
    suspend fun queueRest(): List<String> = enqueue(unsorted().notes)

    /** Item 11: "Sort again". */
    suspend fun queueAgain(): List<String> = enqueue(sortedUnderAnOlderInstruction().notes)

    private suspend fun enqueue(notes: List<EarlierNote>): List<String> = changing.withLock {
        val ids = notes.map { it.id }
        // In the queue before PENDING, so that no pass can read one as a note that was not asked for.
        queue.addAll(ids)
        ids.forEach(stopped::remove)
        // One transaction: a pass sees the whole batch or none of it, and so reads it oldest first.
        db.withTransaction { ids.forEach { captures.requestReread(it) } }
        ids
    }

    fun queued(): Set<String> = queue.all()

    override fun isQueued(captureId: String): Boolean = captureId in queue

    /** Item 4: queued, or (only with [RESEND_SORTED_NOTES]) sorted by the model before, under any version. */
    override suspend fun asked(captureId: String): Boolean = isQueued(captureId) ||
        (resendSorted && db.extractions().forCapture(captureId).any { FilerScript.isFiler(it.extractor) && it.status != ExtractionStatus.FAILED })

    /** The note was stored as filed, gave up, or cannot be sent. */
    override fun leave(captureId: String) {
        queue.remove(captureId)
    }

    override fun takeStopped(captureId: String): Boolean = stopped.remove(captureId)

    override suspend fun tidy() = changing.withLock {
        if (queue.all().isEmpty() && stopped.all().isEmpty()) return@withLock
        val waiting = captures.toRead().map { it.id }.toSet()
        for (id in queue.all() + stopped.all() - waiting) {
            // Binned while it waited: it must not come out of the bin still waiting, to be read as a new note is.
            settle(id)
            queue.remove(id)
            stopped.remove(id)
        }
    }

    /** Waits no more, with the sorting it has. A note with none, or whose words have changed, is left to be read. */
    private suspend fun settle(captureId: String) {
        val c = captures.get(captureId) ?: return
        if (captures.currentExtraction(captureId)?.textHash == Repository.sha256(c.text)) captures.markDone(captureId)
    }

    /**
     * The "Stop" button, and the switch turned off. Nothing more is sent. The next pass settles the notes that were still
     * waiting, each with the sorting it has; the caller asks for that pass.
     */
    fun stop() {
        if (queue.all().isEmpty()) return
        stopped.addAll(queue.all())
        queue.clear()
    }

    /**
     * After a restore: the queue is forgotten. A note that was in it, or came back still waiting (it was in the queue when
     * the backup was made), keeps the sorting it has and waits no more, so that nothing restored is sent. A note of this
     * phone made since the switch came on goes on waiting in the ordinary way.
     */
    suspend fun forgetAfterRestore() = changing.withLock {
        val asked = queue.all() + stopped.all()
        queue.clear()
        stopped.clear()
        val since = from() ?: Long.MAX_VALUE
        for (c in captures.toRead()) {
            val current = captures.currentExtraction(c.id)?.takeIf { it.textHash == Repository.sha256(c.text) } ?: continue
            if (c.id in asked || c.createdAt < since || FilerScript.isFiler(current.extractor)) captures.markDone(c.id)
        }
    }

    /**
     * The note is not offered again, by either button. Filing it again by the phone's rules is the caller's. If it was
     * waiting to be sorted once more, the next pass settles it with the sorting it then has.
     */
    fun rememberPutBack(captureId: String) {
        if (isQueued(captureId)) stopped.add(captureId)
        queue.remove(captureId)
        putBack.add(captureId)
    }

    /**
     * What one note has cost, on average, from the stored token counts of the model's last reply for it: over [ids],
     * or over every live note.
     */
    suspend fun meanNoteNanos(ids: Collection<String>? = null): Long {
        val costs = (ids ?: db.captures().live().map { it.capture.id }).distinct().mapNotNull { id ->
            db.extractions().forCapture(id)
                .lastOrNull { FilerScript.isFiler(it.extractor) && it.status != ExtractionStatus.FAILED && it.tokensIn != null }
                ?.let { prices.cost(ModelUsage(it.tokensIn!!.toLong(), (it.tokensOut ?: 0).toLong())) }
        }
        return EarlierRules.meanNanos(costs)
    }

    companion object {
        /**
         * OWNER REVIEW (card 50, item 4 and the last row of its wording table): whether a note the model has sorted is sent
         * again, though it is older than the switch, when he corrects a word in it or taps "Read it again". Off until he
         * has answered: such a note then goes back to the phone's own sorting.
         */
        const val RESEND_SORTED_NOTES = false
    }
}
