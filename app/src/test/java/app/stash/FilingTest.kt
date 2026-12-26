package app.stash

import app.stash.data.Act
import app.stash.data.Confidence
import app.stash.data.Direction
import app.stash.domain.DateExpr
import app.stash.domain.ExtractedReading
import app.stash.domain.ExtractedThing
import app.stash.domain.FiledItem
import app.stash.domain.FiledLink
import app.stash.domain.FiledLinkKind
import app.stash.domain.FiledType
import app.stash.domain.FilerShape
import app.stash.domain.FilingChecks
import app.stash.domain.FilingCode
import app.stash.domain.FilingJson
import app.stash.domain.NameKind
import app.stash.domain.NumberBlanking
import app.stash.domain.Topics
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilingTest {
    private val note = "I lent the blue tent to Priya and put the spare key under the clay pot in the shed"

    private fun json(type: String = "fact", title: String = "Blue tent", quote: String = "the blue tent") = JSONObject()
        .put("type", type).put("title", title).put("quote", quote)
        .put("topic", JSONObject.NULL).put("tags", JSONArray()).put("people", JSONArray())
        .put("place", JSONObject.NULL).put("thing", JSONObject.NULL).put("where", JSONObject.NULL)
        .put("direction", JSONObject.NULL).put("when", JSONObject.NULL).put("readings", JSONArray())
        .put("other_words", JSONArray()).put("link", JSONObject.NULL).put("sure", "high")
        .put("act", "none").put("things", JSONArray()).put("place_kinds", JSONArray()).put("now", false)

    private fun reply(vararg items: JSONObject) = JSONObject().put("items", JSONArray(items.toList())).toString()

    private fun item(type: FiledType = FiledType.FACT, title: String = "Blue tent", quote: String = "the blue tent") =
        FiledItem(type, title, quote)

    private fun check(i: FiledItem, text: String = note, offered: Set<Int> = emptySet()) =
        FilingChecks.check(listOf(i), text, offered)

    @Test fun oneItemOfEveryTypeParses() {
        val parsed = FilingJson.parse(reply(*FiledType.entries.map { json(it.replyName) }.toTypedArray()))!!
        assertEquals(FiledType.entries.toList(), parsed.map { it.type })
    }

    @Test fun everyFieldIsRead() {
        val full = json("loan")
            .put("topic", "home").put("tags", JSONArray(listOf("camping"))).put("people", JSONArray(listOf("Priya")))
            .put("place", "shed").put("thing", "blue tent").put("where", "under the clay pot").put("direction", "lent")
            .put(
                "when",
                JSONObject().put("said", "on Friday at three").put("named", JSONObject.NULL).put("weekday", "fri")
                    .put("which", "next").put("n", 2).put("unit", "week").put("month", 3).put("day", 4)
                    .put("year", 2027).put("strictness", "by").put("time", "15:00"),
            )
            .put(
                "readings",
                JSONArray().put(
                    JSONObject().put("metric", "pH").put("value", "7.2").put("number", 7.2).put("unit", JSONObject.NULL),
                ),
            )
            .put("other_words", JSONArray(listOf("camping gear")))
            .put("link", JSONObject().put("kind", "adds_to").put("to", 3))
        assertEquals(
            FiledItem(
                FiledType.LOAN, "Blue tent", "the blue tent", "home", listOf("camping"), listOf("Priya"), "shed",
                "blue tent", "under the clay pot", Direction.LENT,
                DateExpr("on Friday at three", null, "fri", "next", 2, "week", 3, 4, 2027, "by", "15:00"),
                listOf(ExtractedReading("pH", "7.2", 7.2, null)), listOf("camping gear"),
                FiledLink(FiledLinkKind.ADDS_TO, 3), Confidence.HIGH,
            ),
            FilingJson.parse(reply(full))!!.single(),
        )
    }

    @Test fun unknownValuesAreNotAWrongShape() {
        val i = FilingJson.parse(
            reply(
                json("banana").put("topic", "boats").put("sure", "certain").put("direction", "placed")
                    .put("link", JSONObject().put("kind", "deletes").put("to", 1)),
            ),
        )!!.single()
        assertEquals(FiledType.UNSURE, i.type)
        assertNull(i.topic)
        assertNull(i.direction)
        assertNull(i.link)
        assertEquals(Confidence.LOW, i.sure)
    }

    @Test fun wrongShapesGiveNull() {
        listOf(
            "", "not json", "{not json}", "[]", "{}", """{"items":"x"}""", """{"items":[1]}""",
            reply(json().apply { remove("quote") }),
            reply(json().apply { remove("link") }),
            reply(json().put("extra", 1)),
            reply(json().put("title", 4)),
            reply(json().put("tags", "x")),
            reply(json().put("people", JSONArray(listOf(1)))),
            reply(json().put("when", "soon")),
            reply(json().put("link", JSONObject().put("kind", "finishes").put("to", "R1"))),
            reply(json().put("readings", JSONArray().put(JSONObject().put("metric", "pH")))),
        ).forEach { assertNull(it, FilingJson.parse(it)) }
        assertEquals(emptyList<FiledItem>(), FilingJson.parse("""{"items":[]}"""))
    }

    @Test fun nineItemsKeepTheFirstEight() {
        val nine = (1..9).map { item(title = "t$it") }
        val f = FilingChecks.check(nine, note, emptySet())
        assertEquals(nine.take(8), f.items)
        assertEquals(listOf(FilingCode.TOO_MANY), f.codes)
        assertTrue(FilingChecks.check(nine.take(8), note, emptySet()).codes.isEmpty())
    }

    @Test fun aNoteOfOneWordGivesNoToDo() {
        for (t in listOf(FiledType.TO_DO, FiledType.REMINDER)) {
            val f = check(item(t, quote = "Gutters").copy(act = Act.BOUGHT), "  Gutters.  ")
            assertEquals(t.name, FiledType.UNSURE, f.items.single().type)
            assertNull(f.items.single().act)
            assertEquals(listOf(FilingCode.ONE_WORD), f.codes)
            val two = check(item(t, quote = "Gutters"), "Clean gutters")
            assertEquals(t, two.items.single().type)
            assertTrue(two.codes.isEmpty())
        }
        val each = FilingChecks.check(listOf(item(FiledType.TO_DO, quote = "Gutters"), item(FiledType.REMINDER, quote = "Gutters")), "Gutters", emptySet())
        assertEquals(List(2) { FilingCode.ONE_WORD }, each.codes)
        val fact = check(item(FiledType.FACT, quote = "Gutters"), "Gutters")
        assertEquals(FiledType.FACT, fact.items.single().type)
        assertTrue(fact.codes.isEmpty())
    }

    @Test fun theOneShopOfTheNoteIsGivenToEveryPurchaseWithNone() {
        val text = "We are at Halloran's, got limes and soap, then Pellam's. Get bulbs"
        val there = item(FiledType.HAPPENED, quote = "We are at Halloran's").copy(place = "Halloran's", placeKinds = listOf(NameKind.STORE), now = true)
        val limes = item(FiledType.HAPPENED, quote = "got limes").copy(act = Act.BOUGHT)
        val soap = item(FiledType.HAPPENED, quote = "soap").copy(act = Act.BOUGHT)
        val bulbs = item(FiledType.TO_DO, quote = "Get bulbs").copy(act = Act.BOUGHT)
        val visited = item(FiledType.HAPPENED, quote = "got limes")
        fun places(vararg items: FiledItem) = FilingChecks.check(items.toList(), text, emptySet()).also { assertTrue(it.codes.isEmpty()) }.items

        val one = places(there, limes, soap, bulbs, visited)
        assertEquals(listOf("Halloran's", "Halloran's", "Halloran's", null, null), one.map { it.place })
        assertEquals(listOf(NameKind.STORE), one[1].placeKinds)
        assertTrue(one[3].placeKinds.isEmpty())

        val elsewhere = item(FiledType.HAPPENED, quote = "then Pellam's").copy(place = "Pellam's")
        assertEquals(listOf("Halloran's", "Pellam's", null), places(there, elsewhere, limes).map { it.place })
        assertEquals("a bought item keeps its own", listOf("Pellam's"), places(elsewhere.copy(act = Act.BOUGHT)).map { it.place })
        assertEquals(listOf("Halloran's", "halloran's", "Halloran's"), places(there, there.copy(place = "halloran's"), limes).map { it.place })
        assertEquals("a to-do's place is not the shop of a purchase", listOf("Pellam's", null), places(bulbs.copy(place = "Pellam's"), limes).map { it.place })
    }

    @Test fun theQuoteMustBeInTheNote() {
        val ok = check(item(quote = "The  BLUE   tent"))
        assertEquals(1, ok.items.size)
        assertTrue(ok.codes.isEmpty())
        val bad = check(item(quote = "the red tent"))
        assertTrue(bad.items.isEmpty())
        assertEquals(listOf(FilingCode.QUOTE_NOT_FOUND), bad.codes)
    }

    @Test fun aQuoteWithABlankedNumberIsFoundInTheBlankedNote() {
        val sent = NumberBlanking.blank("The locker code is 482913 at the pool").text
        val f = check(item(quote = "code is [number 1]"), sent)
        assertEquals(1, f.items.size)
        assertTrue(f.codes.isEmpty())
    }

    @Test fun titlesAreFilledAndCut() {
        assertEquals("the blue tent", check(item(title = " ")).items.single().title)
        val long = "tent ".repeat(30).trim()
        val cut = check(item(title = long)).items.single().title
        assertEquals("tent ".repeat(16).trim(), cut)
        assertEquals("x".repeat(80), check(item(title = "x".repeat(90))).items.single().title)
        assertEquals("Blue tent", check(item()).items.single().title)
    }

    @Test fun fieldsMustBeSaidInTheNote() {
        val kept = item().copy(thing = "Blue Tent", place = "shed", where = "under the clay pot", people = listOf("Priya"))
        assertEquals(kept, check(kept).items.single())
        val f = check(item().copy(thing = "kayak", place = "attic", where = "in the box", people = listOf("Priya", "Omar")))
        assertEquals(item().copy(people = listOf("Priya")), f.items.single())
        assertEquals(List(4) { FilingCode.NOT_SAID }, f.codes)
    }

    @Test fun tagsAreTidiedAndLimited() {
        val f = check(item().copy(tags = listOf("Camping", "camping", "a".repeat(31), "b", "c", "d", "e", "f")))
        assertEquals(listOf("camping", "b", "c", "d", "e"), f.items.single().tags)
    }

    @Test fun otherWordsAreNewShortAndFew() {
        val words = listOf("tent", "Shelter", "shelter", "a".repeat(31)) + (1..9).map { "w$it" }
        val f = check(item().copy(otherWords = words))
        assertEquals(listOf("Shelter") + (1..7).map { "w$it" }, f.items.single().otherWords)
    }

    @Test fun longNumbersAreNotKept() {
        val f = check(item(title = "Code 482913").copy(tags = listOf("482913", "tent"), otherWords = listOf("555 0142")))
        assertEquals(item(title = "the blue tent").copy(tags = listOf("tent")), f.items.single())
        assertEquals(List(3) { FilingCode.LONG_NUMBER }, f.codes)
        assertEquals("Code 4829", check(item(title = "Code 4829")).items.single().title)
    }

    @Test fun aLinkMustBeToAnOfferedItem() {
        val linked = item().copy(link = FiledLink(FiledLinkKind.FINISHES, 2))
        assertEquals(linked, check(linked, offered = setOf(1, 2)).items.single())
        val f = check(linked, offered = setOf(1))
        assertNull(f.items.single().link)
        assertEquals(listOf(FilingCode.LINK_UNKNOWN), f.codes)
    }

    @Test fun anItemMissingItsFieldsBecomesAFact() {
        val whereIt = item(FiledType.WHERE_IT_IS).copy(thing = "spare key", where = "under the clay pot")
        val loan = item(FiledType.LOAN).copy(thing = "blue tent", people = listOf("Priya"))
        val measure = item(FiledType.MEASUREMENT).copy(readings = listOf(ExtractedReading("pH", "7.2")))
        for (ok in listOf(whereIt, loan, measure)) {
            assertEquals(ok, check(ok).items.single())
        }
        val bad = listOf(
            whereIt.copy(thing = null), whereIt.copy(where = "in the attic"), loan.copy(thing = null),
            loan.copy(people = emptyList()), measure.copy(readings = emptyList()),
        )
        for (i in bad) {
            val f = check(i)
            assertEquals(FiledType.FACT, f.items.single().type)
            assertTrue(FilingCode.MISSING_FIELD in f.codes)
        }
    }

    @Test fun aTimeMustBeOnTheClock() {
        fun time(t: String) = check(item().copy(whenExpr = DateExpr("later", time = t))).items.single().whenExpr!!.time
        for (ok in listOf("00:00", "15:00", "23:59")) assertEquals(ok, time(ok))
        for (bad in listOf("24:00", "12:60", "3pm", "9:00")) assertNull(time(bad))
    }

    private fun thing(name: String, vararg kinds: String) = JSONObject().put("name", name).put("kinds", JSONArray(kinds.toList()))

    @Test fun actThingsKindsAndNowAreRead() {
        val i = FilingJson.parse(
            reply(json("happened").put("act", "Bought").put("things", JSONArray(listOf(thing("blue tent", "tool", "spaceship"), thing("pot"))))
                .put("place_kinds", JSONArray(listOf("general_store", "store"))).put("now", true)),
        )!!.single()
        assertEquals(Act.BOUGHT, i.act)
        assertEquals(listOf(ExtractedThing("blue tent", listOf(NameKind.TOOL)), ExtractedThing("pot")), i.things)
        assertEquals(listOf(NameKind.GENERAL_STORE, NameKind.STORE), i.placeKinds)
        assertTrue(i.now)
        val none = FilingJson.parse(reply(json()))!!.single()
        assertNull(none.act); assertTrue(none.things.isEmpty() && none.placeKinds.isEmpty() && !none.now)
        assertNull(FilingJson.parse(reply(json().put("act", "stole")))!!.single().act)
        for (bad in listOf(
            json().put("now", "yes"), json().put("now", JSONObject.NULL), json().put("act", JSONObject.NULL), json().put("things", "tent"),
            json().put("things", JSONArray(listOf("tent"))), json().put("things", JSONArray(listOf(thing("tent").put("extra", 1)))),
            json().put("place_kinds", "store"), json().apply { remove("things") }, json().apply { remove("now") },
        )) assertNull(bad.toString(), FilingJson.parse(reply(bad)))
    }

    @Test fun kindsBelongToTheirOwnSortOfNameThreeAtMost() {
        val places = listOf(NameKind.FOOD, NameKind.STORE, NameKind.STORE, NameKind.PHARMACY, NameKind.MEDICAL, NameKind.SERVICE)
        val things = listOf(NameKind.STORE, NameKind.TOOL, NameKind.TOOL, NameKind.MEDIA, NameKind.FOOD, NameKind.DRINK)
        val i = item().copy(place = "shed", placeKinds = places, things = listOf(ExtractedThing("tent", things)))
        val f = check(i)
        assertEquals(listOf(NameKind.STORE, NameKind.PHARMACY, NameKind.MEDICAL), f.items.single().placeKinds)
        assertEquals(listOf(NameKind.TOOL, NameKind.MEDIA, NameKind.FOOD), f.items.single().things.single().kinds)
        assertTrue(f.codes.isEmpty())
        assertTrue("no place, no kinds of it", check(i.copy(place = null)).items.single().placeKinds.isEmpty())
        val unsaid = check(i.copy(place = "Costco"))
        assertNull(unsaid.items.single().place); assertTrue(unsaid.items.single().placeKinds.isEmpty())
    }

    @Test fun aThingMustBeSaidIsKeptOnceAndTwentyFourAtMost() {
        val f = check(item().copy(things = listOf("the blue tent", "kayak", "Tents", "blue tent", "spare key", "").map { ExtractedThing(it) }))
        assertEquals(listOf("the blue tent", "spare key"), f.items.single().things.map { it.name })
        assertEquals("the kayak, the plural and the empty one", List(3) { FilingCode.NOT_SAID }, f.codes)
        val many = (1..25).map { "thing$it" }
        val g = check(item(quote = "thing1").copy(things = many.map { ExtractedThing(it) }), many.joinToString(" "))
        assertEquals(many.take(24), g.items.single().things.map { it.name })
        assertEquals("what the instruction asks for is unchanged", 8, FilerShape.MAX_THINGS)
    }

    @Test fun anActIsOnlyOnWhatHappenedOrIsToBeDone() {
        for (t in FiledType.entries) {
            val i = item(t).copy(act = Act.BOUGHT, thing = "blue tent", where = "in the shed", people = listOf("Priya"), readings = listOf(ExtractedReading("pH", "7")))
            val kept = t in setOf(FiledType.HAPPENED, FiledType.TO_DO, FiledType.REMINDER)
            assertEquals(t.name, if (kept) Act.BOUGHT else null, check(i).items.single().act)
        }
    }

    @Test fun nowIsOnlyOnWhatHappenedWithNoOtherTimeSaid() {
        for (t in FiledType.entries) assertEquals(t.name, t == FiledType.HAPPENED, check(item(t).copy(now = true)).items.single().now)
        assertEquals(false, check(item(FiledType.HAPPENED)).items.single().now)
        assertEquals(false, check(item(FiledType.HAPPENED).copy(now = true, whenExpr = DateExpr("yesterday", named = "yesterday"))).items.single().now)
    }

    @Test fun theNewFieldsAddNoFieldOfTwoTypes() {
        // The service takes 16. topic, direction, when, link; n, month, day, year; number.
        assertEquals(9, Regex("anyOf").findAll(FilerShape.REPLY_SCHEMA).count())
        assertTrue("\"enum\":[\"none\",\"bought\",\"ate_or_drank\",\"took\",\"visited\",\"paid\"]" in FilerShape.REPLY_SCHEMA)
    }

    @Test fun theSchemaRequiresEveryFieldAndAllowsNoOther() {
        var objects = 0
        fun walk(v: Any?) {
            when (v) {
                is JSONArray -> (0 until v.length()).forEach { walk(v.get(it)) }
                is JSONObject -> {
                    if (v.opt("type") == "object") {
                        objects++
                        val required = v.getJSONArray("required")
                        assertEquals(
                            v.getJSONObject("properties").keys().asSequence().toSet(),
                            (0 until required.length()).map { required.getString(it) }.toSet(),
                        )
                        assertEquals(false, v.get("additionalProperties"))
                    }
                    v.keys().forEach { walk(v.get(it)) }
                }
            }
        }
        val schema = JSONObject(FilerShape.REPLY_SCHEMA)
        walk(schema)
        assertEquals(6, objects) // reply, item, when, reading, link, thing
        val fields = schema.getJSONObject("properties").getJSONObject("items").getJSONObject("items")
            .getJSONObject("properties")
        assertEquals(json().keys().asSequence().toSet(), fields.keys().asSequence().toSet())
        assertEquals(21, Topics.ALL.size)
    }
}
