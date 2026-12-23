package app.stash.domain

import app.stash.data.Act
import app.stash.data.Confidence
import app.stash.data.Direction
import app.stash.data.LinkKind
import app.stash.data.SubjectType
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * Extraction schema version 2 (docs/cards/03-extraction-core.md; card 45 added topic, other_words, remind and link, all
 * of which may be absent, so version 1 reads as it did; card 52 added act, things, place_kinds and now the same way). The rules extractor and (card 04) the hosted
 * model both produce this shape. Pure Kotlin plus org.json; no Android classes.
 */

const val EXTRACTION_SCHEMA_VERSION = 2

/** What he said about time, as data. The phone resolves it to dates ([DateResolver]); the model is never told the date. */
data class DateExpr(
    val said: String,
    /** today, tonight, tomorrow, yesterday, this_weekend, next_weekend, this_week, next_week, end_of_month, soon, someday. */
    val named: String? = null,
    /** mon..sun */
    val weekday: String? = null,
    /** this, next, last */
    val which: String? = null,
    val n: Int? = null,
    /** day, week, month */
    val unit: String? = null,
    val month: Int? = null,
    val day: Int? = null,
    val year: Int? = null,
    /** on, by, around */
    val strictness: String? = null,
    /** "15:00", 24-hour (card 44). */
    val time: String? = null,
)

/** One value as spoken. [value] is his words or digits, never corrected; [number] only if there is one. */
data class ExtractedReading(
    val metric: String,
    val value: String,
    val number: Double? = null,
    val unit: String? = null,
)

/** Card 45: what a record does to an earlier one. [to] is the label it was offered under, `R1` to `R10`. */
data class ExtractedLink(val kind: LinkKind, val to: String)

/** Card 52: a thing an item names, as said, and what it is (kinds of things only, the main one first). */
data class ExtractedThing(val name: String, val kinds: List<NameKind> = emptyList())

data class ExtractedRecord(
    val kind: RecordKind,
    val title: String,
    val quote: String,
    val subject: String? = null,
    val subjectType: SubjectType? = null,
    val item: String? = null,
    /** With its preposition: "in the nightstand drawer". */
    val where: String? = null,
    val person: String? = null,
    /** LENT, BORROWED or RETURNED only. */
    val direction: Direction? = null,
    /** Task: where it is to be done. */
    val atPlace: String? = null,
    /** Any kind: where it happened, or where he says he is. */
    val place: String? = null,
    /** Where within the place, in his words. */
    val spot: String? = null,
    val photoHint: Boolean? = null,
    val perishable: Boolean? = null,
    /** When it happened, if he said. */
    val whenExpr: DateExpr? = null,
    /** Task. */
    val due: DateExpr? = null,
    /** Label of an open task this finishes, e.g. "T3". */
    val closes: String? = null,
    val readings: List<ExtractedReading> = emptyList(),
    val aliases: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val sure: Confidence = Confidence.MEDIUM,
    /** Card 45: one of [Topics]. */
    val topic: String? = null,
    /** Card 45: words he might search with later that the note does not use. */
    val otherWords: List<String> = emptyList(),
    /** Card 45. Task: he asked to be reminded. */
    val remind: Boolean? = null,
    val link: ExtractedLink? = null,
    /** Card 52: what was done (or, on a task, is to be done). */
    val act: Act? = null,
    /** Card 52: every thing it names, in the order said. */
    val things: List<ExtractedThing> = emptyList(),
    /** Card 52: what [place] or [atPlace] is. */
    val placeKinds: List<NameKind> = emptyList(),
    /** Card 52: he spoke as being there or having just done it. Null: the extractor does not say, so nobody has filed this fully. */
    val now: Boolean? = null,
)

/** A record after [ExtractionChecks]: the same record or its downgrade, and why. */
data class CheckedRecord(val record: ExtractedRecord, val attention: String? = null)

/** Strict reading and writing of the extraction shape. A reply that is not this shape gives null; it never throws. */
object ExtractionJson {
    fun serialise(records: List<ExtractedRecord>): String {
        val arr = JSONArray()
        for (r in records) arr.put(record(r))
        return JSONObject().put("records", arr).toString()
    }

    fun parse(json: String): List<ExtractedRecord>? {
        return try {
            val root = JSONObject(stripFence(json))
            val arr = root.optJSONArray("records") ?: return null
            val out = mutableListOf<ExtractedRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: return null
                out += parseRecord(o) ?: return null
            }
            out
        } catch (e: JSONException) {
            null
        }
    }

    private fun stripFence(s: String): String {
        val t = s.trim()
        if (!t.startsWith("```")) return t
        return t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    }

    // --- writing ---

    private fun record(r: ExtractedRecord): JSONObject = JSONObject().apply {
        put("kind", r.kind.name.lowercase())
        put("title", r.title)
        put("quote", r.quote)
        put("subject", r.subject ?: JSONObject.NULL)
        put("subject_type", r.subjectType?.name?.lowercase() ?: JSONObject.NULL)
        put("item", r.item ?: JSONObject.NULL)
        put("where", r.where ?: JSONObject.NULL)
        put("person", r.person ?: JSONObject.NULL)
        put("direction", r.direction?.name?.lowercase() ?: JSONObject.NULL)
        put("at_place", r.atPlace ?: JSONObject.NULL)
        put("place", r.place ?: JSONObject.NULL)
        put("spot", r.spot ?: JSONObject.NULL)
        put("photo_hint", r.photoHint ?: JSONObject.NULL)
        put("perishable", r.perishable ?: JSONObject.NULL)
        put("when", r.whenExpr?.let(::dateExpr) ?: JSONObject.NULL)
        put("due", r.due?.let(::dateExpr) ?: JSONObject.NULL)
        put("closes", r.closes ?: JSONObject.NULL)
        put("readings", JSONArray().also { a ->
            for (x in r.readings) a.put(
                JSONObject().put("metric", x.metric).put("value", x.value)
                    .put("number", x.number ?: JSONObject.NULL).put("unit", x.unit ?: JSONObject.NULL),
            )
        })
        put("aliases", JSONArray(r.aliases))
        put("tags", JSONArray(r.tags))
        put("sure", r.sure.name.lowercase())
        put("topic", r.topic ?: JSONObject.NULL)
        put("other_words", JSONArray(r.otherWords))
        put("remind", r.remind ?: JSONObject.NULL)
        put("link", r.link?.let { JSONObject().put("kind", it.kind.name.lowercase()).put("to", it.to) } ?: JSONObject.NULL)
        put("act", r.act?.name?.lowercase() ?: JSONObject.NULL)
        put("things", JSONArray().also { a -> for (t in r.things) a.put(JSONObject().put("name", t.name).put("kinds", kinds(t.kinds))) })
        put("place_kinds", kinds(r.placeKinds))
        put("now", r.now ?: JSONObject.NULL)
    }

    private fun kinds(list: List<NameKind>) = JSONArray(list.map { it.replyName })

    private fun dateExpr(d: DateExpr): JSONObject = JSONObject().apply {
        put("said", d.said)
        put("named", d.named ?: JSONObject.NULL)
        put("weekday", d.weekday ?: JSONObject.NULL)
        put("which", d.which ?: JSONObject.NULL)
        put("n", d.n ?: JSONObject.NULL)
        put("unit", d.unit ?: JSONObject.NULL)
        put("month", d.month ?: JSONObject.NULL)
        put("day", d.day ?: JSONObject.NULL)
        put("year", d.year ?: JSONObject.NULL)
        put("strictness", d.strictness ?: JSONObject.NULL)
        put("time", d.time ?: JSONObject.NULL)
    }

    // --- reading ---

    /** Null when [o] lacks a title or quote, or has a malformed readings list. An unknown or missing kind becomes OTHER. */
    private fun parseRecord(o: JSONObject): ExtractedRecord? {
        // Present as strings, but may be empty: the checks (not the parser) decide what an empty title or quote means.
        val title = (o.opt("title") as? String)?.trim() ?: return null
        val quote = (o.opt("quote") as? String)?.trim() ?: return null
        val readingsArr = o.opt("readings")
        val readings = mutableListOf<ExtractedReading>()
        if (readingsArr != null && readingsArr != JSONObject.NULL) {
            val a = readingsArr as? JSONArray ?: return null
            for (i in 0 until a.length()) {
                val ro = a.optJSONObject(i) ?: return null
                val metric = str(ro, "metric") ?: return null
                val value = str(ro, "value") ?: return null
                readings += ExtractedReading(metric, value, num(ro, "number"), str(ro, "unit"))
            }
        }
        val things = mutableListOf<ExtractedThing>()
        val thingsArr = o.opt("things")
        if (thingsArr != null && thingsArr != JSONObject.NULL) {
            val a = thingsArr as? JSONArray ?: return null
            for (i in 0 until a.length()) {
                val t = a.optJSONObject(i) ?: return null
                things += ExtractedThing(str(t, "name") ?: return null, NameKind.ofReply(strings(t, "kinds") ?: return null))
            }
        }
        val when_ = o.opt("when")
        val due = o.opt("due")
        return ExtractedRecord(
            kind = kindOf(str(o, "kind")),
            title = title,
            quote = quote,
            subject = str(o, "subject"),
            subjectType = str(o, "subject_type")?.let { t -> SubjectType.entries.firstOrNull { it.name.equals(t, true) } },
            item = str(o, "item"),
            where = str(o, "where"),
            person = str(o, "person"),
            direction = str(o, "direction")?.let { d ->
                listOf(Direction.LENT, Direction.BORROWED, Direction.RETURNED).firstOrNull { it.name.equals(d, true) }
            },
            atPlace = str(o, "at_place"),
            place = str(o, "place"),
            spot = str(o, "spot"),
            photoHint = bool(o, "photo_hint"),
            perishable = bool(o, "perishable"),
            whenExpr = (when_ as? JSONObject)?.let { dateExprOf(it) ?: return null },
            due = (due as? JSONObject)?.let { dateExprOf(it) ?: return null },
            closes = str(o, "closes"),
            readings = readings,
            aliases = strings(o, "aliases") ?: return null,
            tags = strings(o, "tags") ?: return null,
            sure = when (str(o, "sure")?.lowercase()) {
                "high" -> Confidence.HIGH
                "low" -> Confidence.LOW
                else -> Confidence.MEDIUM
            },
            topic = str(o, "topic"),
            otherWords = strings(o, "other_words") ?: return null,
            remind = bool(o, "remind"),
            link = (o.opt("link") as? JSONObject)?.let(::linkOf),
            act = str(o, "act")?.let { a -> Act.entries.firstOrNull { it.name.equals(a, true) } },
            things = things,
            placeKinds = NameKind.ofReply(strings(o, "place_kinds") ?: return null),
            now = bool(o, "now"),
        )
    }

    /** Null when it has no known kind or no label: a link that says nothing is no link. */
    private fun linkOf(o: JSONObject): ExtractedLink? {
        val kind = str(o, "kind")?.let { k -> LinkKind.entries.firstOrNull { it.name.equals(k, true) } } ?: return null
        return ExtractedLink(kind, str(o, "to") ?: return null)
    }

    private fun dateExprOf(o: JSONObject): DateExpr? {
        val said = str(o, "said") ?: return null
        return DateExpr(
            said = said,
            named = str(o, "named")?.lowercase(),
            weekday = str(o, "weekday")?.lowercase(),
            which = str(o, "which")?.lowercase(),
            n = num(o, "n")?.toInt(),
            unit = str(o, "unit")?.lowercase(),
            month = num(o, "month")?.toInt(),
            day = num(o, "day")?.toInt(),
            year = num(o, "year")?.toInt(),
            strictness = str(o, "strictness")?.lowercase(),
            time = str(o, "time"),
        )
    }

    private fun kindOf(s: String?): RecordKind =
        RecordKind.entries.firstOrNull { it.name.equals(s?.trim(), ignoreCase = true) } ?: RecordKind.OTHER

    /** A string field; JSON null, the word "null" and blank all mean absent. Non-string values are absent too. */
    private fun str(o: JSONObject, key: String): String? {
        val v = o.opt(key)
        if (v !is String) return null
        val t = v.trim()
        return if (t.isEmpty() || t.equals("null", ignoreCase = true)) null else t
    }

    private fun num(o: JSONObject, key: String): Double? = when (val v = o.opt(key)) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull()
        else -> null
    }

    private fun bool(o: JSONObject, key: String): Boolean? = o.opt(key) as? Boolean

    /** A list of strings; absent or null is empty; a non-array is a malformed reply (null). */
    private fun strings(o: JSONObject, key: String): List<String>? {
        val v = o.opt(key)
        if (v == null || v == JSONObject.NULL) return emptyList()
        val a = v as? JSONArray ?: return null
        return (0 until a.length()).mapNotNull { (a.opt(it) as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
    }
}
