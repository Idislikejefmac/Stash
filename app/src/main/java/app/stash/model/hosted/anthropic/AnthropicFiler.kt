package app.stash.model.hosted.anthropic

import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.ExtractionJson
import app.stash.domain.FilingChecks
import app.stash.domain.FilingJson
import app.stash.domain.ModelUsage
import app.stash.domain.Outbound
import app.stash.domain.OutboundRefused
import app.stash.domain.SendableText
import app.stash.domain.UncheckedText
import app.stash.domain.toRecord
import app.stash.model.ExtractResult
import app.stash.model.Extractor
import app.stash.model.FilerScript
import app.stash.model.hosted.BadHeader
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.LongNumberRefused
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

/**
 * Card 46 item 5: files one note with one request. It does not try a failure again by itself: the pipeline's
 * `RetryPolicy` does. Card 65: only a reply cut at its token limit is asked for again, once, here, with more room.
 *
 * Only `Container` makes one (card 49). Its requests pass the poster only while "Let the model sort new notes" is on
 * (`FilerOffByDefaultTest`).
 */
class AnthropicFiler(
    private val poster: GatedPoster,
    private val apiKey: () -> String?,
    /** Told of every reply that came with a count of tokens, whatever became of it. */
    private val onUsage: (ModelUsage) -> Unit,
    private val io: Executor = Dispatchers.IO.asExecutor(),
    private val timeoutMs: Long = TIMEOUT_MS,
    private val timeoutAgainMs: Long = TIMEOUT_AGAIN_MS,
    /** The room for the first reply. Only `scoreFiler -PfirstTokens` gives another, to have a reply cut on purpose. */
    private val firstMaxTokens: Int = FilerRequest.MAX_TOKENS,
) : Extractor {
    override val name = FilerScript.SIGNED + FilerScript.VERSION

    /** One request's end: a good HTTP reply that can be read, or why there is none. */
    private sealed interface Asked {
        class Got(val reply: Received) : Asked
        class Not(val failed: ExtractResult.Failed) : Asked
    }

    override suspend fun extract(text: SendableText): ExtractResult = extract(text) { true }

    override suspend fun extract(text: SendableText, stillMaySend: suspend () -> Boolean): ExtractResult {
        // A missing or unusable key can be put right, so the note is left to be tried again, as a refused key is.
        val key = apiKey() ?: return failed("NO_KEY", true)
        if (!keyFits(key)) return failed("BAD_KEY", true)
        val first = when (val a = ask(key, text, firstMaxTokens, timeoutMs)) {
            is Asked.Got -> a.reply
            is Asked.Not -> return a.failed
        }
        if (first.stop != "max_tokens") return result(text, first, first.usage)
        // Since the first request he may have made the note Private, binned or corrected it, or turned a switch off.
        if (!stillMaySend()) return failed("MAX_TOKENS", false)
        Dbg.event(DbgComponent.OUTBOUND, DbgCode.MODEL_CUT, n1 = first.usage.output)
        return when (val a = ask(key, text, FilerRequest.MAX_TOKENS_AGAIN, timeoutAgainMs)) {
            is Asked.Got -> result(text, a.reply, first.usage + a.reply.usage)
            // Not "try again": each try would pay for the cut reply and the long one once more.
            is Asked.Not -> if (a.failed.reason == "TIMEOUT") failed("MAX_TOKENS", false) else a.failed
        }
    }

    private suspend fun ask(key: String, text: SendableText, maxTokens: Int, limitMs: Long): Asked {
        fun not(code: String, retryable: Boolean) = Asked.Not(failed(code, retryable))
        val reply = try {
            val body = FilerRequest.body(text, maxTokens)
            val call = MessagesCall(poster, key, onUsage, io)
            withTimeoutOrNull(limitMs) { call.send(Outbound.EXTRACT_NOTE, body, limitMs, AtomicReference(Wire.NOT_SENT)) }
                ?: return not("TIMEOUT", true)
        } catch (e: BadHeader) {
            return not("BAD_KEY", true)
        } catch (e: OutboundRefused) {
            return not("SWITCHED_OFF", true)
        } catch (e: LongNumberRefused) {
            return not("LONG_NUMBER", false)
        } catch (e: UncheckedText) {
            return not("LONG_NUMBER", false)
        } catch (e: IOException) {
            return not(if (e is java.net.SocketTimeoutException) "TIMEOUT" else "NETWORK", true)
        }
        if (reply.status !in 200..299) {
            Dbg.event(DbgComponent.OUTBOUND, DbgCode.MODEL_HTTP, n1 = reply.status, n2 = 0)
            val again = reply.status == 429 || reply.status >= 500 || reply.status in setOf(401, 403, 408, 409)
            return not(errorCode(reply), again)
        }
        return Received.parse(reply.body)?.let { Asked.Got(it) } ?: not("BAD_REPLY", false)
    }

    /** What a good reply gives. [usage] is everything paid for the note. */
    private fun result(text: SendableText, received: Received, usage: ModelUsage): ExtractResult {
        when (received.stop) {
            "end_turn" -> Unit
            "max_tokens" -> return failed("MAX_TOKENS", false)
            "refusal" -> return failed("REFUSED", false)
            else -> return failed("STOPPED_OTHER", false)
        }
        val items = FilingJson.parse(received.text) ?: return failed("BAD_REPLY", false)
        val offered = (1..text.context.related.size.coerceAtMost(app.stash.domain.FilerShape.MAX_RELATED)).toSet()
        val records = FilingChecks.check(items, text.value, offered).items.map { it.toRecord() }
        if (records.isEmpty()) return failed("NO_ITEMS", false)
        return ExtractResult.Ok(
            records, ExtractionJson.serialise(records),
            tokensIn = usage.prompt.toInt(), tokensOut = usage.output.toInt(),
        )
    }

    private fun failed(code: String, retryable: Boolean) = ExtractResult.Failed(code, retryable)

    companion object {
        const val TIMEOUT_MS = 30_000L
        /** Card 65: a reply with four times the room may take longer. */
        const val TIMEOUT_AGAIN_MS = 120_000L
    }
}
