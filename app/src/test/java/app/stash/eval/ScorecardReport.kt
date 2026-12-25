package app.stash.eval

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The whole scorecard: the probe run, the full run, and the three sets of figures cut from them. */
class Scorecard(val probe: RunResult, val full: RunResult) {
    val sets: Map<String, Map<String, Figure>> = linkedMapOf(
        PROBE to Figures.of(probe.notes, probe.questions),
        TOTAL to Figures.of(full.notes, full.questions),
        HELD_OUT to Figures.of(full.notes.filter { it.heldOut }, full.questions.filter { it.question.heldOut }),
    )

    fun marks(results: List<QuestionResult>): Map<Mark, Int> = Mark.entries.associateWith { m -> results.count { it.marked.mark == m } }

    companion object {
        /** Both runs, with the notes filed from [filing] when there is one. */
        fun of(filing: Filing?): Scorecard {
            val notes = EvalCorpus.notes()
            val questions = EvalCorpus.questions()
            return Scorecard(
                UnderstandingScorecard.run(notes.filter { it.probe }, questions.filter { it.probe }, filing = filing),
                UnderstandingScorecard.run(notes, questions, filing = filing),
            )
        }

        /** The audit's own marks for its 60 questions. It had no never-noted question: its "5 N" were misses (M here). */
        val AUDIT: Map<Mark, Int> = mapOf(Mark.A to 10, Mark.B to 26, Mark.C to 15, Mark.N to 0, Mark.P to 2, Mark.M to 5, Mark.W to 2, Mark.I to 0)

        /** Computed once per test JVM: the run is the same every time. */
        val today: Scorecard by lazy { of(null) }
    }
}

/** Writes `scorecard.md` and `scorecard.json`. Everything in them is invented text from the corpus. */
object ScorecardReport {
    val DIR = File("build/reports/understanding")

    /** [name] keeps a filed run's report (card 49) beside the ordinary one; [preface] says how it was filed. */
    fun write(card: Scorecard, failures: List<String>, dir: File = DIR, name: String = "scorecard", preface: String = "") {
        dir.mkdirs()
        File(dir, "$name.md").writeText((if (preface.isEmpty()) "" else "$preface\n\n") + markdown(card, failures))
        File(dir, "$name.json").writeText(json(card, failures).toString(2))
    }

    private fun percent(f: Figure) = if (f.outOf == 0) "-" else "${Math.round(100.0 * f.value / f.outOf)}%"

    private fun markTable(rows: List<Pair<String, List<QuestionResult>>>, card: Scorecard): List<String> =
        listOf("| Set | Questions | " + Mark.entries.joinToString(" | ") + " |", "| --- | --- |" + " --- |".repeat(Mark.entries.size)) +
            rows.map { (name, r) -> "| $name | ${r.size} | " + card.marks(r).values.joinToString(" | ") + " |" }

    fun markdown(card: Scorecard, failures: List<String>): String {
        val out = mutableListOf("# Understanding scorecard", "")
        out += if (failures.isEmpty()) "All bars hold." else "BARS FAILED:\n" + failures.joinToString("\n") { "- $it" }
        out += listOf("", "## Totals", "")
        val full = card.full.questions
        out += markTable(
            listOf(
                "Audit, 24 November (by hand)" to null, "Probe cases alone" to card.probe.questions, "Whole corpus" to full,
                "of which held out" to full.filter { it.question.heldOut }, "of which not held out" to full.filterNot { it.question.heldOut },
            ).mapNotNull { (n, r) -> r?.let { n to it } },
            card,
        )
        out += "| Audit, 24 November (by hand) | 60 | " + Scorecard.AUDIT.values.joinToString(" | ") + " |"
        out += listOf("", "## Bars (value / out of, percent)", "", "| Bar | Probe | Whole corpus | Held out |", "| --- | --- | --- | --- |")
        for (name in FLOORS + CEILINGS) {
            out += "| $name${if (name in CEILINGS) " (less is better)" else ""} | " + listOf(PROBE, TOTAL, HELD_OUT).joinToString(" | ") { s ->
                val f = card.sets.getValue(s).getValue(name)
                "${f.value} / ${f.outOf} (${percent(f)})"
            } + " |"
        }
        out += listOf("", "A, AB and ABC are counted over questions that have a note and are not Private; N over questions with no note.", "")
        out += listOf("## By group (whole corpus)", "")
        out += markTable(full.groupBy { it.question.group }.toList(), card)
        for ((title, run) in listOf("Whole corpus" to card.full, "Probe cases alone" to card.probe)) {
            for (mark in listOf(Mark.W, Mark.I, Mark.M)) {
                val list = run.questions.filter { it.marked.mark == mark }
                out += listOf("", "## $title: every $mark (${list.size})", "")
                for (r in list) out += describe(r)
            }
        }
        out += listOf("", "## Extraction: notes not right (whole corpus)", "", "| Note | Expected | Got | Wrong fields |", "| --- | --- | --- | --- |")
        for (n in card.full.notes.filterNot { it.fieldsRight && it.kindsRight && it.splitRight }) {
            out += "| ${n.id}${if (n.heldOut) " (held out)" else ""} | ${n.expectedKinds.joinToString(" ")} | ${n.actualKinds.joinToString(" ")} | ${n.wrongFields.joinToString(", ")} |"
        }
        return out.joinToString("\n") + "\n"
    }

    private fun describe(r: QuestionResult): List<String> {
        val q = r.question
        val o = r.observed
        return listOf(
            "- ${q.id}${if (q.heldOut) " (held out)" else ""} [${q.group}] ${q.text}",
            "  - why: ${r.marked.why}",
            "  - expected notes: ${q.answerNotes.joinToString().ifEmpty { "none" }}",
            "  - got: ${o.kind} by ${o.route}: ${o.text}",
            "  - notes shown: ${o.listed.joinToString().ifEmpty { "none" }}; private matches counted: ${o.privateCount}",
        )
    }

    private fun questions(run: RunResult) = JSONArray().apply {
        for (r in run.questions) put(
            JSONObject().put("id", r.question.id).put("group", r.question.group).put("held_out", r.question.heldOut)
                .put("mark", r.marked.mark.name).put("why", r.marked.why).put("route", r.observed.route).put("kind", r.observed.kind.name)
                .put("answer", r.observed.text).put("listed", JSONArray(r.observed.listed)).put("private_count", r.observed.privateCount),
        )
    }

    private fun notes(run: RunResult) = JSONArray().apply {
        for (n in run.notes) put(
            JSONObject().put("id", n.id).put("held_out", n.heldOut).put("expected_kinds", JSONArray(n.expectedKinds)).put("kinds", JSONArray(n.actualKinds))
                .put("kinds_right", n.kindsRight).put("split_right", n.splitRight).put("fields_right", n.fieldsRight)
                .put("wrong_fields", JSONArray(n.wrongFields)).put("filed_other", n.filedOther).put("private_right", n.privateRight),
        )
    }

    fun json(card: Scorecard, failures: List<String>): JSONObject = JSONObject()
        .put("failures", JSONArray(failures))
        .put("marks", JSONObject().apply {
            for ((name, r) in listOf(PROBE to card.probe.questions, TOTAL to card.full.questions, HELD_OUT to card.full.questions.filter { it.question.heldOut })) {
                put(name, JSONObject().apply { card.marks(r).forEach { (m, n) -> put(m.name, n) } })
            }
        })
        .put("measured", Bars.measured(card.sets))
        .put("probe_questions", questions(card.probe))
        .put("questions", questions(card.full))
        .put("notes", notes(card.full))
}
