package app.stash.eval

import app.stash.capture.DirectSink
import app.stash.FakeClock
import app.stash.TestSupport
import app.stash.data.CaptureSource
import app.stash.data.ExtractionStatus
import app.stash.data.Store
import app.stash.domain.CloseSetting
import app.stash.domain.MemorySpendStore
import app.stash.domain.ModelUsage
import app.stash.domain.OutboundGate
import app.stash.domain.SpendGuard
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.UrlConnectionPoster
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.hosted.anthropic.AnthropicFiler
import app.stash.model.hosted.anthropic.FilerRequest
import app.stash.model.hosted.anthropic.Received
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.TaskHook
import app.stash.capture.Inbound
import app.stash.capture.InboundSink
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.JUnitCore
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.ZoneOffset
import kotlin.system.exitProcess

/**
 * Card 46 item 8: invented notes of the corpus filed by the real filer through the real pipeline, oldest first, so that
 * later ones are offered earlier items. `:app:scoreFiler` runs it, by hand, after the owner has been told: it sends the
 * corpus's invented notes to Anthropic and costs money. No question is read, and no held-out or Private note.
 */
object FilerScore {
    /**
     * [set]: `corpus`, or `kinds` for card 52's sentences with their expected results ([KindsScore]), all of them unless
     * [cases] says; `spoken`, card 58's notes, compared with their hand-written stand-in ([SpokenCompare]);
     * or `scorecard` (card 49), which records every request the filed scorecard gate will make. [only] (card 65,
     * `spoken` only): the ids of the notes to file. [firstTokens] (with [only]): the room for each first reply, cut
     * so that the asking again is sure to happen.
     */
    data class Options(val cases: Int = 20, val maxCents: Int = 10, val replay: File? = null, val set: String = "corpus", val only: List<String>? = null, val firstTokens: Int? = null) {
        companion object {
            fun parse(args: Array<String>): Options {
                val m = args.associate { a -> a.substringBefore('=') to a.substringAfter('=', "") }
                val unknown = m.keys - setOf("cases", "maxCents", "replay", "set", "only", "firstTokens")
                require(unknown.isEmpty()) { "unknown option $unknown" }
                val d = Options()
                val set = m["set"] ?: d.set
                require(set in setOf("corpus", "kinds", "spoken", "scorecard")) { "unknown set $set" }
                require(set != "scorecard" || "cases" !in m && "replay" !in m) { "the scorecard set records the whole corpus: no cases or replay" }
                val cases = m["cases"]?.toInt() ?: if (set == "corpus") d.cases else Int.MAX_VALUE
                val cents = m["maxCents"]?.toInt() ?: if (set == "scorecard") FiledScorecard.MAX_CENTS else d.maxCents
                val only = m["only"]?.split(',')?.map { it.trim() }
                if (only != null) {
                    require(set == "spoken") { "only goes with set=spoken" }
                    val strange = only - SpokenSet.notes().filter { !it.heldOut && it.privacy == "no" }.map { it.id }.toSet()
                    require(strange.isEmpty()) { "no such note to file: $strange" }
                }
                val firstTokens = m["firstTokens"]?.let { v ->
                    require(only != null) { "firstTokens goes with only" }
                    requireNotNull(v.toIntOrNull()?.takeIf { it in 200..FilerRequest.MAX_TOKENS }) { "firstTokens is a whole number from 200 to ${FilerRequest.MAX_TOKENS}, not '$v'" }
                }
                return Options(cases, cents, m["replay"]?.let(::File), set, only, firstTokens)
            }
        }
    }

    private const val DAY_MS = 86_400_000.0

    /** One request as the report tells of it (card 65): [usage] and [ms] are null until a reply or an end came. */
    private class Sent(val again: Boolean, val startNanos: Long) {
        @Volatile var usage: ModelUsage? = null
        @Volatile var endNanos: Long? = null
        fun tokens() = usage?.let { "${it.prompt} in, ${it.output} out" } ?: "no count"
        fun seconds() = "%.1f s".format(java.util.Locale.ROOT, ((endNanos ?: System.nanoTime()) - startNanos) / 1e9)
    }

    /** Files the first [Options.cases] notes and stops early at [Options.maxCents]. Returns how many were filed by the model. */
    fun run(notes: List<EvalCorpus.Note>, o: Options, poster: HttpPoster, key: String, asking: (String) -> Unit, filedAs: (KindsScore.Filed) -> Unit = {}, say: (String) -> Unit): Int = runBlocking {
        val db = TestSupport.memoryDb()
        try {
            val clock = FakeClock()
            val repo = TestSupport.repo(db, clock)
            val spend = SpendGuard(MemorySpendStore(), AnthropicApi.PRICES, { UnderstandingScorecard.NOW }, { ZoneOffset.UTC }, o.maxCents)
            var total = ModelUsage.NONE
            var here = ModelUsage.NONE
            val sent = java.util.Collections.synchronizedList(mutableListOf<Sent>())
            val timed = HttpPoster { r ->
                val s = Sent(JSONObject(r.body).getInt("max_tokens") == FilerRequest.MAX_TOKENS_AGAIN, System.nanoTime()).also { sent += it }
                try {
                    poster.post(r).also { s.usage = Received.parse(it.body)?.usage }
                } finally {
                    s.endNanos = System.nanoTime()
                }
            }
            val filer = AnthropicFiler(GatedPoster(OutboundGate { }, timed), { key }, { u -> spend.add(u); here += u; total += u },
                firstMaxTokens = o.firstTokens ?: FilerRequest.MAX_TOKENS)
            o.firstTokens?.let { say("NOT AN ORDINARY RUN: the first request's room is cut to $it tokens, not ${FilerRequest.MAX_TOKENS}; the figures include the replies cut by that.") }
            val pipeline = ExtractionPipeline(
                store = { Store.Ready(db) }, rules = RulesExtractor(), hostedExtractor = { filer }, hostedOn = { true },
                hasKey = { true }, networkAvailable = { true }, clock = clock, zone = { ZoneOffset.UTC }, canSpend = { !spend.atLimit() },
                // As the app does it, so that a place is carried and a correction carried out.
                hooks = {
                    listOf(
                        TaskHook({ Store.Ready(db) }, { CloseSetting.WHEN_SURE }, clock, zone = { ZoneOffset.UTC }),
                        FilingHook({ Store.Ready(db) }, clock, zone = { ZoneOffset.UTC }),
                    )
                },
            )
            fun dollars(nanos: Long) = "$" + "%.5f".format(java.util.Locale.ROOT, nanos / 1e9)
            val chosen = notes.filter { !it.heldOut && it.privacy == "no" && (o.only == null || it.id in o.only) }.take(o.cases).sortedByDescending { it.daysAgo }
            var asked = 0
            var byModel = 0
            for (n in chosen) {
                if (spend.atLimit()) break
                clock.t = UnderstandingScorecard.NOW - (n.daysAgo * DAY_MS).toLong()
                val saved = DirectSink(repo.captures, { emptyList() })
                    .accept(Inbound.Capture.now(n.text, n.text, CaptureSource.VOICE, false, "eval", clock, "UTC"))
                val c = (saved as InboundSink.Result.Saved).capture
                here = ModelUsage.NONE
                sent.clear()
                asking(n.id)
                pipeline.runPass()
                asked++
                val runs = db.extractions().forCapture(c.id)
                val filed = runs.any { it.status == ExtractionStatus.CURRENT && it.extractor == filer.name }
                if (filed) byModel++
                val who = if (filed) "model" else "phone" + runs.firstOrNull { it.status == ExtractionStatus.FAILED }?.error?.let { ", after the model: $it" }.orEmpty()
                val second = sent.indexOfFirst { it.again }
                val askedAgain = if (second < 1) "" else
                    "; asked again: first ${sent[second - 1].tokens()}; second ${sent[second].tokens()}, ${sent[second].seconds()}"
                say("${n.id} ($who; ${here.prompt} in, ${here.output} out, ${dollars(AnthropicApi.PRICES.cost(here))}$askedAgain) ${n.text}")
                for (r in db.records().forCapture(c.id)) {
                    val things = db.recordThings().forRecord(r.id).mapNotNull { db.subjects().nameOf(it.subjectId) }
                    val place = (r.placeSubjectId ?: db.tasks().get(r.id)?.atPlaceSubjectId)?.let { db.subjects().nameOf(it) }
                    say("    ${r.kind.name.lowercase()} | ${r.title} | topic ${r.topic ?: "-"} | ${r.linkKind?.let { "link " + it.name.lowercase() } ?: "no link"} | ${r.confidence.name.lowercase()}")
                    say("        act ${r.act?.name?.lowercase() ?: "-"} | place ${place ?: "-"}${r.placeFrom?.let { " (" + it.name.lowercase() + ")" }.orEmpty()} | things ${things.joinToString()} | day ${r.day?.let { java.time.LocalDate.ofEpochDay(it) } ?: "-"} | now ${r.saidNow ?: "-"}")
                }
                filedAs(KindsScore.filed(db, n.id, c.id, filed))
            }
            say("filed $asked of ${chosen.size} notes, $byModel by the model")
            if (spend.atLimit()) say("stopped at the limit of ${o.maxCents} cents")
            say("tokens: ${total.prompt} in, ${total.output} out; cost ${dollars(spend.spentNanos())}" +
                if (asked > 0) ", ${dollars(spend.spentNanos() / asked)} a note" else "")
            byModel
        } finally {
            db.close()
        }
    }

    /** [run] on card 58's notes, then where the replies differ from the stand-in. */
    fun runSpoken(o: Options, poster: HttpPoster, key: String, asking: (String) -> Unit, say: (String) -> Unit): Int {
        val notes = SpokenSet.notes()
        val compare = SpokenCompare(notes, SpokenSet.filed(), poster)
        val asked = mutableListOf<String>()
        return run(notes, o, compare.poster, key, asking = { asked += it; asking(it) }, say = say).also {
            say("against the hand-written stand-in (stand-in / model):")
            compare.report(asked).forEach(say)
        }
    }
}

/**
 * The run itself, inside Robolectric because notes are saved to a real database. Excluded from every test task
 * (build.gradle.kts), and it does nothing unless [main] started it.
 */
@RunWith(RobolectricTestRunner::class)
class FilerScoreRun {
    @Test fun run() {
        assumeTrue(System.getProperty(STARTED) == "yes")
        val o = FilerScore.Options.parse(System.getProperty("$STARTED.args").orEmpty().split('\n').filter { it.isNotEmpty() }.toTypedArray())
        val dir = File("build/reports/filer").also { it.mkdirs() }
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val lines = mutableListOf<String>()
        val say = { s: String -> println(s); lines += s }
        if (o.set == "scorecard") {
            val key = checkNotNull(System.getenv(KEY)?.takeIf { it.isNotBlank() }) { "$KEY is not set" }
            val recording = FiledScorecard.Recording(UrlConnectionPoster())
            try {
                // No question is read, and nothing of a note is printed: the corpus has held-out notes.
                FiledScorecard.record(EvalCorpus.notes(), recording, key, o.maxCents, say)
            } finally {
                File(dir, "replies-scorecard-$stamp.json").also { it.writeText(recording.json()); println("replies recorded in $it") }
                File(dir, "report-$stamp.txt").writeText(lines.joinToString("\n"))
            }
            return
        }
        val replay = o.replay?.let { AssistantScore.Replayer(it.readText()) }
        val recorder = AssistantScore.Recorder(UrlConnectionPoster())
        val key = if (replay != null) "replay" else checkNotNull(System.getenv(KEY)?.takeIf { it.isNotBlank() }) { "$KEY is not set" }
        try {
            val poster = replay?.poster ?: recorder.poster
            val asking = { id: String -> recorder.question = id; replay?.question = id }
            if (o.set == "spoken") { FilerScore.runSpoken(o, poster, key, asking, say); return }
            val cases = if (o.set == "kinds") KindsScore.load() else emptyList()
            val filed = mutableListOf<KindsScore.Filed>()
            FilerScore.run(
                if (o.set == "kinds") KindsScore.notes(cases) else EvalCorpus.notes(), o, poster, key,
                asking = asking, filedAs = { filed += it }, say = say,
            )
            if (o.set == "kinds") KindsScore.grade(cases, filed).lines.forEach(say)
        } finally {
            if (replay == null) File(dir, "replies-$stamp.json").also { it.writeText(recorder.json()); println("replies recorded in $it") }
            File(dir, "report-$stamp.txt").writeText(lines.joinToString("\n"))
        }
    }

    companion object {
        const val STARTED = "stash.scoreFiler"
        const val KEY = "STASH_ANTHROPIC_KEY"
    }
}

fun main(args: Array<String>) {
    FilerScore.Options.parse(args)
    System.setProperty(FilerScoreRun.STARTED, "yes")
    System.setProperty("${FilerScoreRun.STARTED}.args", args.joinToString("\n"))
    val r = JUnitCore.runClasses(FilerScoreRun::class.java)
    r.failures.forEach { System.err.println("failed: ${it.exception.javaClass.simpleName}: ${it.message}") }
    exitProcess(if (r.wasSuccessful()) 0 else 1)
}
