package app.stash.eval

import app.stash.domain.ExtractionChecks
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card 58: the three data files are well formed. */
class SpokenFilesTest {
    private val notes = SpokenSet.notes()
    private val byId = notes.associateBy { it.id }
    private val questions = SpokenSet.questions()
    private val filed = SpokenSet.filed()

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
    private fun JSONObject.fields() = keys().asSequence().toSet()

    @Test fun idsAreInOrderTimesDifferAndAnswerNotesExist() {
        assertEquals((1..46).map { "s%02d".format(it) }, notes.map { it.id })
        assertEquals((1..17).map { "w%02d".format(it) }, questions.map { it.id })
        assertEquals(notes.size, notes.map { it.daysAgo }.toSet().size)
        for (q in questions) {
            assertTrue(q.id, q.answerNotes.all { it in byId })
            assertEquals(q.id, q.answerNotes.any { byId.getValue(it).privacy != "no" }, q.privateExpected)
        }
        assertEquals((notes.map { it.id } - listOf("s41", "s45")), filed.keys.toList())
    }

    /** Every item, with the note it belongs to and its place in the reply. */
    private fun items() = filed.flatMap { (id, a) -> a.objects().mapIndexed { i, o -> Triple(byId.getValue(id), i, o) } }

    @Test fun everyItemHasExactlyTheReplysFields() {
        val item = setOf(
            "type", "title", "quote", "topic", "tags", "people", "place", "thing", "where", "direction", "when",
            "readings", "other_words", "link", "sure", "act", "things", "place_kinds", "now",
        )
        val time = setOf("said", "named", "weekday", "which", "n", "unit", "month", "day", "year", "strictness", "time")
        for ((note, i, o) in items()) {
            val at = "${note.id} item $i"
            assertEquals(at, item, o.fields())
            o.optJSONObject("when")?.let { assertEquals(at, time, it.fields()) }
            o.optJSONObject("link")?.let { assertEquals(at, setOf("kind", "note"), it.fields()) }
            for (t in o.getJSONArray("things").objects()) assertEquals(at, setOf("name", "kinds"), t.fields())
            for (r in o.getJSONArray("readings").objects()) assertEquals(at, setOf("metric", "value", "number", "unit"), r.fields())
        }
    }

    @Test fun quotesAreLetterForLetterAndNamesAreSaidInTheNote() {
        val wrong = mutableListOf<String>()
        for ((note, i, o) in items()) {
            // The one exception, written as a model errs: s23's first item spells misheard words as they should be.
            if (note.id == "s23" && i == 0) {
                if (o.getString("quote") in note.text) wrong += "s23 item 0: the quote is in the note"
                continue
            }
            if (o.getString("quote") !in note.text) wrong += "${note.id} item $i quote"
            val named = listOf("place", "thing", "where").map { o.getString(it) }.filter { it.isNotEmpty() } +
                o.getJSONArray("people").strings() + o.getJSONArray("things").objects().map { it.getString("name") }
            for (x in named) if (!ExtractionChecks.quoteInText(x, note.text)) wrong += "${note.id} item $i: $x"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun everyLinkNamesAnEarlierNoteWithinThreeHours() {
        for ((note, i, o) in items()) {
            val link = o.optJSONObject("link") ?: continue
            val gap = byId.getValue(link.getString("note")).daysAgo - note.daysAgo
            assertTrue("${note.id} item $i", gap > 0 && gap <= 3.0 / 24)
        }
    }

    @Test fun noNoteIsALineOfTheOtherSets() {
        val others = (EvalCorpus.notes().map { it.text } + KindsScore.load().map { it.text }).toSet()
        assertEquals(emptyList<String>(), notes.filter { it.text in others }.map { it.id })
    }
}
