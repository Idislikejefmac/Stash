package app.stash.data

import androidx.room.withTransaction
import app.stash.domain.AlsoName
import app.stash.domain.NameBook
import app.stash.domain.NameEntry
import app.stash.domain.NameKind

/**
 * Card 53c: the place and thing names, and what the owner does to them: kinds, "Same as", "Separate", "Different".
 * Nothing is ever deleted here, and whether a name is Private is never changed. Each action writes its revision.
 *
 * A Private name is not listed, offered or changed. Neither is a name that only Private notes say: listing it would
 * show what such a note says.
 */
class NamesRepository(private val db: StashDatabase, private val clock: Clock = Clock.System) {
    private val revisions = RevisionWriter(db, clock)

    suspend fun book(): NameBook = db.withTransaction {
        val names = Names.load(db)
        val different = db.revisions().ofNames().filter { it.what == RevisionKind.NAMES_DIFFERENT }
            .mapNotNull { r -> r.subjectId?.let { setOf(it, r.newValue) } }.toSet()
        val under = names.all.values.filter { it.mergedIntoId != null && names.shown(it) }.groupBy { names.root(it).id }
        val entries = names.all.values.filter { it.mergedIntoId == null && names.shown(it) }.map { s ->
            val group = names.all.values.filter { names.root(it).id == s.id }.map { it.id }.toSet()
            NameEntry(
                s.id, s.name, s.type == SubjectType.PLACE, NameKind.fromJson(s.kinds), s.kindsBy,
                also = under[s.id].orEmpty().sortedBy { it.name.lowercase() }.map { AlsoName(it.id, it.name) },
                uses = names.uses.filter { it.subjectId in group && !it.binned && it.recordId !in names.privateRecords }
                    .map { it.recordId }.distinct().size,
                createdAt = s.createdAt,
            )
        }
        NameBook.of(entries, different)
    }

    /** What he ticked, the main one first. From then on a filing never changes them, none ticked included. */
    suspend fun setKinds(id: String, kinds: List<NameKind>): Boolean = db.withTransaction {
        val s = Names.load(db).row(id) ?: return@withTransaction false
        val of = if (s.type == SubjectType.PLACE) NameKind.Of.PLACE else NameKind.Of.THING
        val now = NameKind.toJson(kinds.filter { it.of == of })
        if (now == s.kinds && s.kindsBy == KindsBy.OWNER) return@withTransaction false
        db.subjects().update(s.copy(kinds = now, kindsBy = KindsBy.OWNER).stamped(clock))
        revisions.write(RevisionKind.KINDS_SET, subjectId = id, old = s.kinds, new = now)
        true
    }

    /**
     * "[id] is the same as [intoId]": [id], and what was under it, goes under [intoId]'s own name. The kept name takes
     * [id]'s kinds when it has none. False when that may not be done, a loop included.
     */
    suspend fun join(id: String, intoId: String): Boolean = db.withTransaction {
        val names = Names.load(db)
        val from = names.row(id) ?: return@withTransaction false
        val chosen = names.all[intoId]?.takeIf(names::shown) ?: return@withTransaction false
        val into = names.row(names.root(chosen).id) ?: return@withTransaction false
        if (into.id == from.id || sort(into) != sort(from)) return@withTransaction false
        for (s in names.all.values.filter { names.root(it).id == from.id }) {
            db.subjects().update(s.copy(mergedIntoId = into.id).stamped(clock))
        }
        if (NameKind.fromJson(into.kinds).isEmpty() && NameKind.fromJson(from.kinds).isNotEmpty()) {
            db.subjects().update(into.copy(kinds = from.kinds, kindsBy = from.kindsBy).stamped(clock))
        }
        revisions.write(RevisionKind.MERGED, subjectId = from.id, new = into.id)
        true
    }

    /**
     * Takes [id] out from under the name it was joined with. Names that came along because they had been joined with
     * [id] go back under it. Kinds the kept name took stay.
     */
    suspend fun separate(id: String): Boolean = db.withTransaction {
        val names = Names.load(db)
        val s = names.all[id] ?: return@withTransaction false
        val kept = s.mergedIntoId ?: return@withTransaction false
        // Whom each name was itself joined with, by him; the pointer is flattened to the last one kept.
        val own = mutableMapOf<String, String?>()
        for (r in db.revisions().ofNames()) {
            val of = r.subjectId ?: continue
            when (r.what) {
                RevisionKind.MERGED -> own[of] = r.newValue
                RevisionKind.SEPARATED -> own[of] = null
                else -> Unit
            }
        }
        fun cameThrough(start: String): Boolean {
            var at = own[start]
            val seen = mutableSetOf(start)
            while (at != null && at != kept && seen.add(at)) {
                if (at == id) return true
                at = own[at]
            }
            return false
        }
        db.subjects().update(s.copy(mergedIntoId = null).stamped(clock))
        for (other in names.all.values.filter { it.id != id && it.mergedIntoId == kept && cameThrough(it.id) }) {
            db.subjects().update(other.copy(mergedIntoId = id).stamped(clock))
        }
        revisions.write(RevisionKind.SEPARATED, subjectId = id, old = kept)
        true
    }

    /** "Different": this pair is not offered again. */
    suspend fun different(a: String, b: String): Boolean = db.withTransaction {
        val names = Names.load(db)
        if (names.row(a) == null || names.row(b) == null) return@withTransaction false
        revisions.write(RevisionKind.NAMES_DIFFERENT, subjectId = a, new = b)
        true
    }

    private fun sort(s: SubjectEntity) = if (s.type == SubjectType.ITEM) SubjectType.THING else s.type

    private class Names(val all: Map<String, SubjectEntity>, val uses: List<NameUse>) {
        /** A record of a Private note, or one that names a Private name. */
        val privateRecords = uses.filter { it.sensitive || all[it.subjectId]?.sensitive == true }.map { it.recordId }.toSet()
        private val used = uses.groupBy { it.subjectId }

        fun root(s: SubjectEntity): SubjectEntity {
            var at = s
            val seen = mutableSetOf(s.id)
            while (true) at = at.mergedIntoId?.let { all[it] }?.takeIf { seen.add(it.id) } ?: return at
        }

        private fun open(s: SubjectEntity) = !s.sensitive && used[s.id].let { l -> l == null || l.any { it.recordId !in privateRecords } }

        /** A place or thing that may be seen, and so may the name it is under. */
        fun shown(s: SubjectEntity) = s.type != SubjectType.PERSON && open(s) && open(root(s))

        /** The row of a name that has a page: shown, and not under another. */
        fun row(id: String) = all[id]?.takeIf { it.mergedIntoId == null && shown(it) }

        companion object {
            suspend fun load(db: StashDatabase) = Names(db.subjects().all().associateBy { it.id }, db.subjects().uses())
        }
    }
}
