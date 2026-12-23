package app.stash.model.hosted

import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.NumberBlanking
import app.stash.domain.Outbound
import app.stash.domain.OutboundGate
import app.stash.domain.OutValue
import app.stash.domain.texts
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/*
 * The ONLY code in the app allowed to open a network connection (see README), with the adapter in `anthropic/`, which
 * builds what is sent. Never audio, location or pictures.
 */

/**
 * The body of a request. Its JSON is written by a provider's adapter; [texts] is every value in it that came from
 * the owner's notes or question, each of a type only the number-blanking code can make (card 42 item 2).
 */
class OutBody internal constructor(internal val json: String, internal val values: List<OutValue>)

/** One request as the wire sees it. */
class HttpRequest(
    val kind: Outbound,
    val url: String,
    val headers: Map<String, String>,
    val body: String,
    val timeoutMs: Int,
    /** Given a way to break the connection off as soon as there is one. */
    val onOpen: (abort: () -> Unit) -> Unit = {},
    /** Called just before the first byte of the body is written. It may throw, and then none of it is. */
    val onSending: () -> Unit = {},
) {
    /** Never the headers (the key is there) and never the body. */
    override fun toString() = "HttpRequest(${kind.name}, ${body.length} chars)"
}

/** Any reply that arrived, an error's too. Header names are in lower case. */
class HttpReply(val status: Int, val body: String, val headers: Map<String, String> = emptyMap()) {
    override fun toString() = "HttpReply($status, ${body.length} chars)"
}

/** Minimal HTTP seam so the request/response handling can be tested with no network. Blocking. */
fun interface HttpPoster {
    /** Returns whatever reply arrives, or throws [java.io.IOException] when none does. */
    fun post(request: HttpRequest): HttpReply
}

/**
 * The poster the app uses; [UrlConnectionPoster] alone is never handed to a feature. It takes only an [OutBody], checks
 * every text in it once more, refuses a request whose kind is not allowed right now before [inner] can open anything,
 * and counts the ones it lets through.
 *
 * Until card 42 the whole body was searched for six digits. A date, a list of note numbers or an id is one by that
 * rule, so the check is now made on each piece of text by itself.
 */
class GatedPoster(private val gate: OutboundGate, private val inner: HttpPoster) {
    fun post(
        kind: Outbound, url: String, headers: Map<String, String>, body: OutBody, timeoutMs: Int = 15_000,
        onOpen: (abort: () -> Unit) -> Unit = {}, onSending: () -> Unit = {},
    ): HttpReply {
        if (body.values.any { v -> v.texts().any { NumberBlanking.holdsLongNumber(it.value) } }) {
            Dbg.event(DbgComponent.OUTBOUND, DbgCode.LONG_NUMBER_REFUSED, n1 = kind.ordinal)
            throw LongNumberRefused(kind)
        }
        gate.permit(kind)
        return inner.post(HttpRequest(kind, url, headers, body.json, timeoutMs, onOpen, onSending))
    }
}

/** A request with text that still held a long number. It never left the phone. */
class LongNumberRefused(val kind: Outbound) : IllegalStateException("outbound refused, long number: ${kind.name}")

/**
 * A header the connection will not take: a key with a line break or a letter outside ASCII. Nothing was sent. It carries
 * no message and no cause on purpose, since the platform's own message can hold the key.
 */
class BadHeader : IllegalStateException()

class UrlConnectionPoster : HttpPoster {
    override fun post(request: HttpRequest): HttpReply {
        val c = URL(request.url).openConnection() as HttpURLConnection
        // disconnect() does nothing to a connection that is not made yet, so stopping is also remembered and looked at.
        val stopped = AtomicBoolean()
        fun goOn() { if (stopped.get()) throw IOException("stopped") }
        val bytes = request.body.toByteArray(Charsets.UTF_8)
        try {
            c.requestMethod = "POST"
            c.connectTimeout = request.timeoutMs
            c.readTimeout = request.timeoutMs
            c.instanceFollowRedirects = false // the key goes to the address named and nowhere else
            c.useCaches = false
            c.doOutput = true
            try {
                request.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            } catch (e: IllegalArgumentException) {
                throw BadHeader()
            }
            // Written straight to the connection, not held back, and never sent a second time by the platform.
            c.setFixedLengthStreamingMode(bytes.size)
            request.onOpen { stopped.set(true); c.disconnect() }
            goOn()
            c.connect()
            goOn()
            c.outputStream.use { out ->
                goOn()
                request.onSending()
                out.write(bytes)
            }
            goOn()
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val headers = c.headerFields.orEmpty().entries.filter { it.key != null }
                .associate { it.key.lowercase() to it.value.firstOrNull().orEmpty() }
            return HttpReply(code, text, headers)
        } finally {
            c.disconnect()
        }
    }
}
