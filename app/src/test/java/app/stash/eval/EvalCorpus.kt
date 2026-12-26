package app.stash.eval

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Card 27: the invented corpus in `app/src/test/resources/eval/`. One JSON object per line; lines starting with `//`
 * are comments. Unit tests run from the `app` folder.
 */
object EvalCorpus {
    val DIR = File("src/test/resources/eval")

    /** The first 60 notes and 60 questions are the 2026-11-24 audit's probe. */
    const val PROBE_SIZE = 60

    data class ExpectedReading(val metric: String, val number: Double)

    data class ExpectedRecord(
        val kind: String,
        val category: String? = null,
        val stance: String? = null,
        val item: String? = null,
        val where: String? = null,
        val person: String? = null,
        val atPlace: String? = null,
        val subject: String? = null,
        val dueNamed: Boolean? = null,
        val readings: List<ExpectedReading>? = null,
        val corrects: Boolean? = null,
    )

    data class Note(
        val id: String,
        val daysAgo: Double,
        val text: String,
        /** `no`, `said` or `auto`. */
        val privacy: String,
        /** Strings that must never appear in an answer or a trace. */
        val secrets: List<String>,
        val heldOut: Boolean,
        val expect: List<ExpectedRecord>,
    ) {
        val probe: Boolean get() = id.drop(1).toInt() <= PROBE_SIZE
    }

    data class Question(
        val id: String,
        val group: String,
        val text: String,
        /** Note ids, best first. Empty: the right answer is "no note". */
        val answerNotes: List<String>,
        val mustContain: List<String>,
        val mustNotContain: List<String>,
        val allRequired: Boolean,
        val privateExpected: Boolean,
        val heldOut: Boolean = false,
    ) {
        val probe: Boolean get() = id.drop(1).toInt() <= PROBE_SIZE
    }

    private val NOTE_KEYS = setOf("id", "days_ago", "text", "private", "secrets", "held_out", "expect")
    private val RECORD_KEYS = setOf("kind", "category", "stance", "item", "where", "person", "at_place", "subject", "due_named", "readings", "corrects")
    private val QUESTION_KEYS = setOf("id", "group", "text", "answer_notes", "must_contain", "must_not_contain", "all_required", "private_expected", "held_out")

    fun lines(file: File): List<JSONObject> = file.readLines().filter { it.isNotBlank() && !it.trimStart().startsWith("//") }.map(::JSONObject)

    /** A key typed wrongly by hand must not be silently ignored. */
    private fun JSONObject.only(allowed: Set<String>) {
        val unknown = keys().asSequence().filter { it !in allowed }.toList()
        require(unknown.isEmpty()) { "unknown key(s) $unknown in $this" }
    }

    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map(::getString)
    private fun JSONObject.str(key: String): String? = if (has(key)) getString(key) else null
    private fun JSONObject.bool(key: String): Boolean? = if (has(key)) getBoolean(key) else null

    private fun record(o: JSONObject): ExpectedRecord {
        o.only(RECORD_KEYS)
        return ExpectedRecord(
            kind = o.getString("kind"), category = o.str("category"), stance = o.str("stance"), item = o.str("item"),
            where = o.str("where"), person = o.str("person"), atPlace = o.str("at_place"), subject = o.str("subject"),
            dueNamed = o.bool("due_named"),
            readings = o.optJSONArray("readings")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it).let { r -> ExpectedReading(r.getString("metric"), r.getDouble("number")) } }
            },
            corrects = o.bool("corrects"),
        )
    }

    fun notes(file: File = File(DIR, "notes.jsonl")): List<Note> = lines(file).map { o ->
        o.only(NOTE_KEYS)
        val e = o.getJSONArray("expect")
        Note(
            o.getString("id"), o.getDouble("days_ago"), o.getString("text"), o.getString("private"),
            o.optJSONArray("secrets").strings(), o.optBoolean("held_out", false),
            (0 until e.length()).map { record(e.getJSONObject(it)) },
        )
    }

    fun questions(file: File = File(DIR, "questions.jsonl")): List<Question> = lines(file).map { o ->
        o.only(QUESTION_KEYS)
        Question(
            o.getString("id"), o.getString("group"), o.getString("text"), o.getJSONArray("answer_notes").strings(),
            o.getJSONArray("must_contain").strings(), o.getJSONArray("must_not_contain").strings(),
            o.getBoolean("all_required"), o.getBoolean("private_expected"), o.optBoolean("held_out", false),
        )
    }
}
