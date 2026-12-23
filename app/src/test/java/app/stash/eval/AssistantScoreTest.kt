package app.stash.eval

import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Card 42 item 11: the scoring run with a fake service, so that the command is known to work before it is paid for. */
@RunWith(RobolectricTestRunner::class)
class AssistantScoreTest {
    private val notes = listOf(EvalCorpus.Note("n001", 40.0, "Priya said the Alvarinho is lovely with fish", "no", emptyList(), false, emptyList()))
    private fun q(id: String, held: Boolean = false) =
        EvalCorpus.Question(id, "g", "which drink goes with fish, a wine perhaps", listOf("n001"), listOf("Alvarinho"), emptyList(), false, false, held)
    private val questions = listOf(q("q001"), q("q002", held = true), q("q003"), q("q004"))

    private fun reply(stop: String, block: JSONObject) = HttpReply(
        200, JSONObject().put("content", JSONArray().put(block)).put("stop_reason", stop)
            .put("usage", JSONObject().put("input_tokens", 10_000).put("output_tokens", 1_000)).toString(),
    )

    @Test fun itAsksMarksCountsRecordsAndReplays() {
        var sent = 0
        val service = HttpPoster {
            if (sent++ % 2 == 0) reply("tool_use", JSONObject().put("type", "tool_use").put("id", "t").put("name", "search").put("input", JSONObject("""{"words":["wine","fish"]}""")))
            else reply("end_turn", JSONObject().put("type", "text").put("text", """{"status":"answered","answer":"The Alvarinho is lovely with fish.","quotes":[{"note":1,"text":"Alvarinho is lovely with fish"}]}"""))
        }
        val recorder = AssistantScore.Recorder(service)
        val said = mutableListOf<String>()
        val asked = mutableListOf<String>()
        val r = AssistantScore.run(notes, questions, AssistantScore.Options(cases = 2), recorder.poster, "secret-key", { asked += it; recorder.question = it }) { said += it }
        assertEquals(listOf("q001", "q003"), asked)
        assertEquals(4, sent)
        assertTrue(said.toString(), r.all { it.byModel && it.code == null && !it.observed.inventedQuote })
        assertTrue(said.any { it == "tokens: 40000 in, 4000 out; cost \$0.00600" })
        assertFalse((said + recorder.json()).any { "secret-key" in it })

        val again = AssistantScore.Replayer(recorder.json())
        val r2 = AssistantScore.run(notes, questions, AssistantScore.Options(cases = 3), again.poster, "x", { again.question = it }) { }
        assertEquals(listOf(true, true, false), r2.map { it.byModel })
        assertEquals("NETWORK", r2.last().code)
        assertEquals("the replies are used up, so the service was not asked", 4, sent)

        // The limit stops it between questions: 0.3 cents each, 1 cent in all.
        val many = (1..9).map { q("q10$it") }
        sent = 0
        assertEquals(4, AssistantScore.run(notes, many, AssistantScore.Options(cases = 9, maxCents = 1), service, "x", { }) { }.size)
    }

    @Test fun noTestTaskCanRunItAndOnlyMainStartsIt() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("""tasks.withType<Test>().configureEach { exclude("**/AssistantScoreRun*") }"""))
        assertEquals(null, System.getProperty(AssistantScoreRun.STARTED))
        assertEquals(AssistantScore.Options(5, 3, null), AssistantScore.Options.parse(arrayOf("cases=5", "maxCents=3")))
    }
}
