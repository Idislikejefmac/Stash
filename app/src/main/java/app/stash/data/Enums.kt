package app.stash.data

/** Enums stored by name (Room does this for enum columns). Values are the ones in docs/cards/00-READ-FIRST.md. */
enum class CaptureSource { VOICE, TYPED, SHARED, PHOTO }
enum class ExtractState { PENDING, DONE, RETRY, GAVE_UP }
enum class PhotoHint { NONE, PENDING, DISMISSED }
enum class ExtractionStatus { CURRENT, REPLACED, FAILED }
enum class Confidence { HIGH, MEDIUM, LOW }
enum class TaskState { OPEN, SNOOZED, DONE, EXPIRED, DROPPED }
enum class DueKind { NONE, SOON, ON, BY, WINDOW }
enum class ClosedHow { TAP, SPOKEN, EXPIRED, DROPPED }
enum class Direction { PLACED, LENT, BORROWED, RETURNED }
enum class SubjectType { ITEM, PERSON, PLACE, THING }
enum class Volatility { DAILY, NORMAL, STORED }
enum class NudgeType { DAILY, WEEKLY, DUE, ARRIVAL, LEAVING, WATCH }
enum class NudgeOutcome { SHOWN, OPENED, ACTED, DISMISSED, IGNORED }
enum class MissReason { NO_MATCH, MARKED_WRONG }

/** Everything the owner does that cannot be rebuilt from the words (docs/STORAGE.md rule 3). */
enum class RevisionKind {
    TEXT_CORRECTED, KIND_CHANGED, TASK_DONE, TASK_REOPENED, SNOOZED, DROPPED, MERGED, PINNED, EDITED,
    MADE_PRIVATE, MADE_PUBLIC, DELETED, RESTORED,
    /** Card 16a: a file was added to an existing note (`new` = attachment id) or removed from one (`old` = attachment id). */
    PICTURE_ADDED, PICTURE_REMOVED,
    /**
     * Card 26c: a note's recording was removed and its words kept (`old` = attachment id); the words the app uses were
     * replaced by another writing-out of the recording (`old` and `new` = the text before and after).
     */
    AUDIO_REMOVED, TEXT_REWRITTEN,
    /** Cards 45 and 47: a link to an earlier record was acted on, undone, answered by the owner, or kept as it is. */
    LINK_APPLIED, LINK_UNDONE, LINK_ANSWERED, LINK_KEPT,
    /** Card 47: the earlier record of a link that had been acted on or asked about is gone (`old` = kind and state). */
    LINK_DROPPED,
    /**
     * Card 52: a correction that was carried out took what it did not say from the record it corrects (`record_id` the
     * correction, `new` the earlier record, `old` what was taken: `THINGS`, `ACT`, `DAY:` and the day it had). For Undo.
     */
    LINK_COPIED,
    /**
     * Card 53c, all about a name (`subject_id`). `KINDS_SET`: he ticked its kinds (`old` and `new` = the stored lists).
     * `SEPARATED`: taken out from under the name it was joined with (`old`). `NAMES_DIFFERENT`: he said it is not the
     * name `new`, so the two are not offered again. `MERGED` (above) puts it under `new`.
     */
    KINDS_SET, SEPARATED, NAMES_DIFFERENT,
}

/** Card 45: what a record does to the earlier one it points at. */
enum class LinkKind { FINISHES, CORRECTS, ADDS_TO }

/** Card 45: what became of a link. Written by card 47. */
enum class LinkState { APPLIED, ASKED, UNDONE, DECLINED, KEPT }

/** Card 51: what was done, on an `EVENT` ("bought") or to be done, on a `TASK` ("need to buy"). Null: not known. */
enum class Act { BOUGHT, ATE_OR_DRANK, TOOK, VISITED, PAID }

/** Card 51: where a record's place came from when this note did not say it. Null: he said it in this note. */
enum class PlaceFrom {
    EARLIER_NOTE, NEARBY,
    /** Card 52: he said the place, in a correction, and the things or act came from the note it corrects. */
    CORRECTED, OWNER;

    /** He never named the place for this record: it may not be shown, sent or answered with as if he had. */
    val guessed: Boolean get() = this == EARLIER_NOTE || this == NEARBY
}

/** Card 51: who set a name's kinds. What the owner set, an empty list too, the model never changes. */
enum class KindsBy { MODEL, OWNER }

/**
 * What an attachment holds (docs/cards/16a). `AUDIO` is a voice note's recording (D77, card 26c): at most one per
 * capture; everything that lists pictures leaves it out. `SCAN` is added by card 21.
 */
enum class AttachmentKind { PHOTO, SCREENSHOT, AUDIO }

/** How an attachment arrived. `RECORDER` is the app's own recorder (card 26c). */
enum class AttachmentSource { SHARE, CAMERA, PICKER, RECENT, RECORDER }

/**
 * Card 26c: has the note's recording been written out? Null for every note that has no recording (typed, shared,
 * dictated through the phone's recogniser, and every note made before version 4). Separate from [ExtractState],
 * which keeps meaning "have the words been read into records".
 */
enum class TranscribeState { PENDING, DONE, RETRY, GAVE_UP }

/**
 * Card 26c: one writing-out of a recording. `CURRENT` is the one `capture.text` came from; `OFFERED` waits for the
 * owner ("write it out again"); `REPLACED` is an earlier or declined version; `FAILED` holds a reason code and no words.
 */
enum class TranscriptionStatus { CURRENT, OFFERED, REPLACED, FAILED }

enum class DocType { RECORD, CAPTURE }

/** Card 08 E2: which step gave the answer. `NONE`: nothing did (no match, or the question failed). */
enum class TraceRoute { ROUTER, LOOP, SEARCH, NONE }

/** Card 08 E2: who wrote the answer's words. */
enum class WrittenBy { CODE, MODEL }

enum class TraceOutcome { ANSWERED, GAVE_UP, NO_MATCH }
