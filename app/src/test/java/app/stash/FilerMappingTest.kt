package app.stash

import app.stash.data.Act
import app.stash.data.CaptureEntity
import app.stash.data.Confidence
import app.stash.data.Direction
import app.stash.data.LinkKind
import app.stash.data.SubjectType
import app.stash.domain.DateExpr
import app.stash.domain.ExtractedReading
import app.stash.domain.ExtractedThing
import app.stash.domain.ExtractionChecks
import app.stash.domain.FiledItem
import app.stash.domain.FiledLink
import app.stash.domain.FiledLinkKind
import app.stash.domain.FiledType
import app.stash.domain.FilingChecks
import app.stash.domain.FilingCode
import app.stash.domain.FilingJson
import app.stash.domain.NameKind
import app.stash.domain.Outing
import app.stash.domain.Projection
import app.stash.domain.ProjectionContext
import app.stash.domain.Projector
import app.stash.domain.RecordKind
import app.stash.domain.RelatedCandidate
import app.stash.domain.RelatedPicker
import app.stash.domain.toRecord
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Card 46 items 2 and 6: what each filed item becomes, and which earlier items go with a note. Pure. */
class FilerMappingTest {
    private val day = DateExpr(said = "on Friday", weekday = "fri", time = "15:00")

    private fun item(type: FiledType) = FiledItem(
        type = type, title = "T", quote = "Q", topic = "home", tags = listOf("a"), people = listOf("Priya", "Sam"),
        place = "the shop", thing = "ladder", where = "in the shed", direction = null, whenExpr = day,
        readings = listOf(ExtractedReading("length", "3", 3.0, "m")), otherWords = listOf("steps", "[number 1]"),
        link = FiledLink(FiledLinkKind.ADDS_TO, 3), sure = Confidence.HIGH,
    )

    @Test fun eachTypeHasItsKind() {
        val kinds = mapOf(
            FiledType.TO_DO to RecordKind.TASK, FiledType.REMINDER to RecordKind.TASK, FiledType.WHERE_IT_IS to RecordKind.PLACED,
            FiledType.LOAN to RecordKind.LOAN, FiledType.MEASUREMENT to RecordKind.READING, FiledType.HAPPENED to RecordKind.EVENT,
            FiledType.FACT to RecordKind.REFERENCE, FiledType.IDEA to RecordKind.IDEA, FiledType.MUSING to RecordKind.MUSING,
            FiledType.OPINION to RecordKind.OPINION, FiledType.SOMEDAY to RecordKind.SOMEDAY, FiledType.UNSURE to RecordKind.OTHER,
        )
        assertEquals(FiledType.entries.toSet(), kinds.keys)
        for ((type, kind) in kinds) {
            val r = item(type).toRecord()
            assertEquals(type.name, kind, r.kind)
            assertEquals("T", r.title); assertEquals("Q", r.quote); assertEquals("home", r.topic)
            assertEquals(listOf("a"), r.tags); assertEquals(Confidence.HIGH, r.sure)
            assertEquals("a blanked number's mark is never stored", listOf("steps"), r.otherWords)
            assertEquals(LinkKind.ADDS_TO, r.link!!.kind); assertEquals("R3", r.link!!.to)
            assertEquals("the first person only", "Priya", r.person)
        }
    }

    @Test fun theFieldsOfTheKindsThatDiffer() {
        val todo = item(FiledType.TO_DO).toRecord()
        assertEquals(day, todo.due); assertEquals("the shop", todo.atPlace); assertNull(todo.place); assertNull(todo.remind)
        assertNull(todo.whenExpr); assertEquals("ladder", todo.subject); assertNull(todo.item)

        val reminder = item(FiledType.REMINDER).toRecord()
        assertEquals(true, reminder.remind); assertEquals("15:00", reminder.due!!.time)

        val placed = item(FiledType.WHERE_IT_IS).toRecord()
        assertEquals("ladder", placed.item); assertEquals("in the shed", placed.where); assertNull(placed.subject)

        val loan = item(FiledType.LOAN).toRecord()
        assertEquals("ladder", loan.item); assertEquals(Direction.LENT, loan.direction); assertEquals(day, loan.whenExpr)
        assertEquals(Direction.BORROWED, item(FiledType.LOAN).copy(direction = Direction.BORROWED).toRecord().direction)

        val reading = item(FiledType.MEASUREMENT).toRecord()
        assertEquals("ladder", reading.subject); assertEquals(1, reading.readings.size)

        val event = item(FiledType.HAPPENED).toRecord()
        assertEquals(day, event.whenExpr); assertNull(event.due); assertEquals("the shop", event.place)
        val bought = item(FiledType.HAPPENED).copy(act = Act.BOUGHT, things = listOf(ExtractedThing("ladder", listOf(NameKind.TOOL))), placeKinds = listOf(NameKind.STORE), now = true).toRecord()
        assertEquals(Act.BOUGHT, bought.act); assertEquals(listOf(ExtractedThing("ladder", listOf(NameKind.TOOL))), bought.things)
        assertEquals(listOf(NameKind.STORE), bought.placeKinds); assertEquals(true, bought.now); assertEquals("filed, so no and not unknown", false, event.now)
        assertTrue(event.readings.isEmpty()); assertNull(event.direction); assertNull(event.where)
    }

    // ---- card 52b, part A: replies as the next instruction should give them, by the whole way from reply to rows

    private val noted = LocalDate.of(2026, 11, 21) // a Saturday

    private fun reply(
        note: String, type: String = "happened", act: String = "none", things: List<String> = emptyList(), place: String = "", people: List<String> = emptyList(), now: Boolean = false,
    ) = JSONObject().put("items", JSONArray().put(
        JSONObject().put("type", type).put("title", "A title").put("quote", note).put("topic", JSONObject.NULL).put("tags", JSONArray())
            .put("people", JSONArray(people)).put("place", place).put("thing", "").put("where", "").put("direction", JSONObject.NULL)
            .put("when", JSONObject.NULL).put("readings", JSONArray()).put("other_words", JSONArray()).put("link", JSONObject.NULL).put("sure", "high")
            .put("act", act).put("things", JSONArray(things.map { JSONObject().put("name", it).put("kinds", JSONArray()) }))
            .put("place_kinds", JSONArray()).put("now", now),
    )).toString()

    /** What is stored for [note] when the service answers [reply]. */
    private fun stored(note: String, reply: String): Projection {
        val filing = FilingChecks.check(FilingJson.parse(reply)!!, note, emptySet())
        assertEquals(emptyList<FilingCode>(), filing.codes)
        val at = noted.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        var n = 0
        return Projector.project(
            CaptureEntity(id = "c", createdAt = at, updatedAt = at, rawText = note, text = note), "x", ExtractionChecks.check(filing.items.map { it.toRecord() }, note),
            ProjectionContext(today = noted, zone = ZoneOffset.UTC, now = at, newId = { "id${++n}" }),
        )
    }

    private fun Projection.names(type: SubjectType) = newSubjects.filter { it.type == type }.map { it.name }

    @Test fun thingsBoughtAreStoredAtTheShopTheNoteNames() {
        val note = "We are at Halloran's and got limes and soap"
        val items = JSONArray()
        for (r in listOf(
            reply(note, place = "Halloran's", now = true), reply(note, act = "bought", things = listOf("limes"), now = true),
            reply(note, act = "bought", things = listOf("soap"), now = true),
        )) items.put(JSONObject(r).getJSONArray("items").getJSONObject(0).put("title", "Item ${items.length()}"))
        val p = stored(note, JSONObject().put("items", items).toString())
        val shop = p.newSubjects.single { it.type == SubjectType.PLACE }
        assertEquals("Halloran's", shop.name)
        assertEquals(List(3) { shop.id }, p.bundles.map { it.record.placeSubjectId })
        assertEquals(List(3) { "Halloran's" }, p.bundles.map { it.record.placeText })
    }

    @Test fun aLongShoppingListIsOneItemWithEveryThingInTheOrderSaid() {
        val list = listOf("paper towels", "trash bags", "butter", "eggs", "bananas", "frozen peas", "tortillas", "rice", "coffee", "batteries", "dish soap", "sponges", "foil", "birthday card")
        val note = "we're at Halloran's and we got ${list.joinToString(" ")}"
        val p = stored(note, reply(note, act = "bought", things = list, place = "Halloran's", now = true))
        val b = p.bundles.single()
        val names = p.newSubjects.associate { it.id to it.name }
        assertEquals(list, b.things.map { names[it] })
        assertEquals(Act.BOUGHT, b.record.act); assertEquals(true, b.record.saidNow); assertEquals(listOf("Halloran's"), p.names(SubjectType.PLACE))

        val thirty = (1..30).map { "sort$it" }
        val long = "got ${thirty.joinToString(" ")}"
        val q = stored(long, reply(long, act = "bought", things = thirty))
        assertEquals(thirty.take(24), q.bundles.single().things.map { id -> q.newSubjects.single { it.id == id }.name })
    }

    @Test fun aDayNamedForSomethingElseLeavesThePurchaseOnTheNotesDay() {
        val note = "picked up beeswax candles at Pellam's for the dinner on December 12th"
        val r = stored(note, reply(note, act = "bought", things = listOf("beeswax candles"), place = "Pellam's")).bundles.single().record
        assertEquals(noted.toEpochDay(), r.day); assertNull(r.happenedText); assertNull(r.happenedOn)
    }

    @Test fun aReminderToAndSomeoneElsesToDoAreToldApart() {
        val vet = "reminder to call the vet about the refill"
        val asked = stored(vet, reply(vet, type = "reminder")).bundles.single()
        assertEquals(RecordKind.TASK, asked.record.kind); assertTrue(asked.task!!.remind)
        val folder = "Maisie needs to remember to bring the folder"
        val p = stored(folder, reply(folder, type = "to_do", people = listOf("Maisie")))
        assertEquals(RecordKind.TASK, p.bundles.single().record.kind); assertFalse(p.bundles.single().task!!.remind)
        assertEquals(listOf("Maisie"), p.names(SubjectType.PERSON))
    }

    @Test fun aToDoForTheNextOutingMakesNoPlaceName() {
        val note = "remember to get the mail on my next errand"
        val p = stored(note, reply(note, type = "to_do", place = "my next errand"))
        val t = p.bundles.single().task!!
        assertEquals("my next errand", t.atPlaceText); assertNull(t.atPlaceSubjectId); assertTrue(Outing.isAny(t.atPlaceText))
        assertTrue(p.names(SubjectType.PLACE).isEmpty())
    }

    @Test fun aPlaceSaidTwiceIsOneName() {
        val note = "I'm at the garden place, at Garden Gate, getting two bags of potting soil"
        val p = stored(note, reply(note, act = "bought", things = listOf("potting soil"), place = "Garden Gate", now = true))
        assertEquals(listOf("Garden Gate"), p.names(SubjectType.PLACE))
        assertEquals(p.newSubjects.single { it.type == SubjectType.PLACE }.id, p.bundles.single().record.placeSubjectId)
    }

    /** No candidate is of the last three hours. */
    private val LONG_AFTER = 1_000_000_000L

    private fun candidate(id: String, title: String, open: Boolean = false, at: Long = 0, capture: String = "c$id") = RelatedCandidate(
        id, capture, RecordKind.TASK, LocalDate.of(2026, 12, 1), at, open, title, title,
    )

    @Test fun sixMatchesInTheSearchsOrderThenOpenToDosNewestFirstUpToTen() {
        val matched = (1..8).map { candidate("m$it", "ladder $it") }
        val open = (1..8).map { candidate("o$it", "other $it", open = true, at = it.toLong()) }
        val picked = RelatedPicker.pick("the ladder", matched + open, matched.reversed().map { it.captureId }, LONG_AFTER)
        assertEquals(listOf("m8", "m7", "m6", "m5", "m4", "m3", "o8", "o7", "o6", "o5"), picked.map { it.recordId })
    }

    @Test fun upToThreeOfTheTenAreOfTheLastThreeHours() {
        val now = 100 * 3_600_000L
        fun ago(minutes: Int) = now - minutes * 60_000L
        val matched = (1..8).map { candidate("m$it", "ladder $it") }
        val open = (1..8).map { candidate("o$it", "other $it", open = true, at = it.toLong()) }
        val recent = listOf(candidate("r1", "a", at = ago(1)), candidate("r2", "b", at = ago(20)), candidate("r3", "c", at = ago(180)), candidate("late", "d", at = ago(181)))
        fun pick(all: List<RelatedCandidate>, matches: List<RelatedCandidate>) = RelatedPicker.pick("the ladder", all, matches.map { it.captureId }, now).map { it.recordId }
        assertEquals(listOf("m1", "m2", "m3", "m4", "m5", "m6", "r1", "r2", "r3", "o8"), pick(matched + open + recent, matched))
        assertEquals("only the three newest", listOf("r1", "r2", "r2b"), pick(recent + candidate("r2b", "e", at = ago(30)), emptyList()))
        // One already matched keeps its one place and does not make room for a fourth.
        assertEquals(listOf("r2", "r1", "r3"), pick(recent + candidate("r4", "e", at = ago(181)), listOf(recent[1])))
        // Of a note with several items, the one that says a place.
        val two = listOf(candidate("x", "the ladder", at = ago(5), capture = "n"), candidate("y", "I am here", at = ago(5), capture = "n").copy(hasPlace = true))
        assertEquals(listOf("y"), pick(two, emptyList()))
    }

    @Test fun oneItemANoteAndFewerOrNoneIsFine() {
        val two = listOf(candidate("a", "buy paint", capture = "n"), candidate("b", "return the ladder", capture = "n"))
        assertEquals(listOf("b"), RelatedPicker.pick("I returned the ladder", two, listOf("n", "n"), LONG_AFTER).map { it.recordId })
        assertEquals(emptyList<String>(), RelatedPicker.pick("anything", emptyList(), listOf("x"), LONG_AFTER).map { it.recordId })
        // A to-do already taken as a match is not taken again.
        val one = listOf(candidate("a", "fix the gate", open = true))
        assertEquals(listOf("a"), RelatedPicker.pick("gate", one, listOf("ca"), LONG_AFTER).map { it.recordId })
    }
}
