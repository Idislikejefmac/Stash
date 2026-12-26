package app.stash.data

import app.stash.ask.Filed
import app.stash.ask.LookupSource
import app.stash.ask.NameRow
import app.stash.ask.NoteRow
import app.stash.domain.NameKind
import app.stash.domain.ReadingCatalog
import app.stash.domain.ReadingFact
import app.stash.domain.ReadingSession
import app.stash.domain.RecordKind
import app.stash.domain.SearchDocs

/**
 * What card 08's lookups read, over the database (docs/STORAGE.md rule 1: the lookups never touch a DAO). Read-only.
 *
 * Privacy: with `includeSensitive = false` a row is left out when its capture is Private or when any subject it names
 * (its subject, item, person, place or things) is Private. No app gate exists yet (card 02), so the app passes false
 * everywhere; [privateNotesForCounting] is the one door to Private rows, and its callers only count them or leave them out by id.
 */
class AskRepository(
    private val db: StashDatabase,
    private val index: SearchIndex,
    private val readings: ReadingRepository,
) : LookupSource {

    override suspend fun notes(includeSensitive: Boolean): List<NoteRow> =
        rows().filter { includeSensitive || !it.second }.map { it.first }

    override suspend fun privateNotesForCounting(): List<NoteRow> = rows().filter { it.second }.map { it.first }

    override suspend fun privateNames(): List<String> =
        db.subjects().all().filter { it.sensitive }.flatMap { listOf(it.name) + SearchDocs.jsonList(it.aliases) }

    override suspend fun placeAndThingNames(includeSensitive: Boolean): List<NameRow> {
        val all = db.subjects().all().associateBy { it.id }
        return all.values.filter { it.type != SubjectType.PERSON }.mapNotNull { s ->
            var root = s
            val seen = mutableSetOf(s.id)
            while (root.mergedIntoId != null) root = all[root.mergedIntoId]?.takeIf { seen.add(it.id) } ?: break
            if (!includeSensitive && (s.sensitive || root.sensitive)) return@mapNotNull null
            NameRow(s.id, root.id, s.type == SubjectType.PLACE, root.name, listOf(s.name) + SearchDocs.jsonList(s.aliases), NameKind.fromJson(root.kinds))
        }
    }

    /** Every live row, each with whether it is Private (its capture, or a subject it names). */
    private suspend fun rows(): List<Pair<NoteRow, Boolean>> {
        val captures = db.captures().live()
        val subjects = db.subjects().all().associateBy { it.id }
        val rule = PrivateRule.load(db)
        val pictures = db.attachments().pictureCounts().associate { it.captureId to it.count }
        val pictureWords = db.attachments().allOcrTexts().groupBy({ it.captureId }, { it.text })
        // A live record that another live record supersedes is history.
        val superseded = captures.flatMap { c -> c.records }.filter { it.record.deletedAt == null }
            .mapNotNull { it.record.supersedesRecordId }.toSet()
        val byRecord = captures.flatMap { c -> c.records.filter { it.record.deletedAt == null }.map { it.record.id to (c.capture to it) } }.toMap()
        // Card 62: the capture and record a carried place comes from, while that record is still current, not Private and says the place.
        fun placeSource(rec: RecordEntity): Pair<CaptureEntity, RecordEntity>? {
            if (rec.placeFrom != PlaceFrom.EARLIER_NOTE || rec.linkKind != LinkKind.ADDS_TO || rec.placeSubjectId == null) return null
            val (cap, from) = byRecord[rec.linkRecordId] ?: return null
            val said = from.record.kind != RecordKind.TASK && from.record.placeSubjectId == rec.placeSubjectId && from.record.placeFrom?.guessed != true
            return (cap to from.record).takeIf { said && from.record.id !in superseded && !cap.sensitive && !rule.names(from) }
        }
        val things = db.recordThings().all().groupBy({ it.recordId }, { it.subjectId })
        val out = mutableListOf<Pair<NoteRow, Boolean>>()
        for (c in captures) {
            val cap = c.capture
            val pics = pictures[cap.id] ?: 0
            val read = pictureWords[cap.id]?.joinToString("\n").orEmpty()
            val live = c.records.filter { it.record.deletedAt == null }.sortedBy { it.record.seq }
            if (live.isEmpty()) {
                if (cap.text.isBlank() && pics == 0) continue // a recording still waiting for its words
                val text = cap.text.ifBlank { "A note with a picture" }
                out += NoteRow(null, cap.id, null, text.take(80), cap.text, cap.text, cap.createdAt, pictures = pics, zone = cap.zone, pictureText = read) to cap.sensitive
                continue
            }
            for (r in live) {
                val rec = r.record
                val w = r.whereabouts
                val subject = rec.subjectId?.let { subjects[it] }
                val item = w?.itemSubjectId?.let { subjects[it] }
                val person = w?.personSubjectId?.let { subjects[it] }
                val place = rec.placeSubjectId?.let { subjects[it] }
                val private = cap.sensitive || rule.names(r)
                val earlier = placeSource(rec)
                out += NoteRow(
                    recordId = rec.id, captureId = cap.id, kind = rec.kind, title = rec.title, quote = rec.quote,
                    captureText = cap.text, capturedAt = cap.createdAt,
                    subjectId = rec.subjectId, subjectName = subject?.name, subjectAliases = SearchDocs.jsonList(subject?.aliases),
                    place = rec.placeText?.takeIf { it.isNotBlank() } ?: place?.name?.takeUnless { rec.placeFrom?.guessed == true },
                    itemSubjectId = w?.itemSubjectId, itemText = w?.itemText,
                    itemNames = listOfNotNull(item?.name) + SearchDocs.jsonList(item?.aliases),
                    whereText = w?.whereText, personText = w?.personText ?: person?.name, direction = w?.direction,
                    saidDateText = w?.saidDateText, returnedAt = w?.returnedAt,
                    volatility = item?.volatility ?: subject?.volatility,
                    happenedOn = rec.happenedOn, superseded = rec.id in superseded, pictures = pics, zone = cap.zone,
                    pictureText = read, topic = rec.topic,
                    filed = Filed(
                        byFiler = rec.saidNow != null, act = rec.act, day = rec.day, whenSaid = rec.happenedText, sure = rec.confidence != Confidence.LOW,
                        placeId = rec.placeSubjectId, placeGuessed = rec.placeFrom?.guessed == true, things = things[rec.id].orEmpty(),
                        replaces = rec.supersedesRecordId,
                        mayCorrect = rec.linkRecordId.takeIf { rec.linkKind == LinkKind.CORRECTS && (rec.linkState == null || rec.linkState == LinkState.ASKED) },
                        placeEarlierMs = earlier?.let { cap.createdAt - it.first.createdAt }, placeEarlierRecord = earlier?.second?.id,
                        now = rec.saidNow == true,
                    ),
                    otherWords = SearchDocs.jsonList(rec.otherWords),
                ) to private
            }
        }
        return out
    }

    override fun indexVersion(): Long = SearchIndex.version

    override suspend fun textHits(words: String): Set<String> =
        index.search(words).flatMap { listOf(it.docId, it.captureId) }.toSet()

    override suspend fun tasks(includeSensitive: Boolean): List<TaskItem> {
        val rule = PrivateRule.load(db)
        return TaskItems.from(db.captures().live(), includeSensitive).filter { includeSensitive || !rule.names(it.record, it.task, null) }
    }

    override suspend fun readingCatalog(includeSensitive: Boolean): ReadingCatalog = readings.catalog(includeSensitive)

    override suspend fun looseReadings(subjectId: String, metricId: String?, after: Long, includeSensitive: Boolean) =
        readings.looseAfter(subjectId, metricId, after, includeSensitive)

    override suspend fun latestReadings(metricId: String, n: Int, includeSensitive: Boolean): List<ReadingFact> =
        readings.latest(metricId, n, includeSensitive)

    override suspend fun latestSession(subjectId: String, includeSensitive: Boolean): ReadingSession? =
        readings.latestSession(subjectId, includeSensitive)
}

/** Whether a record names a Private subject in any of its parts, its things (card 52) included. One rule for whatever hides them. */
internal class PrivateRule private constructor(private val subjects: Set<String>, private val byThing: Set<String>) {
    fun names(r: RecordWithParts): Boolean = names(r.record, r.task, r.whereabouts)

    fun names(r: RecordEntity, task: TaskEntity?, w: WhereaboutsEntity?): Boolean =
        r.id in byThing || listOf(r.subjectId, r.placeSubjectId, task?.atPlaceSubjectId, w?.itemSubjectId, w?.personSubjectId).any { it in subjects }

    companion object {
        suspend fun load(db: StashDatabase) = PrivateRule(
            db.subjects().all().filter { it.sensitive }.map { it.id }.toSet(), db.recordThings().recordIdsNamingPrivate().toSet(),
        )
    }
}
