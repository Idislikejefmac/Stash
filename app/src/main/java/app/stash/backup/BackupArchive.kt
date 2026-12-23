package app.stash.backup

import app.stash.backup.BackupFailure.Why
import app.stash.data.AttachmentRepository
import app.stash.data.ColumnSpec
import app.stash.data.Row
import app.stash.data.StashDatabase
import app.stash.security.AttachmentStore
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What was put in a backup. Counts only. */
data class BackupContents(val notes: Int, val pictures: Int, val recordings: Int, val missingFiles: Int, val createdAt: Long)

internal fun Snapshot.contents() = BackupContents(
    notes = rows("capture").count { it["deleted_at"] == null },
    pictures = rows("attachment").count { it["kind"] != "AUDIO" },
    recordings = rows("attachment").count { it["kind"] == "AUDIO" },
    missingFiles = missingFiles.size,
    createdAt = createdAt,
)

/**
 * How much a backup holds, to decide whether an old one may go (docs/cards/10). Files that could not be read do not count
 * as held. No words: numbers only.
 */
internal data class BackupMeasure(val notes: Int, val pictures: Int, val recordings: Int, val missing: Int, val withRecordings: Boolean) {
    /** Nothing in [old] is of a kind this one has fewer of. */
    fun covers(old: BackupMeasure) = notes >= old.notes && pictures >= old.pictures && recordings >= old.recordings &&
        missing <= old.missing && (withRecordings || !old.withRecordings)

    fun text() = "$notes $pictures $recordings $missing $withRecordings"

    companion object {
        fun of(s: Snapshot): BackupMeasure {
            val here = s.rows("attachment").filter { it["id"] !in s.missingFiles }
            val sound = here.count { it["kind"] == "AUDIO" }
            return BackupMeasure(s.contents().notes, here.size - sound, sound, s.missingFiles.size, s.recordingsIncluded)
        }

        fun parse(text: String): BackupMeasure? = runCatching {
            val p = text.split(' ')
            BackupMeasure(p[0].toInt(), p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toBooleanStrict())
        }.getOrNull()
    }
}

/**
 * The zip inside the container (docs/cards/10 B4, 26j item 11): one entry `att/<attachment id>` per picture and
 * recording, holding its plain bytes, then `stash.json`. The JSON comes last so that it can say which files could not be read.
 */
object BackupArchive {
    const val JSON = "stash.json"
    const val FILES = "att/"
    private const val MAX_JSON = 256L shl 20
    private const val MAX_FILE = 256L shl 20

    /** Card 26j item 12: with recordings left out, a recording stays in when its note has no other content yet. */
    fun withoutRecordings(tables: Map<String, List<Row>>): Map<String, List<Row>> {
        val written = tables["capture"].orEmpty().filter { it["transcribe_state"] == "DONE" && !(it["text"] as String?).isNullOrBlank() }.map { it["id"] }.toSet()
        return tables + ("attachment" to tables["attachment"].orEmpty().filter { it["kind"] != "AUDIO" || it["capture_id"] !in written })
    }

    /** Writes [snapshot] and its files to [out] and closes it. Returns the snapshot as written (its rows match the files). */
    suspend fun write(snapshot: Snapshot, db: StashDatabase, attachments: AttachmentRepository, out: OutputStream): Snapshot {
        var written = snapshot
        ZipOutputStream(out).use { zip ->
            val missing = mutableSetOf<String>()
            val rows = snapshot.rows("attachment").mapNotNull { row ->
                val id = row["id"] as String
                val bytes = try {
                    if (!AttachmentStore.validName(id)) null
                    else (if (row["kind"] == "AUDIO") attachments.openRecording(id) else attachments.openBytes(id)).use { it.readBytes() }
                } catch (e: IOException) {
                    null
                }
                if (bytes == null) {
                    // Removed by the owner since the tables were read? Then it is not missing: it is not there to back up.
                    if (db.attachments().get(id) == null) return@mapNotNull null
                    missing += id
                    return@mapNotNull row
                }
                zip.putNextEntry(ZipEntry(FILES + id))
                zip.write(bytes)
                zip.closeEntry()
                val sha = AttachmentStore.hex(MessageDigest.getInstance("SHA-256").digest(bytes))
                // Made smaller since the tables were read (26c item 16): the row must describe the bytes beside it.
                if (sha == row["sha256"]) row
                else row + mapOf("sha256" to sha, "byte_size" to bytes.size.toLong(), "mime" to (db.attachments().get(id)?.mime ?: row["mime"]))
            }
            written = Snapshot(
                snapshot.format, snapshot.schema, snapshot.appVersion, snapshot.createdAt, snapshot.recordingsIncluded, missing,
                snapshot.settings, snapshot.tables + ("attachment" to rows),
            )
            zip.putNextEntry(ZipEntry(JSON))
            val w = zip.writer(Charsets.UTF_8).buffered()
            SnapshotJson.write(written, w)
            w.flush()
            zip.closeEntry()
        }
        return written
    }

    class Read(val snapshot: Snapshot, val fileSizes: Map<String, Long>, /** Of the whole encrypted file. */ val sha256: String)

    /**
     * Decrypts and reads a whole backup, to its very end, so that every byte has been authenticated before anything is
     * believed. [onFile] gets each file's plain bytes and may ignore them; it must not trust them until this returns.
     */
    fun read(open: () -> InputStream, key: ByteArray, columns: Map<String, List<ColumnSpec>>, schema: Int, onFile: (String, InputStream) -> Unit = { _, _ -> }): Read {
        val source = try { Source(open()) } catch (e: IOException) { fail(Why.CANNOT_READ) }
        source.use {
            var ownFailure: IOException? = null
            try {
                val plain = BackupContainer.decrypting(source, key)
                val zip = ZipInputStream(plain, Charsets.UTF_8)
                val sizes = LinkedHashMap<String, Long>()
                var snapshot: Snapshot? = null
                while (true) {
                    val name = (zip.nextEntry ?: break).name
                    if (snapshot != null) fail(Why.BAD_CONTENT) // the JSON is the last entry
                    if (name == JSON) {
                        val limited = Limited(zip, MAX_JSON)
                        snapshot = SnapshotReader(columns, schema).read(limited.reader(Charsets.UTF_8).buffered())
                        limited.drain()
                    } else {
                        // A name is only ever looked up, never used as a path; anything but att/<plain id> is refused.
                        val id = name.removePrefix(FILES)
                        if (!name.startsWith(FILES) || !AttachmentStore.validName(id) || id in sizes) fail(Why.BAD_CONTENT)
                        val limited = Limited(zip, MAX_FILE)
                        try { onFile(id, limited) } catch (e: IOException) { if (!limited.failed) ownFailure = e; throw e }
                        limited.drain()
                        sizes[id] = limited.count
                    }
                }
                drain(plain) // the last segment says that nothing was cut off
                drain(source)
                val s = snapshot ?: fail(Why.BAD_CONTENT)
                val ids = s.rows("attachment").map { it["id"] as String }.toSet()
                if (!ids.containsAll(sizes.keys) || !ids.containsAll(s.missingFiles)) fail(Why.BAD_CONTENT)
                return Read(s, sizes, source.sha256())
            } catch (e: BackupFailure) {
                throw e
            } catch (e: OutOfMemoryError) {
                fail(Why.NO_MEMORY)
            } catch (e: Exception) {
                fail(if (source.failed) Why.CANNOT_READ else if (ownFailure != null) Why.SAVE_FAILED else Why.DAMAGED)
            }
        }
    }

    private fun drain(s: InputStream) { val buf = ByteArray(64 * 1024); while (s.read(buf) >= 0) Unit }

    /** The file itself: remembers its own read errors (a lost connection is not a damaged file) and its SHA-256. */
    private class Source(input: InputStream) : FilterInputStream(input.buffered(64 * 1024)) {
        var failed = false
            private set
        private val digest = MessageDigest.getInstance("SHA-256")
        fun sha256() = AttachmentStore.hex(digest.digest())
        override fun read(): Int = guard { `in`.read() }.also { if (it >= 0) digest.update(it.toByte()) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = guard { `in`.read(b, off, len) }.also { if (it > 0) digest.update(b, off, it) }
        override fun skip(n: Long): Long { var left = n; while (left > 0 && read() >= 0) left--; return n - left }
        override fun markSupported() = false
        private inline fun guard(f: () -> Int): Int = try { f() } catch (e: Exception) { failed = true; throw e }
    }

    /** One zip entry, up to [max] bytes; closing it leaves the zip open. */
    private class Limited(input: InputStream, private val max: Long) : FilterInputStream(input) {
        var count = 0L
            private set
        var failed = false
            private set
        fun drain() = drain(this)
        override fun read(): Int = guard { `in`.read() }.also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = guard { `in`.read(b, off, len) }.also { if (it > 0) add(it) }
        override fun close() = Unit
        private fun add(n: Int) { count += n; if (count > max) { failed = true; fail(Why.BAD_CONTENT) } }
        private inline fun guard(f: () -> Int): Int = try { f() } catch (e: Exception) { failed = true; throw e }
    }
}
