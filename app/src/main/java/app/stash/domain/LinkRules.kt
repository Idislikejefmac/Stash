package app.stash.domain

import app.stash.data.Confidence
import app.stash.data.LinkKind
import app.stash.data.LinkState
import app.stash.data.TaskEntity
import app.stash.data.TaskState

/** What to do about a new record's link to an earlier one (docs/cards/47 A2). */
enum class LinkDecision {
    /** Carry it out (or it already was, by card 05 or the projector) and list it with Undo. */
    APPLY,

    /** Change nothing and list it as a question. */
    ASK,

    /** Keep the link as it is; nothing is listed. */
    STORE,

    /** Take the link off; nothing is listed. */
    CLEAR,
}

/** The earlier record, as the rules need to see it. */
data class LinkTarget(
    val recordId: String,
    /** Its note or this one is Private, in the bin or gone. */
    val outOfReach: Boolean,
    val pinned: Boolean,
    /** Its to-do row; null when it is not a to-do. */
    val task: TaskEntity?,
)

/** Pure. A wrongly closed or replaced item is worse than a question, so only a clear case is carried out. */
object LinkRules {
    fun decide(kind: LinkKind, recordId: String, sure: Confidence, supersedes: String?, target: LinkTarget): LinkDecision {
        if (target.outOfReach) return LinkDecision.CLEAR
        val open = target.task?.let(TaskRules::isOpenOrSnoozed) == true
        return when (kind) {
            LinkKind.ADDS_TO -> LinkDecision.STORE
            // Card 05's hook has already run: it closed the to-do, or was not sure enough and left it open.
            LinkKind.FINISHES -> when {
                closedBy(target.task, recordId) -> LinkDecision.APPLY
                open -> LinkDecision.ASK
                else -> LinkDecision.STORE
            }
            LinkKind.CORRECTS -> when {
                // A moved item: the projector has already made the older place history (and pinned it).
                supersedes == target.recordId -> LinkDecision.APPLY
                // It already replaces something else, and a record can replace only one.
                supersedes != null -> LinkDecision.STORE
                open -> LinkDecision.ASK
                sure == Confidence.HIGH && !target.pinned -> LinkDecision.APPLY
                else -> LinkDecision.ASK
            }
        }
    }

    fun closedBy(task: TaskEntity?, recordId: String): Boolean = task?.state == TaskState.DONE && task.closedByRecordId == recordId

    /**
     * How a link is listed now. The owner may have answered it elsewhere, on the "To handle" tab: a to-do put back there
     * is no longer a change, and one no longer open leaves nothing to ask (null: not listed).
     */
    fun shown(kind: LinkKind, state: LinkState, recordId: String, task: TaskEntity?): LinkState? = when {
        kind != LinkKind.FINISHES -> state
        state == LinkState.APPLIED && !closedBy(task, recordId) -> LinkState.UNDONE
        state == LinkState.ASKED && task?.let(TaskRules::isOpenOrSnoozed) != true -> null
        else -> state
    }
}
