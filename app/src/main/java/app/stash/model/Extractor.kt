package app.stash.model

import app.stash.domain.ExtractedRecord
import app.stash.domain.RecordKind
import app.stash.domain.SendableText
import java.time.LocalDate

/** A subject the app already knows, with the metric names recorded for it. Built from non-sensitive notes only. */
data class KnownSubject(val name: String, val metrics: List<String> = emptyList())

/** An open, non-private task and the short label ("T1") the extractor may use in `closes`. */
data class OpenTaskRef(val label: String, val title: String)

/**
 * An earlier item of his that a new note might be about (card 46, D96). [label] is `R1`..`R10`; [day] is the day its
 * note was made.
 */
data class RelatedItem(
    val label: String,
    val kind: RecordKind,
    val day: LocalDate,
    val open: Boolean,
    val title: String,
    val quote: String,
)

/**
 * What an extractor may be told besides the note's words. Never a time or a place on a map; of dates, only the day the
 * note was made and the days of the related items (D97).
 */
data class ExtractContext(
    val words: List<String> = emptyList(),
    val subjects: List<KnownSubject> = emptyList(),
    val openTasks: List<OpenTaskRef> = emptyList(),
    /** The note must not be sent: it names a Private subject, or that could not be ruled out. */
    val keepBack: Boolean = false,
    val related: List<RelatedItem> = emptyList(),
    /** The day the note was made, in its own zone. */
    val noteDay: LocalDate? = null,
) {
    val taskLabels: Set<String> get() = openTasks.map { it.label }.toSet()
}

sealed interface ExtractResult {
    data class Ok(
        val records: List<ExtractedRecord>,
        val rawJson: String,
        val tokensIn: Int? = null,
        val tokensOut: Int? = null,
    ) : ExtractResult

    data class Failed(val reason: String, val retryable: Boolean) : ExtractResult
}

/**
 * Turns a capture's text into records. Takes [SendableText], which only `Sensitivity.sendable` can make, so a
 * private note cannot reach a hosted implementation, and the note and its context ([SendableText.context]) arrive
 * with every number of six or more digits already blanked (card 31). There is no other argument: whatever a request
 * holds comes out of [text]. Card 04 adds the hosted one; this card builds only the seam.
 */
interface Extractor {
    val name: String
    suspend fun extract(text: SendableText): ExtractResult

    /**
     * Card 65: as [extract], for one that may send a note a second time: it asks [stillMaySend] just before doing so.
     * One that sends a note once need not know of it.
     */
    suspend fun extract(text: SendableText, stillMaySend: suspend () -> Boolean): ExtractResult = extract(text)
}

/** An extractor that runs on the phone and needs no permission to see private notes (the offline rules). */
interface LocalExtractor {
    val name: String
    fun extract(text: String, context: ExtractContext): ExtractResult
}
