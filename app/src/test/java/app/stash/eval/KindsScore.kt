package app.stash.eval

import app.stash.data.Act
import app.stash.data.ExtractionStatus
import app.stash.data.LinkKind
import app.stash.data.PlaceFrom
import app.stash.data.StashDatabase
import app.stash.domain.ExtractionChecks
import app.stash.domain.ExtractionJson
import app.stash.domain.NameKind
import app.stash.domain.RecordKind
import app.stash.domain.SubjectResolver
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/**
 * Card 52 item 8 (docs/KINDS_DESIGN.md section 10): invented sentences with what should be stored for each, and the
 * measures with their floors. It marks what `scoreFiler` filed; by itself it sends nothing.
 */
object KindsScore {
    /** What one item should be. A field that is null is not marked. */
    data class Expected(
        /** A word its quote holds: how it is matched with what was filed. */
        val word: String,
        val kinds: Set<RecordKind>,
        /** "" is none. */
        val act: String?,
        /** "" is none. */
        val place: String?,
        val placeKinds: List<NameKind>?,
        val things: List<String>?,
        val now: Boolean?,
        /** Days from the note's own, or `last_week` (that Monday). */
        val day: String?,
        val from: PlaceFrom?,
        val link: LinkKind?,
        /** Whether it is a to-do he asked to be reminded of (card 52b). */
        val remind: Boolean?,
        /** The words that say where or when out a to-do is for, as the model gave them: "my next errand" (card 52b). */
        val atPlace: String?,
    )

    /** [gap] is the minutes since the case before. */
    data class Case(val id: String, val gap: Long, val text: String, val items: List<Expected>)

    data class Item(
        val quote: String, val kind: RecordKind, val act: Act?, val place: String?, val placeKinds: List<NameKind>, val things: List<String>,
        val now: Boolean?, val day: Long?, val from: PlaceFrom?, val link: LinkKind?, val remind: Boolean?, val atPlace: String?,
    )

    data class Filed(val id: String, val noteDay: LocalDate, val byModel: Boolean, val items: List<Item>)

    data class Report(val lines: List<String>, val passed: Boolean)

    private val FILE = File("src/test/resources/filer/kinds.jsonl")

    fun load(file: File = FILE): List<Case> = file.readLines().filter { it.isNotBlank() }.map { line ->
        val o = JSONObject(line)
        Case(o.getString("id"), o.getLong("gap"), o.getString("text"), o.getJSONArray("items").objects().map(::expected))
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun expected(o: JSONObject): Expected {
        val known = setOf("q", "type", "act", "place", "pk", "things", "now", "day", "from", "link", "anyact", "anyplace", "remind", "at_place")
        require(known.containsAll(o.keys().asSequence().toSet())) { "unknown field in $o" }
        val from = o.optString("from").takeIf { it.isNotEmpty() }?.let(PlaceFrom::valueOf)
        return Expected(
            word = o.getString("q"),
            kinds = o.getString("type").split('|').map { RecordKind.valueOf(it.uppercase()) }.toSet(),
            act = if (o.has("anyact")) null else o.getString("act").also { a -> require(a.isEmpty() || Act.entries.any { it.name.equals(a, true) }) },
            place = if (o.has("anyplace")) null else o.getString("place"),
            placeKinds = o.optJSONArray("pk")?.strings()?.map { n -> NameKind.entries.single { it.replyName == n && it.of == NameKind.Of.PLACE } },
            things = o.optJSONArray("things")?.strings(),
            now = if (o.has("now")) o.getBoolean("now") else null,
            day = o.opt("day")?.toString(),
            from = from,
            link = o.optString("link").takeIf { it.isNotEmpty() }?.let { LinkKind.valueOf(it.uppercase()) },
            remind = if (o.has("remind")) o.getBoolean("remind") else null,
            atPlace = if (o.has("at_place")) o.getString("at_place") else null,
        )
    }

    /** The cases as notes: the last one now, each earlier by the gaps between them. */
    fun notes(cases: List<Case>): List<EvalCorpus.Note> {
        var after = 0L
        return cases.reversed().map { c ->
            EvalCorpus.Note(c.id, after / 1440.0, c.text, "no", emptyList(), false, emptyList()).also { after += c.gap }
        }.reversed()
    }

    /** What is stored for a note. The kinds are those of this reply, since a name keeps the first it was ever given. */
    suspend fun filed(db: StashDatabase, id: String, captureId: String, byModel: Boolean): Filed {
        val capture = db.captures().get(captureId)!!
        val said = db.extractions().forCapture(captureId).firstOrNull { it.status == ExtractionStatus.CURRENT }?.let { ExtractionJson.parse(it.outputJson) }.orEmpty()
        val items = db.records().forCapture(captureId).map { r ->
            val task = db.tasks().get(r.id)
            Item(
                r.quote, r.kind, r.act, (r.placeSubjectId ?: task?.atPlaceSubjectId)?.let { db.subjects().nameOf(it) },
                said.getOrNull(r.seq)?.placeKinds.orEmpty(), db.recordThings().forRecord(r.id).mapNotNull { db.subjects().nameOf(it.subjectId) },
                r.saidNow, r.day, r.placeFrom, r.linkKind,
                // The place as the model gave it: the stored one falls back on the note's own words (card 59), and would hide a miss.
                task?.remind, said.getOrNull(r.seq)?.atPlace,
            )
        }
        return Filed(id, Instant.ofEpochMilli(capture.createdAt).atZone(ZoneOffset.UTC).toLocalDate(), byModel, items)
    }

    private class Tally(val name: String, val limit: String, val ok: (bad: Int, of: Int) -> Boolean) {
        var of = 0
        val bad = linkedSetOf<String>()
        fun mark(id: String, wrong: Boolean) { of++; if (wrong) bad += id }
    }

    private fun norm(s: String) = SubjectResolver.normalise(s)
    private fun holds(actual: String, expected: String) = " ${norm(actual)} ".contains(" ${norm(expected)} ")
    private fun group(k: NameKind) = k.parent ?: k

    /** Marks [filed] against [cases]. A case that was not reached, or that the phone's rules filed, is only counted. */
    fun grade(cases: List<Case>, filed: List<Filed>): Report {
        // "At most 1 in 60" and so on: the floors of the design, for however many were run.
        val wrong = Tally("place, act or type wrong", "at most 1 in 60") { bad, of -> bad * 60 <= maxOf(of, 60) }
        val missedThings = Tally("things missed", "at most 1 in 10") { bad, of -> bad * 10 <= of }
        val unsaid = Tally("things not said in the note", "none") { bad, _ -> bad == 0 }
        val confused = Tally("bought against to-buy confused", "none") { bad, _ -> bad == 0 }
        val falseNow = Tally("now on a past purchase", "none") { bad, _ -> bad == 0 }
        val parent = Tally("place of the wrong parent kind", "none") { bad, _ -> bad == 0 }
        val kind = Tally("place of a wrong kind", "under 1 in 20") { bad, of -> bad == 0 || bad * 20 < of }
        val floors = listOf(wrong, missedThings, unsaid, confused, falseNow, parent, kind)
        // Told, with no floor.
        val missing = Tally("place, act or item missing", "") { _, _ -> true }
        val noKind = Tally("known place without a kind", "") { _, _ -> true }
        val lateNow = Tally("now missing", "") { _, _ -> true }
        val day = Tally("day wrong or missing", "") { _, _ -> true }
        val from = Tally("carried place, or correction, not made", "") { _, _ -> true }
        val remind = Tally("reminder and to-do confused", "") { _, _ -> true }
        val atPlace = Tally("to-do's place, or outing, wrong or missing", "") { _, _ -> true }
        val byId = filed.associateBy { it.id }
        val byPhone = mutableListOf<String>()

        for (c in cases) {
            val f = byId[c.id] ?: continue
            if (!f.byModel) { byPhone += c.id; continue }
            val left = f.items.toMutableList()
            for ((n, e) in c.items.withIndex()) {
                val at = if (n == 0) c.id else "${c.id}.${n + 1}"
                val i = left.firstOrNull { ExtractionChecks.quoteInText(e.word, it.quote) }?.also { left -= it }
                if (i == null) {
                    missing.mark(at, true)
                    e.things.orEmpty().forEach { missedThings.mark("$at:$it", true) }
                    continue
                }
                val carried = e.from == PlaceFrom.EARLIER_NOTE
                val wrongPlace = e.place != null && i.place != null && norm(i.place) != norm(e.place)
                val wrongAct = e.act != null && i.act != null && !i.act.name.equals(e.act, true)
                wrong.mark(at, wrongPlace || wrongAct || (i.kind !in e.kinds && i.kind != RecordKind.OTHER))
                missing.mark(at, (e.act?.isNotEmpty() == true && i.act == null) || (e.place?.isNotEmpty() == true && i.place == null && !carried))
                e.things?.forEach { t -> missedThings.mark("$at:$t", i.things.none { holds(it, t) }) }
                // Those a correction took were said in the note it corrects.
                if (i.from != PlaceFrom.CORRECTED) i.things.forEach { t -> unsaid.mark("$at:$t", !ExtractionChecks.quoteInText(t, c.text)) }
                val purchase = i.act == Act.BOUGHT || e.act.equals("bought", true)
                val did = setOf(RecordKind.EVENT)
                val toDo = setOf(RecordKind.TASK, RecordKind.SOMEDAY)
                confused.mark(
                    at, purchase && ((i.kind in toDo && e.kinds == did) || (i.kind in did && e.kinds.all { it in toDo }) || (i.act == Act.BOUGHT && i.kind in did && e.act == "")),
                )
                if (e.now == false) falseNow.mark(at, i.now == true)
                if (e.now == true) lateNow.mark(at, i.now != true)
                if (e.placeKinds != null && i.place != null && !wrongPlace) {
                    parent.mark(at, i.placeKinds.any { k -> e.placeKinds.none { group(it) == group(k) } })
                    kind.mark(at, i.placeKinds.any { it !in e.placeKinds })
                    noKind.mark(at, i.placeKinds.isEmpty())
                }
                if (e.day != null) {
                    val want = if (e.day == "last_week") f.noteDay.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1) else f.noteDay.plusDays(e.day.toLong())
                    day.mark(at, i.day != want.toEpochDay())
                }
                if (e.from != null || e.link != null) from.mark(at, (e.from != null && i.from != e.from) || (e.link != null && i.link != e.link))
                if (e.remind != null) remind.mark(at, i.remind != e.remind)
                if (e.atPlace != null) atPlace.mark(at, i.atPlace == null || !holds(i.atPlace, e.atPlace))
            }
        }
        val measured = floors.any { it.of > 0 }
        val complete = byPhone.isEmpty() && cases.all { it.id in byId }
        val passed = measured && complete && floors.all { it.ok(it.bad.size, it.of) }
        fun line(t: Tally, mark: String) = "$mark ${t.name}: ${t.bad.size} of ${t.of}" + (if (t.limit.isEmpty()) "" else " (${t.limit})") + if (t.bad.isEmpty()) "" else "  ${t.bad.joinToString()}"
        val lines = floors.map { line(it, if (it.ok(it.bad.size, it.of)) "ok  " else "FAIL") } + listOf(missing, noKind, lateNow, day, from, remind, atPlace).map { line(it, "    ") } +
            listOfNotNull(
                byPhone.takeIf { it.isNotEmpty() }?.let { "     filed by the phone, not marked: ${it.joinToString()}" },
                cases.count { it.id !in byId }.takeIf { it > 0 }?.let { "     not run: $it" },
                if (passed) "every floor is met" else "not every floor is met",
            )
        return Report(lines, passed)
    }
}
