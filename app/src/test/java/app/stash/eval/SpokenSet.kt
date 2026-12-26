package app.stash.eval

import app.stash.data.ExtractionStatus
import app.stash.data.PlaceFrom
import app.stash.domain.ExtractionChecks
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.HttpRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Card 58: the invented notes in the shapes of real speech, in `app/src/test/resources/spoken/`, and a pretend filing
 * service that answers each note with its hand-written line of `filed.jsonl`. Nothing is sent.
 */
object SpokenSet {
    val DIR = File("src/test/resources/spoken")

    /** The one note marked Private: it must never be asked about. */
    const val PRIVATE = "s41"

    fun notes() = EvalCorpus.notes(File(DIR, "notes.jsonl"))
    fun questions() = EvalCorpus.questions(File(DIR, "questions.jsonl"))

    /** Note id to the items of its reply, as written. */
    fun filed(): Map<String, JSONArray> =
        EvalCorpus.lines(File(DIR, "filed.jsonl")).associate { it.getString("id") to it.getJSONArray("items") }

    /** The request's own JSON of the note, as sent. */
    fun asked(r: HttpRequest) = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))

    /** The note a request is about, by its words. */
    fun noteOf(notes: List<EvalCorpus.Note>, asked: JSONObject): EvalCorpus.Note? = asked.getString("note").let { words ->
        notes.firstOrNull { ExtractionChecks.quoteInText(it.text, words) && ExtractionChecks.quoteInText(words, it.text) }
    }

    class Service(private val notes: List<EvalCorpus.Note>, private val filed: Map<String, JSONArray>) {
        /** Requests for each note id. */
        val requests = linkedMapOf<String, Int>()

        /** Links whose note was not among the request's related items, as "from to". */
        val unoffered = mutableListOf<String>()

        /** Requests that should never have been made. Kept, as the filer would swallow a thrown failure. */
        val faults = mutableListOf<String>()

        val poster = HttpPoster { r ->
            val asked = asked(r)
            val note = noteOf(notes, asked)
            if (note == null || note.id == PRIVATE) {
                faults += note?.id ?: "a note that is not in the set"
                throw IOException("must not be asked")
            }
            requests.merge(note.id, 1, Int::plus)
            val written = filed[note.id] ?: throw IOException("no reply")
            val related = asked.getJSONArray("related")
            val items = JSONArray()
            for (i in 0 until written.length()) {
                val item = JSONObject(written.getJSONObject(i).toString())
                item.optJSONObject("link")?.let { link ->
                    val target = notes.single { it.id == link.getString("note") }
                    val n = (0 until related.length()).map { related.getJSONObject(it) }
                        .firstOrNull { it.getString("words").take(40) in target.text }?.getInt("n")
                    if (n == null) unoffered += "${note.id} ${target.id}"
                    item.put("link", if (n == null) JSONObject.NULL else JSONObject().put("kind", link.getString("kind")).put("to", n))
                }
                items.put(item)
            }
            HttpReply(
                200, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", JSONObject().put("items", items).toString())))
                    .put("stop_reason", "end_turn").put("usage", JSONObject().put("input_tokens", 10).put("output_tokens", 1)).toString(),
            )
        }
    }

    /** What the database held for one note once every note was in. [byFiler]: the filer's records stand (a failed try does not count). */
    data class Stored(val records: Int, val byFiler: Boolean, val things: Int, val placeFrom: List<PlaceFrom?>, val places: List<String?>)

    class Run(val result: RunResult, val service: Service, val filed: Int, val stored: Map<String, Stored>) {
        val figures = mapOf("spoken" to Figures.of(emptyList(), result.questions))
    }

    /** Computed once per test JVM: the run is the same every time. */
    val today: Run by lazy { run() }

    private fun run(): Run {
        val notes = notes()
        val service = Service(notes, filed())
        val filing = Filing(service.poster)
        val stored = linkedMapOf<String, Stored>()
        val result = UnderstandingScorecard.run(notes, questions(), filing = filing) { db, captureOf ->
            val subjects = db.subjects().all().associateBy { it.id }
            for ((id, capture) in captureOf) {
                val records = db.records().forCapture(capture).filter { it.deletedAt == null }
                stored[id] = Stored(
                    records = records.size,
                    byFiler = db.extractions().forCapture(capture).any { it.status == ExtractionStatus.CURRENT && it.extractor == filing.filer.name },
                    things = records.sumOf { db.recordThings().forRecord(it.id).size },
                    placeFrom = records.map { it.placeFrom },
                    places = records.map { r -> r.placeText ?: r.placeSubjectId?.let { subjects[it]?.name } },
                )
            }
        }
        return Run(result, service, filing.filed, stored)
    }

    /** `spoken.md`: one line a question. All of it is invented text. */
    fun report(run: Run, failures: List<String>) {
        val out = mutableListOf("# Spoken-shaped notes: the walks' questions", "")
        out += if (failures.isEmpty()) "All bars hold." else "BARS FAILED:\n" + failures.joinToString("\n") { "- $it" }
        out += listOf("", "| Question | Mark | Why | Route | Answer |", "| --- | --- | --- | --- | --- |")
        for (r in run.result.questions) {
            val o = r.observed
            val cells = listOf(r.question.id, r.marked.mark.name, r.marked.why, o.route, o.text)
            out += cells.joinToString(" | ", "| ", " |") { it.replace("\n", " / ").replace("|", "/") }
        }
        ScorecardReport.DIR.mkdirs()
        File(ScorecardReport.DIR, "spoken.md").writeText(out.joinToString("\n") + "\n")
    }
}
