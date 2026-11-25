package app.stash.eval

/** One stored record as plain values, for comparing with the expected one. */
data class ActualRecord(
    val kind: String,
    /** No column today: card 32 adds `record.category` and must fill this in `UnderstandingScorecard.actual`. */
    val category: String? = null,
    /** No table today: card 32 adds `opinion.stance` and must fill this too. */
    val stance: String? = null,
    val item: String? = null,
    val where: String? = null,
    val person: String? = null,
    val atPlace: String? = null,
    val subject: String? = null,
    val dueNamed: Boolean? = null,
    /** Metric label to number. */
    val readings: List<Pair<String, Double?>> = emptyList(),
    val corrects: Boolean = false,
)

/** Card 27 item 5: extraction is scored per note. */
data class NoteScore(
    val id: String,
    val heldOut: Boolean,
    val expectedKinds: List<String>,
    val actualKinds: List<String>,
    val kindsRight: Boolean,
    val splitRight: Boolean,
    val multi: Boolean,
    /** Every expected record has its own record of the same kind with every listed field right (topic and stance apart). */
    val fieldsRight: Boolean,
    val wrongFields: List<String>,
    val filedOther: Boolean,
    val topicExpected: Boolean,
    val topicRight: Boolean,
    val stanceExpected: Boolean,
    val stanceRight: Boolean,
    val privateRight: Boolean,
)

object ExtractionScore {
    private val LEAD = Regex("^(?:(?:in|on|at|inside)\\s+)?(?:(?:the|my|a|an|our|his|her)\\s+)?")

    /** Lower case, no end punctuation, no leading "in/on/at" and article. Otherwise the words must be the same. */
    fun norm(s: String?): String = s.orEmpty().lowercase().trim().trim('.', ',', '!', '?').replace(Regex("\\s+"), " ").replaceFirst(LEAD, "")

    /** The names of the listed fields of [e] that [a] does not have. */
    fun wrongFields(e: EvalCorpus.ExpectedRecord, a: ActualRecord): List<String> {
        val out = mutableListOf<String>()
        fun text(name: String, want: String?, have: String?) { if (want != null && norm(want) != norm(have)) out += name }
        text("item", e.item, a.item)
        text("where", e.where, a.where)
        text("person", e.person, a.person)
        text("at_place", e.atPlace, a.atPlace)
        text("subject", e.subject, a.subject)
        if (e.dueNamed != null && e.dueNamed != a.dueNamed) out += "due_named"
        if (e.corrects != null && e.corrects != a.corrects) out += "corrects"
        e.readings?.let { want ->
            val have = a.readings.map { norm(it.first) to it.second }.toSet()
            if (want.size != a.readings.size || want.any { (norm(it.metric) to it.number) !in have }) out += "readings"
        }
        return out
    }

    fun score(note: EvalCorpus.Note, actual: List<ActualRecord>, sensitive: Boolean, reason: String?): NoteScore {
        val left = actual.toMutableList()
        val wrong = mutableListOf<String>()
        var topicRight = true
        var stanceRight = true
        // Each expected record takes the unused record of its kind with the fewest wrong fields.
        for (e in note.expect) {
            val a = left.filter { it.kind == e.kind }.minByOrNull { wrongFields(e, it).size }
            if (a == null) {
                wrong += "no ${e.kind}"
                if (e.category != null) topicRight = false
                if (e.stance != null) stanceRight = false
                continue
            }
            left.remove(a)
            wrong += wrongFields(e, a).map { "${e.kind}.$it" }
            if (e.category != null && e.category != a.category) topicRight = false
            if (e.stance != null && e.stance != a.stance) stanceRight = false
        }
        val topicExpected = note.expect.any { it.category != null }
        val stanceExpected = note.expect.any { it.stance != null }
        val privateRight = when (note.privacy) {
            "no" -> !sensitive
            "said" -> sensitive && reason == "SAID"
            else -> sensitive && reason != "SAID"
        }
        return NoteScore(
            id = note.id, heldOut = note.heldOut,
            expectedKinds = note.expect.map { it.kind }, actualKinds = actual.map { it.kind },
            kindsRight = note.expect.map { it.kind }.sorted() == actual.map { it.kind }.sorted(),
            splitRight = note.expect.size == actual.size,
            multi = note.expect.size > 1,
            fieldsRight = wrong.isEmpty(),
            wrongFields = wrong,
            filedOther = actual.all { it.kind == "OTHER" },
            topicExpected = topicExpected, topicRight = topicExpected && topicRight,
            stanceExpected = stanceExpected, stanceRight = stanceExpected && stanceRight,
            privateRight = privateRight,
        )
    }
}
