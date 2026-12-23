package app.stash

import app.stash.domain.Outbound
import app.stash.model.hosted.BadHeader
import app.stash.model.hosted.HttpRequest
import app.stash.model.hosted.UrlConnectionPoster
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Card 42: the connection itself, against a server on this machine only. All text is invented. */
class UrlConnectionPosterTest {
    private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))

    /** What each connection sent, head and body, once it has been answered or closed. */
    private val got = CopyOnWriteArrayList<String>()
    private var status = "200 OK"

    private val serving = thread {
        while (true) {
            val s = try { server.accept() } catch (e: IOException) { break }
            s.use {
                s.soTimeout = 5_000
                val all = ByteArrayOutputStream()
                try {
                    val input = s.getInputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        all.write(buffer, 0, n)
                        val text = all.toString("UTF-8")
                        val length = Regex("(?i)content-length: (\\d+)").find(text)?.groupValues?.get(1)?.toInt()
                        if (length != null && "\r\n\r\n" in text && text.substringAfter("\r\n\r\n").toByteArray().size >= length) {
                            s.getOutputStream().write("HTTP/1.1 $status\r\nRetry-After: 3\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
                            break
                        }
                    }
                } catch (e: IOException) {
                    // The other end went away.
                }
                got += all.toString("UTF-8")
            }
        }
    }

    @After fun tearDown() {
        server.close()
        serving.join(10_000)
    }

    private val body = """{"note":"the spare key is under the blue pot"}"""

    private fun request(key: String = "test-key", onOpen: (() -> Unit) -> Unit = {}, onSending: () -> Unit = {}) = HttpRequest(
        Outbound.ANSWER_QUESTION, "http://127.0.0.1:${server.localPort}/v1", mapOf("x-api-key" to key, "content-type" to "application/json"),
        body, 5_000, onOpen, onSending,
    )

    /** Waits for the server to finish with whatever connected, then says what it received. */
    private fun received(): List<String> {
        tearDown()
        return got.toList()
    }

    @Test fun theHeadersAndBodyGoAndTheReplyComesBack() {
        var writing = 0
        val r = UrlConnectionPoster().post(request(onSending = { writing++ }))
        assertEquals(200, r.status); assertEquals("ok", r.body); assertEquals("3", r.headers["retry-after"])
        assertEquals(1, writing)
        val sent = received().single()
        assertTrue(sent.startsWith("POST /v1 "))
        assertTrue(sent.contains("x-api-key: test-key", ignoreCase = true))
        assertEquals(body, sent.substringAfter("\r\n\r\n"))
    }

    @Test fun anErrorReplyIsReadToo() {
        for (s in listOf("401 Unauthorized", "429 Too Many Requests")) {
            status = s
            assertEquals(s.substringBefore(' ').toInt(), UrlConnectionPoster().post(request()).status)
        }
    }

    @Test fun stoppedBeforeTheConnectionIsMadeTheServerGetsNoBody() {
        var writing = 0
        val e = runCatching { UrlConnectionPoster().post(request(onOpen = { abort -> abort() }, onSending = { writing++ })) }.exceptionOrNull()
        assertTrue(e.toString(), e is IOException)
        assertEquals(0, writing)
        assertFalse(received().any { "spare key" in it })
    }

    @Test fun refusedAtTheLastMomentTheServerGetsNoBody() {
        val e = runCatching { UrlConnectionPoster().post(request(onSending = { throw IOException("stopped") })) }.exceptionOrNull()
        assertEquals("stopped", e?.message)
        assertFalse(received().any { "spare key" in it })
    }

    @Test fun aKeyTheConnectionWillNotTakeSaysNothingAboutItself() {
        val e = runCatching { UrlConnectionPoster().post(request(key = "made-up\nsecond-line")) }.exceptionOrNull()
        assertTrue(e.toString(), e is BadHeader)
        assertNull(e!!.message); assertNull(e.cause)
        assertTrue(received().isEmpty())
    }
}
