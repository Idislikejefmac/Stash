package app.stash

import app.stash.backup.BackupFolder
import app.stash.backup.BackupFailure
import app.stash.backup.FolderFile
import app.stash.backup.KeyVault
import app.stash.data.*
import app.stash.domain.RecordKind
import app.stash.security.AttachmentStore
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One pretend phone: its own database, files folder and clock. All words are invented. */
class Phone(val clock: FakeClock = FakeClock(1_800_000_000_000)) {
    val db = TestSupport.memoryDb()
    val dir: File = TestSupport.tempDir()
    val store = AttachmentStore(dir)
    val repo = TestSupport.repo(db, clock, store)
    val snapshots = SnapshotStore(db)

    fun close() { db.close(); dir.deleteRecursively() }

    suspend fun note(id: String, text: String, at: Long = clock.now(), state: TranscribeState? = null, deletedAt: Long? = null) {
        db.captures().insert(CaptureEntity(id, at, at, "Europe/Paris", text, text, extractState = ExtractState.DONE, transcribeState = state, deletedAt = deletedAt))
    }

    suspend fun extraction(id: String, capture: String, status: ExtractionStatus = ExtractionStatus.CURRENT) =
        db.extractions().insert(ExtractionEntity(id, capture, clock.now(), "rules", 1, "h", "{\"a\":\"\u00e9\"}", status))

    suspend fun record(id: String, capture: String, kind: RecordKind = RecordKind.IDEA, at: Long = clock.now(), pinned: Boolean = false, subject: String? = null, supersedes: String? = null, extraction: String = "x-$capture", deletedAt: Long? = null) =
        db.records().insert(RecordEntity(id, capture, extraction, 0, kind, "title $id", "quote $id", subjectId = subject, pinned = pinned, supersedesRecordId = supersedes, createdAt = at, updatedAt = at, deletedAt = deletedAt))

    suspend fun file(id: String, capture: String, kind: AttachmentKind, bytes: ByteArray, at: Long = clock.now()): ByteArray {
        val key = store.newKey()
        val name = store.newFileName()
        val w = store.write(name, key, id, ByteArrayInputStream(bytes))
        val pos = (db.attachments().maxPosition(capture) ?: -1) + 1
        db.attachments().insert(
            AttachmentEntity(id, capture, kind, pos, if (kind == AttachmentKind.AUDIO) "audio/ogg" else "image/webp", name, key, 1, w.byteSize, w.sha256,
                source = if (kind == AttachmentKind.AUDIO) AttachmentSource.RECORDER else AttachmentSource.CAMERA, createdAt = at, updatedAt = at),
        )
        return bytes
    }

    /** At least one row in every backed-up table, with every optional thing present somewhere, then a clean index. */
    suspend fun fill() {
        note("c1", "Moved the \"blue\" kettle\nto the attic \u2028 \ud83d\ude00 \ud83d \u0001 \\", state = TranscribeState.DONE)
        db.captures().update(db.captures().get("c1")!!.copy(lat = 5.0, lon = -0.1234567890123, accuracyM = 1e-7, capturedLocked = true, sensitive = true, sensitiveReason = "SAID"))
        note("c2", "Pool test pH 7.2")
        note("c3", "", state = TranscribeState.PENDING)
        note("c4", "An old plan", deletedAt = clock.now())
        for (c in listOf("c1", "c2", "c4")) extraction("x-$c", c)
        extraction("x-old", "c1", ExtractionStatus.REPLACED)
        db.subjects().insert(SubjectEntity("s1", SubjectType.ITEM, "kettle", "kettle", "[\"pot\"]", Volatility.STORED, createdAt = 1, updatedAt = 1))
        db.subjects().insert(SubjectEntity("s2", SubjectType.THING, "pool", "pool", createdAt = 1, updatedAt = 1))
        db.subjects().insert(SubjectEntity("s3", SubjectType.PLACE, "attic", "attic", createdAt = 1, updatedAt = 1))
        db.placeLocations().insert(PlaceLocationEntity("pl", "s3", 1.5, 2.0, 30.0, "TEST", 1, 1))
        record("r1", "c1", RecordKind.PLACED, pinned = true, subject = "s1")
        db.whereabouts().insert(WhereaboutsEntity("r1", "s1", "kettle", "attic", direction = Direction.PLACED, createdAt = 1, updatedAt = 1))
        record("r2", "c2", RecordKind.READING, subject = "s2")
        db.metrics().insert(MetricEntity("m1", "s2", "ph", "pH", createdAt = 1, updatedAt = 1))
        db.readings().insert(ReadingEntity("rd2", "r2", "s2", "m1", "7.2", 7.2, null, clock.now(), 1, 1))
        db.readings().insert(ReadingEntity("rd1", "r2", "s2", "m1", "7", 7.0, null, clock.now(), 1, 1))
        record("r4", "c4", RecordKind.TASK, deletedAt = clock.now())
        db.tasks().insert(TaskEntity("r4", TaskState.SNOOZED, DueKind.ON, dueFrom = "2027-02-01", lastActiveAt = 1, createdAt = 1, updatedAt = 1))
        db.revisions().insert(RevisionEntity("v1", clock.now(), "c1", "r1", "s1", RevisionKind.PINNED, "", ""))
        db.tombstones().insert(TombstoneEntity("t1", "capture", "gone-long-ago", 5))
        db.vocab().add(WordEntity("Zorble"))
        db.corrections().put(CorrectionEntity("zorbel", "Zorble"))
        file("a1", "c1", AttachmentKind.AUDIO, ByteArray(9000) { (it * 7).toByte() })
        file("a2", "c1", AttachmentKind.PHOTO, ByteArray(300_000) { (it * 31 % 251).toByte() })
        file("a3", "c3", AttachmentKind.AUDIO, ByteArray(500) { it.toByte() })
        db.attachments().updateOcr("a2", "PRINTED WORDS", "mlkit", clock.now())
        db.transcriptions().insert(TranscriptionEntity("w1", "c1", "a1", clock.now(), "moonshine", "moved it", TranscriptionStatus.CURRENT, audioMs = 900))
        db.recordThings().insert(RecordThingEntity("r2", 0, "s2"))
        db.recordThings().insert(RecordThingEntity("r2", 1, "s3"))
        repo.index.rebuild()
    }
}

class MemoryVault(var key: ByteArray? = null) : KeyVault {
    var refuses = false
    override fun get() = key
    override fun put(key: ByteArray): Boolean { if (refuses) return false; this.key = key; return true }
}

/** The folder the owner picked, with the ways a real one goes wrong. */
class FakeFolder : BackupFolder {
    val files = LinkedHashMap<String, Pair<String, ByteArray>>()
    private var next = 0
    var gone = false
    /** Stop the copy after this many bytes. */
    var cutAfter: Int? = null
    var spoil = false
    var refuseDelete = false
    val names get() = files.values.map { it.first }

    fun put(name: String, bytes: ByteArray): String = "doc${next++}".also { files[it] = name to bytes }
    private fun reach() { if (gone) throw IOException("gone") }

    override fun title() = "Backups"
    override fun list(): List<FolderFile> { reach(); return files.map { FolderFile(it.key, it.value.first) } }
    override fun create(name: String): FolderFile {
        reach()
        var n = 0
        var free = name
        while (free in names) free = name.replace(".stashbak", " (${++n}).stashbak")
        return FolderFile(put(free, ByteArray(0)), name)
    }
    override fun openOut(f: FolderFile): OutputStream {
        reach()
        return object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                val cut = cutAfter
                if (cut != null && count + len > cut) { super.write(b, off, cut - count); save(); throw IOException("connection lost") }
                super.write(b, off, len)
            }
            private fun save() { files[f.id] = files.getValue(f.id).first to toByteArray() }
            override fun close() { if (cutAfter == null) { save(); if (spoil) files.getValue(f.id).second.let { it[it.size / 2] = (it[it.size / 2] + 1).toByte() } } }
        }
    }
    override fun openIn(f: FolderFile): InputStream { reach(); return ByteArrayInputStream(files.getValue(f.id).second) }
    override fun delete(f: FolderFile): Boolean { reach(); if (refuseDelete) throw IOException("no"); return files.remove(f.id) != null }
}

inline fun failsWith(why: BackupFailure.Why, f: () -> Unit) {
    try {
        f()
    } catch (e: BackupFailure) {
        assertEquals(why, e.why)
        return
    }
    fail("expected $why")
}
