package app.stash.domain

import app.stash.data.CaptureEntity
import app.stash.data.Confidence
import app.stash.data.Direction
import app.stash.data.DueKind
import app.stash.data.Ids
import app.stash.data.LinkKind
import app.stash.data.MetricEntity
import app.stash.data.ReadingEntity
import app.stash.data.RecordBundle
import app.stash.data.RecordEntity
import app.stash.data.SubjectEntity
import app.stash.data.SubjectType
import app.stash.data.TaskEntity
import app.stash.data.WhereaboutsEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A current (not superseded, not deleted) placement or loan, as the projector needs to see it. */
data class ItemRecordRef(
    val recordId: String,
    val captureId: String,
    val itemSubjectId: String,
    val kind: RecordKind,
    val direction: Direction,
    val copyLabel: String?,
    val returnedAt: Long?,
    /** When its capture was made. */
    val capturedAt: Long,
)

/** Everything the projector reads besides the capture's own records. The caller loads it; nothing here writes. */
data class ProjectionContext(
    val existingSubjects: List<SubjectEntity> = emptyList(),
    val existingMetrics: List<MetricEntity> = emptyList(),
    val currentItemRecords: List<ItemRecordRef> = emptyList(),
    /** Context label (`T1`) to the open task's record id. */
    val openTasks: Map<String, String> = emptyMap(),
    val today: LocalDate,
    val zone: ZoneId,
    val now: Long,
    val newId: () -> String = Ids::new,
    /** Card 45: label (`R1`) to the record id it was offered for. Empty until card 46. */
    val related: Map<String, String> = emptyMap(),
    /** Card 47: the record ids in [related] that are to-dos. */
    val relatedTasks: Set<String> = emptySet(),
)

data class ReturnedMark(val loanRecordId: String, val returnedAt: Long)

/** The rows to write for one extraction. The projector only builds them; a repository writes them in one transaction. */
data class Projection(
    val newSubjects: List<SubjectEntity>,
    val newMetrics: List<MetricEntity>,
    val bundles: List<RecordBundle>,
    /** Older placements or loans that a new record replaced: they become pinned. */
    val olderToPin: List<String>,
    /** Open loans that a "gave it back" record closed. */
    val returned: List<ReturnedMark>,
    /** Some record describes a physical thing a picture would help find again. */
    val photoHint: Boolean,
    /** Card 52: names that were there before and were given kinds. */
    val changedSubjects: List<SubjectEntity> = emptyList(),
)

/** Turns checked extractor output into rows (docs/cards/03 section E). Pure: returns rows, writes nothing. */
object Projector {
    fun project(
        capture: CaptureEntity,
        extractionId: String,
        checked: List<CheckedRecord>,
        ctx: ProjectionContext,
    ): Projection {
        val subjects = SubjectResolver(ctx.existingSubjects, ctx.now, ctx.newId)
        val metrics = MetricResolver(ctx.existingMetrics, ctx.now, ctx.newId)
        val bundles = mutableListOf<RecordBundle>()
        val toPin = linkedSetOf<String>()
        val returned = mutableListOf<ReturnedMark>()
        val latestNewByItem = mutableMapOf<String, String>()
        var photoHint = false

        for ((seq, c) in checked.withIndex()) {
            val r = c.record
            val recordId = ctx.newId()
            var sameAs: String? = null

            fun link(name: String?, type: SubjectType): SubjectEntity? {
                if (name.isNullOrBlank()) return null
                val res = subjects.resolve(name, type, capture.sensitive) ?: return null
                if (res.sameAsId != null && sameAs == null) sameAs = res.sameAsId
                return res.subject
            }

            val itemSubject = link(r.item, SubjectType.ITEM)
            val subject = link(r.subject, r.subjectType ?: SubjectType.THING) ?: itemSubject
            val placeSubject = link(r.place, SubjectType.PLACE)
            // Card 59: "my next errand" is no place, and gets no place name.
            val atPlaceSubject = link(r.atPlace.takeUnless { r.kind == RecordKind.TASK && Outing.isAny(it) }, SubjectType.PLACE)
            val personSubject = link(r.person, SubjectType.PERSON)

            // Card 52. A thing that is spelled much like another is not put on the attention list, as a main name is: a
            // shopping note names many. An unsure item gives no name a kind.
            val things = r.things.mapNotNull { t ->
                subjects.resolve(t.name, SubjectType.THING, capture.sensitive)?.subject?.also { if (r.sure != Confidence.LOW) subjects.giveKinds(it.id, t.kinds) }
            }
            (placeSubject ?: atPlaceSubject)?.let { if (r.sure != Confidence.LOW) subjects.giveKinds(it.id, r.placeKinds) }

            // Card 56b: a time with no day ("at seven thirty") is of the note's day, which [ProjectionContext.today] is.
            val ofTheNote = r.kind != RecordKind.TASK && DateResolver.sameDay(r.whenExpr, capture.createdAt, ctx.zone)
            val happened = if (ofTheNote) ctx.today else DateResolver.resolveHappenedInNote(r.whenExpr, ctx.today)
            var supersedes: String? = null
            if ((r.kind == RecordKind.PLACED || r.kind == RecordKind.LOAN) && itemSubject != null) {
                if (r.kind == RecordKind.LOAN && r.direction == Direction.RETURNED) {
                    val open = ctx.currentItemRecords
                        .filter {
                            it.itemSubjectId == itemSubject.id && it.kind == RecordKind.LOAN && it.captureId != capture.id &&
                                (it.direction == Direction.LENT || it.direction == Direction.BORROWED) && it.returnedAt == null
                        }
                        .maxByOrNull { it.capturedAt }
                    if (open != null) {
                        returned += ReturnedMark(open.recordId, capture.createdAt)
                        toPin += open.recordId
                    }
                } else {
                    val prior = latestNewByItem[itemSubject.id]
                    if (prior != null) {
                        supersedes = prior
                    } else {
                        val older = ctx.currentItemRecords
                            .filter { it.itemSubjectId == itemSubject.id && it.captureId != capture.id && it.capturedAt <= capture.createdAt }
                            .maxByOrNull { it.capturedAt }
                        if (older != null) {
                            supersedes = older.recordId
                            toPin += older.recordId
                        }
                    }
                    latestNewByItem[itemSubject.id] = recordId
                }
            }

            val attention = c.attention ?: sameAs?.let { Attention.SAME_AS_PREFIX + it }
            val linkedTo = r.link?.let { ctx.related[it.to] }
            val record = RecordEntity(
                id = recordId, captureId = capture.id, extractionId = extractionId, seq = seq, kind = r.kind,
                title = r.title.trim().ifEmpty { r.quote }.take(80), quote = r.quote,
                subjectId = subject?.id, placeSubjectId = placeSubject?.id, placeText = r.place, spotText = r.spot,
                happenedOn = happened?.toString(), happenedText = r.whenExpr?.said,
                confidence = r.sure, attention = attention, pinned = false,
                supersedesRecordId = supersedes,
                claimsToCloseRecordId = r.closes?.let { ctx.openTasks[it] }
                    // Card 47: finishing an earlier to-do is decided by card 05's rules, as any other claim.
                    ?: linkedTo?.takeIf { r.link?.kind == LinkKind.FINISHES && it in ctx.relatedTasks },
                aliases = SubjectResolver.aliasesJson(r.aliases), tags = SubjectResolver.aliasesJson(r.tags),
                createdAt = ctx.now, updatedAt = ctx.now,
                topic = r.topic, otherWords = SubjectResolver.aliasesJson(r.otherWords),
                linkKind = r.link?.kind.takeIf { linkedTo != null }, linkRecordId = linkedTo,
                act = r.act, saidNow = r.now,
                // Only an item the filer filed has one. A time still to come is not when it happened or was said, so the day
                // is the note's. Null when he said a time that is no past day ("ages ago").
                day = if (r.now == null) null else (
                    if (r.whenExpr == null || ofTheNote || DateResolver.toCome(r.whenExpr, ctx.today)) ctx.today
                    else DateResolver.resolveDay(r.whenExpr, ctx.today)
                    )?.toEpochDay(),
            )

            val whereabouts = if (r.kind == RecordKind.PLACED || r.kind == RecordKind.LOAN) {
                WhereaboutsEntity(
                    recordId = recordId, itemSubjectId = itemSubject?.id, itemText = r.item ?: r.title,
                    whereText = r.where, personSubjectId = personSubject?.id, personText = r.person,
                    direction = if (r.kind == RecordKind.PLACED) Direction.PLACED else (r.direction ?: Direction.LENT),
                    saidDateText = r.whenExpr?.said, createdAt = ctx.now, updatedAt = ctx.now,
                )
            } else null

            val task = if (r.kind == RecordKind.TASK) taskRow(recordId, r, atPlaceSubject, capture, ctx) else null

            val measuredAt = happened?.atTime(12, 0)?.atZone(ctx.zone)?.toInstant()?.toEpochMilli() ?: capture.createdAt
            val readings = if (r.kind == RecordKind.READING) {
                r.readings.map { x ->
                    val metric = metrics.resolve(subject?.id, x.metric, x.unit)
                    ReadingEntity(
                        id = ctx.newId(), recordId = recordId, subjectId = subject?.id, metricId = metric.id,
                        valueText = x.value, valueNum = x.number, unit = x.unit, measuredAt = measuredAt,
                        createdAt = ctx.now, updatedAt = ctx.now,
                    )
                }
            } else emptyList()

            if (r.photoHint == true) photoHint = true
            bundles += RecordBundle(record, whereabouts, task, readings, things.map { it.id })
        }
        return Projection(subjects.newSubjects, metrics.newMetrics, bundles, toPin.toList(), returned, photoHint, subjects.changedSubjects)
    }

    private fun taskRow(
        recordId: String,
        r: ExtractedRecord,
        atPlace: SubjectEntity?,
        capture: CaptureEntity,
        ctx: ProjectionContext,
    ): TaskEntity {
        val remindAt = if (r.remind == true) DateResolver.remindAt(r.due, capture.createdAt, ctx.zone) else null
        val resolved = DateResolver.resolveDue(r.due, ctx.today)
        // Cards 45 and 49: a reminder with a time and no day is due on the day it comes, so that it is nudged.
        val due = if (resolved == Due.None && remindAt != null) Due.On(Instant.ofEpochMilli(remindAt).atZone(ctx.zone).toLocalDate()) else resolved
        val (kind, from, to) = when (due) {
            Due.None -> Triple(DueKind.NONE, null, null)
            Due.Soon -> Triple(DueKind.SOON, null, null)
            is Due.On -> Triple(DueKind.ON, due.date.toString(), null)
            is Due.By -> Triple(DueKind.BY, null, due.date.toString())
            is Due.Window -> Triple(DueKind.WINDOW, due.from.toString(), due.to.toString())
        }
        // Card 59: with no place, the outing words he said ("on my next errand") are kept where the place would be.
        val where = r.atPlace?.takeIf { it.isNotBlank() } ?: if (r.place.isNullOrBlank()) Outing.phrase(r.quote) else null
        val task = TaskEntity(
            recordId = recordId, dueKind = kind, dueFrom = from, dueTo = to, dueText = r.due?.said,
            atPlaceSubjectId = atPlace?.id, atPlaceText = where, perishable = r.perishable == true,
            lastActiveAt = capture.createdAt, createdAt = ctx.now, updatedAt = ctx.now,
            remind = r.remind == true, remindAt = remindAt,
        )
        // Card 06 A1: when time first nudges this task (never, for some).
        return task.copy(nextNudgeOn = NudgePlan.firstNudgeOn(task, ctx.today)?.toString())
    }
}
