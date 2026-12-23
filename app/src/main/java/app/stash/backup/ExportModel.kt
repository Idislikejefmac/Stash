package app.stash.backup

import app.stash.data.BackupTables
import app.stash.data.Row
import java.io.Writer

/*
 * Card 10 A: everything a backup holds, as plain data, and its JSON. No Android here. Pictures and recordings are not
 * in the JSON: the encrypted backup carries them beside it (BackupArchive); the plain JSON export leaves them out.
 */
class Snapshot(
    val format: Int = FORMAT,
    /** The database version its rows have. */
    val schema: Int,
    val appVersion: String?,
    val createdAt: Long,
    /** False: recordings of written-out notes were left out by choice (card 26j item 12). */
    val recordingsIncluded: Boolean = true,
    /** Attachments whose file could not be read when the backup was made. */
    val missingFiles: Set<String> = emptySet(),
    /** Boolean, Long or String, by preference name. Never a key. */
    val settings: Map<String, Any> = emptyMap(),
    val tables: Map<String, List<Row>>,
) {
    fun rows(table: String): List<Row> = tables[table].orEmpty()

    companion object {
        /** Raise when the shape of the JSON changes, and handle the older one in [SnapshotReader]. A new database version needs a step in [SnapshotUpgrades] instead. */
        const val FORMAT = 1
    }
}

object SnapshotJson {
    fun write(s: Snapshot, out: Writer) {
        out.write("{\"format\":${s.format},\"schema\":${s.schema},\"app\":")
        value(out, s.appVersion)
        out.write(",\"created_at\":${s.createdAt},\"recordings_included\":${s.recordingsIncluded},\"missing_files\":[")
        s.missingFiles.forEachIndexed { i, id -> if (i > 0) out.write(","); value(out, id) }
        out.write("],\n\"settings\":{")
        s.settings.entries.forEachIndexed { i, (k, v) -> if (i > 0) out.write(","); quote(out, k); out.write(":"); value(out, v) }
        out.write("},\n\"tables\":{")
        BackupTables.BACKED_UP.keys.forEachIndexed { t, table ->
            out.write(if (t > 0) ",\n" else "\n")
            quote(out, table)
            out.write(":[")
            s.rows(table).forEachIndexed { i, row ->
                out.write(if (i > 0) ",\n{" else "\n{")
                row.entries.forEachIndexed { j, (k, v) -> if (j > 0) out.write(","); quote(out, k); out.write(":"); value(out, v) }
                out.write("}")
            }
            out.write("]")
        }
        out.write("\n}}\n")
        out.flush()
    }

    private fun value(out: Writer, v: Any?) = when (v) {
        null -> out.write("null")
        is String -> quote(out, v)
        is Boolean, is Long, is Int -> out.write(v.toString())
        // JSON has no infinity; SQLite has no NaN. The value's own words are kept in another column.
        is Double -> out.write(if (v.isNaN() || v.isInfinite()) "null" else v.toString())
        else -> error("unexpected value type")
    }

    private fun quote(out: Writer, s: String) {
        out.write("\"")
        for (i in s.indices) {
            val ch = s[i]
            when {
                ch == '"' || ch == '\\' -> { out.write("\\"); out.write(ch.code) }
                ch == '\n' -> out.write("\\n")
                // Control characters, line separators, and half of a surrogate pair (which UTF-8 cannot carry).
                ch < ' ' || ch == '\u2028' || ch == '\u2029' || ch.isSurrogate() && !paired(s, i) -> out.write("\\u%04x".format(java.util.Locale.ROOT, ch.code))
                else -> out.write(ch.code)
            }
        }
        out.write("\"")
    }

    private fun paired(s: String, i: Int): Boolean =
        if (s[i].isHighSurrogate()) i + 1 < s.length && s[i + 1].isLowSurrogate() else i > 0 && s[i - 1].isHighSurrogate()
}
