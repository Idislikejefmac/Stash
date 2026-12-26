package app.stash.domain

import app.stash.data.Act
import app.stash.data.Confidence
import app.stash.data.Direction
import app.stash.data.LinkKind
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * The filer's reply: its shape and its checks (docs/cards/44-filer-reply-shape.md). The model proposes, code
 * decides. Pure Kotlin plus org.json; nothing here logs, sends or stores, and no word of a note goes into a code.
 */

/** What an item is. The name in a reply is the lower-case form. */
enum class FiledType {
    TO_DO, REMINDER, IDEA, MUSING, WHERE_IT_IS, FACT, HAPPENED, MEASUREMENT, LOAN, OPINION, SOMEDAY, UNSURE;

    val replyName: String get() = name.lowercase()
}

enum class FiledLinkKind { FINISHES, CORRECTS, ADDS_TO }

/** A link to the related item numbered [to] in the request. */
data class FiledLink(val kind: FiledLinkKind, val to: Int)

data class FiledItem(
    val type: FiledType,
    val title: String,
    val quote: String,
    val topic: String? = null,
    val tags: List<String> = emptyList(),
    val people: List<String> = emptyList(),
    val place: String? = null,
    val thing: String? = null,
    val where: String? = null,
    val direction: Direction? = null,
    val whenExpr: DateExpr? = null,
    val readings: List<ExtractedReading> = emptyList(),
    val otherWords: List<String> = emptyList(),
    val link: FiledLink? = null,
    val sure: Confidence = Confidence.MEDIUM,
    val act: Act? = null,
    val things: List<ExtractedThing> = emptyList(),
    val placeKinds: List<NameKind> = emptyList(),
    val now: Boolean = false,
)

/** Why the checks changed or dropped something. Names only. */
enum class FilingCode { TOO_MANY, QUOTE_NOT_FOUND, NOT_SAID, LONG_NUMBER, LINK_UNKNOWN, MISSING_FIELD, ONE_WORD }

/** The items that passed, and one code for each thing that did not. No items means there is nothing to store. */
data class Filing(val items: List<FiledItem>, val codes: List<FilingCode>)

object FilerShape {
    const val MAX_ITEMS = 8
    const val MAX_RELATED = 10
    /** What the instruction asks for: it is part of the request, so a change here is card 52b part B. */
    const val MAX_THINGS = 8

    /** What is kept of a reply that gives more than it was asked for (card 52b). */
    const val KEEP_THINGS = 24

    /** How a reply says there is no act: a fixed value, not a null, because of the limit below. */
    const val NO_ACT = "none"

    private const val STR = """{"type":"string"}"""
    private const val OPT_INT = """{"anyOf":[{"type":"integer"},{"type":"null"}]}"""
    private const val OPT_NUM = """{"anyOf":[{"type":"number"},{"type":"null"}]}"""
    private const val STRINGS = """{"type":"array","items":$STR}"""

    private fun enumOf(names: List<String>) =
        """{"type":"string","enum":[${names.joinToString(",") { "\"$it\"" }}]}"""

    private fun nullable(schema: String) = """{"anyOf":[$schema,{"type":"null"}]}"""

    private fun array(items: String) = """{"type":"array","items":$items}"""

    /** An object with every field required and no other allowed. */
    private fun obj(vararg fields: Pair<String, String>) =
        """{"type":"object","properties":{${fields.joinToString(",") { "\"${it.first}\":${it.second}" }}},""" +
            """"required":[${fields.joinToString(",") { "\"${it.first}\"" }}],"additionalProperties":false}"""

    /*
     * The service takes at most 16 fields of a schema that may be of two types (structured outputs, "complexity
     * limits"). So a text that may be absent is a plain string, empty when absent, which [FilingJson] reads as null.
     */
    private val WHEN = obj(
        "said" to STR, "named" to STR, "weekday" to STR, "which" to STR, "n" to OPT_INT,
        "unit" to STR, "month" to OPT_INT, "day" to OPT_INT, "year" to OPT_INT, "strictness" to STR,
        "time" to STR,
    )
    private val READING = obj("metric" to STR, "value" to STR, "number" to OPT_NUM, "unit" to STR)
    private val LINK = obj(
        "kind" to enumOf(FiledLinkKind.entries.map { it.name.lowercase() }),
        "to" to """{"type":"integer"}""",
    )
    private fun kindsOf(of: NameKind.Of) = array(enumOf(NameKind.entries.filter { it.of == of }.map { it.replyName }))
    private val THING = obj("name" to STR, "kinds" to kindsOf(NameKind.Of.THING))
    private val ITEM = obj(
        "type" to enumOf(FiledType.entries.map { it.replyName }),
        "title" to STR,
        "quote" to STR,
        "topic" to nullable(enumOf(Topics.ALL.map { it.id })),
        "tags" to STRINGS,
        "people" to STRINGS,
        "place" to STR,
        "thing" to STR,
        "where" to STR,
        "direction" to nullable(enumOf(listOf("lent", "borrowed", "returned"))),
        "when" to nullable(WHEN),
        "readings" to array(READING),
        "other_words" to STRINGS,
        "link" to nullable(LINK),
        "sure" to enumOf(Confidence.entries.map { it.name.lowercase() }),
        "act" to enumOf(listOf(NO_ACT) + Act.entries.map { it.name.lowercase() }),
        "things" to array(THING),
        "place_kinds" to kindsOf(NameKind.Of.PLACE),
        "now" to """{"type":"boolean"}""",
    )

    /** The JSON schema of a reply. */
    val REPLY_SCHEMA: String = obj("items" to array(ITEM))
}

/**
 * Strict reading of a reply. A reply that is not the shape of [FilerShape.REPLY_SCHEMA] (a field missing, extra or
 * of the wrong type) gives null; it never throws. A value outside an enum is not a wrong shape: see each field.
 */
object FilingJson {
    private class NotTheShape : Exception()

    private val ITEM_KEYS = setOf(
        "type", "title", "quote", "topic", "tags", "people", "place", "thing", "where", "direction", "when",
        "readings", "other_words", "link", "sure", "act", "things", "place_kinds", "now",
    )
    private val THING_KEYS = setOf("name", "kinds")
    private val WHEN_KEYS = setOf(
        "said", "named", "weekday", "which", "n", "unit", "month", "day", "year", "strictness", "time",
    )
    private val READING_KEYS = setOf("metric", "value", "number", "unit")
    private val LINK_KEYS = setOf("kind", "to")

    fun parse(reply: String): List<FiledItem>? {
        val text = reply.trim()
        if (!text.startsWith("{") || !text.endsWith("}")) return null
        return try {
            val root = JSONObject(text).only(setOf("items"))
            root.objects("items").map(::item)
        } catch (e: JSONException) {
            null
        } catch (e: NotTheShape) {
            null
        }
    }

    private fun item(o: JSONObject): FiledItem {
        o.only(ITEM_KEYS)
        val type = o.string("type").trim()
        val direction = o.optional("direction")
        val sure = o.string("sure").trim()
        val act = o.string("act").trim()
        return FiledItem(
            type = FiledType.entries.firstOrNull { it.replyName.equals(type, true) } ?: FiledType.UNSURE,
            title = o.string("title").trim(),
            quote = o.string("quote").trim(),
            topic = Topics.orNull(o.optional("topic")),
            tags = o.strings("tags"),
            people = o.strings("people"),
            place = o.optional("place"),
            thing = o.optional("thing"),
            where = o.optional("where"),
            direction = listOf(Direction.LENT, Direction.BORROWED, Direction.RETURNED)
                .firstOrNull { it.name.equals(direction, true) },
            whenExpr = o.objectOrNull("when")?.let(::dateExpr),
            readings = o.objects("readings").map(::reading),
            otherWords = o.strings("other_words"),
            link = o.objectOrNull("link")?.let(::link),
            sure = Confidence.entries.firstOrNull { it.name.equals(sure, true) } ?: Confidence.LOW,
            act = Act.entries.firstOrNull { it.name.equals(act, true) },
            things = o.objects("things").map { t ->
                t.only(THING_KEYS)
                ExtractedThing(t.string("name").trim(), NameKind.ofReply(t.strings("kinds")))
            },
            placeKinds = NameKind.ofReply(o.strings("place_kinds")),
            now = o.opt("now") as? Boolean ?: throw NotTheShape(),
        )
    }

    private fun dateExpr(o: JSONObject): DateExpr {
        o.only(WHEN_KEYS)
        return DateExpr(
            said = o.string("said").trim(),
            named = o.optional("named")?.lowercase(),
            weekday = o.optional("weekday")?.lowercase(),
            which = o.optional("which")?.lowercase(),
            n = o.number("n")?.toInt(),
            unit = o.optional("unit")?.lowercase(),
            month = o.number("month")?.toInt(),
            day = o.number("day")?.toInt(),
            year = o.number("year")?.toInt(),
            strictness = o.optional("strictness")?.lowercase(),
            time = o.optional("time"),
        )
    }

    private fun reading(o: JSONObject): ExtractedReading {
        o.only(READING_KEYS)
        return ExtractedReading(
            metric = o.string("metric").trim(),
            value = o.string("value").trim(),
            number = o.number("number")?.toDouble(),
            unit = o.optional("unit"),
        )
    }

    /** A link of an unknown kind is no link. */
    private fun link(o: JSONObject): FiledLink? {
        o.only(LINK_KEYS)
        val kind = o.string("kind").trim()
        val to = o.number("to") ?: throw NotTheShape()
        if (to.toDouble() != to.toInt().toDouble()) throw NotTheShape()
        return FiledLinkKind.entries.firstOrNull { it.name.equals(kind, true) }?.let { FiledLink(it, to.toInt()) }
    }

    /** Exactly these fields: none missing, none extra. */
    private fun JSONObject.only(keys: Set<String>): JSONObject {
        if (length() != keys.size || !keys.all { has(it) }) throw NotTheShape()
        return this
    }

    private fun JSONObject.string(key: String): String = opt(key) as? String ?: throw NotTheShape()

    /** A string or JSON null; the word "null" and blank also mean absent. */
    private fun JSONObject.optional(key: String): String? {
        if (opt(key) == JSONObject.NULL) return null
        val t = string(key).trim()
        return t.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
    }

    private fun JSONObject.number(key: String): Number? {
        val v = opt(key)
        if (v == JSONObject.NULL) return null
        return v as? Number ?: throw NotTheShape()
    }

    private fun JSONObject.array(key: String): JSONArray = opt(key) as? JSONArray ?: throw NotTheShape()

    private fun JSONObject.strings(key: String): List<String> {
        val a = array(key)
        return (0 until a.length()).map { (a.opt(it) as? String ?: throw NotTheShape()).trim() }.filter { it.isNotEmpty() }
    }

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val a = array(key)
        return (0 until a.length()).map { a.opt(it) as? JSONObject ?: throw NotTheShape() }
    }

    private fun JSONObject.objectOrNull(key: String): JSONObject? {
        val v = opt(key)
        if (v == JSONObject.NULL) return null
        return v as? JSONObject ?: throw NotTheShape()
    }
}

/**
 * Card 46 item 6: a checked item as the record the existing path stores. Run [FilingChecks.check] first: it makes sure
 * a placement, loan or measurement has what its kind needs.
 */
fun FiledItem.toRecord(): ExtractedRecord {
    val kind = when (type) {
        FiledType.TO_DO, FiledType.REMINDER -> RecordKind.TASK
        FiledType.WHERE_IT_IS -> RecordKind.PLACED
        FiledType.LOAN -> RecordKind.LOAN
        FiledType.MEASUREMENT -> RecordKind.READING
        FiledType.HAPPENED -> RecordKind.EVENT
        FiledType.FACT -> RecordKind.REFERENCE
        FiledType.IDEA -> RecordKind.IDEA
        FiledType.MUSING -> RecordKind.MUSING
        FiledType.OPINION -> RecordKind.OPINION
        FiledType.SOMEDAY -> RecordKind.SOMEDAY
        FiledType.UNSURE -> RecordKind.OTHER
    }
    val task = kind == RecordKind.TASK
    val isItem = kind == RecordKind.PLACED || kind == RecordKind.LOAN
    return ExtractedRecord(
        kind = kind,
        title = title,
        quote = quote,
        item = thing.takeIf { isItem },
        subject = thing.takeUnless { isItem },
        where = where.takeIf { kind == RecordKind.PLACED },
        person = people.firstOrNull(),
        direction = if (kind == RecordKind.LOAN) direction ?: Direction.LENT else null,
        atPlace = place.takeIf { task },
        place = place.takeUnless { task },
        whenExpr = whenExpr.takeUnless { task },
        due = whenExpr.takeIf { task },
        readings = if (kind == RecordKind.READING) readings else emptyList(),
        tags = tags,
        sure = sure,
        topic = topic,
        // These are never given their numbers back, so one that holds a blanked number's mark is left out.
        otherWords = otherWords.filterNot(NumberBlanking::holdsPlaceholder),
        remind = true.takeIf { type == FiledType.REMINDER },
        link = link?.let { ExtractedLink(LinkKind.valueOf(it.kind.name), "R${it.to}") },
        act = act,
        things = things,
        placeKinds = placeKinds,
        now = now,
    )
}

/** The checks of card 44, in the card's order, and those of card 52 (docs/KINDS_DESIGN.md section 5). Pure. */
object FilingChecks {
    const val MAX_TITLE = 80
    const val MAX_TAGS = 5
    const val MAX_OTHER_WORDS = 8
    const val MAX_WORD = 30

    private val TIME = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")
    private val SPACES = Regex("\\s+")

    /** [sentNote] is the note as it was sent (numbers blanked); [offered] the related items' numbers in the request. */
    fun check(items: List<FiledItem>, sentNote: String, offered: Set<Int>): Filing {
        val codes = mutableListOf<FilingCode>()
        if (items.size > FilerShape.MAX_ITEMS) codes += FilingCode.TOO_MANY
        val kept = items.take(FilerShape.MAX_ITEMS).mapNotNull { checkOne(it, sentNote, offered, codes) }
        return Filing(carryShop(kept), codes)
    }

    /** The one shop the note's happenings name is where each thing bought with no place was bought. */
    private fun carryShop(items: List<FiledItem>): List<FiledItem> {
        val named = items.filter { it.type == FiledType.HAPPENED && it.place != null }
        if (named.distinctBy { SubjectResolver.normalise(it.place!!) }.size != 1) return items
        val place = named.first().place
        val kinds = named.firstOrNull { it.placeKinds.isNotEmpty() }?.placeKinds.orEmpty()
        return items.map {
            if (it.type == FiledType.HAPPENED && it.act == Act.BOUGHT && it.place == null) it.copy(place = place, placeKinds = kinds) else it
        }
    }

    private fun checkOne(
        item: FiledItem, note: String, offered: Set<Int>, codes: MutableList<FilingCode>,
    ): FiledItem? {
        if (!ExtractionChecks.quoteInText(item.quote, note)) {
            codes += FilingCode.QUOTE_NOT_FOUND
            return null
        }

        fun said(value: String): Boolean =
            ExtractionChecks.quoteInText(value, note).also { if (!it) codes += FilingCode.NOT_SAID }

        fun noLongNumber(value: String): Boolean =
            (!NumberBlanking.holdsLongNumber(value)).also { if (!it) codes += FilingCode.LONG_NUMBER }

        val thing = item.thing?.takeIf(::said)
        val place = item.place?.takeIf(::said)
        val where = item.where?.takeIf(::said)
        val people = item.people.filter(::said)

        val tags = item.tags.map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it.length <= MAX_WORD }
            .filter(::noLongNumber).distinct().take(MAX_TAGS)
        val otherWords = item.otherWords.map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_WORD }
            .filter(::noLongNumber)
            .filterNot { ExtractionChecks.quoteInText(it, note) }
            .distinctBy { it.lowercase() }.take(MAX_OTHER_WORDS)

        // Looked at whole, before any cut could shorten a long number.
        val ownTitle = item.title.trim().takeIf { it.isNotEmpty() && noLongNumber(it) }
        val title = cutAtWord(ownTitle ?: item.quote.trim())

        val link = item.link?.takeIf { l -> (l.to in offered).also { if (!it) codes += FilingCode.LINK_UNKNOWN } }

        val missing = when (item.type) {
            FiledType.WHERE_IT_IS -> thing == null || where == null
            FiledType.LOAN -> thing == null || people.isEmpty()
            FiledType.MEASUREMENT -> item.readings.isEmpty()
            else -> false
        }
        if (missing) codes += FilingCode.MISSING_FIELD

        // A note of one word asks for nothing to be done.
        val oneWordTask = (item.type == FiledType.TO_DO || item.type == FiledType.REMINDER) && note.trim().split(SPACES).size <= 1
        if (oneWordTask) codes += FilingCode.ONE_WORD

        val type = when {
            missing -> FiledType.FACT
            oneWordTask -> FiledType.UNSURE
            else -> item.type
        }

        fun kinds(list: List<NameKind>, of: NameKind.Of) = list.filter { it.of == of }.distinct().take(NameKind.MAX)
        val things = item.things.map { it.copy(name = it.name.trim()) }.filter { said(it.name) }
            .distinctBy { SubjectResolver.normalise(it.name) }.take(FilerShape.KEEP_THINGS)
            .map { it.copy(kinds = kinds(it.kinds, NameKind.Of.THING)) }

        return item.copy(
            type = type,
            title = title,
            tags = tags,
            people = people,
            place = place,
            thing = thing,
            where = where,
            whenExpr = item.whenExpr?.let { w -> w.copy(time = w.time?.takeIf(TIME::matches)) },
            otherWords = otherWords,
            link = link,
            act = item.act?.takeIf { type == FiledType.HAPPENED || type == FiledType.TO_DO || type == FiledType.REMINDER },
            things = things,
            placeKinds = if (place == null) emptyList() else kinds(item.placeKinds, NameKind.Of.PLACE),
            now = item.now && type == FiledType.HAPPENED && item.whenExpr == null,
        )
    }

    /** At most [MAX_TITLE] characters, ending at a whole word where there is one. */
    private fun cutAtWord(s: String): String {
        if (s.length <= MAX_TITLE) return s
        val space = s.lastIndexOf(' ', MAX_TITLE)
        return if (space > 0) s.substring(0, space).trimEnd() else s.substring(0, MAX_TITLE)
    }
}
