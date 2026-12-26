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
    /** He said where it was. */
    val hasPlace: Boolean = false,
)

/**
 * Card 46 item 2 (D96): which earlier items go with a note. Up to [MAX_MATCHED] in the order of the phone's word
 * search, one a note; then (card 52) up to [MAX_RECENT] of the last [RECENT_MS], so that "got it there" can be linked to
 * "I am at the shop", which shares no word with it; then open to-dos, newest first, up to [FilerShape.MAX_RELATED] in all. Pure.
 */
object RelatedPicker {
    const val MAX_MATCHED = 6
    const val MAX_RECENT = 3
    const val RECENT_MS = 3 * 3_600_000L

    /**
     * [matches] is the word search's capture ids, best first. [candidates] are in each note's own order. From a note with
     * several items the one that shares most words with [noteText] is taken. [noteAt] is when the new note was made. A recent note already
     * matched is not taken twice; one with several items gives the one that says a place, if any does.
     */
    fun pick(noteText: String, candidates: List<RelatedCandidate>, matches: List<String>, noteAt: Long): List<RelatedCandidate> {
        fun words(s: String) = Searcher.tokens(s).filterNot(Searcher::isStopWord).map(Searcher::stem).toSet()
        val said = words(noteText)
        val byCapture = candidates.groupBy { it.captureId }
        fun shared(c: RelatedCandidate) = words(c.title + " " + c.quote).count { it in said }
        val matched = matches.distinct().mapNotNull { id -> byCapture[id]?.maxByOrNull(::shared) }.take(MAX_MATCHED)
        val recent = byCapture.values.filter { noteAt - it.first().capturedAt in 0..RECENT_MS }
            .sortedByDescending { it.first().capturedAt }.take(MAX_RECENT)
            .filter { n -> matched.none { it.captureId == n.first().captureId } }
            .map { n -> n.maxWith(compareBy({ it.hasPlace }, ::shared)) }
        val first = matched + recent
        val taken = first.map { it.recordId }.toSet()
        val open = candidates.filter { it.open && it.recordId !in taken }.sortedByDescending { it.capturedAt }
        return first + open.take(FilerShape.MAX_RELATED - first.size)
    }

    /**
     * Card 50 item 3: what goes with an earlier note the owner asked to have sorted. Only the items [pick] calls recent:
     * nothing the word search found and no to-do for being open.
     */
    fun recentOnly(noteText: String, candidates: List<RelatedCandidate>, noteAt: Long): List<RelatedCandidate> =
        pick(noteText, candidates.map { it.copy(open = false) }, emptyList(), noteAt).map { c -> candidates.first { it.recordId == c.recordId } }
}
