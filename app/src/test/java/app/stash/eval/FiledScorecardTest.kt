package app.stash.eval

import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** Card 49: the scorecard's filed run, with invented notes and a pretend service. Nothing is sent. */
@RunWith(RobolectricTestRunner::class)
class FiledScorecardTest {
    private fun note(id: String, daysAgo: Double, text: String, privacy: String = "no") =
        EvalCorpus.Note(id, daysAgo, text, privacy, emptyList(), false, emptyList())

    private val notes = listOf(
        note("n901", 3.0, "The stapler is in the hall cupboard"),
        note("n902", 2.0, "I moved the stapler to the desk drawer"),
        note("n903", 1.0, "Private note the spare key is under the mat", privacy = "said"),
    )
    private val asked = EvalCorpus.Question("q901", "test", "Where is the zorbulator?", emptyList(), emptyList(), emptyList(), false, false)

    private fun request(body: String) = JSONObject(
        JSONObject(body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"),
    )

    /** A hand-written reply: a fact with a topic, linked to the first related item when there is one. */
    private fun reply(body: String): HttpReply {
        val said = request(body)
        val item = JSONObject(
            """{"type":"fact","title":"Filed","topic":"zorbulator","tags":[],"people":[],"place":"","thing":"","where":"","direction":null,
               "when":null,"readings":[],"other_words":["zorbulator"],"link":null,"sure":"high","act":"none","things":[],"place_kinds":[],"now":false}""",
        ).put("quote", said.getString("note"))
        if (said.optJSONArray("related")?.length() ?: 0 > 0) item.put("link", JSONObject().put("kind", "corrects").put("to", 1))
        val text = JSONObject().put("items", JSONArray().put(item)).toString()
        return HttpReply(
            200, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text))).put("stop_reason", "end_turn")
                .put("usage", JSONObject().put("input_tokens", 500).put("output_tokens", 80)).toString(),
        )
    }

    private val bodies = mutableListOf<String>()

    private fun recorded(): String {
        val recording = FiledScorecard.Recording(HttpPoster { bodies += it.body; reply(it.body) })
        UnderstandingScorecard.run(notes, emptyList(), filing = Filing(recording.poster, "pretend"))
        return recording.json()
    }

    @Test fun aReplayFilesTheNotesAsRecordedAndNeverAsksForAPrivateOne() {
        val file = recorded()
        assertEquals(2, bodies.size)
        assertFalse(bodies.any { "spare key" in it })
        assertTrue("the later note is offered the earlier one", request(bodies[1]).getJSONArray("related").length() == 1)

        val replay = FiledScorecard.Replay(file)
        val filing = Filing(replay.poster)
        val run = UnderstandingScorecard.run(notes, listOf(asked), filing = filing)
        assertEquals(2, filing.filed)
        assertEquals(0, replay.missing)
        assertEquals(0, replay.unused)
        // The model's words are searched: the ordinary run cannot find this.
        assertEquals(listOf("n901", "n902").toSet(), run.questions.single().observed.listed.toSet())
        assertTrue(UnderstandingScorecard.run(notes, listOf(asked)).questions.single().observed.listed.isEmpty())
    }

    @Test fun aRequestThatWasNotRecordedIsCountedAndTheNoteStaysWithTheRules() {
        val replay = FiledScorecard.Replay(recorded())
        val changed = notes.map { if (it.id == "n901") it.copy(text = "The stapler is in the garage") else it }
        val filing = Filing(replay.poster)
        UnderstandingScorecard.run(changed, emptyList(), filing = filing)
        // The changed note, and the later one, whose related item changed with it: neither gets the other's reply.
        assertEquals(2, replay.missing)
        assertEquals(2, replay.unused)
        assertEquals(0, filing.filed)
    }

    @Test fun aFailedRequestIsNotKeptAndTheSameRequestIsPaidForOnce() {
        var calls = 0
        val recording = FiledScorecard.Recording(HttpPoster { calls++; if (calls == 1) HttpReply(529, "{}") else reply(it.body) })
        val filing = Filing(recording.poster, "pretend")
        val one = listOf(notes[0])
        UnderstandingScorecard.run(one, emptyList(), filing = filing)
        assertEquals(1, recording.unanswered)
        assertEquals(0, JSONObject(recording.json()).getJSONObject("byRequest").length())
        repeat(2) { UnderstandingScorecard.run(one, emptyList(), filing = filing) }
        assertEquals(2, calls)

        val down = FiledScorecard.Recording(HttpPoster { throw IOException("no network") })
        UnderstandingScorecard.run(one, emptyList(), filing = Filing(down.poster, "pretend"))
        assertEquals(1, down.unanswered)
    }

    @Test fun aFileThatIsNotAScorecardRecordingIsRefused() {
        for (bad in listOf("""{"model":"x","replies":{}}""", "{}")) {
            try {
                FiledScorecard.Replay(bad)
                fail("$bad was accepted")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message, "scoreFiler -Pset=scorecard" in e.message!!)
            }
        }
    }

    /** The whole corpus twice, with no question: the requests must come out the same every time, or no replay could work. */
    @Test fun theCorpusAsksTheSameThingsEveryRun() {
        val corpus = EvalCorpus.notes()
        val file = run {
            val recording = FiledScorecard.Recording(HttpPoster { reply(it.body) })
            FiledScorecard.record(corpus, recording, "pretend", 100_000) { }
            recording.json()
        }
        repeat(2) {
            val replay = FiledScorecard.Replay(file)
            val filing = Filing(replay.poster)
            UnderstandingScorecard.run(corpus.filter { it.probe }, emptyList(), filing = filing)
            UnderstandingScorecard.run(corpus, emptyList(), filing = filing)
            assertEquals(0, replay.missing)
            assertEquals(0, replay.unused)
        }
    }
}
