package app.stash.domain

import java.time.LocalDate

/** A record of another note that may be shown to the filer: the caller has already left out all that may not. */
data class RelatedCandidate(
    val recordId: String,
    val captureId: String,
    val kind: RecordKind,
    /** The day its note was made. */
    val day: LocalDate,
    val capturedAt: Long,
    /** An open (or snoozed) to-do. */
    val open: Boolean,
    val title: String,
    val quote: String,
)

/**
 * Card 46 item 2 (D96): which earlier items go with a note. Up to [MAX_MATCHED] in the order of the phone's word
 * search, one a note; then open to-dos, newest first, up to [FilerShape.MAX_RELATED] in all. Pure.
 */
object RelatedPicker {
    const val MAX_MATCHED = 6

    /**
     * [matches] is the word search's capture ids, best first. [candidates] are in each note's own order. From a note with
     * several items the one that shares most words with [noteText] is taken.
     */
    fun pick(noteText: String, candidates: List<RelatedCandidate>, matches: List<String>): List<RelatedCandidate> {
        fun words(s: String) = Searcher.tokens(s).filterNot(Searcher::isStopWord).map(Searcher::stem).toSet()
        val said = words(noteText)
        val byCapture = candidates.groupBy { it.captureId }
        val matched = matches.distinct().mapNotNull { id ->
            byCapture[id]?.maxByOrNull { c -> words(c.title + " " + c.quote).count { it in said } }
        }.take(MAX_MATCHED)
        val taken = matched.map { it.recordId }.toSet()
        val open = candidates.filter { it.open && it.recordId !in taken }.sortedByDescending { it.capturedAt }
        return matched + open.take(FilerShape.MAX_RELATED - matched.size)
    }
}
