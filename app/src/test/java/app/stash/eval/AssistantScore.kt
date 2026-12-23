package app.stash.eval

import app.stash.ask.AssistantLoop
import app.stash.domain.MemorySpendStore
import app.stash.domain.ModelUsage
import app.stash.domain.OutboundGate
import app.stash.domain.SpendGuard
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.UrlConnectionPoster
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.hosted.anthropic.AnthropicAskModel
import org.json.JSONArray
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
 * Card 42 item 11: the invented corpus through the real loop. `:app:scoreAssistant` runs it, by hand, after the owner has
 * been told: it sends the corpus's invented notes to Anthropic and costs money. Held-out questions are never asked here.
 */
object AssistantScore {
    data class Options(val cases: Int = 10, val maxCents: Int = 20, val replay: File? = null) {
        companion object {
            fun parse(args: Array<String>): Options {
                val m = args.associate { a -> a.substringBefore('=') to a.substringAfter('=', "") }
                val unknown = m.keys - setOf("cases", "maxCents", "replay")
                require(unknown.isEmpty()) { "unknown option $unknown" }
                val d = Options()
                return Options(m["cases"]?.toInt() ?: d.cases, m["maxCents"]?.toInt() ?: d.maxCents, m["replay"]?.let(::File))
            }
        }
    }

    /** Every HTTP reply of each question, in order. Status and body only: never a header, so never the key. */
    class Recorder(private val inner: HttpPoster) {
        private val byQuestion = linkedMapOf<String, JSONArray>()
        var question = ""
        val poster = HttpPoster { r ->
            inner.post(r).also { byQuestion.getOrPut(question) { JSONArray() }.put(JSONObject().put("status", it.status).put("body", it.body)) }
        }
        fun json(): String = JSONObject().put("model", AnthropicApi.MODEL).put("replies", JSONObject().apply { byQuestion.forEach { (k, v) -> put(k, v) } }).toString(1)
    }

    /** Gives recorded replies back. One that was not recorded is a failure to connect. */
    class Replayer(json: String) {
        private val replies = JSONObject(json).getJSONObject("replies")
        private val at = mutableMapOf<String, Int>()
        var question = ""
        val poster = HttpPoster {
            val i = at.merge(question, 1, Int::plus)!! - 1
            val o = replies.optJSONArray(question)?.optJSONObject(i) ?: throw java.io.IOException("not recorded")
            HttpReply(o.getInt("status"), o.getString("body"))
        }
    }

    /**
     * Asks the first [Options.cases] questions that are not held out and stops early at [Options.maxCents]. Returns the
     * report's lines; [say] is given each as it comes.
     */
    fun run(notes: List<EvalCorpus.Note>, questions: List<EvalCorpus.Question>, o: Options, poster: HttpPoster, key: String, asking: (String) -> Unit, say: (String) -> Unit): List<QuestionResult> {
        val spend = SpendGuard(MemorySpendStore(), AnthropicApi.PRICES, { UnderstandingScorecard.NOW }, { ZoneOffset.UTC }, o.maxCents)
        var total = ModelUsage.NONE
        var here = ModelUsage.NONE
        val model = AnthropicAskModel(GatedPoster(OutboundGate { }, poster), { key }, { u -> spend.add(u); here += u; total += u })
        fun dollars(nanos: Long) = "$" + "%.5f".format(java.util.Locale.ROOT, nanos / 1e9)
        val open = questions.filter { !it.heldOut }
        val r = UnderstandingScorecard.run(
            notes, open.take(o.cases),
            loop = { l -> AssistantLoop(l, model, { null }, { UnderstandingScorecard.NOW }, { ZoneOffset.UTC }) },
            before = { q -> here = ModelUsage.NONE; asking(q.id); !spend.atLimit() },
            after = { x ->
                val who = when {
                    x.byModel -> "model"
                    here == ModelUsage.NONE && x.code == null -> "phone, model not asked"
                    else -> "phone, after the model: ${x.code ?: "no note"}"
                }
                say("${x.question.id} ${x.marked.mark} ($who; ${here.prompt} in, ${here.output} out) ${x.question.text}\n    ${x.observed.text}")
            },
        ).questions
        say("asked ${r.size} of ${open.size} questions; ${questions.size - open.size} held out and not asked")
        if (spend.atLimit()) say("stopped at the limit of ${o.maxCents} cents")
        say("marks: " + r.groupingBy { it.marked.mark.toString() }.eachCount().toSortedMap())
        say("written by the model: ${r.count { it.byModel }}; codes: ${r.mapNotNull { it.code }.groupingBy { it }.eachCount()}")
        say("tokens: ${total.prompt} in, ${total.output} out; cost ${dollars(spend.spentNanos())}")
        return r
    }
}

/**
 * The run itself, inside Robolectric because the corpus is saved to a real database. Excluded from every test task
 * (build.gradle.kts), and it does nothing unless [main] started it.
 */
@RunWith(RobolectricTestRunner::class)
class AssistantScoreRun {
    @Test fun run() {
        assumeTrue(System.getProperty(STARTED) == "yes")
        val o = AssistantScore.Options.parse(System.getProperty("$STARTED.args").orEmpty().split('\n').filter { it.isNotEmpty() }.toTypedArray())
        val dir = File("build/reports/assistant").also { it.mkdirs() }
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val lines = mutableListOf<String>()
        val say = { s: String -> println(s); lines += s }
        val replay = o.replay?.let { AssistantScore.Replayer(it.readText()) }
        val recorder = AssistantScore.Recorder(UrlConnectionPoster())
        val key = if (replay != null) "replay" else checkNotNull(System.getenv(KEY)?.takeIf { it.isNotBlank() }) { "$KEY is not set" }
        try {
            AssistantScore.run(
                EvalCorpus.notes(), EvalCorpus.questions(), o, replay?.poster ?: recorder.poster, key,
                asking = { recorder.question = it; replay?.question = it }, say = say,
            )
        } finally {
            if (replay == null) File(dir, "replies-$stamp.json").also { it.writeText(recorder.json()); println("replies recorded in $it") }
            File(dir, "report-$stamp.txt").writeText(lines.joinToString("\n"))
        }
    }

    companion object {
        const val STARTED = "stash.scoreAssistant"
        const val KEY = "STASH_ANTHROPIC_KEY"
    }
}

fun main(args: Array<String>) {
    AssistantScore.Options.parse(args)
    System.setProperty(AssistantScoreRun.STARTED, "yes")
    System.setProperty("${AssistantScoreRun.STARTED}.args", args.joinToString("\n"))
    val r = JUnitCore.runClasses(AssistantScoreRun::class.java)
    r.failures.forEach { System.err.println("failed: ${it.exception.javaClass.simpleName}: ${it.message}") }
    exitProcess(if (r.wasSuccessful()) 0 else 1)
}
