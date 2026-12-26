package app.stash.data

import androidx.room.withTransaction
import app.stash.domain.Attention
import app.stash.domain.Change
import app.stash.domain.ChangesWords
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.ExtractionChecks
import app.stash.domain.LinkRules
import app.stash.domain.LinkTarget
import app.stash.domain.RecordKind
import app.stash.domain.RelatedPicker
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
    private val links = RecordLinks(db, clock)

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
        if (r.linkKind == LinkKind.CORRECTS) links.takeUnsaid(recordId, target)
        revisions.write(RevisionKind.LINK_APPLIED, captureId = r.captureId, recordId = target, new = recordId)
    }

    /** An unclear case: nothing changes but that it is listed. */
    suspend fun ask(recordId: String) = db.withTransaction { edit(recordId) { it.copy(linkState = LinkState.ASKED) } }

    /** Card 52: an item that adds to one of the last hours, and names no place, was probably where that one was. */
    suspend fun carryPlace(recordId: String) = db.withTransaction { links.carryPlace(recordId) }

    suspend fun unlink(recordId: String) = db.withTransaction { links.putBack(recordId); edit(recordId) { it.copy(linkKind = null, linkRecordId = null, linkState = null) } }

    // ---------------------------------------------------------------- what the owner does

    /** "Undo". False when there was nothing to undo (any of these: the row had already been answered). */
    suspend fun undo(recordId: String): Boolean = act(recordId, LinkState.APPLIED, LinkState.UNDONE, RevisionKind.LINK_UNDONE) { r, target ->
        val task = db.tasks().get(target.id)
        when (r.linkKind) {
            LinkKind.FINISHES -> if (LinkRules.closedBy(task, r.id)) tasks.reopen(target.id)
            else -> {
                if (r.supersedesRecordId == target.id) edit(r.id) { it.copy(supersedesRecordId = null) }
                links.putBack(r.id)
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
            links.takeUnsaid(r.id, target.id)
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

/**
 * What a record has from the one it points at (card 52), and keeping links whole when that one goes away. Call inside the
 * transaction that makes or removes the link.
 */
internal class RecordLinks(private val db: StashDatabase, private val clock: Clock) {
    private val things = RecordThings(db, clock)

    /**
     * `ADDS_TO`: the earlier record's place, marked `EARLIER_NOTE`, when [recordId] names none. Only a place he said
     * himself is carried (never a carried one), only for [CARRY_MS] (D103), and neither to nor from a to-do: where he
     * means to do something is not where he was. The words stay empty, since this note does not say it.
     */
    suspend fun carryPlace(recordId: String) {
        val r = db.records().get(recordId)?.takeIf { it.linkKind == LinkKind.ADDS_TO && it.kind != RecordKind.TASK } ?: return
        if (r.placeSubjectId != null || r.placeText != null || r.placeFrom != null) return
        val place = r.linkRecordId?.let { db.records().get(it) }?.let { from ->
            val gap = (db.captures().get(r.captureId)?.createdAt ?: return) - (db.captures().get(from.captureId)?.createdAt ?: return)
            saidPlace(from).takeIf { gap in 0..CARRY_MS }
        } ?: return
        db.records().update(r.copy(placeSubjectId = place, placeFrom = PlaceFrom.EARLIER_NOTE).stamped(clock))
    }

    private fun saidPlace(r: RecordEntity): String? = r.placeSubjectId.takeIf { r.kind != RecordKind.TASK && r.placeFrom?.guessed != true }

    /**
     * `CORRECTS`, once carried out: the things and the act of [targetId] when [recordId] names no thing ("No, that was
     * Sprouts"), and its day when the correction says no time, since it may be made days later. An act belongs to its
     * kind (bought, or to buy), so it is taken only from the same one. A revision says what was taken.
     */
    suspend fun takeUnsaid(recordId: String, targetId: String) {
        val r = db.records().get(recordId) ?: return
        val from = db.records().get(targetId) ?: return
        val theirs = things.of(targetId)
        val namesNone = things.of(recordId).isEmpty()
        val takeThings = namesNone && theirs.isNotEmpty()
        val takeAct = namesNone && r.act == null && from.act != null && r.kind == from.kind
        val takeDay = r.day != null && from.day != null && r.day != from.day && r.happenedText == null && r.saidNow != true
        val taken = listOfNotNull(THINGS.takeIf { takeThings }, ACT.takeIf { takeAct }, "$DAY${r.day}".takeIf { takeDay })
        if (taken.isEmpty()) return
        if (takeThings) things.replace(recordId, theirs)
        db.records().update(
            r.copy(
                act = if (takeAct) from.act else r.act,
                day = if (takeDay) from.day else r.day,
                placeFrom = if (takeThings || takeAct) r.placeFrom ?: PlaceFrom.CORRECTED else r.placeFrom,
            ).stamped(clock),
        )
        RevisionWriter(db, clock).write(RevisionKind.LINK_COPIED, captureId = r.captureId, recordId = recordId, old = taken.joinToString(" "), new = targetId)
    }

    /** The link is undone or comes off: what [carryPlace] or [takeUnsaid] gave the record goes with it. */
    suspend fun putBack(recordId: String) {
        val r = db.records().get(recordId) ?: return
        when (r.linkKind) {
            LinkKind.ADDS_TO -> if (r.placeFrom == PlaceFrom.EARLIER_NOTE) {
                db.records().update(r.copy(placeSubjectId = null, placeFrom = null).stamped(clock))
            }
            LinkKind.CORRECTS -> {
                val taken = db.revisions().forCapture(r.captureId)
                    .lastOrNull { it.what == RevisionKind.LINK_COPIED && it.recordId == r.id && it.newValue == r.linkRecordId }
                    ?.oldValue?.split(' ') ?: return
                if (THINGS in taken) things.replace(r.id, emptyList())
                val day = taken.firstOrNull { it.startsWith(DAY) }?.removePrefix(DAY)?.toLongOrNull()
                db.records().update(
                    r.copy(
                        act = r.act.takeUnless { ACT in taken }, day = day ?: r.day,
                        placeFrom = r.placeFrom.takeUnless { it == PlaceFrom.CORRECTED },
                    ).stamped(clock),
                )
            }
            else -> Unit
        }
    }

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
                // Card 50: the model seldom words a title twice alike. A link that only adds follows the words quoted.
                ?: new.takeIf { r.linkKind == LinkKind.ADDS_TO }
                    ?.filter { it.kind == old.kind && (ExtractionChecks.quoteInText(it.quote, old.quote) || ExtractionChecks.quoteInText(old.quote, it.quote)) }?.singleOrNull()
            if (now == null) { lost += r; continue }
            // The earlier note may name another place now, or none.
            val carried = r.linkKind == LinkKind.ADDS_TO && r.placeFrom == PlaceFrom.EARLIER_NOTE
            val place = if (carried) saidPlace(now) else r.placeSubjectId
            db.records().update(
                r.copy(
                    placeSubjectId = place, placeFrom = r.placeFrom.takeUnless { carried && place == null },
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
        for (id in linked.map { it.id }) {
            putBack(id)
            val r = db.records().get(id) ?: continue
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

    companion object {
        /** How long after a note its place may still be where he is (D103). */
        const val CARRY_MS = RelatedPicker.RECENT_MS
        private const val THINGS = "THINGS"
        private const val ACT = "ACT"
        private const val DAY = "DAY:"
        private val MARKS = listOf(Attention.DID_THIS_FINISH_PREFIX, Attention.DUPLICATE_OF_PREFIX, Attention.SAME_AS_TASK_PREFIX)
    }
}
