package app.stash

import app.stash.data.*
import app.stash.domain.NameKind
import app.stash.domain.RecordKind
import app.stash.domain.SubjectResolver
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Card 53c: the names, their kinds, "Same as", and look-alikes. Invented words. */
@RunWith(RobolectricTestRunner::class)
class NamesRepositoryTest {
    private val clock = FakeClock(1_800_000_000_000)
    private val db = TestSupport.memoryDb()
    private val repo = TestSupport.repo(db, clock)
    private val names = NamesRepository(db, clock)
    private var n = 0

    @After fun close() = db.close()

    private suspend fun name(
        s: String, type: SubjectType = SubjectType.PLACE, kinds: List<NameKind> = emptyList(), by: KindsBy? = null,
        private: Boolean = false, into: String? = null,
    ): String {
        db.subjects().insert(
            SubjectEntity(s, type, s, SubjectResolver.normalise(s), sensitive = private, mergedIntoId = into, createdAt = (++n).toLong(), updatedAt = 1, kinds = NameKind.toJson(kinds), kindsBy = by),
        )
        return s
    }

    /** A purchase at [place] of [things]. */
    private suspend fun use(place: String? = null, things: List<String> = emptyList(), private: Boolean = false): String {
        val id = "r${++n}"
        val c = repo.captures.insertCapture(id, id, sensitive = private)
        repo.records.replaceRecordsFor(
            c.id, ExtractionEntity("x$id", c.id, clock.now(), "model", 2, "h", "{}", ExtractionStatus.CURRENT),
            listOf(RecordBundle(RecordEntity(id, c.id, "", 0, RecordKind.EVENT, id, id, placeSubjectId = place, createdAt = 1, updatedAt = 1), things = things)),
        )
        return c.id
    }

    private suspend fun row(id: String) = db.subjects().all().first { it.id == id }
    private suspend fun intos() = db.subjects().all().filter { it.mergedIntoId != null }.associate { it.id to it.mergedIntoId!! }
    private suspend fun revisions() = db.revisions().ofNames().map { Triple(it.what, it.subjectId, it.oldValue to it.newValue) }
    private suspend fun listed() = names.book().entries.map { it.id }.toSet()

    // ---------------------------------------------------------------- kinds

    @Test fun kindsAreSetByHimKeptThroughALaterFilingAndWritten() = runBlocking {
        name("Finch", kinds = listOf(NameKind.STORE), by = KindsBy.MODEL)
        assertTrue(names.setKinds("Finch", listOf(NameKind.GROCERY_STORE, NameKind.PHARMACY, NameKind.GROCERY_STORE, NameKind.PET_STORE, NameKind.SERVICE)))
        val three = "[\"GROCERY_STORE\",\"PHARMACY\",\"PET_STORE\"]"
        assertEquals(three to KindsBy.OWNER, row("Finch").let { it.kinds to it.kindsBy })
        assertEquals(listOf(Triple(RevisionKind.KINDS_SET, "Finch" as String?, "[\"STORE\"]" to three)), revisions())
        // The same name filed again.
        val filing = SubjectResolver(db.subjects().all(), clock.now())
        assertEquals("Finch", filing.resolve("finch", SubjectType.PLACE, false)!!.subject.id)
        filing.giveKinds("Finch", listOf(NameKind.RESTAURANT))
        assertTrue(filing.changedSubjects.isEmpty())
        // None is a choice too.
        assertTrue(names.setKinds("Finch", emptyList()))
        assertEquals("[]" to KindsBy.OWNER, row("Finch").let { it.kinds to it.kindsBy })
        assertFalse("nothing changed", names.setKinds("Finch", emptyList()))
        assertEquals(2, revisions().size)
    }

    @Test fun aThingTakesOnlyKindsOfThings() = runBlocking {
        name("syrup", SubjectType.THING)
        names.setKinds("syrup", listOf(NameKind.STORE, NameKind.FOOD))
        assertEquals("[\"FOOD\"]", row("syrup").kinds)
    }

    // ---------------------------------------------------------------- same as, separate

    @Test fun joinPutsOneNameUnderTheOtherAndSeparateTakesItOut() = runBlocking {
        name("garden eight"); name("Garden Gate")
        use("garden eight"); use("Garden Gate")
        assertTrue(names.join("garden eight", "Garden Gate"))
        assertEquals(mapOf("garden eight" to "Garden Gate"), intos())
        assertEquals("nothing is deleted", 2, db.subjects().all().size)
        val only = names.book().entries.single()
        assertEquals("Garden Gate" to listOf("garden eight"), only.name to only.also.map { it.name })
        assertEquals(2, only.uses)
        assertEquals(Triple(RevisionKind.MERGED, "garden eight" as String?, "" to "Garden Gate"), revisions().single())
        // A new note that says the joined name is filed under the kept one.
        assertEquals("Garden Gate", SubjectResolver(db.subjects().all(), clock.now()).resolve("garden eight", SubjectType.PLACE, false)!!.subject.id)
        clock.advance()
        assertTrue(names.separate("garden eight"))
        assertEquals(emptyMap<String, String>(), intos())
        assertEquals(Triple(RevisionKind.SEPARATED, "garden eight" as String?, "Garden Gate" to ""), revisions().last())
        assertEquals(setOf("garden eight", "Garden Gate"), listed())
        assertFalse(names.separate("garden eight"))
    }

    @Test fun namesAlreadyUnderOneGoWithItAndComeBackWithIt() = runBlocking {
        for (s in listOf("alpha", "bravo", "charlie", "delta")) name(s)
        names.join("alpha", "bravo")
        names.join("bravo", "charlie")
        assertEquals(mapOf("alpha" to "charlie", "bravo" to "charlie"), intos())
        names.join("charlie", "delta")
        assertEquals(mapOf("alpha" to "delta", "bravo" to "delta", "charlie" to "delta"), intos())
        // Taking out the middle one brings back what was under it, and no more.
        clock.advance(); names.separate("bravo")
        assertEquals(mapOf("alpha" to "bravo", "charlie" to "delta"), intos())
        // Joined again (to the root, whichever of them he picks), and that join undone.
        names.join("bravo", "charlie")
        assertEquals(mapOf("alpha" to "delta", "bravo" to "delta", "charlie" to "delta"), intos())
        names.separate("bravo")
        assertEquals(mapOf("alpha" to "bravo", "charlie" to "delta"), intos())
        names.separate("charlie")
        assertEquals(mapOf("alpha" to "bravo"), intos())
    }

    @Test fun aNameSeparatedByItselfStaysOutWhenItsFormerNameIsSeparated() = runBlocking {
        for (s in listOf("alpha", "bravo", "charlie")) name(s)
        names.join("alpha", "bravo"); names.join("bravo", "charlie")
        names.separate("alpha")
        assertEquals(mapOf("bravo" to "charlie"), intos())
        names.separate("bravo")
        assertEquals(emptyMap<String, String>(), intos())
    }

    @Test fun aLoopAndANameOfAnotherSortAreRefused() = runBlocking {
        name("Finch"); name("Halloran"); name("Frank", SubjectType.PERSON); name("syrup", SubjectType.THING); name("maple", SubjectType.ITEM)
        assertFalse(names.join("Finch", "Finch"))
        assertTrue(names.join("Halloran", "Finch"))
        assertFalse("under itself", names.join("Finch", "Halloran"))
        assertFalse("already under one", names.join("Halloran", "Finch"))
        assertFalse(names.join("Finch", "syrup"))
        assertFalse(names.join("syrup", "Frank"))
        assertFalse(names.join("Frank", "syrup"))
        assertTrue("an item and a thing are one sort", names.join("maple", "syrup"))
        assertEquals(mapOf("Halloran" to "Finch", "maple" to "syrup"), intos())
        assertEquals(2, revisions().size)
    }

    @Test fun choosingANameThatIsUnderAnotherPicksThatOne() = runBlocking {
        name("alpha"); name("bravo"); name("charlie")
        names.join("alpha", "bravo")
        names.join("charlie", "alpha")
        assertEquals(mapOf("alpha" to "bravo", "charlie" to "bravo"), intos())
    }

    @Test fun kindsAreTakenOnlyWhenTheKeptNameHasNoneAndStayAfterSeparate() = runBlocking {
        name("Dunmore", kinds = listOf(NameKind.HARDWARE_STORE), by = KindsBy.MODEL); name("Dunmoor")
        name("Acme", kinds = listOf(NameKind.PHARMACY), by = KindsBy.MODEL); name("Akme", kinds = listOf(NameKind.STORE), by = KindsBy.OWNER)
        names.join("Dunmore", "Dunmoor")
        assertEquals("[\"HARDWARE_STORE\"]" to KindsBy.MODEL, row("Dunmoor").let { it.kinds to it.kindsBy })
        names.separate("Dunmore")
        assertEquals("[\"HARDWARE_STORE\"]", row("Dunmoor").kinds)
        names.join("Akme", "Acme")
        assertEquals("[\"PHARMACY\"]" to KindsBy.MODEL, row("Acme").let { it.kinds to it.kindsBy })
    }

    // ---------------------------------------------------------------- Private

    @Test fun aPrivateNameIsNeverListedOfferedOrJoinedAndStaysPrivate() = runBlocking {
        name("Juniper", private = true); name("Junipers"); name("Finch")
        assertEquals(setOf("Junipers", "Finch"), listed())
        assertEquals(listOf("Finch"), names.book().offered("Junipers").map { it.id })
        assertTrue(names.book().pairs.isEmpty())
        assertFalse(names.join("Juniper", "Finch"))
        assertFalse(names.join("Finch", "Juniper"))
        assertFalse(names.setKinds("Juniper", listOf(NameKind.STORE)))
        assertFalse(names.different("Juniper", "Finch"))
        assertTrue(revisions().isEmpty())
        assertNull(row("Juniper").mergedIntoId)
    }

    @Test fun aPrivateNameAlreadyUnderOneStaysPrivateThroughAJoinAndItsUndo() = runBlocking {
        name("Halloran"); name("Hallorans", private = true, into = "Halloran"); name("Finch")
        fun also(b: app.stash.domain.NameBook) = b.entries.flatMap { it.also }.map { it.id }
        assertTrue(also(names.book()).isEmpty())
        names.join("Halloran", "Finch")
        assertEquals(listOf("Halloran"), also(names.book()))
        assertTrue(row("Hallorans").sensitive)
        names.separate("Halloran")
        assertTrue(row("Hallorans").sensitive)
        assertTrue(also(names.book()).isEmpty())
        assertFalse("Hallorans" in listed())
    }

    @Test fun aNameSaidOnlyInPrivateNotesIsNotListed() = runBlocking {
        name("Quillon"); name("Finch"); name("syrup", SubjectType.THING)
        val c = use("Quillon", private = true)
        use("Finch"); use("Finch", private = true)
        use(things = listOf("syrup"), private = true)
        assertEquals(setOf("Finch"), listed())
        assertEquals(1, names.book().entry("Finch")!!.uses)
        repo.captures.setSensitive(c, false)
        assertEquals(setOf("Finch", "Quillon"), listed())
    }

    // ---------------------------------------------------------------- look-alikes

    @Test fun lookAlikesAreFoundAndNotAgainAfterDifferent() = runBlocking {
        name("Dunmore's"); name("Dunmoor's"); name("Costco"); name("Cosco"); name("garden eight"); name("Garden Gate")
        name("Kostko", SubjectType.THING); name("Quillon"); name("Quillan", private = true)
        use("Costco")
        fun pairs() = runBlocking { names.book().pairs.map { it.name.name to it.kept.name } }
        assertEquals(setOf("Cosco" to "Costco", "Dunmoor's" to "Dunmore's"), pairs().toSet())
        assertEquals(4, names.book().lookAlikes)
        assertTrue(names.different("Cosco", "Costco"))
        assertEquals(listOf("Dunmoor's" to "Dunmore's"), pairs())
        assertEquals(Triple(RevisionKind.NAMES_DIFFERENT, "Cosco" as String?, "" to "Costco"), revisions().single())
        names.join("Dunmoor's", "Dunmore's")
        assertTrue(pairs().isEmpty())
    }

    @Test fun thoseThatLookAlikeAreOfferedFirstAndTypingNarrows() = runBlocking {
        name("Aldi"); name("Costco"); name("Cosco"); name("Zupans"); name("syrup", SubjectType.THING)
        val book = names.book()
        assertEquals(listOf("Costco", "Aldi", "Zupans"), book.offered("Cosco").map { it.name })
        assertEquals(listOf("Zupans"), book.offered("Cosco", " zup ").map { it.name })
    }

    @Test fun namesAreGroupedByTheirMainKindWithNoneLast() = runBlocking {
        name("Zupans", kinds = listOf(NameKind.GROCERY_STORE, NameKind.PHARMACY)); name("Ace", kinds = listOf(NameKind.HARDWARE_STORE))
        name("Aldi", kinds = listOf(NameKind.GROCERY_STORE)); name("Bend"); name("syrup", SubjectType.THING, kinds = listOf(NameKind.FOOD))
        val book = names.book()
        assertEquals(
            listOf("Grocery store" to listOf("Aldi", "Zupans"), "Hardware store" to listOf("Ace"), "No kind yet" to listOf("Bend")),
            book.groups(places = true).map { g -> g.heading to g.names.map { it.name } },
        )
        assertEquals(listOf("Food"), book.groups(places = false).map { it.heading })
    }
}
