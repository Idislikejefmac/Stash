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

/** Card 46 item 8: the scoring run with a fake service, so that the command is known to work before it is paid for. */
@RunWith(RobolectricTestRunner::class)
class FilerScoreTest {
    private fun note(id: String, text: String, privacy: String = "no", held: Boolean = false) =
        EvalCorpus.Note(id, 40.0 - id.drop(1).toInt(), text, privacy, emptyList(), held, emptyList())

    private val notes = listOf(
        note("n001", "The Alvarinho is lovely with fish"),
        note("n002", "A secret thing", privacy = "said"),
        note("n003", "Held out words", held = true),
        note("n004", "I saw a heron by the canal"),
    )

    @Test fun itFilesCountsRecordsAndReplays() {
        val bodies = mutableListOf<String>()
        val service = HttpPoster { r ->
            bodies += r.body
            val asked = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            val item = JSONObject(
                """{"type":"musing","title":"A thought","quote":"","topic":null,"tags":[],"people":[],"place":"","thing":"","where":"",
                   "direction":null,"when":null,"readings":[],"other_words":[],"link":null,"sure":"low"}""",
            ).put("quote", asked.getString("note"))
            HttpReply(
                200, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", JSONObject().put("items", JSONArray().put(item)).toString())))
                    .put("stop_reason", "end_turn").put("usage", JSONObject().put("input_tokens", 10_000).put("output_tokens", 1_000)).toString(),
            )
        }
        val recorder = AssistantScore.Recorder(service)
        val said = mutableListOf<String>()
        val asked = mutableListOf<String>()
        assertEquals(2, FilerScore.run(notes, FilerScore.Options(cases = 5), recorder.poster, "secret-key", { asked += it; recorder.question = it }) { said += it })
        assertEquals(listOf("n001", "n004"), asked)
        assertEquals(2, bodies.size)
        assertFalse(bodies.any { "secret thing" in it || "Held out" in it })
        assertTrue(said.toString(), said.any { it == "tokens: 20000 in, 2000 out; cost \$0.00300, \$0.00150 a note" })
        assertFalse((said + recorder.json()).any { "secret-key" in it })

        val again = AssistantScore.Replayer(recorder.json())
        assertEquals(2, FilerScore.run(notes, FilerScore.Options(cases = 5), again.poster, "x", { again.question = it }) { })
        assertEquals("nothing was sent for the replay", 2, bodies.size)
    }

    @Test fun noTestTaskCanRunItAndOnlyMainStartsIt() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("""tasks.withType<Test>().configureEach { exclude("**/FilerScoreRun*") }"""))
        assertEquals(null, System.getProperty(FilerScoreRun.STARTED))
        assertEquals(FilerScore.Options(5, 3, null), FilerScore.Options.parse(arrayOf("cases=5", "maxCents=3")))
    }
}
