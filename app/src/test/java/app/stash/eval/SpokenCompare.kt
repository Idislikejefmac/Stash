package app.stash.eval

import app.stash.domain.SubjectResolver
import app.stash.model.hosted.HttpPoster
import org.json.JSONArray
import org.json.JSONObject

/**
 * Card 52b, `scoreFiler -Pset=spoken`: where the real model's replies to card 58's invented notes differ from the
 * hand-written stand-in, `spoken/filed.jsonl`. Both are compared as replied, before the phone's checks. No floor: it only tells.
 */
class SpokenCompare(private val notes: List<EvalCorpus.Note>, private val written: Map<String, JSONArray>, inner: HttpPoster) {
    private val replied = mutableMapOf<String, JSONArray>()

    /** Passes everything to the real or replayed service, and keeps the items of each reply. */
    val poster = HttpPoster { r ->
        inner.post(r).also { reply ->
            val id = SpokenSet.noteOf(notes, SpokenSet.asked(r))?.id
            val items = runCatching {
                val content = JSONObject(reply.body).getJSONArray("content").objects()
                JSONObject(content.first { it.getString("type") == "text" }.getString("text")).getJSONArray("items")
            }.getOrNull()
            if (id != null && items != null) replied[id] = items
        }
    }

    /** One line for each note of [asked] that differs, then the totals. */
    fun report(asked: List<String>): List<String> {
        val lines = mutableListOf<String>()
        val totals = linkedMapOf<String, Int>()
        var same = 0
        for (id in asked) {
            val want = written[id]
            val got = replied[id]
            if (want == null || got == null) {
                lines += "$id: " + if (want == null) "no line in the stand-in" else "no reply that can be read"
                continue
            }
            val found = differences(want.objects(), got.objects())
            found.forEach { (what, _) -> totals.merge(what, 1, Int::plus) }
            if (found.isEmpty()) same++ else lines += "$id: " + found.joinToString("; ") { (what, how) -> "$what $how" }
        }
        lines += "as the stand-in: $same of ${asked.size} notes" +
            if (totals.isEmpty()) "" else "; differences: " + totals.entries.joinToString { "${it.key} ${it.value}" }
        return lines
    }

    /** What differs and how, the stand-in's value first. */
    private fun differences(want: List<JSONObject>, got: List<JSONObject>): List<Pair<String, String>> {
        val left = got.toMutableList()
        val out = mutableListOf<Pair<String, String>>()
        for (w in want) {
            val g = left.maxByOrNull { shared(w, it) }?.takeIf { shared(w, it) >= 0.5 }
            if (g == null) { out += "item missing" to "\"${w.getString("quote")}\""; continue }
            left -= g
            val at = " (\"${w.getString("quote").take(40)}\")"
            fun compare(what: String, a: String, b: String) { if (a != b) out += what to "${a.ifEmpty { "-" }} / ${b.ifEmpty { "-" }}$at" }
            compare("type", w.getString("type"), g.getString("type"))
            compare("act", w.getString("act"), g.getString("act"))
            if (norm(w.getString("place")) != norm(g.getString("place"))) compare("place", w.getString("place"), g.getString("place"))
            compare("things", "${w.getJSONArray("things").length()}", "${g.getJSONArray("things").length()}")
            compare("when", present(w), present(g))
        }
        left.forEach { out += "item added" to "\"${it.getString("quote")}\"" }
        return out
    }

    private fun present(o: JSONObject) = if (o.isNull("when")) "none" else "given"

    private fun norm(s: String) = SubjectResolver.normalise(s)

    /** How much of the shorter quote is in the other. */
    private fun shared(a: JSONObject, b: JSONObject): Double {
        val (x, y) = listOf(a, b).map { norm(it.getString("quote")).split(' ').toSet() }
        return x.intersect(y).size.toDouble() / minOf(x.size, y.size)
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}
