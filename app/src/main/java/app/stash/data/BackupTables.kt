package app.stash.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import app.stash.domain.RecordKind
import org.json.JSONArray

/** One row as plain values: String, Long, Double or null. */
typealias Row = Map<String, Any?>

/** A column as the database declares it. [type] is TEXT, INTEGER or REAL. */
data class ColumnSpec(val name: String, val type: String, val notNull: Boolean, val hasDefault: Boolean, val default: Any?)

/**
 * The one registry of what a backup holds (docs/cards/10 A1). A test fails if a Room entity is in neither [BACKED_UP]
 * nor [NOT_BACKED_UP], if a column is dropped without being named in [LEFT_OUT], or if a column that holds an enum is
 * not in [ENUMS].
 */
object BackupTables {
    /** Table name to its primary key (two columns, with a comma, for `record_thing`), in the order they are written. */
    val BACKED_UP: Map<String, String> = linkedMapOf(
        "capture" to "id", "extraction" to "id", "record" to "id", "task" to "record_id", "whereabouts" to "record_id",
        "reading" to "id", "metric" to "id", "subject" to "id", "place_location" to "id", "revision" to "id",
        "tombstone" to "id", "vocab_word" to "word", "correction" to "heard", "attachment" to "id", "transcription" to "id",
        "record_thing" to "record_id,seq",
    )

    /** What tells [row] from every other row of [table]: its key, or for a key of two columns both as a JSON list. */
    fun keyOf(table: String, row: Row): String {
        val cols = BACKED_UP.getValue(table).split(',')
        return if (cols.size == 1) row.getValue(cols[0]) as String else JSONArray(cols.map { row.getValue(it) }).toString()
    }

    /** The WHERE clause that finds the row whose [keyOf] is [key], and its arguments. */
    fun whereKey(table: String, key: String): Pair<String, Array<String>> {
        val cols = BACKED_UP.getValue(table).split(',')
        val args = if (cols.size == 1) arrayOf(key) else JSONArray(key).let { a -> Array(cols.size) { a.getString(it) } }
        return cols.joinToString(" AND ") { "`$it` = ?" } to args
    }

    /** History or rebuildable, not memory. */
    val NOT_BACKED_UP: Map<String, String> = mapOf(
        "search_fts" to "rebuilt from the notes after a restore",
        "nudge_log" to "history of reminders shown",
        "miss_log" to "history of questions that found nothing",
        "app_event" to "the event log",
        "answer_trace" to "history of answers",
    )

    /** Columns that mean something only on the phone that wrote them. A restored file gets a new name and a new key. */
    val LEFT_OUT: Map<String, Set<String>> = mapOf("attachment" to setOf("file_name", "file_key", "format_version"))

    /** Columns Room reads as an enum: a name it does not know would stop the app reading the table at all. */
    val ENUMS: Map<String, Map<String, Set<String>>> = mapOf(
        "capture" to mapOf(
            "source" to names<CaptureSource>(), "extract_state" to names<ExtractState>(), "photo_hint" to names<PhotoHint>(),
            "transcribe_state" to names<TranscribeState>(),
        ),
        "extraction" to mapOf("status" to names<ExtractionStatus>()),
        "record" to mapOf(
            "kind" to names<RecordKind>(), "confidence" to names<Confidence>(), "link_kind" to names<LinkKind>(), "link_state" to names<LinkState>(),
            "act" to names<Act>(), "place_from" to names<PlaceFrom>(),
        ),
        "task" to mapOf("state" to names<TaskState>(), "due_kind" to names<DueKind>(), "closed_how" to names<ClosedHow>()),
        "whereabouts" to mapOf("direction" to names<Direction>()),
        "subject" to mapOf("type" to names<SubjectType>(), "volatility" to names<Volatility>(), "kinds_by" to names<KindsBy>()),
        "revision" to mapOf("what" to names<RevisionKind>()),
        "attachment" to mapOf("kind" to names<AttachmentKind>(), "source" to names<AttachmentSource>()),
        "transcription" to mapOf("status" to names<TranscriptionStatus>()),
    )

    private inline fun <reified E : Enum<E>> names(): Set<String> = enumValues<E>().map { it.name }.toSet()
}

/** A restored file already written to the store, waiting for its row. */
class StagedFile(val fileName: String, val key: ByteArray, val byteSize: Long, val sha256: String)

/** Rows are told apart by [BackupTables.keyOf]. What to change so that the tables become the merged ones. Rows are whole for inserts, changed columns only for updates. */
class TableChange(val inserts: List<Row>, val updates: List<Pair<String, Row>>, val deletes: List<String>)

/** Reads and writes the backed-up tables as plain rows (docs/cards/10). The only code that touches them by column name. */
class SnapshotStore(private val db: StashDatabase) {
    /** The columns of each backed-up table as this build has them, without the left-out ones. */
    fun columns(): Map<String, List<ColumnSpec>> = BackupTables.BACKED_UP.keys.associateWith { table ->
        val out = mutableListOf<ColumnSpec>()
        db.openHelper.readableDatabase.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(c.getColumnIndexOrThrow("name"))
                if (name in BackupTables.LEFT_OUT[table].orEmpty()) continue
                val type = c.getString(c.getColumnIndexOrThrow("type"))
                val text = c.getString(c.getColumnIndexOrThrow("dflt_value"))
                val default: Any? = when {
                    text == null || text.equals("NULL", true) -> null
                    type == "INTEGER" -> text.trim('\'').toLongOrNull()
                    type == "REAL" -> text.trim('\'').toDoubleOrNull()
                    else -> text.removeSurrounding("'")
                }
                out += ColumnSpec(name, type, c.getInt(c.getColumnIndexOrThrow("notnull")) != 0, text != null, default)
            }
        }
        out
    }

    val schemaVersion: Int get() = db.openHelper.readableDatabase.version

    /** Every backed-up table at one moment, rows in the order they were stored. */
    suspend fun read(): Map<String, List<Row>> = db.withTransaction { readNow() }

    private fun readNow(): Map<String, List<Row>> = columns().mapValues { (table, cols) ->
        val rows = mutableListOf<Row>()
        db.openHelper.writableDatabase.query("SELECT ${cols.joinToString { "`${it.name}`" }} FROM `$table` ORDER BY rowid").use { c ->
            while (c.moveToNext()) {
                val m = LinkedHashMap<String, Any?>(cols.size * 2)
                cols.forEachIndexed { i, col -> m[col.name] = value(c, i, col.type) }
                rows += m
            }
        }
        rows
    }

    private fun value(c: Cursor, i: Int, type: String): Any? = when {
        c.isNull(i) -> null
        type == "INTEGER" -> c.getLong(i)
        type == "REAL" -> c.getDouble(i)
        else -> c.getString(i)
    }

    /** Attachment id to file name. */
    suspend fun fileNames(): Map<String, String> = db.attachments().refs().associate { it.id to it.fileName }

    /**
     * Write [changes]. Call inside a transaction. A new attachment row takes its file from [files]; with none there it
     * is stored all the same (it may hold the words read from the picture) and points at a file that does not exist,
     * which the app already shows as "can't be opened". [repaired] rows existed but had lost their file.
     */
    fun write(changes: Map<String, TableChange>, files: Map<String, StagedFile>, repaired: Set<String>, noFile: () -> StagedFile, formatVersion: Int) {
        val w = db.openHelper.writableDatabase
        for ((table, ch) in changes) {
            for (id in ch.deletes) BackupTables.whereKey(table, id).let { (where, args) -> w.delete(table, where, args) }
            for ((id, row) in ch.updates) if (row.isNotEmpty()) {
                val (where, args) = BackupTables.whereKey(table, id)
                w.update(table, SQLiteDatabase.CONFLICT_ABORT, values(row), where, args)
            }
            for (row in ch.inserts) {
                val v = values(row)
                if (table == "attachment") v.putFile(files[row["id"]] ?: noFile(), formatVersion, known = row["id"] in files)
                w.insert(table, SQLiteDatabase.CONFLICT_ABORT, v)
            }
        }
        for (id in repaired) {
            val f = files[id] ?: continue
            w.update("attachment", SQLiteDatabase.CONFLICT_ABORT, ContentValues().also { it.putFile(f, formatVersion, known = true) }, "`id` = ?", arrayOf(id))
        }
    }

    private fun ContentValues.putFile(f: StagedFile, formatVersion: Int, known: Boolean) {
        put("file_name", f.fileName)
        put("file_key", f.key)
        put("format_version", formatVersion)
        if (known) { put("byte_size", f.byteSize); put("sha256", f.sha256) }
    }

    private fun values(row: Row) = ContentValues(row.size + 5).apply {
        for ((k, v) in row) when (v) {
            null -> putNull(k)
            is Long -> put(k, v)
            is Double -> put(k, v)
            is String -> put(k, v)
            else -> error("unexpected value type")
        }
    }
}
