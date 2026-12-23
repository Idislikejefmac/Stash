package app.stash.backup

import android.util.JsonReader
import android.util.JsonToken
import app.stash.backup.BackupFailure.Why
import app.stash.data.BackupTables
import app.stash.data.ColumnSpec
import app.stash.data.Row
import java.io.Reader

/**
 * Reads [SnapshotJson]'s text back in two steps. First the text, as a stream, accepting only the shape this app writes
 * (rows of plain values). Then, once an older backup's rows have been brought up to date by [SnapshotUpgrades], every row
 * is checked strictly: only columns this app has, and only values the database can hold, because one bad value would
 * stop the app opening its own notes. A missing table is empty and a missing column takes its default.
 */
class SnapshotReader(private val columns: Map<String, List<ColumnSpec>>, private val schema: Int, private val steps: Map<Int, (RawTables) -> RawTables> = SnapshotUpgrades.STEPS) {
    fun read(source: Reader): Snapshot = try {
        JsonReader(source).run { parse(this).also { if (peek() != JsonToken.END_DOCUMENT) bad() } }
    } catch (e: IllegalStateException) { // the wrong kind of value for its place
        bad()
    } catch (e: NumberFormatException) {
        bad()
    } catch (e: android.util.MalformedJsonException) {
        bad()
    } catch (e: java.io.EOFException) {
        bad()
    }

    private fun parse(r: JsonReader): Snapshot {
        var format: Int? = null
        var dbVersion: Int? = null
        var app: String? = null
        var createdAt: Long? = null
        var recordings = true
        val missing = mutableSetOf<String>()
        val settings = linkedMapOf<String, Any>()
        var tables: RawTables? = null
        val seen = mutableSetOf<String>()
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (!seen.add(name)) bad()
            // The two version numbers come first, so that a newer file is called newer, not broken.
            if (format == null && name != "format" || format != null && dbVersion == null && name != "schema") bad()
            when (name) {
                "format" -> { format = r.nextInt(); if (format > Snapshot.FORMAT) fail(Why.NEWER_VERSION); if (format < 1) bad() }
                "schema" -> { dbVersion = r.nextInt(); if (dbVersion > schema) fail(Why.NEWER_VERSION); if (dbVersion < SnapshotUpgrades.FIRST) bad() }
                "app" -> app = if (r.peek() == JsonToken.NULL) { r.nextNull(); null } else r.nextString().take(60)
                "created_at" -> createdAt = whole(r)
                "recordings_included" -> recordings = r.nextBoolean()
                "missing_files" -> { r.beginArray(); while (r.hasNext()) missing += r.nextString(); r.endArray() }
                "settings" -> {
                    r.beginObject()
                    while (r.hasNext()) {
                        val k = r.nextName()
                        settings[k] = when (r.peek()) {
                            JsonToken.BOOLEAN -> r.nextBoolean()
                            JsonToken.NUMBER -> whole(r)
                            JsonToken.STRING -> r.nextString()
                            else -> bad()
                        }
                    }
                    r.endObject()
                }
                "tables" -> tables = tables(r)
                else -> bad()
            }
        }
        r.endObject()
        // A new format would be handled here. There is only format 1 so far. Older database versions: SnapshotUpgrades.
        val upgraded = try {
            SnapshotUpgrades.run(tables ?: bad(), dbVersion ?: bad(), schema, steps)
        } catch (e: BackupFailure) {
            throw e
        } catch (e: Exception) { // a step met something it did not expect
            bad()
        }
        return Snapshot(format ?: bad(), schema, app, createdAt ?: bad(), recordings, missing, settings, checked(upgraded))
    }

    // --- the text ---

    private fun tables(r: JsonReader): RawTables {
        val out = linkedMapOf<String, List<Row>>()
        r.beginObject()
        while (r.hasNext()) {
            val table = r.nextName()
            if (table in out) bad()
            val rows = mutableListOf<Row>()
            r.beginArray()
            while (r.hasNext()) rows += row(r)
            r.endArray()
            out[table] = rows
        }
        r.endObject()
        return out
    }

    private fun row(r: JsonReader): Row {
        val got = LinkedHashMap<String, Any?>()
        var size = 0L
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (name in got) bad()
            got[name] = when (r.peek()) {
                JsonToken.NULL -> { r.nextNull(); null }
                JsonToken.STRING -> r.nextString().also { size += utf8Size(it) }
                JsonToken.NUMBER -> r.nextString().let { it.toLongOrNull() ?: it.toDouble() }
                else -> bad()
            }
            if (size > MAX_ROW_BYTES) bad()
        }
        r.endObject()
        return got
    }

    // --- the strict check, on rows of this version ---

    private fun checked(tables: RawTables): Map<String, List<Row>> = tables.mapValues { (table, rows) ->
        val cols = columns[table] ?: bad()
        val pk = BackupTables.BACKED_UP.getValue(table)
        val names = cols.mapTo(HashSet()) { it.name }
        val enums = BackupTables.ENUMS[table].orEmpty()
        val ids = HashSet<Any?>()
        rows.map { row ->
            if (!names.containsAll(row.keys)) bad()
            if (row.values.sumOf { if (it is String) utf8Size(it) else 0L } > MAX_ROW_BYTES) bad()
            val good = cols.associateTo(LinkedHashMap(cols.size * 2)) { c -> c.name to value(row, c, enums[c.name]) }
            if (!ids.add(good[pk])) bad()
            good
        }
    }

    private fun value(row: Row, c: ColumnSpec, enum: Set<String>?): Any? {
        val v = when {
            c.name in row -> row[c.name]
            c.hasDefault || !c.notNull -> c.default
            else -> bad()
        }
        return when {
            v == null -> if (c.notNull) bad() else null
            c.type == "TEXT" -> if (v is String && enum?.contains(v) != false) v else bad()
            c.type == "INTEGER" -> v as? Long ?: bad()
            c.type == "REAL" -> (v as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: bad()
            else -> bad()
        }
    }

    private fun whole(r: JsonReader): Long = if (r.peek() == JsonToken.NUMBER) r.nextString().toLong() else bad()

    private fun utf8Size(s: String): Long { var n = 0L; for (c in s) n += if (c.code < 0x80) 1 else if (c.code < 0x800 || c.isSurrogate()) 2 else 3; return n }

    private fun bad(): Nothing = fail(Why.BAD_CONTENT)

    companion object {
        /** Android reads a row through a 2 MB window: a bigger one could be stored and then never read again. */
        const val MAX_ROW_BYTES = 2_000_000L
    }
}
