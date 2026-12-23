package app.stash

import android.database.sqlite.SQLiteDatabase
import app.stash.TestSupport.rows
import app.stash.ask.AskEngine
import app.stash.ask.Lookups
import app.stash.data.Migrations
import app.stash.data.SafetyCopy
import app.stash.data.TraceRoute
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
import java.time.ZoneOffset

/**
 * Migration 4 to 5 (card 08: `answer_trace`) with Room and real SQLite on the JVM. A real version-4 file is built from
 * the committed 4.json and seeded the way the owner's phone looks after cards 16a to 26f and 07: notes with records, a
 * task, placements with subjects, readings with metrics, revisions, a note in the bin, a tombstone, his word list,
 * PHOTO attachments and a recording whose encrypted files exist, and writings-out in `transcription`. It is opened
 * through Room with the production migrations; Room checks every table against the version-5 entities on open.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationV5Test {
    private lateinit var dir: File
    private lateinit var store: AttachmentStore
    private val plains = mutableMapOf<String, ByteArray>()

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

    private val v4Tables = listOf(
        "capture", "extraction", "record", "task", "reading", "metric", "whereabouts", "subject", "place_location",
        "nudge_log", "revision", "tombstone", "miss_log", "app_event", "vocab_word", "correction", "attachment", "transcription",
    )

    /** Every cell as a string; a blob (the attachment keys) as its hex, so a changed key would show. */
    private fun cells(c: android.database.Cursor): List<List<String?>> =
        generateSequence {
            if (!c.moveToNext()) null
            else (0 until c.columnCount).map { i ->
                if (c.getType(i) == android.database.Cursor.FIELD_TYPE_BLOB) c.getBlob(i).joinToString("") { "%02x".format(it) } else c.getString(i)
            }
        }.toList()

    private fun snapshot(query: (String) -> List<List<String?>>): Map<String, List<List<String?>>> =
        v4Tables.associateWith { query("SELECT * FROM `$it` ORDER BY rowid") }

    private fun createV4() = OldDatabase.create(TestSupport.v4Schema(), 4, store, plains)

    private fun readV4(): Map<String, List<List<String?>>> {
        val d = SQLiteDatabase.openDatabase(TestSupport.context.getDatabasePath("stash.db").path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            return snapshot { sql -> d.rawQuery(sql, null).use { cells(it) } }
        } finally {
            d.close()
        }
    }

    @Test fun version4OpensAtVersion5WithEveryTableUnchangedCellForCell() = runBlocking {
        createV4()
        val before = readV4()
        assertEquals(7, before.getValue("capture").size)
        assertEquals(4, before.getValue("attachment").size)
        assertEquals(2, before.getValue("transcription").size)
        assertEquals(3, before.getValue("reading").size)

        val db = TestSupport.fileDb()
        val raw = db.openHelper.writableDatabase
        assertEquals(6, raw.version) // 4 to 5, then card 45's 5 to 6
        val after = snapshot { sql -> raw.query(sql).use { cells(it) } }
        for (t in v4Tables) assertEquals("table $t changed", before.getValue(t).map { it + OldDatabase.addedByV6(t) }, after.getValue(t))
        assertEquals(0, raw.rows("SELECT * FROM answer_trace").size)
        assertEquals(1, raw.rows("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_answer_trace_at'").size)

        // the app reads them: search (words and picture words), the files, a clean check, nothing queued by the migration
        val clock = FakeClock(10_000)
        val repo = TestSupport.repo(db, clock, store)
        assertEquals(setOf("c-1", "c-1-r"), repo.index.search("nightstand").map { it.docId }.toSet())
        assertEquals(setOf("c-4"), repo.index.search("2019").map { it.docId }.toSet())
        for ((id, plain) in plains.filterKeys { it != "a-3" && it != "a-4" }) assertArrayEquals(plain, repo.attachments.openBytes(id).use { it.readBytes() })
        assertArrayEquals(plains.getValue("a-3"), repo.attachments.openRecording("a-3").use { it.readBytes() })
        assertTrue(repo.consistency.run().toString(), repo.consistency.run().isEmpty())
        assertTrue(repo.captures.toRead().isEmpty())

        // and the migrated database answers questions and keeps their traces
        val engine = AskEngine(Lookups(repo.ask, clock::now, { ZoneOffset.UTC }), repo.traces, clock::now, { ZoneOffset.UTC }, "test")
        val r = engine.ask("Where did I put my glasses?")
        assertEquals(listOf("c-1-r"), r.sources.map { it.id })
        assertEquals("pH was 7.2, just now.", engine.ask("What was my pH last time?").text)
        val secret = engine.ask("gate code")
        assertEquals(0, secret.sources.size) // Private: never shown, only counted
        assertEquals(1, secret.privateCount)
        assertEquals(TraceRoute.ROUTER, repo.traces.newest().last().route)
        assertEquals(3, raw.rows("SELECT * FROM answer_trace").size)
        db.close()
    }

    @Test fun theMigrationAddsOneTableCopiedExactlyFromTheExportedSchema() {
        assertEquals(2, Migrations.V4_TO_V5.size)
        val v4 = entities(TestSupport.v4Schema())
        val v5 = entities(TestSupport.v5Schema())
        assertEquals(5, TestSupport.v5Schema().getInt("version"))
        // the only difference between 4.json and 5.json is the new table
        assertEquals(v4.keys + "answer_trace", v5.keys)
        for (t in v4.keys) assertEquals("table $t changed", v4.getValue(t).toString(), v5.getValue(t).toString())
        val t = v5.getValue("answer_trace")
        assertEquals(t.getString("createSql").replace("\${TABLE_NAME}", "answer_trace"), Migrations.V4_TO_V5[0])
        assertEquals(1, t.getJSONArray("indices").length())
        assertEquals(t.getJSONArray("indices").getJSONObject(0).getString("createSql").replace("\${TABLE_NAME}", "answer_trace"), Migrations.V4_TO_V5[1])
        // the card's columns, and nothing that rewrites, drops or deletes
        val cols = (0 until t.getJSONArray("fields").length()).map { t.getJSONArray("fields").getJSONObject(it).getString("columnName") }
        assertEquals(
            listOf("id", "at", "question", "route", "route_name", "steps_json", "source_ids", "answer_text", "written_by", "outcome", "error_code",
                "ms_total", "marked_wrong", "app_version", "router_version", "prompt_version", "updated_at"),
            cols,
        )
        assertFalse(Migrations.V4_TO_V5.any { Regex("\\b(UPDATE|DELETE|DROP|INSERT|ALTER)\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) })
        assertEquals(listOf(1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6), Migrations.ALL.map { it.startVersion to it.endVersion })
    }

    private fun entities(db: JSONObject): Map<String, JSONObject> {
        val ents = db.getJSONArray("entities")
        return (0 until ents.length()).map { ents.getJSONObject(it) }.associateBy { it.getString("tableName") }
    }
}
