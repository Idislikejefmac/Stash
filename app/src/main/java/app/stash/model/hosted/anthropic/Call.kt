package app.stash.model.hosted.anthropic

import app.stash.domain.ModelUsage
import app.stash.domain.Outbound
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.OutBody
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/*
 * One request to the Messages API, shared by the assistant (card 42) and the filer (card 46): the call itself, how it
 * is stopped, what it cost, and what an error reply is called.
 */

/** Where one request has got to. It is stopped or sent, never both: whichever is said first holds. */
internal enum class Wire { NOT_SENT, SENT, STOPPED }

/** For a request that was sent and never answered: about this many of its characters make a token. */
private const val CHARS_PER_TOKEN = 3

/** A key with a space, a line break or a letter outside ASCII cannot go in a header. */
internal fun keyFits(key: String) = key.all { it.code in 0x21..0x7e }

/** The account's own spending limit was reached: trying again will not help. */
internal fun accountLimit(reply: HttpReply): Boolean = try {
    JSONObject(reply.body).optJSONObject("error")?.optJSONObject("details")?.optString("error_code") == "enforced_spend_limit_reached"
} catch (e: org.json.JSONException) {
    false
}

internal fun errorCode(reply: HttpReply) = if (accountLimit(reply)) "ACCOUNT_LIMIT" else "HTTP_${reply.status}"

internal class MessagesCall(
    private val poster: GatedPoster,
    private val apiKey: String,
    /** Told of every reply that came with a count of tokens, whatever became of it. */
    private val onUsage: (ModelUsage) -> Unit,
    private val io: Executor,
) {
    /** The blocking request on another thread. Cancelling (the owner's Cancel, or the time running out) breaks it off. */
    suspend fun send(kind: Outbound, body: OutBody, leftMs: Long, wire: AtomicReference<Wire>): HttpReply = suspendCancellableCoroutine { cont ->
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
                    kind, AnthropicApi.URL, AnthropicApi.headers(apiKey), body, leftMs.coerceIn(1, Int.MAX_VALUE.toLong()).toInt(),
                    onOpen = { stop ->
                        abort.set(stop)
                        if (!cont.isActive) throw IOException("stopped")
                    },
                    onSending = { if (!wire.compareAndSet(Wire.NOT_SENT, Wire.SENT)) throw IOException("stopped") },
                )
                wire.set(Wire.SENT) // a reply came, so it went
                // Counted here, so that a reply which arrives after the request was stopped is counted too.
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
