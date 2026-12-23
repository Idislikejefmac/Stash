package app.stash.model.hosted.anthropic

import app.stash.ask.AskExchange
import app.stash.ask.AskModel
import app.stash.ask.AskScript
import app.stash.ask.ModelTurn
import app.stash.ask.ToolCall
import app.stash.ask.ToolReply
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.ModelUsage
import app.stash.domain.OutValue
import app.stash.domain.Outbound
import app.stash.domain.OutboundRefused
import app.stash.model.hosted.BadHeader
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.LongNumberRefused
import app.stash.model.hosted.OutBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Card 42 item 1: the Messages API over the app's own poster (no SDK, D44). It turns each reply into a [ModelTurn],
 * tries again when the service says to (a few times, within the time that is left), and reports what every reply cost.
 */
class AnthropicAskModel(
    private val poster: GatedPoster,
    private val apiKey: () -> String?,
    /** Told of every reply that came with a count of tokens, whatever became of it. */
    private val onUsage: (ModelUsage) -> Unit,
    private val io: Executor = Dispatchers.IO.asExecutor(),
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val ticker: () -> Long = { System.nanoTime() / 1_000_000 },
) : AskModel {
    companion object {
        /** How often one turn is sent again. */
        const val RETRIES = 2
        private const val FIRST_WAIT_MS = 500L
        private const val MAX_WAIT_MS = 8_000L

        /** Less time than this is not worth another try. */
        private const val MIN_LEFT_MS = 1_000L
        private val RETRY = setOf(408, 409, 429, 500, 502, 503, 504, 529)

        /** For a request that was sent and never answered: about this many of its characters make a token. */
        private const val CHARS_PER_TOKEN = 3
    }

    /** Where one request has got to. It is stopped or sent, never both: whichever is said first holds. */
    private enum class Wire { NOT_SENT, SENT, STOPPED }

    override fun begin(script: AskScript, first: OutValue): AskExchange = Exchange(Messages(script, first))

    private inner class Exchange(private val messages: Messages) : AskExchange {
        override var wentOut = false
            private set

        override suspend fun next(results: List<ToolReply>, leftMs: Long): ModelTurn {
            wentOut = false
            if (results.isNotEmpty()) messages.addResults(results)
            val key = apiKey() ?: return ModelTurn.Failed("NO_KEY")
            // Looked at before the gate, so that a key that cannot go in a header is not counted as something sent.
            if (key.any { it.code !in 0x21..0x7e }) return ModelTurn.Failed("BAD_KEY")
            val until = ticker() + leftMs
            var tries = 0
            while (true) {
                val left = until - ticker()
                if (left <= 0) return ModelTurn.Failed("TIMEOUT")
                val wire = AtomicReference(Wire.NOT_SENT)
                val reply = try {
                    try {
                        send(key, messages.body(), left, wire)
                    } finally {
                        if (wire.get() == Wire.SENT) wentOut = true
                    }
                } catch (e: BadHeader) {
                    return ModelTurn.Failed("BAD_KEY")
                } catch (e: OutboundRefused) {
                    return ModelTurn.Failed("SWITCHED_OFF")
                } catch (e: LongNumberRefused) {
                    return ModelTurn.Failed("LONG_NUMBER")
                } catch (e: IOException) {
                    Dbg.event(DbgComponent.OUTBOUND, DbgCode.MODEL_HTTP, n1 = 0, n2 = tries)
                    // Not sent again: a request that was cut off may already have been charged for.
                    return ModelTurn.Failed(if (e is java.net.SocketTimeoutException) "TIMEOUT" else "NETWORK")
                }
                if (reply.status in 200..299) return read(reply.body)
                Dbg.event(DbgComponent.OUTBOUND, DbgCode.MODEL_HTTP, n1 = reply.status, n2 = tries)
                val wait = if (tries < RETRIES) waitBefore(reply, tries) else null
                if (wait == null || wait + MIN_LEFT_MS > until - ticker()) return ModelTurn.Failed(code(reply))
                pause(wait)
                tries++
            }
        }

        private fun read(body: String): ModelTurn {
            val r = Received.parse(body) ?: return ModelTurn.Failed("BAD_REPLY")
            return when (r.stop) {
                "tool_use" -> {
                    val calls = r.toolUses.map { ToolCall(it.optString("id"), it.optString("name"), it.optJSONObject("input") ?: JSONObject()) }
                    if (calls.isEmpty()) ModelTurn.Failed("BAD_REPLY", r.usage, r.stop)
                    else {
                        messages.addReply(r.content)
                        ModelTurn.Calls(calls, r.usage, r.stop)
                    }
                }
                "end_turn" -> if (r.text.isBlank()) ModelTurn.Failed("EMPTY_REPLY", r.usage, r.stop) else ModelTurn.Reply(r.text, r.usage, r.stop)
                "max_tokens" -> ModelTurn.Failed("MAX_TOKENS", r.usage, r.stop)
                "refusal" -> ModelTurn.Failed("REFUSED", r.usage, r.stop)
                else -> ModelTurn.Failed("STOPPED_OTHER", r.usage, r.stop)
            }
        }
    }

    /** Milliseconds to wait before trying again, or null when trying again will not help. */
    private fun waitBefore(reply: HttpReply, tries: Int): Long? {
        if (accountLimit(reply)) return null
        val told = reply.headers["x-should-retry"]?.lowercase()
        if (told == "false" || (told != "true" && reply.status !in RETRY)) return null
        val asked = reply.headers["retry-after"]?.trim()?.toDoubleOrNull()?.takeIf { it >= 0 && it < 86_400 }
        return asked?.let { (it * 1000).toLong() } ?: (FIRST_WAIT_MS shl tries).coerceAtMost(MAX_WAIT_MS)
    }

    private fun accountLimit(reply: HttpReply): Boolean = try {
        JSONObject(reply.body).optJSONObject("error")?.optJSONObject("details")?.optString("error_code") == "enforced_spend_limit_reached"
    } catch (e: org.json.JSONException) {
        false
    }

    private fun code(reply: HttpReply) = if (accountLimit(reply)) "ACCOUNT_LIMIT" else "HTTP_${reply.status}"

    /** The blocking request on another thread. Cancelling (the owner's Cancel, or the time running out) breaks it off. */
    private suspend fun send(key: String, body: OutBody, leftMs: Long, wire: AtomicReference<Wire>): HttpReply = suspendCancellableCoroutine { cont ->
        val abort = AtomicReference<(() -> Unit)?>()
        cont.invokeOnCancellation {
            // At once, on the cancelling thread: a body not yet being written never is.
            wire.compareAndSet(Wire.NOT_SENT, Wire.STOPPED)
            io.execute { runCatching { abort.get()?.invoke() } }
        }
        // Charged for, but no reply says how much: the prompt is estimated from the request's length.
        fun countUnanswered() = onUsage(ModelUsage((body.json.length / CHARS_PER_TOKEN).toLong(), 0))
        io.execute {
            if (!cont.isActive) return@execute
            try {
                val reply = poster.post(
                    Outbound.ANSWER_QUESTION, AnthropicApi.URL, AnthropicApi.headers(key), body, leftMs.coerceIn(1, Int.MAX_VALUE.toLong()).toInt(),
                    onOpen = { stop ->
                        abort.set(stop)
                        if (!cont.isActive) throw IOException("stopped")
                    },
                    onSending = { if (!wire.compareAndSet(Wire.NOT_SENT, Wire.SENT)) throw IOException("stopped") },
                )
                wire.set(Wire.SENT) // a reply came, so it went
                // Counted here, so that a reply which arrives after the question was stopped is counted too.
                if (reply.status in 200..299) {
                    val told = Received.parse(reply.body)
                    if (told != null) onUsage(told.usage) else if (!cont.isActive) countUnanswered()
                }
                cont.resume(reply)
            } catch (e: Exception) {
                if (wire.get() == Wire.SENT && (!cont.isActive || e is java.net.SocketTimeoutException)) countUnanswered()
                cont.resumeWithException(e)
            }
        }
    }
}
