package app.stash.data

import androidx.room.withTransaction
import app.stash.domain.Attention
import app.stash.domain.Change
import app.stash.domain.ChangesWords
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.LinkRules
import app.stash.domain.LinkTarget
import app.stash.domain.TaskLifetimes
import app.stash.domain.TaskRules
import app.stash.domain.Titles
import java.time.ZoneId

/**
 * Links between records and what became of them (docs/cards/47). Every change is one transaction, pins both records and
 * writes a revision (`record_id` the earlier record, `new_value` the record that carries the link; ids and states, never
 * words). Nothing here deletes, makes a note not Private or changes a note's words.
 */
class ChangesRepository(
    private val db: StashDatabase,
    private val clock: Clock = Clock.System,
    lifetimes: () -> TaskLifetimes = { TaskLifetimes() },
    zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Called once a change to a to-do is committed, so reminders can be planned again. */
    private val changed: () -> Unit = {},
) {
    private val revisions = RevisionWriter(db, clock)

    /** Without its own `changed`: it works inside a transaction here, and [changed] is called after that. */
    private val tasks = TaskRepository(db, clock, lifetimes, zone)

    // ---------------------------------------------------------------- what the pipeline does

    /** The rules' view of the record [r] points at. */
    suspend fun target(r: RecordEntity): LinkTarget? {
        val id = r.linkRecordId ?: return null
        val t = db.records().get(id)
        val private = withheld()
        val live = t != null && t.deletedAt == null && r.deletedAt == null && t.id !in private && r.id !in private
        return LinkTarget(id, outOfReach = !live, pinned = t?.pinned == true, task = db.tasks().get(id))
    }

    /** A clear case. A finished to-do is already closed by card 05; a correction makes the earlier record history here. */
    suspend fun apply(recordId: String) = db.withTransaction {
        val r = db.records().get(recordId) ?: return@withTransaction
        val target = r.linkRecordId ?: return@withTransaction
        edit(recordId) { it.copy(linkState = LinkState.APPLIED, pinned = true, supersedesRecordId = if (r.linkKind == LinkKind.CORRECTS) target else it.supersedesRecordId) }
        edit(target) { it.copy(pinned = true) }
        revisions.write(RevisionKind.LINK_APPLIED, captureId = r.captureId, recordId = target, new = recordId)
    }

    /** An unclear case: nothing changes but that it is listed. */
    suspend fun ask(recordId: String) = db.withTransaction { edit(recordId) { it.copy(linkState = LinkState.ASKED) } }

    suspend fun unlink(recordId: String) = db.withTransaction { edit(recordId) { it.copy(linkKind = null, linkRecordId = null, linkState = null) } }

    // ---------------------------------------------------------------- what the owner does

    /** "Undo". False when there was nothing to undo (any of these: the row had already been answered). */
    suspend fun undo(recordId: String): Boolean = act(recordId, LinkState.APPLIED, LinkState.UNDONE, RevisionKind.LINK_UNDONE) { r, target ->
        val task = db.tasks().get(target.id)
        when (r.linkKind) {
            LinkKind.FINISHES -> if (LinkRules.closedBy(task, r.id)) tasks.reopen(target.id)
            else -> {
                if (r.supersedesRecordId == target.id) edit(r.id) { it.copy(supersedesRecordId = null) }
                if (task?.state == TaskState.DROPPED && droppedByAnswer(r, target)) tasks.reopen(target.id)
            }
        }
        LinkState.APPLIED.name
    }

    suspend fun yes(recordId: String): Boolean = act(recordId, LinkState.ASKED, LinkState.APPLIED, RevisionKind.LINK_ANSWERED) { r, target ->
        val old = if (r.linkKind == LinkKind.FINISHES) {
            if (!tasks.closeBySpeaking(target.id, r.id)) return@act null
            LinkState.ASKED.name
        } else {
            edit(r.id) { it.copy(supersedesRecordId = target.id) }
            unfold(r, target)
            if (db.tasks().get(target.id)?.let(TaskRules::isOpenOrSnoozed) == true) {
                tasks.drop(target.id)
                DROPPED
            } else LinkState.ASKED.name
        }
        clearMark(r, target)
        old
    }

    suspend fun no(recordId: String): Boolean = act(recordId, LinkState.ASKED, LinkState.DECLINED, RevisionKind.LINK_ANSWERED) { r, target ->
        if (r.linkKind == LinkKind.CORRECTS) unfold(r, target)
        clearMark(r, target)
        LinkState.ASKED.name
    }

    /** "OK" on one row, or "Clear the list" on all those shown. */
    suspend fun keep(recordIds: List<String>): Int = db.withTransaction {
        recordIds.count { id -> act(id, LinkState.APPLIED, LinkState.KEPT, RevisionKind.LINK_KEPT) { _, _ -> LinkState.APPLIED.name } }
    }

    /** One answer. [change] returns the revision's old value, or null when it can no longer be done. */
    private suspend fun act(
        recordId: String, from: LinkState, to: LinkState, what: RevisionKind, change: suspend (RecordEntity, RecordEntity) -> String?,
    ): Boolean {
        val r = db.withTransaction {
            val r = db.records().get(recordId)?.takeIf { it.linkState == from && it.deletedAt == null } ?: return@withTransaction null
            val target = r.linkRecordId?.let { db.records().get(it) }?.takeIf { it.deletedAt == null } ?: return@withTransaction null
            val old = change(r, target) ?: return@withTransaction null
            edit(r.id) { it.copy(linkState = to, pinned = true) }
            edit(target.id) { it.copy(pinned = true) }
            revisions.write(what, captureId = r.captureId, recordId = target.id, old = old, new = r.id)
            r
        } ?: return false
        Dbg.event(DbgComponent.LINK, DbgCode.ANSWERED, n1 = r.linkKind?.ordinal, n2 = to.ordinal, refId = r.id)
        if (to != LinkState.KEPT) try { changed() } catch (e: Exception) { /* planning again is never worth failing a tap */ }
        return true
    }

    /** Did answering "Yes, replace it" take [target] off the to-do list? */
    private suspend fun droppedByAnswer(r: RecordEntity, target: RecordEntity): Boolean =
        db.revisions().forCapture(target.captureId).any {
            it.what == RevisionKind.LINK_ANSWERED && it.recordId == target.id && it.newValue == r.id && it.oldValue == DROPPED
        }

    /**
     * "Call the vet on Friday" after "Call the vet on Thursday" reads as the same to-do, so card 05 folded the new one
     * into the old one. Once he has said which it is, the new one is a to-do of its own; else a "Yes" would lose both.
     */
    private suspend fun unfold(r: RecordEntity, target: RecordEntity) {
        if (r.attention != Attention.DUPLICATE_OF_PREFIX + target.id) return
        edit(r.id) { it.copy(attention = null) }
        if (db.tasks().get(r.id)?.state == TaskState.DROPPED) tasks.reopen(r.id)
    }

    private suspend fun clearMark(r: RecordEntity, target: RecordEntity) =
        edit(r.id) { if (it.attention == Attention.DID_THIS_FINISH_PREFIX + target.id) it.copy(attention = null) else it }

    private suspend fun edit(id: String, change: (RecordEntity) -> RecordEntity) {
        val r = db.records().get(id) ?: return
        val n = change(r)
        if (n != r) db.records().update(n.stamped(clock))
    }

    // ---------------------------------------------------------------- what the screens show

    /** Records that are Private: their note is, or a subject they name (the rule of [AskRepository]). */
    private suspend fun withheld(): Set<String> =
        AskRepository(db, SearchIndex(db), ReadingRepository(db)).privateNotesForCounting().mapNotNull { it.recordId }.toSet()

    private class Live(val record: RecordEntity, val capture: CaptureEntity, val task: TaskEntity?)

    private suspend fun live(includeSensitive: Boolean): Map<String, Live> {
        val hidden = if (includeSensitive) emptySet() else withheld()
        return db.captures().live().flatMap { c -> c.records.map { Live(it.record, c.capture, it.task) } }
            .filter { it.record.deletedAt == null && it.record.id !in hidden && (includeSensitive || !it.capture.sensitive) }
            .associateBy { it.record.id }
    }

    /** Everything that was changed or asked, newest note first. With a Private note on either side it is left out. */
    suspend fun changes(includeSensitive: Boolean): List<Change> {
        val all = live(includeSensitive)
        return all.values.mapNotNull { x ->
            val kind = x.record.linkKind ?: return@mapNotNull null
            val target = all[x.record.linkRecordId] ?: return@mapNotNull null
            val state = x.record.linkState?.let { LinkRules.shown(kind, it, x.record.id, target.task) } ?: return@mapNotNull null
            Change(kind, state, x.record, x.capture, target.record, target.capture)
        }.sortedWith(compareByDescending<Change> { it.capture.createdAt }.thenBy { it.record.seq })
    }

    /** The lines under each item of one note: record id to lines. A link he undid or said no to, or has yet to answer, is not one. */
    suspend fun linesOnNote(captureId: String, includeSensitive: Boolean): Map<String, List<String>> {
        val all = live(includeSensitive)
        val out = LinkedHashMap<String, MutableList<String>>()
        for (x in all.values) {
            val kind = x.record.linkKind ?: continue
            val target = all[x.record.linkRecordId] ?: continue
            val state = x.record.linkState?.let { LinkRules.shown(kind, it, x.record.id, target.task) ?: continue }
            if (state != null && state != LinkState.APPLIED && state != LinkState.KEPT) continue
            if (x.capture.id == captureId) out.getOrPut(x.record.id) { mutableListOf() } += ChangesWords.onNote(kind, target.record.title)
            if (target.capture.id == captureId) {
                val line = when (kind) {
                    // Only once it was carried out.
                    LinkKind.CORRECTS -> ChangesWords.CORRECTED_BY.takeIf { state != null }
                    LinkKind.ADDS_TO -> ChangesWords.ADDED_TO_BY
                    LinkKind.FINISHES -> null // the to-do already says it is done
                }
                val lines = out.getOrPut(target.record.id) { mutableListOf() }
                if (line != null && line !in lines) lines += line
            }
        }
        return out.filterValues { it.isNotEmpty() }
    }

    private companion object {
        /** The old value of a "Yes" that took an open to-do off the list. */
        const val DROPPED = "ASKED:DROPPED"
    }
}

/** Keeping links whole when the record they point at goes away. Call inside the transaction that removes it. */
internal class RecordLinks(private val db: StashDatabase, private val clock: Clock) {
    /**
     * The older note was read again: [gone] are its records that were removed, [new] those written instead. A link follows
     * to the one new record of the same kind and title; without one it is dropped. (What was carried out or answered is
     * pinned on both sides, so a re-read never removes it: this is for a stored link or an open question.)
     */
    suspend fun follow(linked: List<RecordEntity>, gone: List<RecordEntity>, new: List<RecordEntity>) {
        val lost = mutableListOf<RecordEntity>()
        // Read again: the caller has changed some of these rows since.
        for (r in linked.mapNotNull { db.records().get(it.id) }) {
            val old = gone.first { it.id == r.linkRecordId }
            val now = new.filter { it.kind == old.kind && Titles.norm(it.title) == Titles.norm(old.title) }.singleOrNull()
            if (now == null) { lost += r; continue }
            db.records().update(
                r.copy(
                    linkRecordId = now.id,
                    claimsToCloseRecordId = if (r.claimsToCloseRecordId == old.id) now.id else r.claimsToCloseRecordId,
                    attention = r.attention?.let { a -> MARKS.firstOrNull { a == it + old.id }?.plus(now.id) ?: a },
                ).stamped(clock),
            )
        }
        drop(lost)
    }

    /** The link comes off, with card 05's mark for the same record. One that had been acted on or asked leaves a revision. */
    suspend fun drop(linked: List<RecordEntity>) {
        for (r in linked.mapNotNull { db.records().get(it.id) }) {
            val state = r.linkState
            if (state != null) {
                RevisionWriter(db, clock).write(RevisionKind.LINK_DROPPED, captureId = r.captureId, recordId = r.id, old = "${r.linkKind}:$state")
            }
            db.records().update(
                r.copy(
                    linkKind = null, linkRecordId = null, linkState = null,
                    claimsToCloseRecordId = r.claimsToCloseRecordId.takeIf { it != r.linkRecordId },
                    attention = r.attention.takeIf { a -> a != Attention.DID_THIS_FINISH_PREFIX + r.linkRecordId },
                ).stamped(clock),
            )
        }
    }

    private companion object {
        val MARKS = listOf(Attention.DID_THIS_FINISH_PREFIX, Attention.DUPLICATE_OF_PREFIX, Attention.SAME_AS_TASK_PREFIX)
    }
}
