package app.stash.backup

import android.content.Context
import app.stash.backup.BackupFailure.Why
import app.stash.data.AttachmentRepository
import app.stash.data.Clock
import app.stash.data.Settings
import app.stash.data.SnapshotStore
import app.stash.data.StashDatabase
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.security.AttachmentStore
import app.stash.security.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where this phone's backup key is kept. */
interface KeyVault {
    fun get(): ByteArray?
    /** False: it could not be kept, and the key kept before is still there. */
    fun put(key: ByteArray): Boolean
}

/** Wrapped by the phone's Keystore, like the API key. */
class SecretKeyVault(private val secrets: SecretStore) : KeyVault {
    override fun get(): ByteArray? = secrets.get(NAME)?.let { runCatching { RecoveryCode.decode(it) }.getOrNull() }
    override fun put(key: ByteArray): Boolean = secrets.putAndCheck(NAME, RecoveryCode.encode(key))
    private companion object { const val NAME = "backup_key" }
}

/** This phone's backup folder and how the last backup went. Not itself backed up. */
class BackupPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)

    var folder: String?
        get() = prefs.getString("folder", null)
        set(v) = prefs.edit().putString("folder", v).apply()

    /** Card 26j item 12. */
    var includeRecordings: Boolean
        get() = prefs.getBoolean("include_recordings", true)
        set(v) = prefs.edit().putBoolean("include_recordings", v).apply()

    /** A file being copied to the folder; still set at the next backup if the copy was cut off. On disk before the copy starts. */
    var unfinished: String?
        get() = prefs.getString("unfinished", null)
        set(v) { prefs.edit().putString("unfinished", v).commit() }

    val lastOkAt: Long? get() = prefs.getLong("ok_at", 0).takeIf { it > 0 }
    /** How many files the last backup could not read. */
    val lastOkMissing: Int get() = prefs.getInt("ok_missing", 0)
    /** Whose code opens the last backup: [BackupService.codeMark] at that time. */
    val lastOkMark: String? get() = prefs.getString("ok_mark", null)
    val lastFailedMark: String? get() = prefs.getString("fail_mark", null)
    val lastFailedAt: Long? get() = prefs.getLong("fail_at", 0).takeIf { it > 0 }
    val lastFailure: Why? get() = prefs.getInt("fail_code", 0).let { c -> Why.entries.firstOrNull { it.code == c } }

    fun succeeded(at: Long, missing: Int, mark: String?) =
        prefs.edit().putLong("ok_at", at).putInt("ok_missing", missing).putString("ok_mark", mark).remove("fail_at").remove("fail_code").remove("fail_mark").apply()

    fun failed(at: Long, why: Why, mark: String?) = prefs.edit().putLong("fail_at", at).putInt("fail_code", why.code).putString("fail_mark", mark).apply()

    /**
     * What the backups in the folder hold, by document: a [BackupMeasure], or [DAMAGED] for one that can't be opened.
     * Only a memory, so that old files need not be read again each time; one that is not here is read.
     */
    internal var known: Map<String, String>
        get() = runCatching { JSONObject(prefs.getString("known", null) ?: "{}").let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = prefs.edit().putString("known", JSONObject(v).toString()).apply()

    internal companion object { const val DAMAGED = "damaged" }
}

/** Backup, restore and the JSON export (docs/cards/10). One at a time. Failures are [BackupFailure]s. */
class BackupService(
    private val db: () -> StashDatabase,
    private val attachments: () -> AttachmentRepository,
    private val files: AttachmentStore,
    private val settings: Settings?,
    val vault: KeyVault,
    val prefs: BackupPrefs,
    private val folderAt: (String) -> BackupFolder,
    /** Holds the encrypted file while it is made. Never anything readable. */
    private val workDir: File,
    private val appVersion: String?,
    private val afterRestore: suspend () -> Unit = {},
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val busy = Mutex()

    private suspend fun <T> alone(f: suspend () -> T): T {
        if (!busy.tryLock()) fail(Why.BUSY)
        try {
            return f()
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupFailure) {
            Dbg.event(DbgComponent.BACKUP, DbgCode.FAILED, n1 = e.why.code)
            throw e
        } catch (e: Exception) {
            Dbg.event(DbgComponent.BACKUP, DbgCode.FAILED, n1 = Why.SAVE_FAILED.code)
            fail(Why.SAVE_FAILED)
        } catch (e: OutOfMemoryError) {
            Dbg.event(DbgComponent.BACKUP, DbgCode.FAILED, n1 = Why.NO_MEMORY.code)
            fail(Why.NO_MEMORY)
        } finally {
            busy.unlock()
        }
    }

    /** A one-way mark of this phone's code (the one in the file's header); null without a code. */
    fun codeMark(): String? = vault.get()?.let { AttachmentStore.hex(BackupContainer.keyName(it)) }

    fun folderTitle(): String? = prefs.folder?.let { folderAt(it).title() }

    private suspend fun snapshot(includeRecordings: Boolean): Snapshot {
        val store = SnapshotStore(db())
        val tables = store.read()
        return Snapshot(
            schema = store.schemaVersion, appVersion = appVersion, createdAt = clock.now(), recordingsIncluded = includeRecordings,
            settings = settings?.forBackup().orEmpty(),
            tables = if (includeRecordings) tables else BackupArchive.withoutRecordings(tables),
        )
    }

    /**
     * Make the file here, open it again to be sure it can be restored, copy it to the folder as a **new** file, read that
     * copy back, and only then delete old backups ([keepNewest]). Whatever goes wrong, earlier backups are still there.
     */
    suspend fun backUpNow(): BackupContents = alone {
        try {
            val started = clock.now()
            val key = vault.get() ?: fail(Why.NO_CODE)
            val folder = folderAt(prefs.folder ?: fail(Why.NO_FOLDER))
            workDir.deleteRecursively()
            workDir.mkdirs()
            val made = File(workDir, "new.stashbak")
            val snapshot = try {
                build(made, key)
            } catch (e: IOException) {
                fail(Why.WRITE_FAILED)
            }
            val contents = snapshot.contents()
            copyOut(made, folder, key, started, BackupMeasure.of(snapshot))
            prefs.succeeded(clock.now(), contents.missingFiles, codeMark())
            Dbg.event(DbgComponent.BACKUP, DbgCode.WRITTEN, n1 = made.length(), n2 = contents.notes, ms = clock.now() - started)
            contents
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val why = (e as? BackupFailure)?.why ?: Why.WRITE_FAILED
            prefs.failed(clock.now(), why, codeMark())
            throw e as? BackupFailure ?: BackupFailure(why)
        } catch (e: OutOfMemoryError) {
            prefs.failed(clock.now(), Why.NO_MEMORY, codeMark())
            fail(Why.NO_MEMORY)
        } finally {
            workDir.deleteRecursively()
        }
    }

    private suspend fun build(made: File, key: ByteArray): Snapshot {
        val s = snapshot(prefs.includeRecordings)
        // An emptied or brand-new Stash must not push good backups out of the folder.
        if (s.rows("capture").isEmpty()) fail(Why.NOTHING_TO_BACK_UP)
        val written = BackupArchive.write(s, db(), attachments(), BackupContainer.encrypting(FileOutputStream(made).buffered(), key))
        val back = try {
            Restorer(db(), files, clock).check({ made.inputStream() }, key)
        } catch (e: BackupFailure) {
            fail(if (e.why == Why.NO_MEMORY) e.why else Why.CHECK_FAILED)
        }
        if (back.contents != written.contents()) fail(Why.CHECK_FAILED)
        return back.read.snapshot
    }

    private fun copyOut(made: File, folder: BackupFolder, key: ByteArray, at: Long, holds: BackupMeasure) {
        // The list also shows, before anything is written, whether the folder can still be reached.
        val there = try { folder.list() } catch (e: IOException) { fail(Why.FOLDER_GONE) }
        prefs.unfinished?.let { old -> there.firstOrNull { it.id == old }?.let { runCatching { folder.delete(it) } } }
        prefs.unfinished = null
        val copy = try { folder.create(fileName(at)) } catch (e: IOException) { fail(Why.FOLDER_GONE) }
        prefs.unfinished = copy.id
        prefs.known -= copy.id
        try {
            folder.openOut(copy).use { out -> made.inputStream().use { it.copyTo(out) } }
            if (!sha256(folder.openIn(copy)).contentEquals(sha256(made.inputStream()))) throw IOException("the copy differs")
        } catch (e: Exception) {
            runCatching { folder.delete(copy) }.onSuccess { if (it) prefs.unfinished = null }
            fail(Why.WRITE_FAILED)
        }
        prefs.unfinished = null
        prefs.known += copy.id to holds.text()
        runCatching { keepNewest(folder, copy, holds, key) } // too many old files is not a failed backup
    }

    /**
     * Keep the newest [KEEP] good ones, and an older one for as long as no newer one that is kept holds at least as much
     * ([BackupMeasure.covers]): a backup with files missing, with fewer notes or without the recordings never pushes out
     * a better one. Only files with our kind of name **and** this phone's key are ever deleted: a backup made with another
     * code (an older code, another phone) may be the only copy of something. A file that can't be opened is left alone,
     * and is not taken for a backup.
     */
    private fun keepNewest(folder: BackupFolder, justMade: FolderFile, holds: BackupMeasure, key: ByteArray) {
        val there = folder.list()
        prefs.known = prefs.known.filterKeys { id -> there.any { it.id == id } }
        val older = there.filter { it.id != justMade.id }
            .mapNotNull { f -> orderOf(f.name)?.let { it to f } }
            .filter { (_, f) -> runCatching { folder.openIn(f).use { BackupContainer.isFor(BackupContainer.readHeader(it), key) } }.getOrDefault(false) }
            .sortedByDescending { it.first }
            .map { it.second }
        if (older.size < KEEP) return // nothing to delete, so nothing to read
        val kept = mutableListOf(holds)
        for (f in older) {
            val m = measure(folder, f, key) ?: continue
            if (kept.size >= KEEP && kept.any { it.covers(m) }) runCatching { folder.delete(f) } else kept += m
        }
    }

    /** What a backup in the folder holds; read to its end the first time. Null: it can't be opened (now). */
    private fun measure(folder: BackupFolder, f: FolderFile, key: ByteArray): BackupMeasure? {
        prefs.known[f.id]?.let { t -> if (t == BackupPrefs.DAMAGED) return null else BackupMeasure.parse(t)?.let { return it } }
        val m = try {
            BackupMeasure.of(Restorer(db(), files, clock).check({ folder.openIn(f) }, key).read.snapshot)
        } catch (e: BackupFailure) {
            if (e.why == Why.DAMAGED) prefs.known += f.id to BackupPrefs.DAMAGED
            return null
        }
        prefs.known += f.id to m.text()
        return m
    }

    private fun fileName(at: Long) = "stash-" + STAMP.format(Instant.ofEpochMilli(at).atZone(zone())) + ".stashbak"

    /** Does this phone's own code open the file? Then the owner need not type it. */
    fun opensWithOwnCode(open: () -> InputStream): Boolean {
        val header = try { open().use(BackupContainer::readHeader) } catch (e: IOException) { fail(Why.CANNOT_READ) }
        return vault.get()?.let { BackupContainer.isFor(header, it) } ?: false
    }

    /** Read the whole file. [code] null: use this phone's own. Changes nothing. */
    suspend fun check(open: () -> InputStream, code: String?): CheckedBackup = alone {
        Restorer(db(), files, clock).check(open, code?.let(RecoveryCode::decode) ?: vault.get() ?: fail(Why.NO_CODE))
    }

    suspend fun restore(open: () -> InputStream, checked: CheckedBackup): RestoreResult = alone {
        val started = clock.now()
        val r = Restorer(db(), files, clock).restore(open, checked, freeBytes = freeBytes())
        // The notes are in. Nothing after this may make it look as if they were not.
        runCatching { settings?.fromBackup(checked.read.snapshot.settings, all = r.firstNotes) }
        // A new phone goes on with the code its owner already has written down (item 6). An existing code is never replaced.
        runCatching { if (vault.get() == null) vault.put(checked.key) }
        Dbg.event(DbgComponent.BACKUP, DbgCode.RESTORED, n1 = r.counts.notesAdded, n2 = r.counts.notesUpdated, ms = clock.now() - started)
        runCatching { afterRestore() }
        r
    }

    private fun freeBytes(): Long = generateSequence(workDir) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace ?: Long.MAX_VALUE

    /** Item 9: every table and setting as readable JSON. No pictures and no sound (26j item 14). A half-written file is removed. */
    suspend fun exportJson(target: SaveTarget) = alone {
        try {
            val s = snapshot(includeRecordings = true)
            target.openOut().use { out -> SnapshotJson.write(s, out.writer(Charsets.UTF_8).buffered()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            target.delete()
            fail(Why.WRITE_FAILED)
        } catch (e: OutOfMemoryError) {
            target.delete()
            fail(Why.NO_MEMORY)
        }
    }

    private fun sha256(input: InputStream): ByteArray = input.use {
        val d = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) { val n = it.read(buf); if (n < 0) break; d.update(buf, 0, n) }
        d.digest()
    }

    companion object {
        const val KEEP = 5
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT)
        /** With the " (1)" a folder adds when the name is taken. */
        private val NAME = Regex("""stash-(\d{8}-\d{4})(?: ?\((\d{1,4})\))?\.stashbak""")

        /** Sorts names by the time in them; null for a file that is not ours by name. */
        internal fun orderOf(name: String): String? =
            NAME.matchEntire(name)?.let { it.groupValues[1] + "-" + it.groupValues[2].padStart(4, '0') }
    }
}
