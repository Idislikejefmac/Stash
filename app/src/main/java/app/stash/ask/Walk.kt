package app.stash.ask

import app.stash.data.Act
import app.stash.data.TaskItem
import app.stash.domain.CommonWords
import app.stash.domain.NameKind
import app.stash.domain.NameLikeness
import app.stash.domain.RecordKind
import app.stash.domain.Searcher
import app.stash.domain.SubjectResolver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections

/** The place a question names: one place, or any place of a kind ("any grocery store"). */
sealed interface PlaceAsked {
    val said: String

    data class Named(override val said: String) : PlaceAsked
    data class OfKind(val kind: NameKind, override val said: String) : PlaceAsked
}

/**
 * Card 53: a question answered by walking the filed items ([Router.walk]). It is tried before every [Route], and one
 * that finds nothing filed to walk leaves the question to them, as if this were not here.
 */
sealed interface Walk {
    /** Kept in the answer trace. */
    val name: String

    /** What was asked about, for the count of Private notes. */
    val words: String

    /** "What did I last buy at Costco", "when was I last at Costco". */
    data class LastAt(val place: PlaceAsked, val act: Act) : Walk {
        override val name get() = "last_at"
        override val words get() = place.said
    }

    /** "When did I last buy chicken (at Costco)". [plain]: the verb can only mean [act] ("buy", not "get"). */
    data class LastOf(val thing: String, val place: PlaceAsked?, val act: Act, val plain: Boolean) : Walk {
        override val name get() = "last_of"
        override val words get() = listOfNotNull(thing, place?.said).joinToString(" ")
    }

    /** "What did I buy at any grocery store"; with no [act], "which grocery stores". A list, never a claim. */
    data class ByKind(val place: PlaceAsked.OfKind, val act: Act?) : Walk {
        override val name get() = "by_kind"
        override val words get() = place.said
    }
}

/** What the filer says of a record (cards 51 and 52), beside the plain fields of a [NoteRow]. */
data class Filed(
    /** False: the model has not filed it, so [act], [day] and [things] say nothing. */
    val byFiler: Boolean,
    val act: Act? = null,
    /** `LocalDate.toEpochDay`. Any number may be here after a restore. */
    val day: Long? = null,
    val whenSaid: String? = null,
    /** False when the filer was unsure of the item. */
    val sure: Boolean = true,
    val placeId: String? = null,
    /** He did not name the place. */
    val placeGuessed: Boolean = false,
    /** Name ids, in the order said. */
    val things: List<String> = emptyList(),
    /** The record this one replaces. */
    val replaces: String? = null,
    /** The record this one would correct, once he answers. */
    val mayCorrect: String? = null,
    /**
     * Card 62, for a place carried from an earlier note: how long before he made that note, and its record. Both null when
     * that record no longer says the place.
     */
    val placeEarlierMs: Long? = null,
    val placeEarlierRecord: String? = null,
    /** Card 62: he spoke as being there, or as just having been. */
    val now: Boolean = false,
)

/** Card 62. */
object WalkRules {
    /** Whether a place he said in a note just before counts as said. The owner said yes (2026-12-26). */
    const val EARLIER_PLACE_LEADS = true

    const val SAID_EARLIER_MS = 60 * 60_000L
}

/** A place or thing name. [rootId] is the name it was merged into, or itself; [name] and [kinds] are that one's. */
data class NameRow(val id: String, val rootId: String, val isPlace: Boolean, val name: String, val spellings: List<String>, val kinds: List<NameKind>)

/** One filed item an answer rests on. [day] is null when he gave no single day ([whenSaid] is then his words). */
data class Walked(
    val row: NoteRow, val day: LocalDate?, val saidOn: LocalDate, val whenSaid: String?, val place: String?, val things: List<String>,
    /** Card 62: the note in which he said [place], when it was not this one. */
    val placeEarlier: NoteRow? = null,
)

/** Why a note may change the answer above it. */
enum class Doubt { UNSORTED, GUESSED_PLACE, NO_PLACE, NO_DAY, CORRECTS, NO_KIND, MENTIONS }

/**
 * [strong]: it could well be the answer, so the headline says so. [name] is the place or thing it is about. [whole]: the
 * words that raised it are in no item's quote, so the line shows the whole note (card 55).
 */
data class DoubtNote(val row: NoteRow, val why: Doubt, val name: String, val strong: Boolean = true, val whole: Boolean = false)

sealed interface WalkFound {
    /** [heads]: every item of the newest day. [tookAs]: the name in the notes that the asked one only sounds like. */
    data class Last(val heads: List<Walked>, val place: String?, val doubts: List<DoubtNote>, val counted: List<String>, val unsorted: Int, val tookAs: String?) : WalkFound

    /** No note says it, though there are purchases there. [other] is the newest of them. */
    data class None(val place: String, val other: Walked, val todos: List<TaskItem>, val doubts: List<DoubtNote>, val tookAs: String?) : WalkFound

    /** By name, newest first. An entry with no items is a name only. */
    data class ListOf(val groups: List<Pair<String, List<Walked>>>, val more: Int, val unsorted: Int) : WalkFound
}

/**
 * The three walks of `docs/KINDS_DESIGN.md` section 4. Pure. The caller decides what may be in [rows], [names] and
 * [tasks] (Private ones are already left out); a record another one replaces is still there, marked.
 *
 * A record heads an answer only when the model filed it and was sure, he named the place himself, and it has a day.
 * With [earlierPlaceLeads] a place he named in a note just before counts too (card 62).
 * Every other note that could be a later one is given as a [DoubtNote]. Null: nothing to walk, or no safe answer.
 */
class Walks(
    private val rows: List<NoteRow>,
    private val names: List<NameRow>,
    private val tasks: List<TaskItem>,
    private val today: LocalDate,
    private val zone: ZoneId,
    private val earlierPlaceLeads: Boolean = WalkRules.EARLIER_PLACE_LEADS,
) {
    companion object {
        const val MAX_DOUBTS = 3
        const val MAX_LISTED = 8

        /** A purchase or a meal at a place is a visit too. */
        private val VISITS = setOf(Act.VISITED, Act.BOUGHT, Act.ATE_OR_DRANK)
        private val EARLIEST = LocalDate.of(1900, 1, 1).toEpochDay()
        private val BEFORE_A_PLACE = setOf("at", "from", "to", "in", "near")
        private val WORD = Regex("[\\p{L}\\p{N}]+")

        private fun plain(s: String) = s.replace("'", "").replace("\u2019", "")
        private fun key(s: String) = SubjectResolver.normalise(plain(s))
        private fun words(s: String) = Searcher.tokens(plain(s))
        private val ADDS_ES = listOf("ches", "shes", "xes", "zes")

        /**
         * What one word of a place's name may be another form of. [Searcher.pluralStem] makes "finche" of "finches", the
         * way speech is written down for "Finch's"; that must stay so for storage and search, so it is put right here.
         * All the readings are kept, since "blanches" may be Blanch's or Blanche's.
         */
        private fun forms(w: String): Set<String> = setOfNotNull(
            w, Searcher.pluralStem(w), w.dropLast(2).takeIf { w.length > 4 && ADDS_ES.any(w::endsWith) },
            w.dropLast(1).takeIf { w.endsWith("sss") }, // "Ross's" without its apostrophe
        )

        /** Whether two names of a place, as words, differ only by a possessive or plural ending: "Finch's", "finches", "Finch". */
        private fun sameName(a: List<String>, b: List<String>) =
            a.size == b.size && a.indices.all { i -> a[i] == b[i] || forms(a[i]).any(forms(b[i])::contains) }
        private fun stems(s: String) = Searcher.tokens(plain(SubjectResolver.displayName(s))).map(Searcher::stem).toSet()
    }

    private val byId = names.associateBy { it.id }
    private val byRecord = rows.filter { it.recordId != null }.associateBy { it.recordId!! }
    private val live = rows.filter { !it.superseded }
    private val byCapture by lazy { rows.groupBy { it.captureId } }
    private val unquoted = mutableMapOf<String, List<String>>()
    private val NoteRow.f: Filed get() = filed ?: Filed(byFiler = false)

    /**
     * Card 62: the note of the same day, at most an hour before [r], in which he said he was at the place [r] is filed at.
     * [r] too must be of that day.
     */
    private fun saidEarlier(r: NoteRow): NoteRow? {
        if (!earlierPlaceLeads || r.f.placeEarlierMs !in 0..WalkRules.SAID_EARLIER_MS) return null
        val day = saidOn(r)
        return byRecord[r.f.placeEarlierRecord]?.takeIf { saidOn(r, it.capturedAt) == day && r.f.day == day.toEpochDay() && saysThere(it) }
    }

    /** He is there, or has just been: not a shop's hours, a plan, or another day. */
    private fun saysThere(r: NoteRow) = r.kind == RecordKind.EVENT && r.f.now && r.f.day == saidOn(r).toEpochDay()

    /** The place is only a guess: he did not say it, there or just before. */
    private fun placeUnsaid(r: NoteRow) = r.f.placeGuessed && saidEarlier(r) == null

    fun run(walk: Walk): WalkFound? {
        return when (walk) {
            is Walk.LastAt -> last(Asked(walk.act, places(walk.place) ?: return null, null))
            is Walk.LastOf -> {
                val thing = stems(walk.thing)
                if (thing.isEmpty() || Searcher.tokens(walk.thing).all(QuestionReader::isFiller)) null
                else {
                    val asked = Asked(walk.act, walk.place?.let { places(it) ?: return null }, thing)
                    last(asked) ?: if (walk.plain && walk.act == Act.BOUGHT) none(asked) else null
                }
            }
            is Walk.ByKind -> list(walk)
        }
    }

    // ---- names

    /**
     * [ids] are the names meant, [alike] others that are nearly spelled or sound the same: never counted as the place,
     * only pointed out. [tookAs] is set when no name is spelled as asked and just one is like it. [spellings] are the
     * words of each name as written.
     */
    private class Places(val ids: Set<String>, val alike: Set<String>, val shown: String?, val tookAs: String?, val ofKind: PlaceAsked.OfKind?, val spellings: List<List<String>>)

    private fun places(asked: PlaceAsked): Places? {
        val all = names.filter { it.isPlace }
        val want = key(asked.said).takeIf { it.isNotEmpty() } ?: return null
        val said = words(SubjectResolver.displayName(asked.said))
        val exact = all.filter { n -> n.spellings.any { sameName(words(SubjectResolver.displayName(it)), said) } }.map { it.rootId }.toSet()
        fun made(roots: Set<String>, alike: Set<String>, tookAs: String?, kind: PlaceAsked.OfKind?): Places {
            // The name spelled as asked comes first: it is the one shown.
            val mine = all.filter { it.rootId in roots }.sortedByDescending { n -> n.spellings.any { key(it) == want } }
            return Places(
                mine.map { it.id }.toSet(), all.filter { it.rootId in alike }.map { it.id }.toSet(), mine.firstOrNull()?.name.takeIf { kind == null }, tookAs, kind,
                (mine.flatMap { it.spellings } + listOfNotNull(kind?.said)).map(::words).filter { it.isNotEmpty() }.distinct(),
            )
        }
        if (asked is PlaceAsked.OfKind) {
            val kinds = asked.kind.withChildren()
            val roots = all.filter { n -> n.kinds.any { it in kinds } }.map { it.rootId }.toSet() + exact
            return if (roots.isEmpty()) null else made(roots, emptySet(), null, asked)
        }
        val like = all.filter { n -> n.rootId !in exact && n.spellings.any { NameLikeness.alike(want, key(it)) } }.map { it.rootId }.toSet()
        return when {
            exact.isNotEmpty() -> made(exact, like, null, null)
            like.size == 1 -> made(like, emptySet(), all.first { it.id == like.single() || it.rootId == like.single() }.name, null)
            else -> null
        }
    }

    private inner class Asked(val act: Act, val place: Places?, val thing: Set<String>?) {
        /** The names of the thing, and every name he joined with one of them ("Same as", card 53c). */
        private val thingNames = thing?.let { t ->
            val roots = names.filter { n -> !n.isPlace && n.spellings.any { stems(it).containsAll(t) } }.map { it.rootId }.toSet()
            names.filter { !it.isPlace && it.rootId in roots }
        }.orEmpty()
        private val thingIds = thingNames.map { it.id }.toSet()

        /** The other words a joined thing goes by: a note that says one says the thing too. */
        private val otherWords = thingNames.groupBy { it.rootId }.values.filter { it.size > 1 }.flatten().flatMap { it.spellings }
            .map(::stems).filter { it.isNotEmpty() && !it.containsAll(thing.orEmpty()) }

        private fun saysThing(text: String) = stems(text).let { said -> said.containsAll(thing.orEmpty()) || otherWords.any(said::containsAll) }

        /** Things named more broadly than asked: "chicken", when chicken breasts were asked about. */
        private val broader = thing?.let { t -> names.filter { n -> !n.isPlace && n.spellings.any { s -> stems(s).let { it.isNotEmpty() && t.containsAll(it) } } }.map { it.id }.toSet() }.orEmpty() - thingIds

        fun done(r: NoteRow) = r.kind == RecordKind.EVENT && if (act == Act.VISITED) r.f.act in VISITS else r.f.act == act
        fun at(r: NoteRow) = place == null || r.f.placeId in place.ids
        fun like(r: NoteRow) = place != null && r.f.placeId != null && r.f.placeId in place.alike
        fun of(r: NoteRow) = thing == null || r.f.things.any { it in thingIds }
        fun matches(r: NoteRow) = done(r) && at(r) && of(r)
        fun placeNotKnown(r: NoteRow) = place?.ofKind != null && r.f.placeId?.let { byId[it] }?.kinds?.isEmpty() == true

        /** May stand as the answer. A guessed place does not matter when no place was asked about: it is then not shown. */
        fun firm(r: NoteRow) = r.f.byFiler && r.f.sure && matches(r) && day(r) != null && !(place != null && placeUnsaid(r))

        fun namesPlace(r: NoteRow) = place != null && (r.f.placeId in place.ids || r.f.placeId in place.alike || place.spellings.any { says(r, it) })
        fun namesThing(r: NoteRow) = thing != null && (of(r) || r.f.things.any { it in broader } || saysThing(text(r)))

        /** Whether the words of its note that no item quotes say the place, or the thing. Only of a filed row. */
        fun placeUnquoted(r: NoteRow) = place != null && place.spellings.any { says(unquoted(r), it) }
        fun thingUnquoted(r: NoteRow) = thing != null && saysThing(unquoted(r).joinToString(" "))

        /**
         * Card 55b: whether [placeUnquoted] could change the answer. It does when nothing of the note is filed as happened
         * there, at a place he named and not since replaced: the words may be all that says he went. With a thing asked it
         * does too when [r] is that thing and that act with no place of its own.
         */
        fun placeUnquotedCounts(r: NoteRow) = placeUnquoted(r) && (
            byCapture.getValue(r.captureId).none { it.kind == RecordKind.EVENT && it.f.placeId in place!!.ids && !it.f.placeGuessed && !it.superseded } ||
                thing != null && done(r) && of(r) && r.f.placeId == null
            )
        fun shownThings(r: NoteRow) = r.f.things.filter { thing == null || it in thingIds }.mapNotNull { byId[it]?.name }.distinct()
    }

    private fun text(r: NoteRow) = if (r.f.byFiler) "${r.title} ${r.quote}" else r.captureText

    /**
     * Card 55: the runs of words of [r]'s note that no item of that note quotes, matched as `ExtractionChecks.quoteInText`
     * does. All of the note when one of the quotes is not in it.
     */
    private fun unquoted(r: NoteRow): List<String> = unquoted.getOrPut(r.captureId) {
        val words = WORD.findAll(r.captureText).toList()
        val said = words.map { it.value.lowercase() }
        val quoted = BooleanArray(words.size)
        for (row in byCapture.getValue(r.captureId)) {
            val quote = Searcher.tokens(row.quote)
            val at = if (quote.isEmpty()) -1 else Collections.indexOfSubList(said, quote)
            if (at < 0) return@getOrPut listOf(r.captureText)
            quoted.fill(true, at, at + quote.size)
        }
        val runs = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            if (quoted[i]) { i++; continue }
            val from = i
            while (i < words.size && !quoted[i]) i++
            runs += r.captureText.substring(words[from].range.first, words[i - 1].range.last + 1)
        }
        runs
    }

    private fun says(r: NoteRow, name: List<String>) = says(listOf(text(r)), name)

    /** Whether one of [texts] says a place's name. One made of ordinary words ("target") only after "at", "from" and the like. */
    private fun says(texts: List<String>, name: List<String>): Boolean {
        if (name.isEmpty()) return false
        val ordinary = name.all { CommonWords.has(Searcher.pluralStem(it)) }
        return texts.map(::words).any { have ->
            have.windowed(name.size).withIndex().any { (i, w) ->
                sameName(w, name) && (!ordinary || have.take(i).dropLastWhile { it == "the" || it == "a" }.lastOrNull() in BEFORE_A_PLACE)
            }
        }
    }

    // ---- days

    /** The day of [r]'s note, or of another moment, in that note's zone. */
    private fun saidOn(r: NoteRow, at: Long = r.capturedAt): LocalDate =
        Instant.ofEpochMilli(at).atZone(r.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone).toLocalDate()

    /** Null for no day, and for one that cannot be right. */
    private fun day(r: NoteRow): LocalDate? = r.f.day?.takeIf { it in EARLIEST..maxOf(today, saidOn(r)).toEpochDay() }?.let(LocalDate::ofEpochDay)

    /** "Last week": the stored day is only the first it could be. */
    private fun loose(r: NoteRow) = r.f.whenSaid != null && r.happenedOn != day(r)?.toString()

    private fun walked(r: NoteRow, things: List<String>) = Walked(
        r, day(r).takeUnless { loose(r) }, saidOn(r), r.f.whenSaid, r.f.placeId?.let { byId[it]?.name }.takeUnless { placeUnsaid(r) }, things, saidEarlier(r),
    )

    private val newestFirst = compareByDescending<NoteRow> { day(it) ?: LocalDate.MIN }.thenByDescending { it.capturedAt }

    // ---- the walks

    private fun last(a: Asked): WalkFound? {
        val firm = live.filter(a::firm).sortedWith(newestFirst)
        val newest = day(firm.firstOrNull() ?: return null)!!
        val heads = firm.filter { day(it) == newest }
        val captures = heads.map { it.captureId }.toSet()
        val headAt = heads.maxOf { it.capturedAt }

        /** Said later, or of a later day. A stored day counts only when it is a certain one. */
        fun newer(r: NoteRow): Boolean {
            val d = if (r.f.byFiler && !loose(r)) day(r) else null
            return if (d != null) d > newest || (d == newest && r.capturedAt > headAt) else r.capturedAt > headAt || saidOn(r) > newest
        }
        val doubts = mutableListOf<DoubtNote>()
        for (r in live) if (r.captureId !in captures && newer(r)) doubt(a, r)?.let { doubts += it }
        doubts += corrections(a, newest) ?: return null
        // What may correct the note a head's place comes from may correct the answer (card 62).
        val headIds = heads.flatMap { listOfNotNull(it.recordId, saidEarlier(it)?.recordId) }.toSet()
        live.filter { it.f.mayCorrect in headIds }.forEach { doubts += DoubtNote(it, Doubt.CORRECTS, "") }
        val shown = chosen(doubts)
        val unsorted = if (a.place?.ofKind == null) 0
        else live.filter { !it.f.byFiler && it.captureId !in captures && newer(it) }.map { it.captureId }.distinct().count { id -> shown.none { it.row.captureId == id } }
        return WalkFound.Last(heads.map { walked(it, a.shownThings(it)) }, a.place?.shown, shown, counted(a.place), unsorted, a.place?.tookAs)
    }

    /** The strongest first, then the newest, one for each note. */
    private fun chosen(l: List<DoubtNote>) = l.sortedWith(compareBy<DoubtNote> { !it.strong }.thenByDescending { it.row.capturedAt })
        .distinctBy { it.row.captureId }.take(MAX_DOUBTS)

    private fun doubt(a: Asked, r: NoteRow): DoubtNote? {
        val f = r.f
        val place = f.placeId?.let { byId[it]?.name } ?: a.place?.shown ?: a.place?.ofKind?.said.orEmpty()
        val thing = a.thing?.let { t -> f.things.mapNotNull { byId[it]?.name }.firstOrNull { stems(it).any(t::contains) } }
        fun about(onPlace: Boolean) = if (onPlace) place else thing ?: "it"
        return when {
            !f.byFiler -> when {
                a.namesPlace(r) -> DoubtNote(r, Doubt.UNSORTED, a.place!!.shown ?: placeSaid(a.place, r.f.placeId) { says(r, it) })
                a.namesThing(r) -> DoubtNote(r, Doubt.UNSORTED, "")
                else -> null
            }
            // Words nothing quotes are nobody's: not even a to-do's.
            a.placeUnquotedCounts(r) -> DoubtNote(r, Doubt.MENTIONS, a.place!!.shown ?: placeSaid(a.place) { says(unquoted(r), it) }, whole = true)
            a.thingUnquoted(r) -> DoubtNote(r, Doubt.MENTIONS, "it", whole = true)
            r.kind == RecordKind.TASK -> null
            a.matches(r) -> when {
                a.place != null && placeUnsaid(r) -> DoubtNote(r, Doubt.GUESSED_PLACE, place)
                day(r) == null || loose(r) -> DoubtNote(r, Doubt.NO_DAY, "")
                else -> DoubtNote(r, Doubt.MENTIONS, about(a.thing == null))
            }
            a.done(r) && a.of(r) && a.placeNotKnown(r) -> DoubtNote(r, Doubt.NO_KIND, place)
            a.done(r) && a.of(r) && a.like(r) -> DoubtNote(r, Doubt.MENTIONS, place)
            a.done(r) && a.thing != null && a.namesThing(r) && a.place != null && f.placeId == null -> DoubtNote(r, Doubt.NO_PLACE, "")
            // The filer may have missed a thing, or what was done.
            a.done(r) && a.at(r) && a.namesThing(r) -> DoubtNote(r, Doubt.MENTIONS, about(false))
            f.act == null && (a.place == null || a.namesPlace(r)) && (a.thing == null || a.namesThing(r)) ->
                DoubtNote(r, Doubt.MENTIONS, about(a.thing == null), strong = r.kind == RecordKind.EVENT)
            else -> null
        }
    }

    /** The place of a kind that a note says, or that it is known to be at ([at]). */
    private fun placeSaid(p: Places, at: String? = null, says: (List<String>) -> Boolean): String =
        names.firstOrNull { n -> n.id in p.ids && (n.id == at || n.spellings.any { says(words(it)) }) }?.name ?: p.ofKind?.let { WalkWords.one(it.said) }.orEmpty()

    /**
     * An item that would have been the answer, or a newer one, but was corrected by a note that names no place ("No, it
     * was turkey"): whether it still counts cannot be told. Null when the note that corrected it may not be shown.
     */
    private fun corrections(a: Asked, since: LocalDate?): List<DoubtNote>? {
        val by = rows.filter { it.f.replaces != null }.associateBy { it.f.replaces!! }
        val out = mutableListOf<DoubtNote>()
        for (old in rows) {
            if (!old.superseded || !a.firm(old) || (since != null && day(old)!! < since)) continue
            var now = by[old.recordId] ?: return null
            val seen = mutableSetOf(old.recordId)
            while (now.superseded && seen.add(now.recordId)) now = by[now.recordId] ?: return null
            if (a.place != null && now.f.placeId == null && (a.thing == null || now.f.things.isEmpty() || a.namesThing(now))) {
                out += DoubtNote(now, Doubt.CORRECTS, "")
            }
        }
        return out
    }

    /** "No note says you bought chicken at Costco": only when purchases there are filed, and no note leaves room for one. */
    private fun none(a: Asked): WalkFound? {
        val place = a.place ?: return null
        val anything = Asked(a.act, place, null)
        val other = live.filter(anything::firm).minWithOrNull(newestFirst) ?: return null
        if (corrections(a, null)?.isEmpty() != true) return null
        val doubts = mutableListOf<DoubtNote>()
        for (r in live) {
            if (r.f.byFiler && (a.placeUnquotedCounts(r) || a.thingUnquoted(r))) return null
            if (!a.namesThing(r) || (r.kind == RecordKind.TASK && r.f.byFiler)) continue
            when {
                r.f.byFiler && r.f.sure && a.matches(r) && placeUnsaid(r) -> doubts += DoubtNote(r, Doubt.GUESSED_PLACE, byId[r.f.placeId]?.name.orEmpty())
                r.f.byFiler && a.done(r) && r.f.placeId == null && !a.namesPlace(r) -> doubts += DoubtNote(r, Doubt.NO_PLACE, "")
                !r.f.byFiler || a.namesPlace(r) || a.placeNotKnown(r) -> return null
            }
        }
        val todos = tasks.filter { t ->
            val r = byRecord[t.record.id]
            r != null && !r.superseded && a.namesThing(r) && (t.task.atPlaceSubjectId in place.ids || a.namesPlace(r))
        }.sortedByDescending { it.capture.createdAt }.take(MAX_DOUBTS)
        return WalkFound.None(place.shown ?: WalkWords.one(place.ofKind!!.said), walked(other, anything.shownThings(other)), todos, chosen(doubts), place.tookAs)
    }

    private fun counted(p: Places?): List<String> =
        if (p?.ofKind == null) emptyList() else live.mapNotNull { it.f.placeId }.filter { it in p.ids }.mapNotNull { byId[it]?.name }.distinct().sorted()

    private fun list(walk: Walk.ByKind): WalkFound? {
        val p = places(walk.place) ?: return null
        val unsorted = live.filter { !it.f.byFiler }.map { it.captureId }.distinct().size
        if (walk.act == null) {
            // One note for each name: the newest that names it.
            val newest = live.sortedByDescending { it.capturedAt }.filter { it.recordId != null && it.f.placeId in p.ids && !it.f.placeGuessed }
                .distinctBy { byId.getValue(it.f.placeId!!).rootId }
            if (newest.isEmpty()) return null
            return WalkFound.ListOf(newest.take(MAX_LISTED).map { byId.getValue(it.f.placeId!!).name to listOf(walked(it, emptyList())) }, maxOf(0, newest.size - MAX_LISTED), unsorted)
        }
        val a = Asked(walk.act, p, null)
        val firm = live.filter(a::firm).sortedWith(newestFirst)
        if (firm.isEmpty()) return null
        val groups = firm.take(MAX_LISTED).groupBy { byId.getValue(it.f.placeId!!).name }.map { (n, l) -> n to l.map { walked(it, a.shownThings(it)) } }
        return WalkFound.ListOf(groups, firm.size - minOf(firm.size, MAX_LISTED), unsorted)
    }
}
