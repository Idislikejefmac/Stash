package app.stash.backup

import androidx.room.withTransaction
import app.stash.backup.BackupFailure.Why
import app.stash.data.Clock
import app.stash.data.ConsistencyCheck
import app.stash.data.Consistency
import app.stash.data.Ids
import app.stash.data.SearchIndex
import app.stash.data.SnapshotStore
import app.stash.data.StagedFile
import app.stash.data.StashDatabase
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.security.AttachmentStore
import java.io.InputStream

/** A backup that was read to its end with nothing wrong. Holds the key, so it is dropped when the screen is done with it. */
class CheckedBackup(internal val read: BackupArchive.Read, internal val key: ByteArray) {
    val contents: BackupContents = read.snapshot.contents()
    val recordingsIncluded: Boolean get() = read.snapshot.recordingsIncluded
}

data class RestoreResult(val counts: MergeCounts, val missingFiles: Int, val firstNotes: Boolean, val problems: Int)

/**
 * Restoring (docs/cards/10 B6). The order keeps the phone's data safe: the whole file is read and authenticated once
 * before anything is asked; read again while its pictures and recordings are written as new files beside the old ones;
 * then **one** database transaction makes every change; then files no longer used are deleted. A stop at any point before
 * the end of the transaction leaves the notes exactly as they were (at worst with unused files, which the daily sweep removes).
 */
class Restorer(private val db: StashDatabase, private val files: AttachmentStore, private val clock: Clock) {
    private val store = SnapshotStore(db)

    fun check(open: () -> InputStream, key: ByteArray): CheckedBackup = CheckedBackup(BackupArchive.read(open, key, store.columns(), store.schemaVersion), key)

    suspend fun restore(open: () -> InputStream, checked: CheckedBackup, freeBytes: Long = Long.MAX_VALUE): RestoreResult {
        val snapshot = checked.read.snapshot
        val staged = HashMap<String, StagedFile>()
        try {
            val first = plan(snapshot)
            val wanted = (first.filesForNew + first.filesToRepair).filterTo(HashSet()) { it in checked.read.fileSizes }
            // The files, and some room for the words and for the phone itself.
            if (wanted.sumOf { checked.read.fileSizes.getValue(it) } + SPARE_BYTES > freeBytes) fail(Why.NO_SPACE)
            val again = BackupArchive.read(open, checked.key, store.columns(), store.schemaVersion) { id, plain ->
                if (id in wanted) {
                    val key = files.newKey()
                    val name = files.newFileName()
                    val w = files.write(name, key, id, plain)
                    staged[id] = StagedFile(name, key, w.byteSize, w.sha256)
                }
            }
            if (again.sha256 != checked.read.sha256) fail(Why.FILE_CHANGED)

            lateinit var plan: MergePlan
            var fresh = false
            var oldFiles: List<String> = emptyList()
            var problems = 0
            try {
                db.withTransaction {
                    // Worked out again on what the phone has at this moment: notes may have been added meanwhile.
                    fresh = db.captures().refs().isEmpty()
                    plan = plan(snapshot)
                    val names = store.fileNames()
                    val removed = plan.changes.getValue("attachment").deletes
                    val repaired = plan.filesToRepair.filterTo(HashSet()) { it in staged }
                    oldFiles = (removed + repaired).mapNotNull { names[it] }
                    val noFile = { StagedFile(files.newFileName(), files.newKey(), 0, "") }
                    store.write(plan.changes, staged, repaired, noFile, AttachmentStore.FORMAT_VERSION)
                    val index = SearchIndex(db)
                    index.rebuild()
                    problems = ConsistencyCheck.run(Consistency(db, index, null).snapshot().copy(files = store.fileNames().values.toSet())).size
                }
            } catch (e: BackupFailure) {
                throw e
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(Why.SAVE_FAILED)
            }
            for (f in oldFiles) runCatching { files.delete(f) }
            if (problems > 0) Dbg.event(DbgComponent.BACKUP, DbgCode.REPAIR_LEFT, n1 = problems)
            val added = plan.filesForNew
            return RestoreResult(plan.counts, missingFiles = added.count { it !in staged }, firstNotes = fresh, problems = problems)
        } finally {
            tidy(staged)
        }
    }

    private suspend fun plan(snapshot: Snapshot): MergePlan {
        val names = store.fileNames()
        val present = files.list()
        return Merge(store.read(), snapshot, names.filterValues { it !in present }.keys, clock.now(), Ids::new).plan()
    }

    /** New files that no row uses. If the rows can't be asked, they are left for the daily sweep: a row must never lose its file. */
    private suspend fun tidy(staged: Map<String, StagedFile>) {
        if (staged.isEmpty()) return
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            val used = runCatching { db.attachments().fileNames().toSet() }.getOrNull() ?: return@withContext
            for (f in staged.values) if (f.fileName !in used) runCatching { files.delete(f.fileName) }
        }
    }

    companion object { const val SPARE_BYTES = 50L shl 20 }
}
