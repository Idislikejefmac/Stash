package app.stash.eval

import org.json.JSONObject

/** The three scored sets: the audit's 60 and 60 alone in their own database; the whole corpus; its held-out part. */
const val PROBE = "probe"
const val TOTAL = "total"
const val HELD_OUT = "held_out"

/** One number of the scorecard, with the questions or notes that did not count towards it (or that make it up). */
data class Figure(val value: Int, val outOf: Int, val ids: List<String>)

/** Bars where more is better (a floor), and where less is better (a ceiling). */
val FLOORS = listOf("A", "AB", "ABC", "N", "P", "kinds_right", "split_right", "multi_split_right", "fields_right", "topic_right", "stance_right", "private_right")
val CEILINGS = listOf("M", "W", "I", "private_leaks", "filed_other")

object Figures {
    fun of(notes: List<NoteScore>, questions: List<QuestionResult>): Map<String, Figure> {
        val out = linkedMapOf<String, Figure>()
        val withNote = questions.filter { it.question.answerNotes.isNotEmpty() && !it.question.privateExpected }
        val never = questions.filter { it.question.answerNotes.isEmpty() && !it.question.privateExpected }
        val private = questions.filter { it.question.privateExpected }
        fun got(name: String, among: List<QuestionResult>, marks: Set<Mark>) {
            val (yes, no) = among.partition { it.marked.mark in marks }
            out[name] = Figure(yes.size, among.size, no.map { it.question.id })
        }
        fun bad(name: String, which: (QuestionResult) -> Boolean) {
            val hit = questions.filter(which)
            out[name] = Figure(hit.size, questions.size, hit.map { it.question.id })
        }
        got("A", withNote, setOf(Mark.A))
        got("AB", withNote, setOf(Mark.A, Mark.B))
        got("ABC", withNote, setOf(Mark.A, Mark.B, Mark.C))
        got("N", never, setOf(Mark.N))
        got("P", private, setOf(Mark.P))
        bad("M") { it.marked.mark == Mark.M }
        bad("W") { it.marked.mark == Mark.W }
        bad("I") { it.marked.mark == Mark.I }
        bad("private_leaks") { it.observed.leaked }
        fun right(name: String, among: List<NoteScore>, ok: (NoteScore) -> Boolean) {
            out[name] = Figure(among.count(ok), among.size, among.filterNot(ok).map { it.id })
        }
        right("kinds_right", notes) { it.kindsRight }
        right("split_right", notes) { it.splitRight }
        right("multi_split_right", notes.filter { it.multi }) { it.splitRight }
        right("fields_right", notes) { it.fieldsRight }
        right("topic_right", notes.filter { it.topicExpected }) { it.topicRight }
        right("stance_right", notes.filter { it.stanceExpected }) { it.stanceRight }
        right("private_right", notes) { it.privateRight }
        val other = notes.filter { it.filedOther }
        out["filed_other"] = Figure(other.size, notes.size, other.map { it.id })
        return out
    }
}

/**
 * `eval/bars.json`: for each set a `min` object (floors), a `max` object (ceilings) and `w`, the ids of the questions
 * allowed to be marked W. A card may raise a floor and may never lower one without a line in DECISIONS.
 */
object Bars {
    /** Every failure, each naming the bar and the questions or notes behind it. Empty: all bars hold. */
    fun check(sets: Map<String, Map<String, Figure>>, bars: JSONObject): List<String> {
        val out = mutableListOf<String>()
        for ((set, figures) in sets) {
            val b = bars.optJSONObject(set)
            if (b == null) { out += "bar $set: no bars in bars.json"; continue }
            for ((side, names) in listOf("min" to FLOORS, "max" to CEILINGS)) {
                val o = b.optJSONObject(side) ?: JSONObject()
                for (unknown in o.keys().asSequence().filter { it !in names }) out += "bar $set.$unknown: not a $side bar"
                for (name in names) {
                    // A bar cannot be dropped by leaving it out.
                    if (!o.has(name)) { out += "bar $set.$name: missing from bars.json"; continue }
                    val f = figures.getValue(name)
                    val limit = o.getInt(name)
                    if (side == "min" && f.value < limit) out += "bar $set.$name: scored ${f.value} of ${f.outOf}, floor $limit. Missed: ${f.ids.joinToString()}"
                    if (side == "max" && f.value > limit) out += "bar $set.$name: scored ${f.value} of ${f.outOf}, ceiling $limit. Which: ${f.ids.joinToString()}"
                }
            }
            // Swapping one confidently wrong answer for another is not holding the line.
            val named = b.optJSONArray("w")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty().toSet()
            val unnamed = figures.getValue("W").ids.filter { it !in named }
            if (unnamed.isNotEmpty()) out += "bar $set.w: confidently wrong and not named in bars.json: ${unnamed.joinToString()}"
        }
        return out
    }

    /** Today's scores in the shape of bars.json, for copying when a card raises the bars. */
    fun measured(sets: Map<String, Map<String, Figure>>): JSONObject = JSONObject().apply {
        for ((set, f) in sets) {
            put(set, JSONObject().apply {
                put("min", JSONObject().apply { FLOORS.forEach { put(it, f.getValue(it).value) } })
                put("max", JSONObject().apply { CEILINGS.forEach { put(it, f.getValue(it).value) } })
                put("w", org.json.JSONArray(f.getValue("W").ids))
            })
        }
    }
}
