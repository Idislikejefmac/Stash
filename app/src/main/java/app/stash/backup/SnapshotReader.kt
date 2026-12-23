package app.stash.backup

import android.util.JsonReader
import android.util.JsonToken
import app.stash.backup.BackupFailure.Why
import app.stash.data.BackupTables
import app.stash.data.ColumnSpec
import app.stash.data.Row
import java.io.Reader

/**
 * Reads [SnapshotJson]'s text back, strictly: it accepts only the shape this app writes, only columns this app has, and
 * only values the database can hold, because one bad value would stop the app opening its own notes. A missing table is
 * empty and a missing column takes its default, so a backup made before they existed still restores. Read as a stream.
 */
class SnapshotReader(private val columns: Map<String, List<ColumnSpec>>, private val schema: Int) {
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
        var tables: Map<String, List<Row>>? = null
        val seen = mutableSetOf<String>()
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (!seen.add(name)) bad()
            // The two version numbers come first, so that a newer file is called newer, not broken.
            if (format == null && name != "format" || format != null && dbVersion == null && name != "schema") bad()
            when (name) {
                "format" -> { format = r.nextInt(); if (format > Snapshot.FORMAT) fail(Why.NEWER_VERSION); if (format < 1) bad() }
                "schema" -> { dbVersion = r.nextInt(); if (dbVersion > schema) fail(Why.NEWER_VERSION); if (dbVersion < 1) bad() }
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
        // Older formats are upgraded here, one step per number, each with a test. There is only format 1 so far.
        return Snapshot(format ?: bad(), dbVersion ?: bad(), app, createdAt ?: bad(), recordings, missing, settings, tables ?: bad())
    }

    private fun tables(r: JsonReader): Map<String, List<Row>> {
        val out = linkedMapOf<String, List<Row>>()
        r.beginObject()
        while (r.hasNext()) {
            val table = r.nextName()
            val cols = columns[table] ?: bad()
            if (table in out) bad()
            val pk = BackupTables.BACKED_UP.getValue(table)
            val byName = cols.associateBy { it.name }
            val enums = BackupTables.ENUMS[table].orEmpty()
            val ids = mutableSetOf<Any?>()
            val rows = mutableListOf<Row>()
            r.beginArray()
            while (r.hasNext()) {
                val row = row(r, cols, byName, enums)
                if (!ids.add(row[pk])) bad()
                rows += row
            }
            r.endArray()
            out[table] = rows
        }
        r.endObject()
        return out
    }

    private fun row(r: JsonReader, cols: List<ColumnSpec>, byName: Map<String, ColumnSpec>, enums: Map<String, Set<String>>): Row {
        val got = HashMap<String, Any?>()
        var size = 0L
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            val col = byName[name] ?: bad()
            if (name in got) bad()
            val v: Any? = when (r.peek()) {
                JsonToken.NULL -> { r.nextNull(); null }
                JsonToken.STRING -> if (col.type == "TEXT") r.nextString() else bad()
                JsonToken.NUMBER -> when (col.type) {
                    "INTEGER" -> whole(r)
                    "REAL" -> r.nextString().toDouble().also { if (it.isNaN() || it.isInfinite()) bad() }
                    else -> bad()
                }
                else -> bad()
            }
            if (v is String) size += utf8Size(v)
            if (size > MAX_ROW_BYTES) bad()
            if (v is String && enums[name]?.contains(v) == false) bad()
            got[name] = v
        }
        r.endObject()
        return cols.associateTo(LinkedHashMap(cols.size * 2)) { c ->
            val v = when {
                c.name in got -> got[c.name]
                c.hasDefault || !c.notNull -> c.default
                else -> bad()
            }
            if (v == null && c.notNull) bad()
            c.name to v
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
