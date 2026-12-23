package app.stash.domain

/**
 * What a hosted model returned for a note whose long numbers were blanked (card 31 item 4). Pure.
 *
 * 1. The model's quotes are checked against the words it was sent (blanked), as [ExtractionChecks] does for any
 *    extractor.
 * 2. A record that needed a blanked number, which the model could not see (a reading's value, a date), is replaced by
 *    the phone's own rules records for the same words, marked [Attention.NUMBER_BLANKED]. If the rules made nothing
 *    for those words, the model's record is kept with the numbers put back and the same mark.
 * 3. Every other record has the numbers put back into its quote, title and fields before it is stored.
 */
object BlankedRecords {
    fun settle(
        hosted: List<ExtractedRecord>,
        sent: SendableText,
        rules: List<ExtractedRecord>,
        text: String,
        taskLabels: Set<String> = emptySet(),
        linkLabels: Set<String> = emptySet(),
    ): List<CheckedRecord> {
        val checked = ExtractionChecks.check(hosted, sent.value, taskLabels, linkLabels)
        if (sent.numbersBlanked == 0) return checked
        // TOO_MANY or no records: one whole-text record, which only needs its numbers back.
        val aligned = checked.size == hosted.size
        val fromRules by lazy { if (rules.isEmpty()) emptyList() else ExtractionChecks.check(rules, text, taskLabels) }
        val used = mutableSetOf<Int>()
        val out = mutableListOf<CheckedRecord>()
        for ((i, c) in checked.withIndex()) {
            val raw = if (aligned) hosted[i] else null
            if (raw == null || !needsNumber(raw)) {
                out += c.copy(record = restore(c.record, sent))
                continue
            }
            val said = sent.restore(raw.quote)
            val same = fromRules.withIndex().filter { (j, r) ->
                j !in used && (ExtractionChecks.quoteInText(r.record.quote, said) || ExtractionChecks.quoteInText(said, r.record.quote))
            }
            if (same.isNotEmpty()) {
                same.forEachIndexed { k, (j, r) ->
                    used += j
                    out += if (k == 0 && r.attention == null) r.copy(attention = Attention.NUMBER_BLANKED) else r
                }
            } else {
                out += CheckedRecord(restore(c.record, sent), c.attention ?: Attention.NUMBER_BLANKED)
            }
        }
        return out
    }

    /** The record holds something the model could only have got right by seeing a blanked number. */
    fun needsNumber(r: ExtractedRecord): Boolean {
        val p = NumberBlanking::holdsPlaceholder
        if (p(r.whenExpr?.said) || p(r.due?.said)) return true
        return r.readings.any { x -> p(x.value) || p(x.metric) || p(x.unit) || (x.number == null && p(r.quote)) }
    }

    /** The record with the blanked numbers put back in every piece of text. Other words never hold one (card 44). */
    fun restore(r: ExtractedRecord, sent: SendableText): ExtractedRecord {
        fun s(v: String) = sent.restore(v)
        fun n(v: String?) = v?.let { sent.restore(it) }
        return r.copy(
            title = s(r.title), quote = s(r.quote), subject = n(r.subject), item = n(r.item), where = n(r.where),
            person = n(r.person), atPlace = n(r.atPlace), place = n(r.place), spot = n(r.spot),
            whenExpr = r.whenExpr?.let { it.copy(said = s(it.said)) }, due = r.due?.let { it.copy(said = s(it.said)) },
            readings = r.readings.map { x ->
                val value = s(x.value)
                val number = x.number ?: if (NumberBlanking.holdsPlaceholder(x.value)) NumberWords.parse(value) else null
                x.copy(metric = s(x.metric), value = value, number = number, unit = n(x.unit))
            },
            aliases = r.aliases.map(::s), tags = r.tags.map(::s), things = r.things.map { it.copy(name = s(it.name)) },
        )
    }
}
