package app.stash

import android.database.sqlite.SQLiteDatabase
import app.stash.TestSupport.rows
import app.stash.data.Migrations
import app.stash.data.SafetyCopy
import app.stash.security.AttachmentStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Migration 5 to 6 (cards 45 and 51: columns on `record`, `task`, `subject` and `capture`, and `record_thing`) with Room and real SQLite on the JVM. A real version-5
 * file is built from the committed 5.json with [OldDatabase]'s invented notes and opened through Room with the
 * production migrations; Room checks every table against the version-6 entities on open.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationV6Test {
    private lateinit var dir: File
    private lateinit var store: AttachmentStore
    private val plains = mutableMapOf<String, ByteArray>()
    private val v5 by lazy { entities(TestSupport.v5Schema()) }
    private val v6 by lazy { entities(TestSupport.v6Schema()) }

    @Before fun clean() {
        wipe()
        dir = TestSupport.tempDir()
        store = AttachmentStore(dir)
    }

    @After fun cleanAfter() {
        wipe()
        dir.deleteRecursively()
    }

    private fun wipe() {
        val ctx = TestSupport.context
        ctx.databaseList().forEach { ctx.deleteDatabase(it) }
        File(ctx.filesDir, SafetyCopy.BACKUP_NAME).delete()
    }

    private fun entities(db: JSONObject): Map<String, JSONObject> {
        val ents = db.getJSONArray("entities")
        return (0 until ents.length()).map { ents.getJSONObject(it) }.associateBy { it.getString("tableName") }
    }

    private fun columns(e: JSONObject): List<String> =
        e.getJSONArray("fields").let { f -> (0 until f.length()).map { f.getJSONObject(it).getString("columnName") } }

    /** Every cell of every version-5 column, by table; a blob as its hex, so that a changed key would show. */
    private fun snapshot(query: (String) -> android.database.Cursor): Map<String, List<List<String?>>> = v5.mapValues { (t, e) ->
        query("SELECT rowid, ${columns(e).joinToString { "`$it`" }} FROM `$t` ORDER BY rowid").use { c ->
            generateSequence {
                if (!c.moveToNext()) null
                else (0 until c.columnCount).map { i ->
                    if (c.getType(i) == android.database.Cursor.FIELD_TYPE_BLOB) c.getBlob(i).joinToString("") { "%02x".format(it) } else c.getString(i)
                }
            }.toList()
        }
    }

    private fun <T> plainFile(write: Boolean = false, f: (SQLiteDatabase) -> T): T {
        val flags = if (write) SQLiteDatabase.OPEN_READWRITE else SQLiteDatabase.OPEN_READONLY
        val d = SQLiteDatabase.openDatabase(TestSupport.context.getDatabasePath("stash.db").path, null, flags)
        return try { f(d) } finally { d.close() }
    }

    private fun readV5() = plainFile { d -> snapshot { d.rawQuery(it, null) } }

    @Test fun version5OpensAtVersion6WithEveryOldCellUnchanged() = runBlocking {
        OldDatabase.create(TestSupport.v5Schema(), 5, store, plains)
        val before = readV5()
        assertEquals(7, before.getValue("capture").size)
        assertEquals(6, before.getValue("record").size)
        for (t in listOf("task", "whereabouts", "nudge_log", "answer_trace", "tombstone")) assertEquals(t, 1, before.getValue(t).size)
        assertEquals(4, before.getValue("attachment").size)
        assertEquals(2, before.getValue("transcription").size)

        val db = TestSupport.fileDb()
        val raw = db.openHelper.writableDatabase
        assertEquals(6, raw.version)
        val after = snapshot { raw.query(it) }
        for (t in v5.keys) assertEquals("table $t changed", before.getValue(t), after.getValue(t))
        for (r in raw.rows("SELECT topic, other_words, link_kind, link_record_id, link_state FROM record")) assertEquals(listOf(null, "[]", null, null, null), r.values.toList())
        for (t in raw.rows("SELECT remind, remind_at FROM task")) assertEquals(listOf(0L, null), t.values.toList())
        for (r in raw.rows("SELECT act, day, place_from, said_now FROM record")) assertEquals(listOf(null, null, null, null), r.values.toList())
        for (s in raw.rows("SELECT kinds, kinds_by FROM subject")) assertEquals(listOf("[]", null), s.values.toList())
        for (c in raw.rows("SELECT loc_at FROM capture")) assertEquals(listOf(null), c.values.toList())
        assertEquals(0, raw.rows("SELECT * FROM record_thing").size)
        assertEquals("ok", raw.rows("PRAGMA integrity_check").single().values.single())

        // the app reads them: search (words and picture words), the entities, the files, a clean check
        val repo = TestSupport.repo(db, FakeClock(10_000), store)
        assertEquals(setOf("c-1", "c-1-r"), repo.index.search("nightstand").map { it.docId }.toSet())
        assertEquals(setOf("c-4"), repo.index.search("2019").map { it.docId }.toSet())
        val task = db.tasks().get("c-3-r")!!
        assertFalse(task.remind); assertEquals("2026-11-14", task.nextNudgeOn)
        assertTrue(db.records().get("c-3-r")!!.pinned)
        for ((id, plain) in plains.filterKeys { it != "a-3" && it != "a-4" }) assertArrayEquals(plain, repo.attachments.openBytes(id).use { it.readBytes() })
        assertArrayEquals(plains.getValue("a-3"), repo.attachments.openRecording("a-3").use { it.readBytes() })
        assertTrue(repo.consistency.run().toString(), repo.consistency.run().isEmpty())
        assertTrue(repo.captures.toRead().isEmpty())
        assertTrue(db.subjects().all().all { it.kinds == "[]" && it.kindsBy == null })
        assertEquals(33.45, db.captures().get("c-1")!!.lat!!, 0.0) // a saved position stays, with no time, so it is never used
        db.close()
    }

    @Test fun aMigrationThatFailsPartWayLeavesVersion5AsItWas() {
        OldDatabase.create(TestSupport.v5Schema(), 5, store, plains)
        // The sixth statement will meet a column that is already there.
        plainFile(write = true) { it.execSQL("ALTER TABLE task ADD COLUMN remind INTEGER") }
        val before = readV5()
        val db = TestSupport.fileDb()
        assertTrue(runCatching { db.openHelper.writableDatabase }.isFailure)
        db.close()
        assertEquals(before, readV5())
        plainFile { d ->
            assertEquals(5, d.version)
            assertFalse("topic" in d.rawQuery("SELECT * FROM record", null).use { it.columnNames.toList() })
        }
    }

    @Test fun theStatementsAreTheExportedSchemasOwn() {
        assertEquals(6, TestSupport.v6Schema().getInt("version"))
        assertEquals(v5.keys + "record_thing", v6.keys)
        val changed = listOf("record", "task", "subject", "capture")
        for (t in v5.keys - changed.toSet()) assertEquals("table $t changed", v5.getValue(t).toString(), v6.getValue(t).toString())
        fun added(t: String): List<String> {
            val prefix = v5.getValue(t).getString("createSql").substringBefore(", PRIMARY KEY")
            val sql = v6.getValue(t).getString("createSql")
            assertTrue(sql.startsWith("$prefix, "))
            assertEquals(v5.getValue(t).getString("createSql").substringAfter(", PRIMARY KEY"), sql.substringAfter(", PRIMARY KEY"))
            return sql.removePrefix("$prefix, ").substringBefore(", PRIMARY KEY").split(", ").map { "ALTER TABLE `$t` ADD COLUMN $it" }
        }
        fun indices(e: JSONObject, t: String) = e.getJSONArray("indices").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("createSql").replace("\${TABLE_NAME}", t) } }
        val newIndices = changed.flatMap { indices(v6.getValue(it), it) - indices(v5.getValue(it), it).toSet() }
        val table = v6.getValue("record_thing").let { listOf(it.getString("createSql").replace("\${TABLE_NAME}", "record_thing")) + indices(it, "record_thing") }
        val wanted = changed.flatMap(::added) + newIndices + table
        assertEquals(wanted.toSet(), Migrations.V5_TO_V6.toSet())
        assertEquals(18, wanted.size); assertEquals(18, Migrations.V5_TO_V6.size)
        // An index comes after what it is on.
        val at = Migrations.V5_TO_V6::indexOfFirst
        assertTrue(at { "ADD COLUMN `day`" in it } < at { "place_subject_id_day" in it } && at { "CREATE TABLE" in it } < at { "index_record_thing" in it })
        assertFalse(Migrations.V5_TO_V6.any { Regex("\\b(UPDATE|DELETE|DROP|INSERT)\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) })
    }
}
