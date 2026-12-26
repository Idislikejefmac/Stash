package app.stash.data

import android.content.Context
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.EarlierFacts
import app.stash.domain.EarlierReview
import app.stash.domain.EarlierRun
import app.stash.domain.EarlierWords
import app.stash.domain.ExtractionJson
import app.stash.domain.FilingWords
import app.stash.domain.SpendGuard
import app.stash.domain.TaskLifetimes
import app.stash.domain.Topics
import app.stash.model.ExtractContext
import app.stash.model.ExtractResult
import app.stash.model.FilerScript
import app.stash.model.LocalExtractor
import app.stash.pipeline.AfterProjection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What he last asked to have sorted, kept so that the screen can say how far it has got. Ids and a time only, never a
 * word of a note. [tapped]: what the last button queued. [all]: that and what the buttons before it queued, since
 * "Sort 12 notes" or "Sort again".
 */
data class EarlierRunRecord(
    val kind: EarlierRun,
    val startedAt: Long,
    val tapped: Set<String>,
    val all: Set<String>,
    val putBack: Set<String> = emptySet(),
    val stopped: Boolean = false,
)

interface EarlierRunStore {
    fun read(): EarlierRunRecord?
    fun write(record: EarlierRunRecord?)
}

class MemoryEarlierRunStore : EarlierRunStore {
    private var record: EarlierRunRecord? = null
    override fun read() = record
    override fun write(record: EarlierRunRecord?) { this.record = record }
}

/** A preferences file of its own, so no backup holds it. */
class PrefsEarlierRunStore(context: Context, name: String) : EarlierRunStore {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Synchronized override fun read(): EarlierRunRecord? {
        val kind = EarlierRun.entries.firstOrNull { it.name == prefs.getString("kind", null) } ?: return null
        fun ids(key: String) = prefs.getStringSet(key, emptySet()).orEmpty().toSet()
        return EarlierRunRecord(kind, prefs.getLong("started", 0), ids("tapped"), ids("all"), ids("put_back"), prefs.getBoolean("stopped", false))
    }

    @Synchronized override fun write(record: EarlierRunRecord?) {
        val e = prefs.edit().clear()
        if (record != null) {
            e.putString("kind", record.kind.name).putLong("started", record.startedAt).putStringSet("tapped", record.tapped)
                .putStringSet("all", record.all).putStringSet("put_back", record.putBack).putBoolean("stopped", record.stopped)
        }
        e.commit()
    }
}

/**
 * Card 50, items 7 to 11: what is behind "Sort earlier notes". It gathers what the screen says ([facts]) and does what
 * its buttons ask. It sends nothing itself: it queues through [EarlierNotes] and asks for a pass of the pipeline.
 * Nothing is queued while [allowed] says no (card 49's switch off, the model switch off, no key).
 */
class EarlierSorting(
    private val db: StashDatabase,
    private val captures: CaptureRepository,
    private val records: RecordRepository,
    private val earlier: EarlierNotes,
    private val runs: EarlierRunStore,
    private val rules: LocalExtractor,
    private val hooks: () -> List<AfterProjection>,
    private val spend: SpendGuard,
    private val allowed: () -> Boolean,
    private val online: () -> Boolean,
    private val askForPass: () -> Unit,
    private val privateWords: () -> List<String> = { emptyList() },
    private val clock: Clock = Clock.System,
    private val lifetimes: () -> TaskLifetimes = { TaskLifetimes() },
) {
    private val changing = Mutex()

    suspend fun sortFirst() = sort(EarlierRun.FIRST)
    suspend fun sortRest() = sort(EarlierRun.REST)
    suspend fun sortAgain() = sort(EarlierRun.AGAIN)

    private suspend fun sort(kind: EarlierRun) = changing.withLock {
        // A second tap before the screen has changed must not queue the next ten.
        if (!allowed() || earlier.queued().isNotEmpty()) return@withLock
        val before = runs.read()
        val started = clock.now()
        val ids = when (kind) {
            EarlierRun.FIRST -> earlier.queueFirst()
            EarlierRun.REST -> earlier.queueRest()
            EarlierRun.AGAIN -> earlier.queueAgain()
        }.toSet()
        if (ids.isEmpty()) return@withLock
        // "The rest" is counted together with the batch before it: one price and one count of what was put back.
        val goesOn = before?.takeIf { kind == EarlierRun.REST && it.kind != EarlierRun.AGAIN }
        runs.write(
            EarlierRunRecord(
                kind, goesOn?.startedAt ?: started, tapped = ids, all = goesOn?.all.orEmpty() + ids, putBack = goesOn?.putBack.orEmpty(),
            ),
        )
        Dbg.event(DbgComponent.EXTRACT, DbgCode.EARLIER_QUEUED, n1 = ids.size, n2 = kind.ordinal)
        askForPass()
    }

    /** The "Stop" button; and, with [ask] false, the switch turned off, whose screen asks for the pass itself. */
    fun stop(ask: Boolean = true) {
        val waiting = earlier.queued().size
        if (waiting == 0) return
        runs.read()?.let { runs.write(it.copy(stopped = true)) }
        earlier.stop()
        Dbg.event(DbgComponent.EXTRACT, DbgCode.EARLIER_STOPPED, n1 = waiting)
        if (ask) askForPass()
    }

    /** After a restore. */
    fun forget() = runs.write(null)

    /**
     * "Put it back": the note is filed again by the phone's rules, at once, and not offered again. It is filed as an
     * earlier note is (card 50 item 6): it finishes nothing, and no to-do gets a reminder it did not have. A note he has
     * acted on since it was sorted is left as it is. Sends nothing.
     */
    suspend fun putBack(captureId: String) = changing.withLock {
        if (captures.hasPinnedRecord(captureId)) return@withLock
        earlier.rememberPutBack(captureId)
        val runner = ExtractionRunner(db, records, clock, lifetimes = lifetimes)
        val outcome = runner.readWith(captureId, rules.name, earlier = true) { c, ctx ->
            ExtractionRunner.Produced(rules.name, rules.extract(c.text, ctx))
        }
        if (outcome !is ExtractionRunner.Outcome.Stored) return@withLock
        for (hook in hooks()) {
            try {
                hook.afterEarlier(captureId, outcome.recordIds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Dbg.event(DbgComponent.HOOK, DbgCode.THREW, refId = captureId)
            }
        }
        runs.read()?.let { runs.write(it.copy(putBack = it.putBack + captureId)) }
        Dbg.event(DbgComponent.EXTRACT, DbgCode.PUT_BACK, refId = captureId)
    }

    /** What the screen says now; null while the switches or the key mean nothing could be sorted. */
    suspend fun facts(): EarlierFacts? {
        if (!allowed()) return null
        val run = runs.read()
        val queued = earlier.queued()
        val unsorted = earlier.unsorted()
        val again = earlier.sortedUnderAnOlderInstruction()
        val extractions = run?.all.orEmpty().associateWith { db.extractions().forCapture(it) }
        fun sortedSince(id: String) = extractions[id].orEmpty().any {
            FilerScript.isFiler(it.extractor) && it.status != ExtractionStatus.FAILED && it.at >= run!!.startedAt
        }
        val sorted = run?.all.orEmpty().filter { sortedSince(it) }
        val left = EarlierRules.leftNanos(spend.limitCents, spend.spentNanos())
        // The first batch's measured price for the rest; every sorted note's for sorting again.
        val restMean = earlier.meanNoteNanos(sorted.ifEmpty { null })
        val againMean = earlier.meanNoteNanos()
        return EarlierFacts(
            run = run?.kind,
            queued = queued.size,
            tapped = run?.tapped.orEmpty().size,
            tappedSorted = run?.tapped.orEmpty().count { sortedSince(it) },
            sorted = sorted.size,
            costCents = if (sorted.isEmpty()) 0 else EarlierRules.estimateCents(earlier.meanNoteNanos(sorted), sorted.size),
            putBack = run?.putBack.orEmpty().size,
            stopped = run?.stopped == true,
            why = if (queued.isEmpty()) null else why(queued, extractions, run?.startedAt ?: 0),
            review = if (run?.kind == EarlierRun.FIRST && queued.isEmpty()) review(run, sorted) else emptyList(),
            unsorted = unsorted.notes.size,
            firstBatch = EarlierRules.firstBatch(unsorted.notes).size,
            private = unsorted.private,
            changed = unsorted.pinned,
            restCents = EarlierRules.estimateCents(restMean, unsorted.notes.size),
            restOver = EarlierRules.overLimit(restMean, unsorted.notes.size, left),
            again = again.notes.size,
            againChanged = again.pinned,
            againCents = EarlierRules.estimateCents(againMean, again.notes.size),
            againOver = EarlierRules.overLimit(againMean, again.notes.size, left),
            leftCents = left / SpendGuard.NANOS_PER_CENT,
            phoneNotes = captures.phoneNumberNotes(privateWords()).isNotEmpty(),
        )
    }

    /** Why the queue is not moving (card 49's four reasons), or null while nothing has stood in its way. */
    private suspend fun why(queued: Set<String>, extractions: Map<String, List<ExtractionEntity>>, since: Long): FilingWords.Why? {
        val atLimit = spend.atLimit()
        val connected = online()
        // A refused key or a failing service leaves the others waiting untried: the last try of any of them says so.
        val latest = extractions.values.flatten().filter { FilerScript.isFiler(it.extractor) && it.at >= since }.maxByOrNull { it.at }
        val errors = listOfNotNull(latest?.takeIf { it.status == ExtractionStatus.FAILED }?.error) + queued.mapNotNull { id ->
            if (captures.get(id)?.extractState != ExtractState.RETRY) return@mapNotNull null
            db.extractions().forCapture(id).lastOrNull { it.status == ExtractionStatus.FAILED }?.error
        }
        return if (atLimit || !connected || errors.isNotEmpty()) FilingWords.why(atLimit, connected, errors) else null
    }

    private suspend fun review(run: EarlierRunRecord, sorted: List<String>): List<EarlierReview> =
        sorted.mapNotNull { captures.get(it) }.filter { it.deletedAt == null && !it.sensitive }.sortedBy { it.createdAt }.map { c ->
            val put = c.id in run.putBack
            EarlierReview(
                captureId = c.id,
                words = c.text,
                had = had(c),
                has = if (put) emptyList() else db.records().forCapture(c.id).filter { it.deletedAt == null }.map {
                    // A place said or carried is a subject; the words are the fallback.
                    val place = it.placeSubjectId?.let { id -> db.subjects().nameOf(id) } ?: it.placeText
                    EarlierWords.item(it.kind, it.title, Topics.plainName(it.topic), place)
                },
                putBack = put,
                canPutBack = !put && !captures.hasPinnedRecord(c.id),
            )
        }

    /** The kind and title of each record the phone had: read from its last sorting before the model's. */
    private suspend fun had(c: CaptureEntity): List<String> {
        val before = db.extractions().forCapture(c.id).takeWhile { !(FilerScript.isFiler(it.extractor) && it.status != ExtractionStatus.FAILED) }
            .lastOrNull { !FilerScript.isFiler(it.extractor) && it.status != ExtractionStatus.FAILED }
        val found = before?.let { ExtractionJson.parse(it.outputJson) }?.takeIf { it.isNotEmpty() }
            // A sorting kept in an older form: what the rules make of the words now.
            ?: (rules.extract(c.text, ExtractContext()) as? ExtractResult.Ok)?.records.orEmpty()
        return found.map { EarlierWords.item(it.kind, it.title) }
    }
}
