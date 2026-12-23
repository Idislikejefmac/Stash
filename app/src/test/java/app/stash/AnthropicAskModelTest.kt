package app.stash

import app.stash.ask.AskScript
import app.stash.ask.ModelTurn
import app.stash.ask.ToolReply
import app.stash.domain.ModelUsage
import app.stash.domain.OutDay
import app.stash.domain.OutFields
import app.stash.domain.OutList
import app.stash.domain.OutNumber
import app.stash.domain.OutTexts
import app.stash.domain.Outbound
import app.stash.domain.OutboundGate
import app.stash.domain.OutboundRefused
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.HttpRequest
import app.stash.model.hosted.anthropic.AnthropicAskModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Card 42 item 1: the requests as they go out, and what is made of every kind of reply. No network: hand-written replies. */
class AnthropicAskModelTest {
    private val sent = mutableListOf<HttpRequest>()
    private val used = mutableListOf<ModelUsage>()
    private val waits = mutableListOf<Long>()

    private fun model(gate: OutboundGate = OutboundGate { }, key: String? = "test-key", replies: List<() -> HttpReply>): AnthropicAskModel {
        val left = replies.toMutableList()
        return AnthropicAskModel(GatedPoster(gate, HttpPoster { r -> sent += r; left.removeAt(0)() }), { key }, { used += it }, io = { it.run() }, pause = { waits += it })
    }

    private fun reply(stop: String, vararg blocks: String, inTokens: Int = 1200, outTokens: Int = 80) = HttpReply(
        200, """{"id":"msg_1","type":"message","role":"assistant","content":[${blocks.joinToString(",")}],"stop_reason":"$stop",
            "usage":{"input_tokens":$inTokens,"output_tokens":$outTokens,"cache_creation_input_tokens":0,"cache_read_input_tokens":0}}""",
    )

    private val thinking = """{"type":"thinking","thinking":"","signature":"EqQBCkYIBxgCKkA5550142555014299/=="}"""
    private val search = """{"type":"tool_use","id":"toolu_01","name":"search","input":{"words":["spare key","key"]}}"""
    private val done = """{"type":"text","text":"{\"status\":\"no_note\",\"answer\":\"\",\"quotes\":[]}"}"""

    private val texts = OutTexts()
    private fun first() = OutFields(
        "today" to OutDay(LocalDate.of(2026, 12, 23)), "question" to texts.words("where is the spare key"),
        "notes" to OutList(listOf(OutFields("note" to OutNumber(1), "date" to OutDay(LocalDate.of(2026, 12, 3)), "text" to texts.words("Rick is on 555 0142,\n\"call\" him")))),
    )

    private fun one(vararg replies: () -> HttpReply): ModelTurn = runBlocking { model(replies = replies.toList()).begin(AskScript.CURRENT, first()).next(emptyList(), 30_000) }

    /** JSON as maps and lists, which compare by what they hold. */
    private fun plain(v: Any?): Any? = when (v) {
        is JSONObject -> v.keys().asSequence().associateWith { plain(v.get(it)) }
        is JSONArray -> (0 until v.length()).map { plain(v.get(it)) }
        else -> v
    }

    @Test fun theRequestIsTheStoredOne() = runBlocking {
        val talk = model(replies = listOf({ reply("tool_use", thinking, search) }, { reply("end_turn", done) })).begin(AskScript.CURRENT, first())
        val calls = talk.next(emptyList(), 30_000) as ModelTurn.Calls
        assertEquals("search", calls.calls.single().name)
        assertTrue(talk.next(listOf(ToolReply("toolu_01", OutFields("notes" to OutList(emptyList()), "left_out" to OutNumber(0)))), 20_000) is ModelTurn.Reply)
        val file = File("src/test/resources/assistant/second_request.json")
        val now = JSONObject(sent[1].body)
        if (!file.exists()) File("build/second_request.json").writeText(now.toString(2))
        assertTrue("the request changed: see $file", file.exists() && plain(now) == plain(JSONObject(file.readText())))

        assertEquals("https://api.anthropic.com/v1/messages", sent[1].url)
        assertEquals(mapOf("x-api-key" to "test-key", "anthropic-version" to "2026-10-21", "content-type" to "application/json"), sent[1].headers)
        assertEquals(Outbound.ANSWER_QUESTION, sent[1].kind)
        assertTrue(sent[1].timeoutMs in 15_000..20_000)
        // Nothing the service answers with 400: no sampling, no forced tool, no fallback, thinking left on.
        for (k in listOf("temperature", "top_p", "top_k", "fallbacks", "thinking")) assertFalse(k, now.has(k))
        assertFalse("the key is in no log line", sent[1].toString().contains("test-key"))
    }

    @Test fun theSecondRequestOnlyAddsToTheFirstAndTheReplyGoesBackAsItCame() = runBlocking {
        val talk = model(replies = listOf({ reply("tool_use", thinking, search) }, { reply("end_turn", done) })).begin(AskScript.CURRENT, first())
        talk.next(emptyList(), 30_000)
        talk.next(listOf(ToolReply("toolu_01", OutFields("error" to texts.words("no")), failed = true)), 30_000)
        val (a, b) = sent.map { JSONObject(it.body) }
        val before = a.remove("messages") as JSONArray
        val after = b.remove("messages") as JSONArray
        assertEquals(plain(a), plain(b))
        assertEquals(plain(before.getJSONObject(0)), plain(after.getJSONObject(0)))
        assertEquals(3, after.length())
        assertEquals(plain(JSONArray("[$thinking,$search]")), plain(after.getJSONObject(1).getJSONArray("content")))
        val result = after.getJSONObject(2).getJSONArray("content").getJSONObject(0)
        assertEquals("tool_result", result.getString("type")); assertEquals("toolu_01", result.getString("tool_use_id")); assertTrue(result.getBoolean("is_error"))
        assertFalse(sent.any { it.body.contains("555 0142") })
        assertTrue("letter for letter", sent[1].body.startsWith(sent[0].body.removeSuffix("]}")))
    }

    @Test fun theSchemasKeepToWhatThisModelTakes() {
        val tools = AskScript.CURRENT.tools
        assertEquals(listOf("search", "open_note", "list", "history"), tools.map { it.name })
        var optional = 0
        fun walk(o: JSONObject) {
            for (bad in listOf("oneOf", "nullable", "minimum", "maximum", "minItems", "maxItems")) assertFalse(bad, o.has(bad))
            if (o.optString("type") == "object") {
                assertFalse(o.getBoolean("additionalProperties"))
                val props = o.getJSONObject("properties")
                optional += props.length() - o.getJSONArray("required").length()
                props.keys().forEach { walk(props.getJSONObject(it)) }
            }
            o.optJSONObject("items")?.let(::walk)
        }
        tools.forEach { walk(JSONObject(it.schemaJson)) }
        walk(JSONObject(AskScript.CURRENT.replySchemaJson))
        assertTrue("$optional optional", optional in 1..24)
    }

    @Test fun eachWayAReplyCanStop() {
        fun code(r: HttpReply) = (one({ r }) as ModelTurn.Failed).code
        assertEquals("MAX_TOKENS", code(reply("max_tokens", thinking)))
        assertEquals("REFUSED", code(reply("refusal")))
        for (other in listOf("pause_turn", "stop_sequence", "model_context_window_exceeded", "server_timeout", "schema_enforcement_failed", "")) {
            assertEquals(other, "STOPPED_OTHER", code(reply(other, search)))
        }
        assertEquals("EMPTY_REPLY", code(reply("end_turn", thinking)))
        assertEquals("BAD_REPLY", code(reply("tool_use", thinking)))
        assertEquals(10, used.size) // every one of them was charged for
        assertTrue(used.all { it == ModelUsage(1200, 80) })
        assertEquals("BAD_REPLY", code(HttpReply(200, "<html>")))
        assertEquals(10, used.size)
        assertTrue(one({ reply("end_turn", thinking, done) }) is ModelTurn.Reply)
        assertTrue(waits.isEmpty())
    }

    private fun error(status: Int, headers: Map<String, String> = emptyMap(), code: String? = null) = {
        HttpReply(status, """{"type":"error","error":{"type":"x","message":"m"${code?.let { ""","details":{"error_code":"$it"}""" }.orEmpty()}},"request_id":"r"}""", headers)
    }

    @Test fun errorsThatWillNotPassAreNotSentAgain() {
        for (s in listOf(400, 401, 402, 403, 404, 413)) {
            sent.clear()
            assertEquals("HTTP_$s", (one(error(s)) as ModelTurn.Failed).code)
            assertEquals(1, sent.size)
        }
        sent.clear()
        assertEquals("HTTP_500", (one(error(500, mapOf("x-should-retry" to "false"))) as ModelTurn.Failed).code)
        assertEquals("ACCOUNT_LIMIT", (one(error(429, code = "enforced_spend_limit_reached")) as ModelTurn.Failed).code)
        assertEquals(2, sent.size)
        assertTrue(waits.isEmpty()); assertTrue(used.isEmpty())
    }

    @Test fun aBusyServiceIsAskedAgainAFewTimes() {
        for (s in listOf(429, 500, 503, 529)) {
            sent.clear(); waits.clear()
            assertTrue(one(error(s), { reply("end_turn", done) }) is ModelTurn.Reply)
            assertEquals(listOf(500L), waits)
            assertEquals("the same request", sent[0].body, sent[1].body)
        }
        sent.clear(); waits.clear()
        assertEquals("HTTP_529", (one(error(529), error(529), error(529)) as ModelTurn.Failed).code)
        assertEquals(3, sent.size); assertEquals(listOf(500L, 1000L), waits)
        waits.clear()
        one(error(429, mapOf("retry-after" to "3")), { reply("end_turn", done) })
        assertEquals(listOf(3000L), waits)
        waits.clear()
        assertEquals("longer than there is", "HTTP_429", (one(error(429, mapOf("retry-after" to "60"))) as ModelTurn.Failed).code)
        assertTrue(waits.isEmpty())
    }

    @Test fun noReplyNoKeyOrSwitchedOff() = runBlocking {
        assertEquals("NETWORK", (one({ throw IOException("offline") }) as ModelTurn.Failed).code)
        assertEquals("TIMEOUT", (one({ throw java.net.SocketTimeoutException() }) as ModelTurn.Failed).code)
        sent.clear()
        assertEquals("NO_KEY", (model(key = null, replies = emptyList()).begin(AskScript.CURRENT, first()).next(emptyList(), 1000) as ModelTurn.Failed).code)
        val off = OutboundGate { throw OutboundRefused(it) }
        assertEquals("SWITCHED_OFF", (model(gate = off, replies = emptyList()).begin(AskScript.CURRENT, first()).next(emptyList(), 1000) as ModelTurn.Failed).code)
        assertEquals("TIMEOUT", (model(replies = emptyList()).begin(AskScript.CURRENT, first()).next(emptyList(), 0) as ModelTurn.Failed).code)
        assertTrue(sent.isEmpty())
    }

    @Test fun aKeyThatCannotGoInAHeaderIsRefusedBeforeAnythingIsCountedAsSent() = runBlocking {
        var permitted = 0
        for (key in listOf("sk-ab cd", "sk-ab\ncd", "sk-ab\u00e9", "sk-abcd\r")) {
            val talk = model(gate = { permitted++ }, key = key, replies = emptyList()).begin(AskScript.CURRENT, first())
            assertEquals("BAD_KEY", (talk.next(emptyList(), 30_000) as ModelTurn.Failed).code)
            assertFalse(talk.wentOut)
        }
        assertEquals(0, permitted); assertTrue(sent.isEmpty()); assertTrue(used.isEmpty())
    }

    /** One turn over a poster that writes the body ([writes]) and then fails: what was counted, and whether it went. */
    private fun failing(writes: Boolean, e: IOException): Pair<List<ModelUsage>, Boolean> = runBlocking {
        used.clear()
        val poster = HttpPoster { r -> if (writes) r.onSending(); sent += r; throw e }
        val talk = AnthropicAskModel(GatedPoster({ }, poster), { "k" }, { used += it }, io = { it.run() }).begin(AskScript.CURRENT, first())
        talk.next(emptyList(), 30_000)
        used.toList() to talk.wentOut
    }

    @Test fun aRequestThatTimedOutAfterItWasWrittenIsCountedByItsLength() {
        val (counted, went) = failing(true, java.net.SocketTimeoutException())
        assertTrue(went)
        assertEquals(listOf(ModelUsage(sent.last().body.length / 3L, 0)), counted)
        assertEquals("nothing was written", emptyList<ModelUsage>() to false, failing(false, java.net.SocketTimeoutException()))
        assertEquals("not a timeout or a stop", emptyList<ModelUsage>() to true, failing(true, IOException("reset")))
    }

    /** A question stopped while the poster is at work, before or after it began to write the body. */
    private fun stopped(afterWriting: Boolean): Pair<Boolean, Boolean> = runBlocking {
        used.clear()
        val open = CountDownLatch(1)
        val broken = CountDownLatch(1)
        val over = CountDownLatch(1)
        var written = false
        val poster = HttpPoster { r ->
            try {
                r.onOpen { broken.countDown() }
                if (afterWriting) { r.onSending(); written = true }
                open.countDown()
                assertTrue(broken.await(10, TimeUnit.SECONDS))
                if (!afterWriting) { r.onSending(); written = true }
                throw IOException("broken off")
            } finally {
                over.countDown()
            }
        }
        val io = java.util.concurrent.Executors.newFixedThreadPool(2)
        val talk = AnthropicAskModel(GatedPoster({ }, poster), { "k" }, { used += it }, io = io).begin(AskScript.CURRENT, first())
        val job = launch(Dispatchers.Default) { talk.next(emptyList(), 30_000) }
        assertTrue(open.await(10, TimeUnit.SECONDS))
        job.cancel()
        job.join()
        assertTrue(over.await(10, TimeUnit.SECONDS))
        io.shutdown()
        assertTrue(io.awaitTermination(10, TimeUnit.SECONDS))
        written to talk.wentOut
    }

    @Test fun aQuestionStoppedIsCountedOnlyIfItsBodyWasBeingWritten() {
        assertEquals(true to true, stopped(afterWriting = true))
        assertEquals(1, used.size); assertTrue(used.single().input > 0)
        assertEquals("the write is refused once stopped", false to false, stopped(afterWriting = false))
        assertTrue(used.isEmpty())
    }

    @Test fun stoppingBreaksTheConnectionOffAndALateReplyIsStillCounted() = runBlocking {
        val open = CountDownLatch(1)
        val broken = CountDownLatch(1)
        val counted = CountDownLatch(1)
        val poster = HttpPoster { r ->
            r.onOpen { broken.countDown() }
            open.countDown()
            assertTrue(broken.await(10, TimeUnit.SECONDS))
            reply("end_turn", done)
        }
        val m = AnthropicAskModel(GatedPoster({ }, poster), { "k" }, { used += it; counted.countDown() })
        val job = launch(Dispatchers.Default) { m.begin(AskScript.CURRENT, first()).next(emptyList(), 30_000) }
        assertTrue(open.await(10, TimeUnit.SECONDS))
        job.cancel()
        assertTrue(broken.await(10, TimeUnit.SECONDS))
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(counted.await(10, TimeUnit.SECONDS))
        assertEquals(ModelUsage(1200, 80), used.single())
    }
}
