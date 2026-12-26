package app.stash

import app.stash.backup.BackupArchive
import app.stash.backup.BackupContainer
import app.stash.backup.BackupFailure.Why
import app.stash.backup.RecoveryCode
import app.stash.backup.RestoreResult
import app.stash.backup.Restorer
import app.stash.backup.Snapshot
import app.stash.backup.SnapshotJson
import app.stash.backup.SnapshotReader
import app.stash.backup.SnapshotUpgrades
import app.stash.data.*
import app.stash.domain.RecordKind
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringWriter

/** Card 10 A and the container: what a backup holds, reading it back strictly, and merging it without losing anything. */
@RunWith(RobolectricTestRunner::class)
class BackupModelTest {
    private val phones = mutableListOf<Phone>()
    private fun phone(clock: FakeClock = FakeClock(1_800_000_000_000)) = Phone(clock).also { phones += it }
    private val key = RecoveryCode.newKey()

    @After fun tearDown() = phones.forEach { it.close() }

    private suspend fun Phone.snapshot(tables: Map<String, List<Row>>? = null) =
        Snapshot(schema = snapshots.schemaVersion, appVersion = "test", createdAt = clock.now(), tables = tables ?: snapshots.read())

    private suspend fun Phone.backup(s: Snapshot? = null): ByteArray {
        val out = ByteArrayOutputStream()
        BackupArchive.write(s ?: snapshot(), db, repo.attachments, BackupContainer.encrypting(out, key))
        return out.toByteArray()
    }

    private suspend fun Phone.restore(bytes: ByteArray): RestoreResult {
        val r = Restorer(db, store, clock)
        return r.restore({ bytes.inputStream() }, r.check({ bytes.inputStream() }, key))
    }

    private fun json(s: Snapshot) = StringWriter().also { SnapshotJson.write(s, it) }.toString()
    private fun Phone.reader() = SnapshotReader(snapshots.columns(), snapshots.schemaVersion)

    // ------------------------------------------------------------------ the registry

    @Test fun everyTableIsBackedUpOrLeftOutOnPurpose() {
        val db = phone().db
        val tables = db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }.filterNot { it.startsWith("sqlite_") || it.startsWith("search_fts_") || it == "android_metadata" || it == "room_master_table" }.toSet()
        assertTrue(tables.size >= 20)
        assertEquals("a new table must be put on one of the two lists in BackupTables", tables, BackupTables.BACKED_UP.keys + BackupTables.NOT_BACKED_UP.keys)
        assertTrue((BackupTables.BACKED_UP.keys intersect BackupTables.NOT_BACKED_UP.keys).isEmpty())
    }

    @Test fun everyColumnTravelsExceptTheNamedOnesAndEveryEnumIsKnown() {
        val classes = mapOf(
            "capture" to CaptureEntity::class, "extraction" to ExtractionEntity::class, "record" to RecordEntity::class, "task" to TaskEntity::class,
            "whereabouts" to WhereaboutsEntity::class, "reading" to ReadingEntity::class, "metric" to MetricEntity::class, "subject" to SubjectEntity::class,
            "place_location" to PlaceLocationEntity::class, "revision" to RevisionEntity::class, "tombstone" to TombstoneEntity::class,
            "vocab_word" to WordEntity::class, "correction" to CorrectionEntity::class, "attachment" to AttachmentEntity::class,
            "transcription" to TranscriptionEntity::class, "record_thing" to RecordThingEntity::class,
        )
        assertEquals(BackupTables.BACKED_UP.keys, classes.keys)
        val columns = phone().snapshots.columns()
        for ((table, k) in classes) {
            val fields = k.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) || it.isSynthetic }
            fun snake(n: String) = n.replace(Regex("[A-Z]")) { "_" + it.value.lowercase() }
            assertEquals(table, fields.map { snake(it.name) }.toSet() - BackupTables.LEFT_OUT[table].orEmpty(), columns.getValue(table).map { it.name }.toSet())
            val enums = fields.filter { it.type.isEnum }.associate { f -> snake(f.name) to f.type.enumConstants!!.map { (it as Enum<*>).name }.toSet() }
            assertEquals("enums of $table", enums, BackupTables.ENUMS[table].orEmpty())
        }
    }

    // ------------------------------------------------------------------ there and back

    @Test fun everythingComesBackOnAnotherPhoneWithOtherKeys() = runBlocking {
        val a = phone(); a.fill()
        val b = phone(FakeClock(1_900_000_000_000))
        val bytes = a.backup()
        val r = b.restore(bytes)
        assertEquals(a.snapshots.read(), b.snapshots.read())
        assertEquals("the one in the bin is not counted", 3, r.counts.notesAdded)
        assertEquals(0, r.missingFiles)
        assertEquals(0, r.problems)
        assertTrue(r.firstNotes)
        assertEquals(emptyList<Violation>(), b.repo.consistency.run())
        for (id in listOf("a1", "a3")) assertArrayEquals(a.repo.attachments.openRecording(id).readBytes(), b.repo.attachments.openRecording(id).readBytes())
        assertArrayEquals(a.repo.attachments.openBytes("a2").readBytes(), b.repo.attachments.openBytes("a2").readBytes())
        assertFalse(a.db.attachments().get("a1")!!.fileKey.contentEquals(b.db.attachments().get("a1")!!.fileKey))
        // Search works, the binned note is not found, Room can read every row, and the order of values is kept.
        assertEquals(setOf("c1", "r1"), b.repo.index.search("kettle").map { it.docId }.toSet() + setOf("r1"))
        assertEquals(listOf("c1"), b.repo.index.search("printed").map { it.docId })
        assertTrue(b.repo.index.search("plan").isEmpty())
        assertEquals(3, b.repo.captures.live().size)
        assertEquals(listOf("rd2", "rd1"), b.db.readings().forRecord("r2").map { it.id })
        // Doing it again changes nothing.
        val before = b.snapshots.read()
        val names = b.store.list()
        val again = b.restore(bytes)
        assertEquals(before, b.snapshots.read())
        assertEquals(names, b.store.list())
        assertEquals(0, again.counts.notesAdded + again.counts.notesUpdated)
    }

    @Test fun noKeyOrFileNameIsInTheJson() = runBlocking {
        val a = phone(); a.fill()
        val text = json(a.snapshot())
        assertFalse(text.contains("file_key") || text.contains("file_name"))
        for (f in a.store.list()) assertFalse(text.contains(f))
    }

    @Test fun aNoteWhoseFileIsUnreadableStillComesBack() = runBlocking {
        val a = phone(); a.fill()
        a.store.delete(a.db.attachments().get("a2")!!.fileName)
        val b = phone()
        val r = b.restore(a.backup())
        assertEquals(1, r.missingFiles)
        assertEquals("PRINTED WORDS", b.db.attachments().get("a2")!!.ocrText)
        assertEquals(listOf(ViolationKind.ATTACHMENT_WITHOUT_FILE), b.repo.consistency.run().map { it.kind })
    }

    @Test fun aFileThisPhoneLostIsPutBack() = runBlocking {
        val a = phone(); a.fill()
        val picture = a.repo.attachments.openBytes("a2").readBytes()
        val bytes = a.backup()
        a.store.delete(a.db.attachments().get("a2")!!.fileName)
        a.restore(bytes)
        assertArrayEquals(picture, a.repo.attachments.openBytes("a2").readBytes())
        assertEquals(emptyList<Violation>(), a.repo.consistency.run())
    }

    @Test fun recordingsCanBeLeftOutExceptWhereTheyAreAllThereIs() = runBlocking {
        val a = phone(); a.fill()
        val b = phone()
        b.restore(a.backup(a.snapshot(BackupArchive.withoutRecordings(a.snapshots.read()))))
        assertNull(b.db.attachments().get("a1"))
        assertNotNull(b.db.attachments().get("a2"))
        assertNotNull(b.db.attachments().get("a3"))
        assertEquals(1, b.db.transcriptions().forCapture("c1").size)
        assertEquals(emptyList<Violation>(), b.repo.consistency.run())
        // Restoring it where the recording still is does not remove the recording.
        a.restore(a.backup(a.snapshot(BackupArchive.withoutRecordings(a.snapshots.read()))))
        assertNotNull(a.db.attachments().get("a1"))
    }

    // ------------------------------------------------------------------ merging

    @Test fun theNewerNoteWinsAndNothingIsDoubled() = runBlocking {
        val a = phone(); a.note("k", "old words"); a.note("m", "same")
        val old = a.backup()
        a.clock.advance(); a.repo.captures.updateText("k", "new words")
        a.clock.advance(); a.note("n", "made after the backup")
        val newer = a.backup()
        a.restore(old)
        assertEquals("new words", a.db.captures().get("k")!!.text)
        assertEquals(setOf("k", "m", "n"), a.repo.captures.live().map { it.capture.id }.toSet())
        assertEquals(1, a.db.revisions().forCapture("k").size)
        val b = phone(); b.restore(old)
        val r = b.restore(newer)
        assertEquals("new words", b.db.captures().get("k")!!.text)
        assertEquals(1, r.counts.notesUpdated)
        assertEquals(1, r.counts.notesAdded)
        assertEquals(listOf("k"), b.repo.index.search("new words").map { it.docId })
    }

    @Test fun aNoteReadAgainSinceTheBackupKeepsOnlyItsNewRecords() = runBlocking {
        val a = phone(); a.note("k", "words"); a.extraction("x-k", "k"); a.record("r-old", "k"); a.record("r-pin", "k", pinned = true)
        val old = a.backup()
        a.clock.advance()
        a.repo.records.replaceRecordsFor("k", ExtractionEntity("x-new", "k", a.clock.now(), "rules", 1, "h", "{}", ExtractionStatus.CURRENT),
            listOf(RecordBundle(RecordEntity("r-new", "k", "x-new", 0, RecordKind.TASK, "new", "new", createdAt = 1, updatedAt = 1), task = TaskEntity("r-new", lastActiveAt = 1, createdAt = 1, updatedAt = 1))))
        val before = a.snapshots.read()
        a.restore(old)
        assertEquals(before, a.snapshots.read())
        // The other way round: the newer reading replaces the older one, and only one extraction is current.
        val b = phone(); b.restore(old); b.restore(a.backup())
        assertEquals(setOf("r-pin", "r-new"), b.db.records().forCapture("k").map { it.id }.toSet())
        assertEquals(listOf("x-new"), b.db.extractions().forCapture("k").filter { it.status == ExtractionStatus.CURRENT }.map { it.id })
        assertEquals(emptyList<Violation>(), b.repo.consistency.run())
    }

    @Test fun aTaskDoneSinceTheBackupStaysDone() = runBlocking {
        val a = phone(); a.note("k", "water the ferns"); a.extraction("x-k", "k"); a.record("t", "k", RecordKind.TASK)
        a.db.tasks().insert(TaskEntity("t", lastActiveAt = 1, createdAt = 1, updatedAt = a.clock.now()))
        val old = a.backup()
        a.clock.advance(); a.repo.tasks.markDone("t")
        a.restore(old)
        assertEquals(TaskState.DONE, a.db.tasks().get("t")!!.state)
        val b = phone(); b.restore(old); b.restore(a.backup())
        assertEquals(TaskState.DONE, b.db.tasks().get("t")!!.state)
    }

    @Test fun aNoteDeletedHereDoesNotComeBackAndNeitherDoItsWordsOrNames() = runBlocking {
        val a = phone(); a.fill()
        a.clock.advance(); a.repo.captures.updateText("c1", "Moved the kettle again")
        val old = a.backup()
        a.clock.advance(); a.repo.captures.purge("c1")
        val r = a.restore(old)
        assertNull(a.db.captures().get("c1"))
        assertEquals(1, r.counts.notesStayDeleted)
        val text = json(a.snapshot())
        assertFalse("words of the deleted note came back", text.contains("kettle", ignoreCase = true) || text.contains("PRINTED"))
        assertNull(a.db.attachments().get("a1"))
        assertEquals(emptyList<Violation>(), a.repo.consistency.run())
        // A bin on this phone is newer than the backup's live note.
        a.clock.advance(); a.repo.deleteCapture("c2")
        a.restore(old)
        assertNotNull(a.db.captures().get("c2")!!.deletedAt)
        assertEquals(emptyList<Violation>(), a.repo.consistency.run())
    }

    @Test fun aNoteDeletedBeforeTheBackupGoesToTheBinUnlessItWasChangedSince() = runBlocking {
        val a = phone(); a.note("k", "one"); a.file("p", "k", AttachmentKind.PHOTO, ByteArray(10)); a.note("e", "two")
        val first = a.backup()
        val b = phone(); b.restore(first)
        a.clock.advance(); a.repo.captures.purge("k"); a.repo.captures.purge("e")
        a.note("z", "still here")
        val later = a.backup()
        b.clock.advance(5000); b.repo.captures.updateText("e", "two, edited later")
        val r = b.restore(later)
        assertEquals(1, r.counts.notesBinned)
        assertNotNull(b.db.captures().get("k")!!.deletedAt)
        assertEquals(1, b.repo.attachments.openBytes("p").use { it.read(); 1 })
        assertNull(b.db.captures().get("e")!!.deletedAt)
        assertEquals(emptyList<Violation>(), b.repo.consistency.run())
        // Taken out of the bin, it survives being backed up and restored elsewhere, whatever markers exist.
        b.clock.advance(); b.repo.captures.restore("k")
        val c = phone(); c.restore(b.backup())
        assertNull(c.db.captures().get("k")!!.deletedAt)
        assertNotNull(c.db.captures().get("e"))
    }

    @Test fun aPictureRemovedHereStaysRemovedAndTheOnlyContentOfANoteIsNeverRemoved() = runBlocking {
        val a = phone(); a.note("k", "words"); a.file("p", "k", AttachmentKind.PHOTO, ByteArray(10)); a.note("w", ""); a.file("q", "w", AttachmentKind.PHOTO, ByteArray(11))
        val old = a.backup()
        a.clock.advance(); a.repo.attachments.remove("p")
        a.restore(old)
        assertNull(a.db.attachments().get("p"))
        val b = phone(); b.restore(old)
        a.repo.attachments.remove("q")
        val name = b.db.attachments().get("p")!!.fileName
        b.restore(a.backup())
        assertNull(b.db.attachments().get("p"))
        assertFalse(name in b.store.list())
        assertNotNull("the note is only this picture", b.db.attachments().get("q"))
        assertTrue(b.repo.consistency.run().isEmpty())
    }

    @Test fun aFewNotesMadeBeforeRestoringShareTheirNamesWithTheOldOnes() = runBlocking {
        val a = phone(); a.fill()
        val b = phone(); b.note("new", "pool again"); b.extraction("x-new", "new")
        b.db.subjects().insert(SubjectEntity("other", SubjectType.ITEM, "pool", "pool", createdAt = 1, updatedAt = 1))
        b.db.metrics().insert(MetricEntity("om", "other", "ph", "pH", createdAt = 1, updatedAt = 1))
        b.record("rn", "new", RecordKind.READING, subject = "other")
        b.db.readings().insert(ReadingEntity("rdn", "rn", "other", "om", "7.4", 7.4, null, 9, 1, 1))
        val r = b.restore(a.backup())
        assertFalse(r.firstNotes)
        assertEquals("other", b.db.records().get("r2")!!.subjectId)
        assertEquals(3, b.repo.readings.all("om", includeSensitive = false).size)
        assertEquals(1, b.db.subjects().all().count { it.normName == "pool" })
        assertNotNull(b.db.captures().get("new"))
        assertTrue(b.repo.consistency.run().isEmpty())
    }

    @Test fun aLinkToARecordThatStaysDeletedSkipsIt() = runBlocking {
        val a = phone()
        for ((c, before) in listOf("k1" to null, "k2" to "r-k1", "k3" to "r-k2")) { a.note(c, c); a.extraction("x-$c", c); a.record("r-$c", c, supersedes = before) }
        val all = a.backup()
        val b = phone(); b.db.tombstones().insert(TombstoneEntity("tt", "capture", "k2", 1))
        b.restore(all)
        assertEquals("r-k1", b.db.records().get("r-k3")!!.supersedesRecordId)
    }

    // ------------------------------------------------------------------ kinds, acts and things (card 51)

    private suspend fun Phone.name(id: String, name: String, type: SubjectType = SubjectType.THING, kinds: String = "[]", by: KindsBy? = null, at: Long = 1) =
        db.subjects().insert(SubjectEntity(id, type, name, name.lowercase(), createdAt = at, updatedAt = at, kinds = kinds, kindsBy = by))

    private suspend fun Phone.thingsOf(record: String) = db.recordThings().forRecord(record).map { it.subjectId }

    /** One filed purchase, "[id]-r", of [things], made ready for [place]. */
    private suspend fun Phone.purchase(id: String, place: String, vararg things: String) {
        note(id, "note $id"); extraction("x-$id", id)
        repo.records.replaceRecordsFor(id, ExtractionEntity("x2-$id", id, clock.now(), "model", 2, "h", "{}", ExtractionStatus.CURRENT), listOf(RecordBundle(
            RecordEntity("$id-r", id, "", 0, RecordKind.EVENT, "t", "q", placeSubjectId = place, createdAt = 1, updatedAt = 1, act = Act.BOUGHT, day = 20_811, placeFrom = PlaceFrom.EARLIER_NOTE, saidNow = true),
            things = things.toList(),
        )))
    }

    @Test fun kindsActsDaysThingsAndTheTimeOfAPositionTravel() = runBlocking {
        val a = phone()
        a.name("p", "Costco", SubjectType.PLACE, "[\"GROCERY_STORE\"]", KindsBy.OWNER); a.name("x", "coffee"); a.name("y", "syrup")
        a.purchase("k", "p", "y", "x")
        a.db.captures().update(a.db.captures().get("k")!!.copy(lat = 1.5, lon = 2.5, accuracyM = 9.0, locAt = 1_799_999_999_000))
        val bytes = a.backup()
        val b = phone()
        assertEquals(0, b.restore(bytes).problems)
        assertEquals(a.snapshots.read(), b.snapshots.read())
        assertEquals(a.db.records().get("k-r"), b.db.records().get("k-r"))
        assertEquals(20_811L, b.db.records().get("k-r")!!.day); assertEquals(true, b.db.records().get("k-r")!!.saidNow)
        assertEquals(listOf("y", "x"), b.thingsOf("k-r"))
        b.restore(bytes)
        assertEquals("a second time changes nothing", a.snapshots.read(), b.snapshots.read())
    }

    @Test fun aRecordsThingsComeFromTheSideWhoseRecordIsNewer() = runBlocking {
        val a = phone(); for (n in listOf("p", "x", "y", "z")) a.name(n, "name $n")
        a.purchase("k", "p", "x", "y", "z")
        val old = a.backup()
        // The item's things are put right on this phone, and its record stamped, as RecordThingEntity asks.
        suspend fun Phone.correct(vararg things: String) {
            clock.advance()
            db.recordThings().deleteForRecords(listOf("k-r"))
            things.forEachIndexed { i, s -> db.recordThings().insert(RecordThingEntity("k-r", i, s)) }
            db.records().update(db.records().get("k-r")!!.copy(updatedAt = clock.now()))
        }
        a.correct("z")
        val later = a.backup()
        a.restore(old)
        assertEquals("an old backup brings back nothing", listOf("z"), a.thingsOf("k-r"))
        val b = phone(); b.restore(old); b.restore(later)
        assertEquals("rows are changed and removed", listOf("z"), b.thingsOf("k-r"))
        a.correct("y", "x")
        b.restore(a.backup())
        assertEquals("and added", listOf("y", "x"), b.thingsOf("k-r"))
        assertEquals(emptyList<Violation>(), b.repo.consistency.run())
    }

    @Test fun aNoteFiledAgainSinceTheBackupLeavesNoOldThingRows() = runBlocking {
        val a = phone(); for (n in listOf("p", "x", "y")) a.name(n, "name $n")
        a.purchase("k", "p", "x")
        val old = a.backup()
        a.clock.advance()
        a.repo.records.replaceRecordsFor("k", ExtractionEntity("x3", "k", a.clock.now(), "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(RecordBundle(RecordEntity("k-new", "k", "", 0, RecordKind.EVENT, "t", "q", createdAt = 1, updatedAt = 1), things = listOf("y"))))
        val before = a.snapshots.read()
        a.restore(old)
        assertEquals(before, a.snapshots.read())
        val b = phone(); b.restore(old); b.restore(a.backup())
        assertEquals(listOf(listOf("k-new", 0L, "y")), b.snapshots.read().getValue("record_thing").map { it.values.toList() })
        assertEquals(emptyList<Violation>(), b.repo.consistency.run())
    }

    @Test fun aThingOfANoteDeletedHereDoesNotComeBackWithItsName() = runBlocking {
        val a = phone(); a.name("p", "shop"); a.name("x", "secretthing"); a.purchase("k", "p", "x"); a.note("other", "stays")
        val old = a.backup()
        a.clock.advance(); a.repo.captures.purge("k")
        assertEquals(emptyList<SubjectEntity>(), a.db.subjects().all())
        a.restore(old)
        assertFalse(json(a.snapshot()).contains("secretthing"))
        assertEquals(emptyList<Row>(), a.snapshots.read().getValue("record_thing"))
        // A note this phone still has goes to the bin and keeps its things there.
        val b = phone(); b.restore(old); b.restore(a.backup())
        assertNotNull(b.db.captures().get("k")!!.deletedAt)
        assertEquals(listOf("x"), b.thingsOf("k-r"))
    }

    @Test fun theSameNameUnderTwoIdsIsOneAndTheOwnersKindsWin() = runBlocking {
        val a = phone()
        a.name("a1", "coffee", kinds = "[\"DRINK\"]", by = KindsBy.OWNER); a.name("a2", "syrup", kinds = "[\"FOOD\"]", by = KindsBy.MODEL)
        a.name("a3", "ladder", kinds = "[\"TOOL\"]", by = KindsBy.MODEL); a.name("a4", "Costco", kinds = "[\"STORE\"]", by = KindsBy.MODEL)
        a.purchase("k", "a4", "a1", "a2", "a3")
        val b = phone()
        b.name("b1", "coffee", kinds = "[\"FOOD\"]", by = KindsBy.MODEL); b.name("b2", "syrup"); b.name("b3", "ladder", by = KindsBy.OWNER)
        b.name("b4", "Costco", kinds = "[\"GENERAL_STORE\"]", by = KindsBy.MODEL)
        b.restore(a.backup())
        assertEquals(listOf("b1", "b2", "b3"), b.thingsOf("k-r"))
        assertEquals("b4", b.db.records().get("k-r")!!.placeSubjectId)
        val names = b.db.subjects().all().associateBy { it.id }
        assertEquals(setOf("b1", "b2", "b3", "b4"), names.keys)
        assertEquals("[\"DRINK\"]" to KindsBy.OWNER, names.getValue("b1").let { it.kinds to it.kindsBy })
        assertEquals("[\"FOOD\"]" to KindsBy.MODEL, names.getValue("b2").let { it.kinds to it.kindsBy })
        assertEquals("he said none, and that stands", "[]" to KindsBy.OWNER, names.getValue("b3").let { it.kinds to it.kindsBy })
        assertEquals("[\"GENERAL_STORE\"]" to KindsBy.MODEL, names.getValue("b4").let { it.kinds to it.kindsBy })
    }

    @Test fun aJoinOfTwoNamesSurvivesBackupAndRestore() = runBlocking {
        val a = phone()
        a.name("g8", "garden eight", SubjectType.PLACE); a.name("gg", "Garden Gate", SubjectType.PLACE); a.name("cg", "Cosco", SubjectType.PLACE); a.name("cc", "Costco", SubjectType.PLACE)
        a.name("x", "coffee")
        a.purchase("k", "g8", "x"); a.purchase("m", "gg", "x"); a.purchase("o", "cg", "x"); a.purchase("p", "cc", "x")
        val names = NamesRepository(a.db, a.clock)
        assertTrue(names.join("g8", "gg"))
        assertTrue(names.different("cg", "cc"))
        // The other phone has the kept name already, under another id.
        val b = phone()
        b.name("other-gg", "Garden Gate", SubjectType.PLACE); b.name("other-cc", "Costco", SubjectType.PLACE)
        b.purchase("n", "other-gg"); b.purchase("q", "other-cc")
        b.restore(a.backup())
        assertEquals("other-gg", b.db.subjects().all().first { it.id == "g8" }.mergedIntoId)
        val book = NamesRepository(b.db, b.clock).book()
        assertEquals(listOf("garden eight"), book.entry("other-gg")!!.also.map { it.name })
        assertTrue("he said they differ", book.pairs.isEmpty())
        assertTrue(NamesRepository(b.db, b.clock).separate("g8"))
        assertNull(b.db.subjects().all().first { it.id == "g8" }.mergedIntoId)
    }

    @Test fun theOwnersKindsWinForTheSameNameWhicheverRowIsNewer() = runBlocking {
        val drink = "[\"DRINK\"]"; val food = "[\"FOOD\"]"; val tool = "[\"TOOL\"]"
        val a = phone(); val b = phone()
        // id: the backup's kinds and time, then the phone's.
        suspend fun both(id: String, theirs: Triple<String, KindsBy?, Long>, ours: Triple<String, KindsBy?, Long>) {
            a.name(id, "name $id", kinds = theirs.first, by = theirs.second, at = theirs.third)
            b.name(id, "name $id", kinds = ours.first, by = ours.second, at = ours.third)
        }
        both("ownerThere", Triple(drink, KindsBy.OWNER, 5), Triple(food, KindsBy.MODEL, 9))
        both("ownerHere", Triple(food, KindsBy.MODEL, 9), Triple(drink, KindsBy.OWNER, 5))
        both("ownerHereSaidNone", Triple(food, KindsBy.MODEL, 9), Triple("[]", KindsBy.OWNER, 5))
        both("modelThere", Triple(tool, KindsBy.MODEL, 5), Triple("[]", null, 9))
        both("modelHere", Triple("[]", null, 9), Triple(tool, KindsBy.MODEL, 5))
        both("ownerOnBoth", Triple(food, KindsBy.OWNER, 9), Triple(drink, KindsBy.OWNER, 5))
        both("modelOnBoth", Triple(food, KindsBy.MODEL, 5), Triple(drink, KindsBy.MODEL, 9))
        // The rest of the row is still the newer one's.
        a.db.openHelper.writableDatabase.execSQL("UPDATE subject SET aliases = '[\"other\"]' WHERE id = 'ownerHere'")
        val bytes = a.backup()
        b.restore(bytes)
        val names = b.db.subjects().all().associateBy { it.id }
        val got = names.mapValues { (_, n) -> n.kinds to n.kindsBy }
        assertEquals(mapOf(
            "ownerThere" to (drink to KindsBy.OWNER), "ownerHere" to (drink to KindsBy.OWNER), "ownerHereSaidNone" to ("[]" to KindsBy.OWNER),
            "modelThere" to (tool to KindsBy.MODEL), "modelHere" to (tool to KindsBy.MODEL),
            "ownerOnBoth" to (food to KindsBy.OWNER), "modelOnBoth" to (drink to KindsBy.MODEL),
        ), got)
        assertEquals("[\"other\"]", names.getValue("ownerHere").aliases)
        assertEquals("a joined row is stamped", b.clock.now(), names.getValue("ownerHere").updatedAt)
        assertEquals("an untouched one is not", 9L, names.getValue("modelOnBoth").updatedAt)
        val once = b.snapshots.read()
        b.clock.advance(); b.restore(bytes)
        assertEquals("a second time changes nothing", once, b.snapshots.read())
    }

    @Test fun aThingWhoseNameIsNotInTheBackupIsLeftOut() = runBlocking {
        val a = phone(); a.name("p", "shop"); a.name("x", "coffee"); a.purchase("k", "p", "x", "nobody")
        val b = phone()
        assertEquals(0, b.restore(a.backup()).problems)
        assertEquals(listOf("x"), b.thingsOf("k-r"))
    }

    @Test fun badThingRowsAndUnknownActsAreRefusedAndALooseThingIsLeftOut() = runBlocking {
        val a = phone(); a.name("p", "shop"); a.name("x", "coffee"); a.purchase("k", "p", "x")
        val good = json(a.snapshot())
        val row = "{\"record_id\":\"k-r\",\"seq\":0,\"subject_id\":\"x\"}"
        fun changed(from: String, to: String) = good.replace(from, to).also { assertNotEquals(good, it) }
        val bad = mapOf(
            "the same place in the list twice" to changed(row, "$row,$row"), "no seq" to changed(row, row.replace("\"seq\":0,", "")),
            "text for seq" to changed(row, row.replace(":0", ":\"0\"")), "no name" to changed(row, row.replace(",\"subject_id\":\"x\"", "")),
            "unknown act" to changed("\"BOUGHT\"", "\"STOLE\""), "unknown origin" to changed("\"EARLIER_NOTE\"", "\"GUESS\""),
        )
        for ((name, text) in bad) try { a.reader().read(text.reader()); fail(name) } catch (e: app.stash.backup.BackupFailure) { assertEquals(name, Why.BAD_CONTENT, e.why) }
        val loose = a.reader().read(changed(row, "$row,{\"record_id\":\"nowhere\",\"seq\":0,\"subject_id\":\"x\"}").reader())
        val b = phone()
        assertEquals(0, b.restore(b.backup(loose)).problems)
        assertEquals(1, b.snapshots.read().getValue("record_thing").size)
    }

    // ------------------------------------------------------------------ strict reading

    @Test fun aBackupFromBeforeATableOrColumnExistedIsRead() = runBlocking {
        val p = phone()
        val s = p.reader().read("""{"format":1,"schema":2,"app":null,"created_at":5,"tables":{"capture":[{"id":"k","created_at":1,"updated_at":1,"raw_text":"w","text":"w","source":"VOICE","sensitive":0,"extract_state":"DONE","extract_attempts":0,"photo_hint":"NONE"}]}}""".reader())
        p.restore(p.backup(s))
        assertEquals("w", p.db.captures().get("k")!!.text)
        assertEquals(0, p.db.captures().get("k")!!.transcribeAttempts)
    }

    @Test fun badJsonIsRefusedWithoutAWordOfItInTheMessage() = runBlocking {
        val a = phone(); a.note("k", "SECRETWORD")
        val good = json(a.snapshot())
        val reader = a.reader()
        assertEquals(1, reader.read(good.reader()).rows("capture").size)
        fun changed(from: String, to: String) = good.replaceFirst(from, to).also { assertNotEquals(from, good, it) }
        val capture = "{\"id\":\"k\""
        val bad = mapOf(
            "cut off" to good.dropLast(20), "empty" to "", "a list" to "[]", "deeply nested" to "[".repeat(100_000), "more after the end" to "$good{}",
            "unknown table" to changed("\"capture\":", "\"room_master_table\":"), "unknown column" to changed(capture, "$capture,\"x\\\"); DROP TABLE capture;--\":1"),
            "unknown enum" to changed("\"VOICE\"", "\"SHOUTED\""), "text for a number" to changed("\"sensitive\":0", "\"sensitive\":\"0\""),
            "fraction for a whole" to changed("\"sensitive\":0", "\"sensitive\":0.5"), "too big a number" to changed("\"sensitive\":0", "\"sensitive\":99999999999999999999"),
            "infinite" to changed("\"lat\":null", "\"lat\":1e999"), "null where one must be" to changed("\"text\":\"SECRETWORD\"", "\"text\":null"),
            "an object for a value" to changed("\"lat\":null", "\"lat\":{}"), "missing id" to changed("\"id\":\"k\",", ""),
            "the same row twice" to changed("\n{", "\n{\"id\":\"k\",\"created_at\":1,\"updated_at\":1,\"raw_text\":\"\",\"text\":\"\",\"source\":\"VOICE\",\"sensitive\":0,\"extract_state\":\"DONE\",\"extract_attempts\":0,\"photo_hint\":\"NONE\"},{"),
            "a row no phone could read back" to changed("SECRETWORD", "\u00e9".repeat(1_000_001)),
            "a bad setting" to changed("\"settings\":{", "\"settings\":{\"x\":[]"), "no format" to changed("\"format\":1,", ""), "format 0" to changed("\"format\":1", "\"format\":0"),
        )
        for ((name, text) in bad) try {
            reader.read(text.reader())
            fail(name)
        } catch (e: app.stash.backup.BackupFailure) {
            assertEquals(name, Why.BAD_CONTENT, e.why)
            assertEquals("BAD_CONTENT", e.message)
        }
        failsWith(Why.NEWER_VERSION) { reader.read(changed("\"format\":1", "\"format\":2").reader()) }
        failsWith(Why.NEWER_VERSION) { reader.read(changed("\"schema\":", "\"schema\":9").reader()) }
    }

    // ------------------------------------------------------------------ backups of older versions

    /**
     * `resources/backup/v5.stashbak` is a real encrypted backup written by the version-5 app from [Phone.fill] (invented
     * words, test key 1..32). **Never make it again**: it stands for the owner's old files. A new database version adds
     * its step to [SnapshotUpgrades] and, if it changes what a row looks like, changes the expectations here, not the file.
     */
    @Test fun aBackupMadeByVersion5RestoresOnThisVersion() = runBlocking {
        val bytes = javaClass.getResourceAsStream("/backup/v5.stashbak")!!.readBytes()
        val p = phone()
        val restorer = Restorer(p.db, p.store, p.clock)
        val checked = restorer.check({ bytes.inputStream() }, ByteArray(32) { (it + 1).toByte() })
        val r = restorer.restore({ bytes.inputStream() }, checked)
        assertEquals(3, r.counts.notesAdded); assertEquals(0, r.missingFiles); assertEquals(0, r.problems)
        assertEquals(mapOf("always_private_words" to "zebra\nyak", "life_undated" to 3L, "seeded" to true), checked.read.snapshot.settings)
        assertEquals(
            mapOf(
                "capture" to 4, "extraction" to 4, "record" to 3, "task" to 1, "whereabouts" to 1, "reading" to 2, "metric" to 1, "subject" to 3,
                "place_location" to 1, "revision" to 1, "tombstone" to 1, "vocab_word" to 1, "correction" to 1, "attachment" to 3, "transcription" to 1,
            ),
            p.snapshots.read().mapValues { it.value.size }.filterKeys { it in V5_TABLES },
        )
        // Through Room, so that every value is one the app can read.
        val c1 = p.db.captures().get("c1")!!
        assertTrue(c1.text.startsWith("Moved the \"blue\" kettle\nto the attic \u2028 \ud83d\ude00 ") && c1.text.endsWith(" \\"))
        assertEquals(-0.1234567890123, c1.lon!!, 0.0)
        assertTrue(c1.sensitive)
        assertEquals(TranscribeState.PENDING, p.db.captures().get("c3")!!.transcribeState)
        assertNotNull(p.db.captures().get("c4")!!.deletedAt)
        assertEquals(setOf(ExtractionStatus.CURRENT, ExtractionStatus.REPLACED), p.db.extractions().forCapture("c1").map { it.status }.toSet())
        assertTrue(p.db.records().get("r1")!!.pinned)
        assertEquals("attic", p.db.whereabouts().get("r1")!!.whereText)
        assertEquals("2027-02-01", p.db.tasks().get("r4")!!.dueFrom)
        assertEquals(listOf(7.2, 7.0), p.db.readings().forRecord("r2").map { it.valueNum })
        assertEquals(1, p.db.metrics().all().size); assertEquals(3, p.db.subjects().all().size)
        assertEquals(listOf("Zorble"), p.db.vocab().all()); assertEquals("Zorble", p.db.corrections().all().single().meant)
        assertEquals(RevisionKind.PINNED, p.db.revisions().forCapture("c1").single().what)
        assertEquals("gone-long-ago", p.db.tombstones().all().single().rowId)
        assertEquals("moved it", p.db.transcriptions().get("w1")!!.text)
        assertEquals("PRINTED WORDS", p.db.attachments().get("a2")!!.ocrText)
        assertArrayEquals(ByteArray(300_000) { (it * 31 % 251).toByte() }, p.repo.attachments.openBytes("a2").readBytes())
        assertArrayEquals(ByteArray(9000) { (it * 7).toByte() }, p.repo.attachments.openRecording("a1").readBytes())
        assertArrayEquals(ByteArray(500) { it.toByte() }, p.repo.attachments.openRecording("a3").readBytes())
        assertEquals(emptyList<Violation>(), p.repo.consistency.run())
        // Card 45: version 6's columns at their defaults.
        assertEquals(6, p.snapshots.schemaVersion)
        val read = p.snapshots.read()
        for (r in read.getValue("record")) assertEquals(listOf(null, "[]", null, null, null), LINK_COLUMNS.map { r.getValue(it) })
        for (t in read.getValue("task")) { assertEquals(0L, t.getValue("remind")); assertNull(t.getValue("remind_at")) }
        // Card 51's.
        for (r in read.getValue("record")) assertEquals(listOf(null, null, null, null), listOf("act", "day", "place_from", "said_now").map { r.getValue(it) })
        for (r in read.getValue("subject")) assertEquals(listOf("[]", null), listOf("kinds", "kinds_by").map { r.getValue(it) })
        for (r in read.getValue("capture")) assertNull(r.getValue("loc_at"))
        assertEquals(emptyList<Row>(), read.getValue("record_thing"))
    }

    @Test fun aVersion5BackupRestoredOverNotesThatHaveThingsKeepsThem() = runBlocking {
        val bytes = javaClass.getResourceAsStream("/backup/v5.stashbak")!!.readBytes()
        suspend fun Phone.restoreV5(): RestoreResult {
            val r = Restorer(db, store, clock)
            return r.restore({ bytes.inputStream() }, r.check({ bytes.inputStream() }, ByteArray(32) { (it + 1).toByte() }))
        }
        fun List<Row>.things() = map { it.values.toList() }
        // This phone's own note names "pool" under another id than the backup's.
        val p = phone(FakeClock(1_900_000_000_000))
        p.name("shop", "Costco", SubjectType.PLACE); p.name("mine", "pool"); p.name("salt", "salt")
        p.purchase("own", "shop", "mine", "salt")
        assertEquals(0, p.restoreV5().problems)
        assertEquals(listOf("mine", "salt"), p.thingsOf("own-r"))
        assertEquals("the backup's note is about this phone's name", "mine", p.db.records().get("r2")!!.subjectId)
        assertEquals(2, p.snapshots.read().getValue("record_thing").size)
        // A note of the backup, filed again here with things: the old backup takes none of them away.
        p.clock.advance()
        p.repo.records.replaceRecordsFor("c2", ExtractionEntity("x6", "c2", p.clock.now(), "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(RecordBundle(RecordEntity("c2-new", "c2", "", 0, RecordKind.EVENT, "t", "q", createdAt = 1, updatedAt = 1), things = listOf("salt", "s1"))))
        val before = p.snapshots.read()
        assertEquals(0, p.restoreV5().problems)
        assertEquals(before, p.snapshots.read())
        assertEquals(listOf(listOf("c2-new", 0L, "salt"), listOf("c2-new", 1L, "s1"), listOf("own-r", 0L, "mine"), listOf("own-r", 1L, "salt")),
            p.snapshots.read().getValue("record_thing").things().sortedBy { "${it[0]}${it[1]}" })
    }

    @Test fun version6sColumnsTravelAndAVersion5AppRefusesTheFileAsNewer() = runBlocking {
        val a = phone(); a.fill()
        a.record("r5", "c2", RecordKind.MUSING)
        a.db.records().update(a.db.records().get("r5")!!.copy(topic = "home", otherWords = "[\"leash\"]", linkKind = LinkKind.ADDS_TO, linkRecordId = "r2", linkState = LinkState.KEPT))
        a.db.tasks().update(a.db.tasks().get("r4")!!.copy(remind = true, remindAt = 1_900_000_000_000))
        val b = phone()
        assertEquals(0, b.restore(a.backup()).problems)
        assertEquals(a.db.records().get("r5"), b.db.records().get("r5"))
        assertEquals(a.db.tasks().get("r4"), b.db.tasks().get("r4"))
        assertEquals(setOf("r5"), b.repo.index.search("leash").map { it.docId }.toSet())
        val text = json(a.snapshot())
        val row = org.json.JSONObject(text).getJSONObject("tables").getJSONArray("record").let { l -> (0 until l.length()).map { l.getJSONObject(it) } }.single { it.getString("id") == "r5" }
        assertEquals("home", row.getString("topic")); assertEquals("[\"leash\"]", row.getString("other_words"))
        val v5Columns = (a.snapshots.columns() - "record_thing").mapValues { (_, cols) -> cols.filter { it.name !in V6_COLUMNS } }
        failsWith(Why.NEWER_VERSION) { SnapshotReader(v5Columns, 5, SnapshotUpgrades.STEPS - 5).read(text.reader()) }
        failsWith(Why.BAD_CONTENT) { a.reader().read(text.replace("\"ADDS_TO\"", "\"REPLACES\"").reader()) }
    }

    @Test fun appliedAndUndoneChangesComeBackAsTheyWere() = runBlocking {
        val a = phone(); a.fill()
        a.record("r5", "c2", RecordKind.EVENT); a.record("r6", "c2", RecordKind.EVENT)
        for (id in listOf("r5", "r6")) a.db.records().update(a.db.records().get(id)!!.copy(linkKind = LinkKind.CORRECTS, linkRecordId = "r2"))
        a.repo.changes.apply("r5"); a.repo.changes.apply("r6"); assertTrue(a.repo.changes.undo("r6"))
        val b = phone()
        assertEquals(0, b.restore(a.backup()).problems)
        for (id in listOf("r2", "r5", "r6")) assertEquals(a.db.records().get(id), b.db.records().get(id))
        assertEquals(LinkState.APPLIED, b.db.records().get("r5")!!.linkState); assertEquals("r2", b.db.records().get("r5")!!.supersedesRecordId)
        assertEquals(LinkState.UNDONE, b.db.records().get("r6")!!.linkState); assertNull(b.db.records().get("r6")!!.supersedesRecordId)
        assertEquals(a.db.revisions().forCapture("c2"), b.db.revisions().forCapture("c2"))
    }

    @Test fun everyOlderVersionHasAnUpgradeStep() =
        assertEquals("a new database version needs a step in SnapshotUpgrades", (SnapshotUpgrades.FIRST until phone().snapshots.schemaVersion).toSet(), SnapshotUpgrades.STEPS.keys)

    @Test fun aLaterVersionThatRenamedDroppedAndChangedThingsStillReadsAnOldBackup() = runBlocking {
        val a = phone(); a.fill()
        val old = json(a.snapshot())
        val now = a.snapshots.schemaVersion
        // A pretend next version: `capture.text` became `body`, a needed column came, `correction` went, a kind has another name.
        val columns = (a.snapshots.columns() - "correction").mapValues { (t, cols) ->
            if (t != "capture") cols
            else cols.map { if (it.name == "text") it.copy(name = "body") else it } + ColumnSpec("length", "INTEGER", notNull = true, hasDefault = false, default = null)
        }
        val step: (Map<String, List<Row>>) -> Map<String, List<Row>> = { t ->
            t - "correction" + ("capture" to t.getValue("capture").map { it - "text" + ("body" to it["text"]) + ("length" to (it["text"] as String).length.toLong()) }) +
                ("record" to t.getValue("record").map { if (it["kind"] == "READING") it + ("kind" to "IDEA") else it })
        }
        val s = SnapshotReader(columns, now + 1, SnapshotUpgrades.STEPS + (now to step)).read(old.reader())
        assertEquals(now + 1, s.schema)
        assertEquals("Pool test pH 7.2", s.rows("capture").first { it["id"] == "c2" }["body"])
        assertEquals(16L, s.rows("capture").first { it["id"] == "c2" }["length"])
        assertFalse(s.rows("capture").any { "text" in it })
        assertFalse("correction" in s.tables)
        assertFalse(s.rows("record").any { it["kind"] == "READING" })
        // Without the step, or with one that leaves a value the app can't hold, the file is refused.
        failsWith(Why.BAD_CONTENT) { SnapshotReader(columns, now + 1, SnapshotUpgrades.STEPS).read(old.reader()) }
        failsWith(Why.BAD_CONTENT) { SnapshotReader(columns, now + 1, SnapshotUpgrades.STEPS + (now to { t: Map<String, List<Row>> -> t })).read(old.reader()) }
        failsWith(Why.BAD_CONTENT) { SnapshotReader(columns, now + 1, SnapshotUpgrades.STEPS + (now to { _: Map<String, List<Row>> -> error("a fault in a step") })).read(old.reader()) }
    }

    private companion object {
        val LINK_COLUMNS = listOf("topic", "other_words", "link_kind", "link_record_id", "link_state")
        val V6_COLUMNS = LINK_COLUMNS + listOf("remind", "remind_at", "act", "day", "place_from", "said_now", "kinds", "kinds_by", "loc_at")
        val V5_TABLES = setOf(
            "capture", "extraction", "record", "task", "whereabouts", "reading", "metric", "subject", "place_location", "revision", "tombstone",
            "vocab_word", "correction", "attachment", "transcription",
        )
    }

    // ------------------------------------------------------------------ the container

    private fun check(p: Phone, bytes: ByteArray, k: ByteArray = key) { Restorer(p.db, p.store, p.clock).check({ bytes.inputStream() }, k) }

    @Test fun oneFlippedByteAnywhereOrAMissingEndIsNoticed() = runBlocking {
        val a = phone(); a.fill()
        // Big enough for more than one 1 MB segment, so that a cut exactly between segments is tried too.
        a.note("big", "big"); a.file("ab", "big", AttachmentKind.PHOTO, java.util.Random(1).let { r -> ByteArray(2_500_000).also(r::nextBytes) })
        val good = a.backup()
        check(a, good)
        val places = listOf(20, 60, 1000, (1 shl 20) + 5, good.size / 2, good.size - 1)
        for (at in places) failsWith(Why.DAMAGED) { check(a, good.clone().also { it[at] = (it[at] + 1).toByte() }) }
        for (n in listOf(BackupContainer.HEADER_BYTES, 40, 1000, 1 shl 20, (1 shl 20) + BackupContainer.HEADER_BYTES, 2 shl 20, good.size - 1)) failsWith(Why.DAMAGED) { check(a, good.copyOf(n)) }
        failsWith(Why.DAMAGED) { check(a, good + 0) }
        failsWith(Why.WRONG_CODE) { check(a, good, RecoveryCode.newKey()) }
        failsWith(Why.NEWER_VERSION) { check(a, good.clone().also { it[8] = 2 }) }
        for (other in listOf(ByteArray(0), "PK\u0003\u0004 some zip".toByteArray(), ByteArray(5000) { 7 }, "STASH".toByteArray())) failsWith(Why.NOT_A_BACKUP) { check(a, other) }
        assertFalse(String(good, Charsets.ISO_8859_1).contains("stash.json"))
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(BackupContainer.encrypting(out, key)).use { z -> for ((n, b) in entries) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    @Test fun oddEntriesAreRefusedAndNothingIsWritten() = runBlocking {
        val a = phone(); a.note("k", "w")
        val good = json(a.snapshot()).toByteArray()
        val before = a.dir.walk().toSet()
        check(a, zipOf("stash.json" to good))
        for (name in listOf("att/../../databases/stash.db", "../x", "/etc/hosts", "att/a/b", "att/", "att/..", "other.txt", "att\\x", "att/not-in-the-list")) {
            try { check(a, zipOf(name to ByteArray(3), "stash.json" to good)); fail(name) } catch (e: app.stash.backup.BackupFailure) {
                assertTrue(name, e.why == Why.BAD_CONTENT || e.why == Why.DAMAGED)
            }
        }
        failsWith(Why.BAD_CONTENT) { check(a, zipOf("att/x" to ByteArray(3))) }
        failsWith(Why.BAD_CONTENT) { check(a, zipOf("stash.json" to good, "att/x" to ByteArray(3))) }
        failsWith(Why.BAD_CONTENT) { check(a, zipOf("stash.json" to "{}".toByteArray())) }
        assertEquals(before, a.dir.walk().toSet())
    }

    @Test fun aLostConnectionIsNotCalledDamage() = runBlocking {
        val a = phone(); a.fill()
        val good = a.backup()
        val cut = { object : java.io.FilterInputStream(ByteArrayInputStream(good)) {
            var n = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int { if (n > 3_000) throw java.io.IOException("lost"); return super.read(b, off, len).also { n += it } }
        } }
        failsWith(Why.CANNOT_READ) { Restorer(a.db, a.store, a.clock).check(cut, key) }
    }

    // ------------------------------------------------------------------ a restore that stops half way

    @Test fun aRestoreThatStopsChangesNothing() = runBlocking {
        val a = phone(); a.fill()
        val good = a.backup()
        val b = phone(); b.note("mine", "already here"); b.repo.index.rebuild()
        val rows = b.snapshots.read()
        val r = Restorer(b.db, b.store, b.clock)
        val ok = r.check({ good.inputStream() }, key)

        failsWith(Why.DAMAGED) { r.restore({ good.copyOf(good.size - 5).inputStream() }, ok) }
        val another = a.also { it.clock.advance() }.backup()
        failsWith(Why.FILE_CHANGED) { r.restore({ another.inputStream() }, ok) }
        failsWith(Why.NO_SPACE) { r.restore({ good.inputStream() }, ok, freeBytes = 1000) }
        // The disk fills while files are written.
        val full = object : app.stash.security.AttachmentStore(b.dir) {
            var n = 0
            override fun write(fileName: String, key: ByteArray, attachmentId: String, plain: java.io.InputStream): Written {
                if (++n == 2) throw java.io.IOException("disk full")
                return super.write(fileName, key, attachmentId, plain)
            }
        }
        failsWith(Why.SAVE_FAILED) { Restorer(b.db, full, b.clock).restore({ good.inputStream() }, ok) }
        // The database refuses a late write: everything before it in the transaction is undone.
        b.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER no BEFORE INSERT ON transcription BEGIN SELECT RAISE(ABORT, 'no'); END")
        failsWith(Why.SAVE_FAILED) { r.restore({ good.inputStream() }, ok) }
        b.db.openHelper.writableDatabase.execSQL("DROP TRIGGER no")

        assertEquals(rows, b.snapshots.read())
        assertEquals("no file is left behind", emptySet<String>(), b.store.list() + b.store.temps())
        assertEquals(listOf("mine"), b.repo.index.search("already").map { it.docId })
        r.restore({ good.inputStream() }, ok)
        assertEquals(5, b.db.captures().refs().size)
    }

    @Test fun theOpenNotesListShowsTheRestoredNotes() = runBlocking {
        val a = phone(); a.fill()
        val file = a.backup()
        val b = phone()
        val seen = kotlinx.coroutines.channels.Channel<Int>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { b.repo.observeCaptures().collect { seen.send(it.size) } }
        kotlinx.coroutines.withTimeout(10_000) {
            assertEquals(0, seen.receive())
            b.restore(file)
            while (seen.receive() != 3) Unit
        }
        job.cancel()
    }

    // ------------------------------------------------------------------ the recovery code

    @Test fun theCodeIsForgivingAboutLooksAndStrictAboutMistakes() {
        repeat(50) {
            val k = RecoveryCode.newKey()
            val code = RecoveryCode.encode(k)
            assertEquals(14, RecoveryCode.groups(code).size)
            assertTrue(RecoveryCode.groups(code).all { it.length == 4 })
            assertArrayEquals(k, RecoveryCode.decode(code))
            assertArrayEquals(k, RecoveryCode.decode("  " + code.lowercase().replace(' ', '-').replace('0', 'o').replace('1', 'l') + "\n"))
            val i = code.indexOfFirst { it != ' ' && it != 'A' }
            failsWith(Why.CODE_TYPO) { RecoveryCode.decode(code.replaceRange(i, i + 1, "A")) }
        }
        val code = RecoveryCode.encode(ByteArray(32))
        failsWith(Why.CODE_LENGTH) { RecoveryCode.decode(code.dropLast(1)) }
        failsWith(Why.CODE_LENGTH) { RecoveryCode.decode("") }
        failsWith(Why.CODE_LENGTH) { RecoveryCode.decode(code + "A") }
        failsWith(Why.CODE_CHARACTER) { RecoveryCode.decode("U" + code.drop(1)) }
        failsWith(Why.CODE_CHARACTER) { RecoveryCode.decode(code.dropLast(1) + "\u00e9") }
    }

    @Test fun nothingInTheBackupCodeUsesTheSystemLog() {
        val files = listOf("backup", "ui/backup").flatMap { File("src/main/java/app/stash/$it").walk().filter { f -> f.extension == "kt" } }
        assertTrue(files.size >= 9)
        for (f in files) assertFalse(f.name, Regex("println|Log\\.|printStackTrace").containsMatchIn(f.readText()))
    }
}
