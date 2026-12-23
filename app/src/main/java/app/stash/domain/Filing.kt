package app.stash.domain

import app.stash.data.Confidence
import app.stash.data.Direction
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
)

/** Why the checks changed or dropped something. Names only. */
enum class FilingCode { TOO_MANY, QUOTE_NOT_FOUND, NOT_SAID, LONG_NUMBER, LINK_UNKNOWN, MISSING_FIELD }

/** The items that passed, and one code for each thing that did not. No items means there is nothing to store. */
data class Filing(val items: List<FiledItem>, val codes: List<FilingCode>)

object FilerShape {
    const val MAX_ITEMS = 8
    const val MAX_RELATED = 10

    private const val STR = """{"type":"string"}"""
    private const val OPT_STR = """{"anyOf":[{"type":"string"},{"type":"null"}]}"""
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

    private val WHEN = obj(
        "said" to STR, "named" to OPT_STR, "weekday" to OPT_STR, "which" to OPT_STR, "n" to OPT_INT,
        "unit" to OPT_STR, "month" to OPT_INT, "day" to OPT_INT, "year" to OPT_INT, "strictness" to OPT_STR,
        "time" to OPT_STR,
    )
    private val READING = obj("metric" to STR, "value" to STR, "number" to OPT_NUM, "unit" to OPT_STR)
    private val LINK = obj(
        "kind" to enumOf(FiledLinkKind.entries.map { it.name.lowercase() }),
        "to" to """{"type":"integer"}""",
    )
    private val ITEM = obj(
        "type" to enumOf(FiledType.entries.map { it.replyName }),
        "title" to STR,
        "quote" to STR,
        "topic" to nullable(enumOf(Topics.ALL.map { it.id })),
        "tags" to STRINGS,
        "people" to STRINGS,
        "place" to OPT_STR,
        "thing" to OPT_STR,
        "where" to OPT_STR,
        "direction" to nullable(enumOf(listOf("lent", "borrowed", "returned"))),
        "when" to nullable(WHEN),
        "readings" to array(READING),
        "other_words" to STRINGS,
        "link" to nullable(LINK),
        "sure" to enumOf(Confidence.entries.map { it.name.lowercase() }),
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
        "readings", "other_words", "link", "sure",
    )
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

/** The checks of card 44, in the card's order. Pure. */
object FilingChecks {
    const val MAX_TITLE = 80
    const val MAX_TAGS = 5
    const val MAX_OTHER_WORDS = 8
    const val MAX_WORD = 30

    private val TIME = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

    /** [sentNote] is the note as it was sent (numbers blanked); [offered] the related items' numbers in the request. */
    fun check(items: List<FiledItem>, sentNote: String, offered: Set<Int>): Filing {
        val codes = mutableListOf<FilingCode>()
        if (items.size > FilerShape.MAX_ITEMS) codes += FilingCode.TOO_MANY
        val kept = items.take(FilerShape.MAX_ITEMS).mapNotNull { checkOne(it, sentNote, offered, codes) }
        return Filing(kept, codes)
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

        return item.copy(
            type = if (missing) FiledType.FACT else item.type,
            title = title,
            tags = tags,
            people = people,
            place = place,
            thing = thing,
            where = where,
            whenExpr = item.whenExpr?.let { w -> w.copy(time = w.time?.takeIf(TIME::matches)) },
            otherWords = otherWords,
            link = link,
        )
    }

    /** At most [MAX_TITLE] characters, ending at a whole word where there is one. */
    private fun cutAtWord(s: String): String {
        if (s.length <= MAX_TITLE) return s
        val space = s.lastIndexOf(' ', MAX_TITLE)
        return if (space > 0) s.substring(0, space).trimEnd() else s.substring(0, MAX_TITLE)
    }
}
