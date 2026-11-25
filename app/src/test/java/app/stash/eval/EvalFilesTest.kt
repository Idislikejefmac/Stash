package app.stash.eval

import app.stash.domain.Searcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Card 27: the committed corpus is well formed, is the size and mix the card asks for, and holds no real note. */
class EvalFilesTest {
    private val notes = EvalCorpus.notes()
    private val questions = EvalCorpus.questions()
    private val byId = notes.associateBy { it.id }

    @Test fun idsAreInOrderAndEveryReferenceExists() {
        assertEquals(List(notes.size) { "n%03d".format(it + 1) }, notes.map { it.id })
        assertEquals(List(questions.size) { "q%03d".format(it + 1) }, questions.map { it.id })
        // Two notes at the same instant would make "newest first" depend on chance.
        assertEquals(notes.size, notes.map { it.daysAgo }.distinct().size)
        for (q in questions) {
            for (id in q.answerNotes) assertTrue("${q.id} names $id", id in byId)
            assertEquals("${q.id}: private_expected", q.answerNotes.any { byId.getValue(it).privacy != "no" }, q.privateExpected)
        }
        val kinds = setOf("PLACED", "LOAN", "TASK", "WISH", "OPINION", "READING", "EVENT", "REFERENCE", "IDEA", "OTHER")
        for (n in notes) {
            assertTrue(n.id, n.privacy in setOf("no", "said", "auto"))
            assertTrue(n.id, n.expect.isNotEmpty() && n.expect.all { it.kind in kinds })
            assertTrue("${n.id}: a Private note names its secret", n.privacy == "no" || n.secrets.isNotEmpty())
        }
    }

    @Test fun theSizeAndTheMixAreWhatTheCardAsks() {
        assertTrue(notes.size >= 120)
        assertTrue(questions.size >= 110)
        val added = questions.filterNot { it.probe }
        assertTrue(added.count { it.group == "never" && it.answerNotes.isEmpty() } >= 15)
        assertTrue(added.count { it.group == "misheard" } >= 10)
        assertTrue(added.count { it.group == "no_shared_word" } >= 10)
        assertTrue(added.count { it.group == "private" && it.privateExpected } >= 5)
        assertTrue(questions.filter { it.probe }.none { it.heldOut })
        assertTrue(notes.filter { it.probe }.none { it.heldOut })
        for ((name, held, all) in listOf(
            Triple("notes", notes.count { it.heldOut }, notes.count { !it.probe }),
            Triple("questions", added.count { it.heldOut }, added.size),
        )) assertTrue("$name held out: $held of $all", held * 3 in (all - 6)..(all + 6))
        for ((group, list) in added.groupBy { it.group }) assertTrue("$group has held-out cases", list.any { it.heldOut })
        // A question that may be tuned on must not need a note that may not be looked at, and the reverse.
        for (q in added) for (id in q.answerNotes) assertEquals("${q.id} and $id", q.heldOut, byId.getValue(id).heldOut)
    }

    @Test fun theNoSharedWordQuestionsShareNoContentWordWithTheirNote() {
        for (q in questions.filter { it.group == "no_shared_word" }) {
            val note = byId.getValue(q.answerNotes.single())
            val have = Searcher.tokens(note.text).map(Searcher::stem)
            // As the search does it: a question word is found when an indexed word starts with it.
            val shared = Searcher.keywords(q.text).filter { w -> have.any { it.startsWith(w) } }
            assertTrue("${q.id} shares $shared with ${note.id}", shared.isEmpty())
        }
    }

    @Test fun noEvalFileHoldsALineFromTheRealNotes() {
        val real = listOf(File("../eval/real"), File("eval/real"), File(EvalCorpus.DIR, "real")).filter { it.isDirectory }
        if (real.isEmpty()) return
        val lines = real.flatMap { d -> d.walkTopDown().filter { it.isFile }.toList() }
            .flatMap { it.readLines() }.map { it.trim().lowercase() }.filter { it.length >= 15 }.toSet()
        EvalCorpus.DIR.walkTopDown().filter { it.isFile && real.none { r -> it.startsWith(r) } }.forEach { f ->
            f.readLines().forEachIndexed { i, line ->
                val l = line.lowercase()
                // The message names the place only: the real words must not reach a test report.
                assertTrue("${f.name} line ${i + 1} holds a line from the real notes", lines.none { it in l })
            }
        }
    }
}
