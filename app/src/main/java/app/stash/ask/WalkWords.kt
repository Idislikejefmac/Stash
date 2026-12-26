package app.stash.ask

import app.stash.data.Act
import app.stash.domain.NameKind
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The sentences of card 53's answers. Pure. OWNER REVIEW: every sentence here. Dates come from the phone's own records. */
object WalkWords {
    const val MAY_CHANGE = "A newer note, shown below, may change this."

    private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
    private val DAY_AND_YEAR = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK)

    private fun date(d: LocalDate, today: LocalDate) = (if (d.year == today.year) DAY else DAY_AND_YEAR).format(d)

    /** The day it happened. When he said it another way or on another day, his words too; when he gave no one day, only those. */
    fun day(w: Walked, today: LocalDate): String {
        val said = w.whenSaid?.trim()?.takeIf { it.isNotEmpty() }?.let { "you said \"$it\", on ${date(w.saidOn, today)}" }
        val day = w.day ?: return said ?: date(w.saidOn, today)
        return date(day, today) + if (said != null && day != w.saidOn) " ($said)" else ""
    }

    private fun source(r: NoteRow, age: (NoteRow) -> String) =
        SourceNote(r.recordId ?: r.captureId, r.captureId, r.title, r.quote.ifBlank { r.captureText }, age(r))

    private fun source(d: DoubtNote, age: (NoteRow) -> String) = source(d.row, age).let { if (d.whole) it.copy(quote = d.row.captureText) else it }

    fun doubt(d: DoubtNote): String = when (d.why) {
        Doubt.UNSORTED -> if (d.name.isEmpty()) "A newer note mentions it and is not sorted yet:" else "A newer note mentions ${d.name} and is not sorted yet:"
        Doubt.GUESSED_PLACE -> "Probably at ${d.name} (you did not name the place):"
        Doubt.NO_PLACE -> "This note does not say where:"
        Doubt.NO_DAY -> "This note gives no clear day:"
        Doubt.CORRECTS -> "A later note may correct this:"
        Doubt.NO_KIND -> "At ${d.name}, which has no kind yet:"
        Doubt.MENTIONS -> "A newer note also mentions ${d.name}:"
    }

    private fun extra(lead: String, s: SourceNote) = ExtraLine("$lead ${AnswerWriter.quoted(s)} \u00b7 ${s.age}", s)

    /** Card 62: which note of [l] names each place, for the newest item there that does not. Nothing when every item says its own. */
    private fun earlier(l: List<Walked>): String = l.filter { it.placeEarlier != null }.distinctBy { it.place }.joinToString("") { " " + earlier(it) }

    // OWNER REVIEW (card 62)
    private fun earlier(w: Walked): String {
        val ago = when (val minutes = Math.round((w.row.capturedAt - w.placeEarlier!!.capturedAt) / 60_000.0)) {
            0L -> "just before"
            1L -> "1 minute earlier"
            else -> "$minutes minutes earlier"
        }
        return "You named ${w.place} $ago, in another note."
    }

    /** The items as notes, then the notes their places come from (card 62), each once. */
    private fun sources(l: List<Walked>, age: (NoteRow) -> String) =
        (l.map { it.row } + l.mapNotNull { it.placeEarlier }).distinctBy { it.recordId ?: it.captureId }.map { source(it, age) }

    /** "a grocery store", "an electronics store". */
    fun one(kind: String) = (if (kind.first() in "aeiou") "an " else "a ") + kind

    private fun plural(kind: String) = when {
        kind.endsWith("s") -> kind
        kind.endsWith("y") -> kind.dropLast(1) + "ies"
        else -> kind + "s"
    }

    private fun took(asked: PlaceAsked?, tookAs: String?) = if (tookAs == null || asked == null) "" else "I took \"${asked.said}\" as $tookAs. "

    private fun sorted(n: Int, newer: Boolean) = when (n) {
        0 -> ""
        1 -> if (newer) " 1 newer note is not sorted yet." else " 1 note is not sorted yet."
        else -> if (newer) " $n newer notes are not sorted yet." else " $n notes are not sorted yet."
    }

    /** [usedBy] gives, for each name counted, a note that holds it, so that purging that note blanks the trace. */
    fun answer(walk: Walk, found: WalkFound, today: LocalDate, usedBy: (List<String>) -> List<String>, age: (NoteRow) -> String): Answer = when (found) {
        is WalkFound.Last -> {
            val counted = if (found.counted.isEmpty()) "" else " Counted as ${plural(kindSaid(walk))}: ${found.counted.joinToString(", ")}."
            val lead = took(placeOf(walk), found.tookAs) + if (found.doubts.any { it.strong }) "$MAY_CHANGE " else ""
            Answer(
                lead + claim(walk, found, today) + earlier(found.heads) + counted + sorted(found.unsorted, newer = true),
                sources(found.heads, age), found.doubts.map { extra(doubt(it), source(it, age)) }, usedBy(found.counted),
                counted = counted.isNotEmpty(),
            )
        }
        is WalkFound.None -> {
            walk as Walk.LastOf
            val extras = found.doubts.map { extra(doubt(it), source(it, age)) } +
                extra("The last purchase you noted at ${found.other.place ?: found.place}:", source(found.other.row, age)) +
                listOfNotNull(found.other.placeEarlier?.let { extra(earlier(found.other), source(it, age)) }) +
                found.todos.map { extra("On your list:", SourceNote(it.record.id, it.capture.id, it.record.title, it.record.quote, "")) }
            Answer("${took(walk.place, found.tookAs)}No note says you bought ${walk.thing} at ${found.place}.", emptyList(), extras)
        }
        is WalkFound.ListOf -> {
            walk as Walk.ByKind
            val kinds = plural(walk.place.said)
            val more = if (found.more == 0) "" else " And ${found.more} more."
            val body = if (walk.act == null) "${kinds.replaceFirstChar(Char::uppercase)} in your notes: ${found.groups.joinToString(", ") { it.first }}."
            else "Purchases you noted at $kinds. " + found.groups.joinToString("; ") { (n, l) ->
                "$n: " + l.joinToString(", ") { w -> if (w.things.isEmpty()) day(w, today) else "${w.things.joinToString(", ")} (${day(w, today)})" }
            } + "."
            val items = found.groups.flatMap { it.second }
            Answer(body + more + earlier(items) + sorted(found.unsorted, newer = false), sources(items, age))
        }
    }

    private fun placeOf(w: Walk): PlaceAsked? = when (w) { is Walk.LastAt -> w.place; is Walk.LastOf -> w.place; is Walk.ByKind -> w.place }
    private fun kindSaid(w: Walk): String = (placeOf(w) as? PlaceAsked.OfKind)?.said.orEmpty()

    private fun claim(walk: Walk, f: WalkFound.Last, today: LocalDate): String {
        val on = day(f.heads.firstOrNull { it.day != null } ?: f.heads.first(), today)
        val kind = placeOf(walk) as? PlaceAsked.OfKind
        val at = f.place ?: kind?.let { one(it.said) }
        val places = f.heads.mapNotNull { it.place }.distinct()
        return when (walk) {
            is Walk.LastAt -> {
                val lead = when (walk.act) {
                    Act.BOUGHT -> "The last purchase you noted at $at"
                    Act.ATE_OR_DRANK -> "The last time you noted eating or drinking at $at"
                    else -> "The last time you noted being at $at"
                }
                val what = if (walk.act == Act.VISITED) emptyList() else f.heads.flatMap { it.things }.distinct()
                val where = if (kind == null) "" else places.joinToString(" and ").let { if (what.isEmpty()) it else " at $it" }
                val told = what.joinToString(", ") + where
                if (told.isEmpty()) "$lead: $on." else "$lead: $told. ${on.replaceFirstChar(Char::uppercase)}."
            }
            is Walk.LastOf -> {
                val doing = when (walk.act) { Act.TOOK -> "taking"; Act.ATE_OR_DRANK -> "having"; else -> "buying" }
                val lead = "The last time you noted $doing ${walk.thing}" + if (at == null) "" else " at $at"
                val things = f.heads.flatMap { it.things }.distinct().joinToString(", ")
                val where = if (f.place == null && places.isNotEmpty()) ", at ${places.joinToString(" and ")}" else ""
                "$lead: $on: $things$where."
            }
            is Walk.ByKind -> error("a list has no last")
        }
    }

    /** The kinds that can be asked about by name, one phrase for the whole kind: no "cafe" for restaurants, no "hotel" for travel. */
    val KINDS: Map<String, NameKind> = buildMap {
        fun put(kind: NameKind, vararg said: String) = said.forEach { put(it, kind) }
        put(NameKind.GROCERY_STORE, "grocery store", "grocery shop", "supermarket", "food store")
        put(NameKind.HARDWARE_STORE, "hardware store", "hardware shop")
        put(NameKind.PHARMACY, "pharmacy", "drugstore", "drug store")
        put(NameKind.CLOTHING_STORE, "clothing store", "clothes store", "clothes shop", "clothing shop")
        put(NameKind.ELECTRONICS_STORE, "electronics store", "electronics shop")
        put(NameKind.GENERAL_STORE, "general store")
        put(NameKind.PET_STORE, "pet store", "pet shop")
        put(NameKind.STORE, "store", "shop")
        put(NameKind.RESTAURANT, "restaurant")
        put(NameKind.GAS_STATION, "gas station")
    }

    /** "any grocery stores" as the kind, said in the singular; null when it is not one of [KINDS]. */
    fun kindAsked(said: String): PlaceAsked.OfKind? {
        val s = said.trim().replace(Regex("^(?:any|some|a|an|the|my|all|all the)\\s+(?:of the\\s+)?"), "")
        val one = KINDS.keys.firstOrNull { s == it || s == plural(it) } ?: return null
        return PlaceAsked.OfKind(KINDS.getValue(one), one)
    }
}
