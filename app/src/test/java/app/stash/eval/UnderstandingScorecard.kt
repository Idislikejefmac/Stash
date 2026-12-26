package app.stash.eval

import app.stash.FakeClock
import app.stash.TestSupport
import app.stash.ask.AskEngine
import app.stash.ask.AskLoop
import app.stash.ask.Lookups
import app.stash.capture.DirectSink
import app.stash.capture.Inbound
import app.stash.capture.InboundSink
import app.stash.data.CaptureSource
import app.stash.data.DueKind
import app.stash.data.ExtractState
import app.stash.data.ExtractionStatus
import app.stash.data.StashDatabase
import app.stash.data.Store
import app.stash.data.WrittenBy
import app.stash.domain.CloseSetting
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.ReadingHook
import app.stash.pipeline.TaskHook
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.ZoneOffset

data class QuestionResult(
    val question: EvalCorpus.Question, val observed: Observed, val marked: Marked,
    /** Whether the model wrote the answer, and the trace's code when it was asked and did not (card 42's scoring run). */
    val byModel: Boolean = false, val code: String? = null,
)

data class RunResult(val notes: List<NoteScore>, val questions: List<QuestionResult>)

/**
 * Card 27: saves every note through the real save path (corrections, then [DirectSink]), reads it with the real
 * [ExtractionPipeline] and its task and reading hooks, then asks every question through the real [AskEngine], all over
 * an in-memory database with a fixed clock in UTC. No model, no key, no network: as the app is today.
 *
 * As on the phone, each note is saved and read at its own time, oldest first. The daily task upkeep (which expires old
 * tasks) and the reminders are not run.
 *
 * With a [Filing] (card 49) the notes that may be sent are filed by the real filer over that filing's poster, which in
 * the gate only ever gives recorded replies back.
 */
object UnderstandingScorecard {
    /** The audit's "today": its notes resolve "today" to 10 November for a note 14 days old. */
    val NOW: Long = Instant.parse("2026-11-24T12:00:00Z").toEpochMilli()
    private const val DAY = 86_400_000.0
    private val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    /** [loop] is null for the gate: no model. [before] and [after] go round each question (card 42's scoring run). */
    fun run(
        notes: List<EvalCorpus.Note>, questions: List<EvalCorpus.Question>, loop: (Lookups) -> AskLoop? = { null },
        before: (EvalCorpus.Question) -> Boolean = { true }, after: (QuestionResult) -> Unit = {}, filing: Filing? = null,
        /** Card 58: a look at the database once every note is in, given each note id's capture id. */
        inspect: suspend (StashDatabase, Map<String, String>) -> Unit = { _, _ -> },
    ): RunResult {
        val db = TestSupport.memoryDb()
        try {
            return runBlocking { run(db, notes, questions, loop, before, after, filing, inspect) }
        } finally {
            db.close()
        }
    }

    private suspend fun run(
        db: StashDatabase, notes: List<EvalCorpus.Note>, questions: List<EvalCorpus.Question>, loop: (Lookups) -> AskLoop?,
        before: (EvalCorpus.Question) -> Boolean, after: (QuestionResult) -> Unit, filing: Filing?,
        inspect: suspend (StashDatabase, Map<String, String>) -> Unit,
    ): RunResult {
        val clock = FakeClock(NOW)
        val repo = TestSupport.repo(db, clock)
        val zone = { ZoneOffset.UTC }
        val store = { Store.Ready(db) }
        val sink = DirectSink(repo.captures, { emptyList() })
        var maySend = false
        val pipeline = ExtractionPipeline(
            store = store, rules = RulesExtractor(), hostedExtractor = { filing?.filer }, hostedOn = { maySend }, hasKey = { filing != null },
            networkAvailable = { filing != null }, canSpend = { filing?.canSpend() ?: true },
            hooks = {
                listOfNotNull(
                    TaskHook(store, { CloseSetting.parse(null) }, clock, zone = zone),
                    // As the app does it, so that a filed note's link is carried out.
                    filing?.let { FilingHook(store, clock, zone = zone) },
                    ReadingHook(store, clock),
                )
            },
            clock = clock, zone = zone,
        )

        val captureOf = linkedMapOf<String, String>() // note id to capture id
        for (n in notes.sortedByDescending { it.daysAgo }) {
            clock.t = NOW - Math.round(n.daysAgo * DAY)
            val item = Inbound.Capture.now(n.text, repo.correct(n.text).trim(), CaptureSource.VOICE, false, "test", clock, "UTC")
            val saved = sink.accept(item) as? InboundSink.Result.Saved ?: error("${n.id} was not saved")
            captureOf[n.id] = saved.capture.id
            // A note the corpus calls Private is never offered to the model, whether or not the phone marked it.
            maySend = filing != null && n.privacy == "no"
            check(pipeline.runPass().processed == 1) { "${n.id} was not read" }
            if (filing != null) {
                // One request a note: one that was not answered keeps the rules' records and is not tried again.
                if (db.captures().get(saved.capture.id)?.extractState == ExtractState.RETRY) repo.captures.markDone(saved.capture.id)
                if (db.extractions().forCapture(saved.capture.id).any { it.status == ExtractionStatus.CURRENT && it.extractor == filing.filer.name }) filing.filed++
            }
        }
        clock.t = NOW
        inspect(db, captureOf)

        // Extraction, as it stands after every note is in (a later note may supersede an earlier record).
        val live = db.captures().live().associateBy { it.capture.id }
        val subjects = db.subjects().all().associateBy { it.id }
        val noteScores = notes.map { n ->
            val c = live.getValue(captureOf.getValue(n.id))
            val actual = c.records.filter { it.record.deletedAt == null }.sortedBy { it.record.seq }.map { r ->
                val rec = r.record
                val w = r.whereabouts
                val readings = db.readings().forRecord(rec.id)
                ActualRecord(
                    kind = rec.kind.name,
                    item = w?.itemText,
                    where = w?.whereText,
                    person = w?.personText ?: w?.personSubjectId?.let { subjects[it]?.name },
                    atPlace = r.task?.atPlaceText ?: rec.placeText ?: rec.placeSubjectId?.let { subjects[it]?.name },
                    subject = (rec.subjectId ?: readings.firstOrNull()?.subjectId)?.let { subjects[it]?.name },
                    dueNamed = r.task?.let { it.dueKind in setOf(DueKind.ON, DueKind.BY, DueKind.WINDOW) },
                    readings = readings.map { (db.metrics().get(it.metricId)?.label ?: "") to it.valueNum },
                    corrects = rec.supersedesRecordId != null,
                )
            }
            ExtractionScore.score(n, actual, c.capture.sensitive, c.capture.sensitiveReason)
        }

        val noteOf = captureOf.entries.associate { it.value to it.key }
        val words = live.values.flatMap { listOf(it.capture.text.lowercase(), it.capture.rawText.lowercase()) }
        val secrets = notes.filter { it.privacy != "no" }.flatMap { it.secrets }.map { it.lowercase() }
        val privateIds = notes.filter { it.privacy != "no" }.map { it.id }.toSet()

        val lookups = Lookups(repo.ask, clock::now, zone)
        val engine = AskEngine(
            lookups = lookups, loop = loop(lookups), traces = repo.traces, now = clock::now, zone = zone, appVersion = "test",
        )
        val results = mutableListOf<QuestionResult>()
        for (q in questions) {
            if (!before(q)) break
            val r = engine.ask(q.text)
            val trace = checkNotNull(repo.traces.get(r.traceId)) { "${q.id} has no trace" }
            val listed = r.quoted.map { noteOf.getValue(it.captureId) }.distinct()
            // The question itself is left out; record ids are random and could hold digits that look like a code.
            val seen = (listOf(r.text, trace.stepsJson, trace.answerText) + r.extras.map { it.text } + r.quoted.flatMap { listOf(it.title, it.quote) })
                .joinToString("\n").lowercase().replace(UUID, "")
            val observed = Observed(
                kind = r.kind, text = r.text, quotes = r.quoted.map { it.quote }, listed = listed, privateCount = r.privateCount,
                route = trace.route.name + (trace.routeName?.let { "/$it" } ?: ""),
                leaked = secrets.any { it in seen } || listed.any { it in privateIds },
                inventedQuote = r.quoted.flatMap { it.quote.split(" \u2026 ") }.any { s -> s.isNotBlank() && words.none { s.trim().lowercase() in it } },
            )
            results += QuestionResult(q, observed, Marker.mark(q, observed), r.writtenBy == WrittenBy.MODEL, trace.errorCode).also(after)
        }
        return RunResult(noteScores, results)
    }
}
