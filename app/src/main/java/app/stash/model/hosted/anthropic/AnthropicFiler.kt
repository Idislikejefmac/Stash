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
 * Card 46 item 5: files one note with one request. It does not try again by itself: the pipeline's `RetryPolicy` does.
 *
 * **Nothing in the app makes one.** Card 49 plugs it in, behind its own switch; until then a test (`FilerStaysOffTest`)
 * fails if any file of the app does.
 */
class AnthropicFiler(
    private val poster: GatedPoster,
    private val apiKey: () -> String?,
    /** Told of every reply that came with a count of tokens, whatever became of it. */
    private val onUsage: (ModelUsage) -> Unit,
    private val io: Executor = Dispatchers.IO.asExecutor(),
    private val timeoutMs: Long = TIMEOUT_MS,
) : Extractor {
    override val name = "anthropic-filer-${FilerScript.VERSION}"

    override suspend fun extract(text: SendableText): ExtractResult {
        // A missing or unusable key can be put right, so the note is left to be tried again, as a refused key is.
        val key = apiKey() ?: return failed("NO_KEY", true)
        if (!keyFits(key)) return failed("BAD_KEY", true)
        val reply = try {
            val body = FilerRequest.body(text)
            val call = MessagesCall(poster, key, onUsage, io)
            withTimeoutOrNull(timeoutMs) { call.send(Outbound.EXTRACT_NOTE, body, timeoutMs, AtomicReference(Wire.NOT_SENT)) }
                ?: return failed("TIMEOUT", true)
        } catch (e: BadHeader) {
            return failed("BAD_KEY", true)
        } catch (e: OutboundRefused) {
            return failed("SWITCHED_OFF", true)
        } catch (e: LongNumberRefused) {
            return failed("LONG_NUMBER", false)
        } catch (e: UncheckedText) {
            return failed("LONG_NUMBER", false)
        } catch (e: IOException) {
            return failed(if (e is java.net.SocketTimeoutException) "TIMEOUT" else "NETWORK", true)
        }
        if (reply.status !in 200..299) {
            Dbg.event(DbgComponent.OUTBOUND, DbgCode.MODEL_HTTP, n1 = reply.status, n2 = 0)
            val again = reply.status == 429 || reply.status >= 500 || reply.status in setOf(401, 403, 408, 409)
            return failed(errorCode(reply), again)
        }
        val received = Received.parse(reply.body) ?: return failed("BAD_REPLY", false)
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
            tokensIn = received.usage.prompt.toInt(), tokensOut = received.usage.output.toInt(),
        )
    }

    private fun failed(code: String, retryable: Boolean) = ExtractResult.Failed(code, retryable)

    companion object {
        const val TIMEOUT_MS = 30_000L
    }
}
