package app.stash.backup

import app.stash.data.BackupTables
import app.stash.data.Row
import app.stash.data.TableChange
import org.json.JSONArray

/** What a merge would do. Counts only; the screen's sentence is made from them. */
data class MergeCounts(
    val notesAdded: Int, val notesUpdated: Int, val notesKept: Int,
    /** In the backup, but deleted for good on this phone: not brought back. */
    val notesStayDeleted: Int,
    /** On this phone, but deleted for good before the backup was made: put in the bin. */
    val notesBinned: Int,
    val picturesAdded: Int, val recordingsAdded: Int,
)

class MergePlan(
    val changes: Map<String, TableChange>,
    val counts: MergeCounts,
    /** Attachments to be added: their files are needed. */
    val filesForNew: Set<String>,
    /** Attachments this phone has whose file is gone, and the backup has the row. */
    val filesToRepair: Set<String>,
)

/**
 * Merges a backup into what the phone has (docs/cards/10 A2). Pure. The rules, in order of importance:
 *
 *  - Nothing newer on this phone is replaced: a row changes only if the backup's `updated_at` is later.
 *  - What was worked out from a note (records and their parts) follows the note. A note read again since the backup keeps
 *    the phone's reading of it; the backup's old records do not come back beside the new ones. Records the owner acted on
 *    (pinned) are kept from both sides.
 *  - A note deleted for good on this phone stays deleted. A note this phone has, that was deleted for good before the
 *    backup, goes to the **bin** (not away), and only if it was not changed after that.
 *  - A marker counts only where the row itself is gone: a row and its marker on the same side mean the note was brought back.
 *  - What the owner did (revisions) and earlier readings and writings-out are added up, never removed.
 */
class Merge(
    private val local: Map<String, List<Row>>,
    private val snap: Snapshot,
    /** Attachments of this phone whose file is not there. */
    private val localWithoutFile: Set<String>,
    private val now: Long,
    private val newId: () -> String,
) {
    private val l = BackupTables.BACKED_UP.mapValues { (t, _) -> local[t].orEmpty().associateByTo(LinkedHashMap()) { BackupTables.keyOf(t, it) } }
    private val s = BackupTables.BACKED_UP.mapValues { (t, _) -> snap.rows(t).associateByTo(LinkedHashMap()) { BackupTables.keyOf(t, it) } }
    private val f = l.mapValues { (_, rows) -> LinkedHashMap(rows) }

    private fun l(t: String) = l.getValue(t)
    private fun s(t: String) = s.getValue(t)
    private fun f(t: String) = f.getValue(t)

    private enum class From { PHONE, BACKUP, NEW }
    private val from = HashMap<String, From>()
    private val binned = HashSet<String>()
    /** Records whose row is the backup's. */
    private val taken = HashSet<String>()

    fun plan(): MergePlan {
        val fresh = l("capture").isEmpty()
        val goneHere = tombstones(l("tombstone").values) { t, id -> id in l[t].orEmpty() }
        val goneThere = tombstones(s("tombstone").values) { t, id -> id in s[t].orEmpty() }

        captures(goneHere, goneThere)
        val subjects = subjectMap()
        val metrics = metricMap(subjects)
        addNamed("subject") { it.mapped("merged_into_id", subjects) }
        addNamed("metric") { it.mapped("subject_id", subjects) }
        addNamed("place_location") { it.mapped("subject_id", subjects) }
        subjects.forEach { (theirs, ours) -> joinAliases("subject", theirs, ours); joinKinds(ours, s("subject").getValue(theirs)) }
        for ((id, theirs) in s("subject")) l("subject")[id]?.let { joinKinds(id, theirs); joinKinds(id, it) }
        metrics.forEach { (theirs, ours) -> joinAliases("metric", theirs, ours) }

        records(subjects)
        sideTable("task") { it.mapped("at_place_subject_id", subjects) }
        sideTable("whereabouts") { it.mapped("item_subject_id", subjects).mapped("person_subject_id", subjects) }
        sideTable("reading") { it.mapped("subject_id", subjects).mapped("metric_id", metrics) }
        things(subjects)
        history("extraction", setOf("CURRENT"))
        history("transcription", setOf("CURRENT", "OFFERED"))
        val files = attachments(goneHere, goneThere)
        settleTranscribeState()
        relink()
        revisions(subjects, goneHere)
        addTombstones()
        s("vocab_word").forEach { (w, row) -> f("vocab_word").putIfAbsent(w, row) }
        // On a phone with no notes yet the only corrections are the built-in ones: the backup's word goes first.
        s("correction").forEach { (h, row) -> if (fresh) f("correction")[h] = row else f("correction").putIfAbsent(h, row) }
        dropUnusedNames()

        return MergePlan(
            changes = BackupTables.BACKED_UP.keys.associateWith { diff(it) },
            counts = MergeCounts(
                notesAdded = live(From.NEW), notesUpdated = live(From.BACKUP), notesKept = live(From.PHONE),
                notesStayDeleted = s("capture").keys.count { it !in f("capture") }, notesBinned = binned.size,
                picturesAdded = files.count { s("attachment").getValue(it).str("kind") != "AUDIO" },
                recordingsAdded = files.count { s("attachment").getValue(it).str("kind") == "AUDIO" },
            ),
            filesForNew = files,
            filesToRepair = l("attachment").keys.filterTo(LinkedHashSet()) {
                it in localWithoutFile && it in f("attachment") && it in s("attachment") && it !in snap.missingFiles
            },
        )
    }

    /** Notes in the bin are carried over but not counted: the owner deleted them. */
    private fun live(side: From) = from.count { (id, s) -> s == side && f("capture").getValue(id)["deleted_at"] == null }

    /** (table, id) to the latest time it was deleted, where the row itself is gone. */
    private fun tombstones(rows: Collection<Row>, present: (String, String) -> Boolean): Map<Pair<String, String>, Long> {
        val out = HashMap<Pair<String, String>, Long>()
        for (r in rows) {
            val key = r.str("table_name")!! to r.str("row_id")!!
            if (!present(key.first, key.second)) out.merge(key, r.long("deleted_at"), ::maxOf)
        }
        return out
    }

    private fun captures(goneHere: Map<Pair<String, String>, Long>, goneThere: Map<Pair<String, String>, Long>) {
        for ((id, theirs) in s("capture")) {
            if ("capture" to id in goneHere) continue
            val ours = l("capture")[id]
            from[id] = when {
                ours == null -> From.NEW
                theirs.updated() > ours.updated() -> From.BACKUP
                else -> From.PHONE
            }
            if (from[id] != From.PHONE) f("capture")[id] = theirs
        }
        for ((id, ours) in l("capture")) {
            val at = goneThere["capture" to id] ?: continue
            if (ours["deleted_at"] != null || ours.updated() > at) continue
            f("capture")[id] = ours + mapOf("deleted_at" to now, "updated_at" to now)
            for ((rid, r) in l("record")) if (r.str("capture_id") == id && r["deleted_at"] == null) {
                f("record")[rid] = r + mapOf("deleted_at" to now, "updated_at" to now)
            }
            val rev = newId()
            f("revision")[rev] = mapOf(
                "id" to rev, "at" to now, "capture_id" to id, "record_id" to null, "subject_id" to null, "what" to "DELETED",
                "old_value" to "", "new_value" to "",
            )
            binned += id
        }
    }

    // ---------------------------------------------------------------- names (subjects, metrics, places)

    /**
     * The same thing named on both sides under two ids (a few notes made before restoring): the backup's rows are pointed
     * at this phone's name, by the rule the app itself uses to find a name. Not when only one of the two is Private.
     */
    private fun subjectMap(): Map<String, String> {
        val open = l("subject").values.filter { it["merged_into_id"] == null && !it.str("norm_name").isNullOrBlank() }
        val byName = open.groupBy { it.str("norm_name") }
        val out = HashMap<String, String>()
        for ((id, theirs) in s("subject")) {
            if (id in l("subject") || theirs["merged_into_id"] != null) continue
            byName[theirs.str("norm_name")]
                ?.firstOrNull { pool(it) == pool(theirs) && it["sensitive"] == theirs["sensitive"] && it.str("id") !in s("subject") }
                ?.let { out[id] = it.str("id")!! }
        }
        return out
    }

    private fun pool(r: Row) = if (r.str("type") == "ITEM" || r.str("type") == "THING") "THING" else r.str("type")

    private fun metricMap(subjects: Map<String, String>): Map<String, String> {
        val byName = l("metric").values.groupBy { it.str("subject_id") to it.str("key") }
        val out = HashMap<String, String>()
        for ((id, theirs) in s("metric")) {
            if (id in l("metric")) continue
            val subject = theirs.str("subject_id")?.let { subjects[it] ?: it }
            byName[subject to theirs.str("key")]?.firstOrNull { it.str("id") !in s("metric") }?.let { out[id] = it.str("id")!! }
        }
        mappedMetrics = out
        mappedSubjects = subjects
        return out
    }

    private var mappedSubjects: Map<String, String> = emptyMap()
    private var mappedMetrics: Map<String, String> = emptyMap()

    private fun addNamed(table: String, map: (Row) -> Row) {
        val skip = when (table) { "subject" -> mappedSubjects.keys; "metric" -> mappedMetrics.keys; else -> emptySet() }
        for ((id, theirs) in s(table)) if (id !in skip) f(table)[id] = newer(l(table)[id], map(theirs))
    }

    private fun joinAliases(table: String, theirs: String, ours: String) {
        val a = list(f(table).getValue(ours).str("aliases"))
        val both = (a + list(s(table).getValue(theirs).str("aliases"))).distinct()
        if (both.size > a.size) f(table)[ours] = f(table).getValue(ours) + mapOf("aliases" to JSONArray(both).toString(), "updated_at" to now)
    }

    /**
     * Card 51: one name, two sets of kinds, whether its id is the same on both sides or not. What the owner set goes
     * before what the model set, and any before none; between equals, the row already chosen for [id] stands.
     */
    private fun joinKinds(id: String, other: Row) {
        fun rank(r: Row) = when (r.str("kinds_by")) { "OWNER" -> 2; "MODEL" -> 1; else -> 0 }
        val chosen = f("subject").getValue(id)
        if (rank(other) > rank(chosen)) f("subject")[id] = chosen + mapOf("kinds" to other["kinds"], "kinds_by" to other["kinds_by"], "updated_at" to now)
    }

    private fun list(json: String?): List<String> = try {
        JSONArray(json ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } }
    } catch (e: org.json.JSONException) {
        emptyList()
    }

    /** A name that came only with a note that was not brought back must not come back by itself. */
    private fun dropUnusedNames() {
        fun subjectsIn(rows: (String) -> Collection<Row>): Set<String> = buildSet {
            rows("record").forEach { add(it.str("subject_id")); add(it.str("place_subject_id")) }
            rows("task").forEach { add(it.str("at_place_subject_id")) }
            rows("whereabouts").forEach { add(it.str("item_subject_id")); add(it.str("person_subject_id")) }
            rows("reading").forEach { add(it.str("subject_id")) }
            rows("record_thing").forEach { add(it.str("subject_id")) }
            rows("subject").forEach { add(it.str("merged_into_id")) }
        }.filterNotNull().toSet()
        val usedThere = subjectsIn { s(it).values }
        while (true) {
            val used = subjectsIn { f(it).values }
            val drop = f("subject").keys.filter { it !in l("subject") && it in usedThere && it !in used }
            if (drop.isEmpty()) break
            drop.forEach { f("subject").remove(it) }
        }
        val metricsThere = s("reading").values.mapNotNull { it.str("metric_id") }.toSet()
        val metricsUsed = f("reading").values.mapNotNull { it.str("metric_id") }.toSet()
        f("metric").keys.removeAll { it !in l("metric") && it in metricsThere && it !in metricsUsed }
        f("place_location").values.removeAll { it.str("id") !in l("place_location") && it.str("subject_id") !in f("subject") && it.str("subject_id") in s("subject") }
    }

    // ---------------------------------------------------------------- records and what hangs on them

    private fun records(subjects: Map<String, String>) {
        for ((id, theirs0) in s("record")) {
            val capture = theirs0.str("capture_id")!!
            val side = from[capture] ?: continue // its note is not here, or stays deleted
            val theirs = theirs0.mapped("subject_id", subjects).mapped("place_subject_id", subjects)
            val ours = l("record")[id]
            when {
                ours != null -> if (ours.str("capture_id") == capture && capture !in binned && theirs.updated() > ours.updated()) {
                    f("record")[id] = theirs
                    taken += id
                }
                side != From.PHONE || theirs["pinned"] == 1L ||
                    s("capture").getValue(capture).updated() == l("capture").getValue(capture).updated() -> {
                    f("record")[id] = theirs
                    taken += id
                }
            }
        }
        // The backup's note is newer: what the phone worked out from the older words goes, unless the owner acted on it.
        for ((id, ours) in l("record")) {
            if (from[ours.str("capture_id")] == From.BACKUP && id !in s("record") && ours["pinned"] != 1L) f("record").remove(id)
        }
        // A record is hidden exactly when its note is, whichever side each came from.
        for ((id, r) in f("record").entries.toList()) {
            val c = r.str("capture_id")!!
            val note = f("capture")[c] ?: continue
            if (c !in from) continue
            val hidden = note["deleted_at"]
            val losing = (if (from[c] == From.BACKUP) l("capture")[c] else s("capture")[c])?.get("deleted_at")
            if (hidden != null && r["deleted_at"] == null) f("record")[id] = r + ("deleted_at" to hidden)
            else if (hidden == null && losing != null && r["deleted_at"] == losing) f("record")[id] = r + ("deleted_at" to null)
        }
    }

    private fun sideTable(table: String, map: (Row) -> Row) {
        val records = f("record")
        f(table).values.removeAll { it.str("record_id") !in records && it.str("record_id") in l("record") }
        for ((id, theirs) in s(table)) if (theirs.str("record_id") in records && theirs.str("record_id") in s("record")) f(table)[id] = newer(l(table)[id], map(theirs))
    }

    /** Card 51: the things a record names go with the record, all of them from the side its row came from. One whose name is on neither side is left out. */
    private fun things(subjects: Map<String, String>) {
        val rows = f("record_thing")
        rows.values.removeAll { val r = it.str("record_id"); r in taken || r in l("record") && r !in f("record") }
        for ((key, theirs0) in s("record_thing")) {
            val theirs = theirs0.mapped("subject_id", subjects)
            if (theirs.str("record_id") in taken && theirs.str("subject_id") in f("subject")) rows[key] = theirs
        }
    }

    /** Rows that are only ever added; just one per note is the current one, and it is the one the note's words go with. */
    private fun history(table: String, live: Set<String>) {
        for ((id, theirs) in s(table)) {
            val side = from[theirs.str("capture_id")] ?: continue
            val ours = l(table)[id]
            f(table)[id] = when {
                ours != null -> if (side == From.BACKUP) ours + ("status" to theirs["status"]) else ours
                side == From.PHONE && theirs.str("status") in live -> theirs + ("status" to "REPLACED")
                else -> theirs
            }
        }
        for ((id, ours) in l(table)) {
            if (from[ours.str("capture_id")] == From.BACKUP && id !in s(table) && ours.str("status") in live) f(table)[id] = ours + ("status" to "REPLACED")
        }
    }

    /** A record that replaced one which is not here now replaces what that one replaced (as when a note is purged). */
    private fun relink() {
        val kept = f("record")
        fun before(id: String): String? = (l("record")[id] ?: s("record")[id])?.str("supersedes_record_id")
        for ((id, r) in kept.entries.toList()) {
            val first = r.str("supersedes_record_id") ?: continue
            if (first in kept) continue
            val seen = mutableSetOf(id)
            var next: String? = first
            while (next != null && next !in kept) next = if (seen.add(next)) before(next) else null
            kept[id] = r + ("supersedes_record_id" to next.takeIf { it != id })
        }
    }

    // ---------------------------------------------------------------- files

    /** Returns the attachments added. */
    private fun attachments(goneHere: Map<Pair<String, String>, Long>, goneThere: Map<Pair<String, String>, Long>): Set<String> {
        val byNote = l("attachment").values.groupBy { it.str("capture_id") }
        val added = LinkedHashSet<String>()
        for ((id, theirs) in s("attachment")) {
            val capture = theirs.str("capture_id")!!
            if (capture !in from) continue
            val ours = l("attachment")[id]
            if (ours != null) {
                // The file and its size are this phone's; only the words read from the picture can be newer.
                if (theirs.updated() > ours.updated()) {
                    f("attachment")[id] = ours + mapOf("ocr_text" to theirs["ocr_text"], "ocr_engine" to theirs["ocr_engine"], "updated_at" to theirs["updated_at"])
                }
                continue
            }
            if ("attachment" to id in goneHere) continue
            val here = byNote[capture].orEmpty()
            if (theirs.str("kind") == "AUDIO" && here.any { it.str("kind") == "AUDIO" }) continue // at most one recording
            if (here.any { it["sha256"] == theirs["sha256"] }) continue // the same file under another id
            f("attachment")[id] = theirs
            added += id
        }
        for ((id, ours) in l("attachment")) {
            val at = goneThere["attachment" to id] ?: continue
            val capture = ours.str("capture_id")
            // Only for a note the backup has too: a note deleted there keeps its files while it is in the bin.
            if (ours.updated() > at || capture !in from || capture in binned) continue
            val note = f("capture").getValue(capture!!)
            val onlyContent = note.str("text").isNullOrBlank() || ours.str("kind") == "AUDIO" && note.str("transcribe_state") in WAITING
            if (!onlyContent) f("attachment").remove(id)
        }
        return added
    }

    /** A note cannot wait for a recording that is not here to be written out. */
    private fun settleTranscribeState() {
        val withAudio = f("attachment").values.filter { it.str("kind") == "AUDIO" }.mapTo(HashSet()) { it.str("capture_id") }
        for (id in from.keys) {
            val c = f("capture").getValue(id)
            if (c.str("transcribe_state") in WAITING && id !in withAudio) f("capture")[id] = c + ("transcribe_state" to "DONE")
        }
    }

    // ---------------------------------------------------------------- what the owner did, and what was deleted

    private fun revisions(subjects: Map<String, String>, goneHere: Map<Pair<String, String>, Long>) {
        for ((id, r) in s("revision")) {
            if (id in l("revision")) continue
            val capture = r.str("capture_id") ?: r.str("record_id")?.let { s("record")[it]?.str("capture_id") }
            // Revisions hold the words before and after: those of a note that stays deleted stay deleted too.
            if (capture != null && (capture !in f("capture") || "capture" to capture in goneHere)) continue
            // Card 53c: in these the new value is a name too.
            val row = if (r.str("what") == "MERGED" || r.str("what") == "NAMES_DIFFERENT") r.mapped("new_value", subjects) else r
            f("revision")[id] = row.mapped("subject_id", subjects)
        }
    }

    private fun addTombstones() {
        val have = l("tombstone").values.mapTo(HashSet()) { it.str("table_name") to it.str("row_id") }
        for ((id, t) in s("tombstone")) {
            val key = t.str("table_name")!! to t.str("row_id")!!
            if (key.second in f[key.first].orEmpty()) continue // the row is here: the marker would be untrue
            if (id !in l("tombstone") && have.add(key)) f("tombstone")[id] = t
        }
    }

    // ----------------------------------------------------------------

    private fun newer(ours: Row?, theirs: Row): Row = if (ours == null || theirs.updated() > ours.updated()) theirs else ours

    private fun diff(table: String): TableChange {
        val before = l(table)
        val after = f(table)
        return TableChange(
            inserts = after.filter { it.key !in before }.values.toList(),
            updates = after.mapNotNull { (id, row) ->
                val old = before[id] ?: return@mapNotNull null
                row.filter { (k, v) -> old[k] != v }.takeIf { it.isNotEmpty() }?.let { id to it }
            },
            deletes = before.keys.filter { it !in after },
        )
    }

    private fun Row.str(name: String) = this[name] as String?
    private fun Row.long(name: String) = this[name] as Long
    private fun Row.updated() = this["updated_at"] as Long
    private fun Row.mapped(name: String, ids: Map<String, String>): Row = ids[this[name]]?.let { this + (name to it) } ?: this

    private companion object { val WAITING = setOf("PENDING", "RETRY", "GAVE_UP") }
}
