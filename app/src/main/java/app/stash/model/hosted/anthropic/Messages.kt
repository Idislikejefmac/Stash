package app.stash.model.hosted.anthropic

import app.stash.ask.AnswerFault
import app.stash.ask.AskScript
import app.stash.ask.ToolReply
import app.stash.domain.ModelPrices
import app.stash.domain.ModelUsage
import app.stash.domain.OutDay
import app.stash.domain.OutFields
import app.stash.domain.OutFlag
import app.stash.domain.OutList
import app.stash.domain.OutNumber
import app.stash.domain.OutText
import app.stash.domain.OutValue
import app.stash.domain.TokenPrices
import app.stash.model.hosted.OutBody
import org.json.JSONArray
import org.json.JSONObject

/** The one model in use, its address, and what it costs. Read on Anthropic's own pages on 2026-12-23. */
object AnthropicApi {
    const val URL = "https://api.anthropic.com/v1/messages"
    const val MODEL = "claude-haiku-5-5"
    const val VERSION = "2026-10-21"

    /** Room for the model's thinking and the reply. Not a target: only what is written is paid for. */
    const val MAX_TOKENS = 8_000

    /** $0.10 in, $0.50 out, $0.125 written to and $0.01 read from the cache, a million tokens; five times that over 100,000. */
    val PRICES = ModelPrices(
        usual = TokenPrices(input = 100, output = 500, cacheWrite = 125, cacheRead = 10),
        long = TokenPrices(input = 500, output = 2_500, cacheWrite = 625, cacheRead = 50),
        longOver = 100_000,
    )

    fun headers(apiKey: String) = mapOf("x-api-key" to apiKey, "anthropic-version" to VERSION, "content-type" to "application/json")
}

/**
 * One exchange's messages, only ever added to: the API ties the model's thinking to everything before it, so the
 * instruction, tools and earlier messages go out the same every time, and a reply's content goes back as it came.
 *
 * What can be put in: [script] (the code's own words), [OutValue]s (blanked), and the model's own replies.
 */
class Messages(private val script: AskScript, first: OutValue) {
    private val values = mutableListOf(first)

    /** Each message as its JSON, written once: it goes out letter for letter the same every time. */
    private val messages = mutableListOf(message("user", """[{"type":"text","text":${quote(Rendered.text(first))}}]"""))

    private fun message(role: String, content: String) = """{"role":"$role","content":$content}"""
    private fun quote(s: String) = JSONObject.quote(s)

    /** The reply's `content`, unchanged. */
    fun addReply(content: JSONArray) { messages += message("assistant", content.toString()) }

    /**
     * One more block at the end of the last message, which is ours: the first one, or tool results (text may follow
     * them). Nothing before it changes, so what the model's earlier thinking is tied to stays as it was.
     */
    fun addHint(fault: AnswerFault) {
        messages[messages.lastIndex] = messages.last().removeSuffix("]}") + ",{\"type\":\"text\",\"text\":${quote(script.hint(fault))}}]}"
    }

    /** Every result of one reply's calls, in one message. */
    fun addResults(results: List<ToolReply>) {
        values += results.map { it.content }
        messages += message(
            "user",
            results.joinToString(",", "[", "]") { r ->
                """{"type":"tool_result","tool_use_id":${quote(r.id)},"content":${quote(Rendered.text(r.content))}${if (r.failed) ""","is_error":true""" else ""}}"""
            },
        )
    }

    private val head: String = run {
        val tools = script.tools.joinToString(",") { t ->
            """{"name":${quote(t.name)},"description":${quote(t.description)},"strict":true,"input_schema":${t.schemaJson}}"""
        }
        """{"model":"${AnthropicApi.MODEL}","max_tokens":${AnthropicApi.MAX_TOKENS},"system":${quote(script.instruction)},"tools":[$tools],""" +
            """"tool_choice":{"type":"auto"},"output_config":{"effort":"medium","format":{"type":"json_schema","schema":${script.replySchemaJson}}},"""
    }

    fun body(): OutBody = OutBody("""$head"messages":${messages.joinToString(",", "[", "]")}}""", values.toList())
}

/** An [OutValue] as the compact JSON text the model reads. */
internal object Rendered {
    fun text(v: OutValue): String = StringBuilder().also { write(v, it) }.toString()

    private fun write(v: OutValue, sb: StringBuilder) {
        when (v) {
            is OutText -> sb.append(JSONObject.quote(v.value))
            is OutNumber -> sb.append(v.n)
            is OutDay -> sb.append('"').append(v.day).append('"')
            is OutFlag -> sb.append(v.on)
            is OutList -> {
                sb.append('[')
                v.items.forEachIndexed { i, x -> if (i > 0) sb.append(','); write(x, sb) }
                sb.append(']')
            }
            is OutFields -> {
                sb.append('{')
                v.fields.forEachIndexed { i, (k, x) -> if (i > 0) sb.append(','); sb.append('"').append(k).append("\":"); write(x, sb) }
                sb.append('}')
            }
        }
    }
}

/** A 200 reply, taken apart. */
internal class Received(val stop: String, val content: JSONArray, val usage: ModelUsage) {
    companion object {
        /** Null when it is not a message. */
        fun parse(body: String): Received? = try {
            val o = JSONObject(body)
            Received(o.optString("stop_reason"), o.getJSONArray("content"), usage(o.optJSONObject("usage")))
        } catch (e: org.json.JSONException) {
            null
        }

        private fun usage(u: JSONObject?) = if (u == null) ModelUsage.NONE else ModelUsage(
            u.optLong("input_tokens"), u.optLong("output_tokens"), u.optLong("cache_creation_input_tokens"), u.optLong("cache_read_input_tokens"),
        )
    }

    private fun blocks(type: String): List<JSONObject> =
        (0 until content.length()).mapNotNull { content.optJSONObject(it) }.filter { it.optString("type") == type }

    val toolUses: List<JSONObject> get() = blocks("tool_use")
    val text: String get() = blocks("text").joinToString("") { it.optString("text") }
}
