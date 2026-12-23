package app.stash

import app.stash.TestSupport.rows
import app.stash.data.*
import app.stash.domain.NameKind
import app.stash.domain.RecordKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Card 51: the fixed lists, and the things of a record through filing, filing again, the bin and the purge. Invented words. */
@RunWith(RobolectricTestRunner::class)
class KindsStorageTest {
    private val clock = FakeClock()
    private val db = TestSupport.memoryDb()
    private val repo = TestSupport.repo(db, clock)

    @After fun close() = db.close()

    // ---------- the lists ----------

    @Test fun theListsAreTheDesigns() {
        assertEquals(28, NameKind.entries.size)
        assertEquals(16, NameKind.entries.count { it.of == NameKind.Of.PLACE })
        assertEquals(12, NameKind.entries.count { it.of == NameKind.Of.THING })
        assertEquals(listOf("BOUGHT", "ATE_OR_DRANK", "TOOK", "VISITED", "PAID"), Act.entries.map { it.name })
        // One level of parent, places only, and a store counts all eight.
        assertTrue(NameKind.entries.mapNotNull { it.parent }.all { it == NameKind.STORE })
        assertTrue(NameKind.entries.filter { it.parent != null }.all { it.of == NameKind.Of.PLACE })
        assertEquals(8, NameKind.STORE.withChildren().size)
        assertEquals(setOf(NameKind.PHARMACY), NameKind.PHARMACY.withChildren())
        assertEquals(setOf(NameKind.FOOD), NameKind.FOOD.withChildren())
    }

    @Test fun kindsAreStoredInOrderWithoutRepeatsAndReadForgivingly() {
        val three = listOf(NameKind.GENERAL_STORE, NameKind.GROCERY_STORE, NameKind.PHARMACY)
        assertEquals("[\"GENERAL_STORE\",\"GROCERY_STORE\",\"PHARMACY\"]", NameKind.toJson(three))
        assertEquals(three, NameKind.fromJson(NameKind.toJson(three)))
        assertEquals(three, NameKind.fromJson(NameKind.toJson(listOf(three[0], three[0], three[1], three[2], NameKind.STORE))))
        assertEquals("[]", NameKind.toJson(emptyList()))
        for (none in listOf(null, "", "[]", "{}", "not a list", "[1,null,{}]", "[\"SPACESHIP\"]", "[\"food\"]")) assertEquals("$none", emptyList<NameKind>(), NameKind.fromJson(none))
        assertEquals(listOf(NameKind.FOOD), NameKind.fromJson("[\"SPACESHIP\",\"FOOD\",\"FOOD\"]"))
        assertEquals(3, NameKind.fromJson("[\"FOOD\",\"DRINK\",\"TOOL\",\"MEDIA\"]").size)
    }

    // ---------- storing ----------

    private suspend fun name(id: String) = db.subjects().insert(SubjectEntity(id, SubjectType.THING, "name $id", "name $id", createdAt = 1, updatedAt = 1))

    private suspend fun file(capture: String, record: String, vararg things: String) = repo.records.replaceRecordsFor(
        capture, ExtractionEntity("x-$record", capture, clock.now(), "model", 2, "h", "{}", ExtractionStatus.CURRENT),
        listOf(RecordBundle(RecordEntity(record, capture, "", 0, RecordKind.EVENT, "title $record", "quote", createdAt = 1, updatedAt = 1, act = Act.BOUGHT, day = 20_811), things = things.toList())),
    )

    private fun things() = db.openHelper.readableDatabase.rows("SELECT record_id, seq, subject_id FROM record_thing ORDER BY record_id, seq").map { it.values.toList() }

    @Test fun aRecordKeepsItsThingsInTheOrderSaidOnceEachAndFilingAgainReplacesThem() = runBlocking {
        for (n in listOf("a", "b", "c")) name(n)
        val c = repo.captures.insertCapture("raw", "words")
        file(c.id, "r1", "b", "a", "b")
        assertEquals(listOf(listOf("r1", 0L, "b"), listOf("r1", 1L, "a")), things())
        assertEquals(Act.BOUGHT, db.records().get("r1")!!.act); assertEquals(20_811L, db.records().get("r1")!!.day)
        file(c.id, "r2", "c")
        assertEquals(listOf(listOf("r2", 0L, "c")), things())
        // What the owner acted on keeps its things.
        repo.records.pin("r2")
        file(c.id, "r3", "a")
        assertEquals(listOf(listOf("r2", 0L, "c"), listOf("r3", 0L, "a")), things())
        assertTrue(repo.consistency.run().isEmpty())
    }

    @Test fun aFilingThatFailsLeavesTheOldThings() = runBlocking {
        name("a")
        val c = repo.captures.insertCapture("raw", "words"); val other = repo.captures.insertCapture("raw", "other")
        file(c.id, "r1", "a"); file(other.id, "taken", "a")
        assertTrue(runCatching { file(c.id, "taken") }.isFailure)
        assertEquals(listOf(listOf("r1", 0L, "a"), listOf("taken", 0L, "a")), things())
    }

    @Test fun theBinKeepsThingsAndAPurgeRemovesThemWithNamesNothingElseUses() = runBlocking {
        for (n in listOf("only", "shared")) name(n)
        val c = repo.captures.insertCapture("raw", "one"); val d = repo.captures.insertCapture("raw", "two")
        file(c.id, "r1", "only", "shared"); file(d.id, "r2", "shared")
        repo.captures.softDelete(c.id)
        assertEquals(3, things().size)
        assertTrue(repo.consistency.run().isEmpty())
        assertTrue(repo.captures.purge(c.id))
        assertEquals(listOf(listOf("r2", 0L, "shared")), things())
        assertEquals(listOf("shared"), db.subjects().ids())
        assertTrue(repo.captures.purge(d.id))
        assertEquals(emptyList<String>(), db.subjects().ids())
    }

    @Test fun aNameThatIsStillAThingOfAnotherNoteSurvivesThePurgeOfTheNoteAboutIt() = runBlocking {
        name("n")
        val c = repo.captures.insertCapture("raw", "one"); val d = repo.captures.insertCapture("raw", "two")
        file(c.id, "r1"); db.records().update(db.records().get("r1")!!.copy(subjectId = "n"))
        file(d.id, "r2", "n")
        repo.captures.purge(c.id)
        assertEquals(listOf("n"), db.subjects().ids())
    }

    @Test fun aThingWithoutItsNameIsReportedOncePerRecord() = runBlocking {
        name("a")
        val c = repo.captures.insertCapture("raw", "words")
        file(c.id, "r1", "a", "nobody", "nothing")
        assertEquals(listOf(Violation(ViolationKind.THING_WITHOUT_NAME, "r1")), repo.consistency.run())
    }

    @Test fun aThingWithoutItsRecordIsReported() = runBlocking {
        name("n"); name("m")
        db.recordThings().insert(RecordThingEntity("gone", 0, "n")); db.recordThings().insert(RecordThingEntity("gone", 1, "m"))
        assertEquals(listOf(Violation(ViolationKind.THING_WITHOUT_RECORD, "gone")), repo.consistency.run())
    }

    // ---------- the indexes the walks of card 53 rest on ----------

    @Test fun theLookupsByPlaceAndDayAndByThingUseTheirIndexes() {
        val d = db.openHelper.readableDatabase
        fun plan(sql: String) = d.rows("EXPLAIN QUERY PLAN $sql").joinToString { it["detail"].toString() }
        val byPlace = plan("SELECT id FROM record WHERE place_subject_id = 'p' ORDER BY day DESC LIMIT 10")
        assertTrue(byPlace, "index_record_place_subject_id_day" in byPlace && "TEMP B-TREE" !in byPlace)
        val byThing = plan("SELECT record_id FROM record_thing WHERE subject_id = 'x'")
        assertTrue(byThing, "index_record_thing_subject_id" in byThing)
    }
}
