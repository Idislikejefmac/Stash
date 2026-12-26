package app.stash.ask

import app.stash.data.Direction
import app.stash.data.TaskItem
import app.stash.data.TaskState
import app.stash.data.Volatility
import app.stash.domain.PrivateNames
import app.stash.domain.Age
import app.stash.domain.DonePhrase
import app.stash.domain.Outing
import app.stash.domain.OutingToDos
import app.stash.domain.TaskRules
import app.stash.domain.PastForms
import app.stash.domain.ReadingCatalog
import app.stash.domain.ReadingFact
import app.stash.domain.ReadingQuestions
import app.stash.domain.ReadingSession
import app.stash.domain.RecordKind
import app.stash.domain.Searcher
import app.stash.domain.TaskLabels
import app.stash.domain.TaskSections
import app.stash.domain.TaskText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ln

/**
 * One record (or one capture that has no records yet) as the lookups see it: plain values, no Room. The source
 * decides what may be in the list ([LookupSource.notes] with `includeSensitive`); the lookups only rank and shape.
 */
data class NoteRow(
    /** Null for a capture with no live records. */
    val recordId: String?,
    val captureId: String,
    val kind: RecordKind?,
    val title: String,
    val quote: String,
    val captureText: String,
    val capturedAt: Long,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val subjectAliases: List<String> = emptyList(),
    /** The record's place words, or its place subject's name. */
    val place: String? = null,
    val itemSubjectId: String? = null,
    val itemText: String? = null,
    val itemNames: List<String> = emptyList(),
    val whereText: String? = null,
    val personText: String? = null,
    val direction: Direction? = null,
    val saidDateText: String? = null,
    val returnedAt: Long? = null,
    val volatility: Volatility? = null,
    /** An ISO local date he said it happened on, when the extractor worked one out. */
    val happenedOn: String? = null,
    /** Another live record replaces this one (it is history, not current). */
    val superseded: Boolean = false,
    val pictures: Int = 0,
    /** The time zone the note was made in, when it was kept. */
    val zone: String? = null,
    /** The words read from the note's pictures: searched, but never his own words. */
    val pictureText: String = "",
    /** Card 45: a `Topics` key. */
    val topic: String? = null,
    /** Card 53: what the filer says of the record. */
    val filed: Filed? = null,
    /** The filer's added search words (card 45): searched, but never his own words. */
    val otherWords: List<String> = emptyList(),
)

/** What a lookup reads. Implemented over the repositories (`data/AskRepository`); tests may pass their own. */
interface LookupSource {
    /** Every live record (and every capture with none). Private ones, and ones about a Private subject, only if [includeSensitive]. */
    suspend fun notes(includeSensitive: Boolean): List<NoteRow>

    /**
     * The same rows for Private notes only, for two purposes: counting how many also match a question (card 08 item 15),
     * and keeping out of a request every note that has any part here (card 42; ids only). Their words are never shown,
     * sent, spoken or stored by the caller.
     */
    suspend fun privateNotesForCounting(): List<NoteRow>

    /** The names and other names of every Private subject: a note or question that says one is not sent (card 42). */
    suspend fun privateNames(): List<String>

    /** Card 53: every place and thing name, but for Private ones unless [includeSensitive]. */
    suspend fun placeAndThingNames(includeSensitive: Boolean): List<NameRow> = emptyList()

    /** Ids (capture and record) of the indexed documents that hold every word of [words] (each as a prefix). */
    suspend fun textHits(words: String): Set<String>

    /** Changes whenever the full-text index does (card 30): what [SoundIndex] keeps in memory is then dropped. */
    fun indexVersion(): Long = 0

    suspend fun tasks(includeSensitive: Boolean): List<TaskItem>
    suspend fun readingCatalog(includeSensitive: Boolean): ReadingCatalog

    /** Card 64: newer readings with no subject, of a subject's measure ([ReadingRepository.looseAfter]). */
    suspend fun looseReadings(subjectId: String, metricId: String?, after: Long, includeSensitive: Boolean): List<ReadingFact>
    suspend fun latestReadings(metricId: String, n: Int, includeSensitive: Boolean): List<ReadingFact>
    suspend fun latestSession(subjectId: String, includeSensitive: Boolean): ReadingSession?
}

/** A note as an answer shows it: what kind, its title and quote, how old (in words), where, and whether it has a picture. */
data class NoteHit(
    val recordId: String?,
    val captureId: String,
    val kind: RecordKind?,
    val title: String,
    val quote: String,
    val age: String,
    val place: String?,
    val hasPicture: Boolean,
    /** Words of the question this note holds only in its picture's text, as asked. */
    val inPicture: List<String> = emptyList(),
    val topic: String? = null,
) {
    /** The id an answer's sources and the trace keep: the record's, or the capture's when there is no record. */
    val id: String get() = recordId ?: captureId
}

data class TaskHit(val recordId: String, val captureId: String, val title: String, val due: String?, val age: String)

data class OpenTasks(val items: List<TaskItem>, val hits: List<TaskHit>)

data class ReadingHit(
    val recordId: String,
    val captureId: String,
    val subject: String?,
    val metric: String,
    val value: String,
    val unit: String?,
    val age: String,
)

data class Whereabout(
    val recordId: String,
    val captureId: String,
    val item: String,
    val where: String?,
    val person: String?,
    val direction: Direction,
    val age: String,
    val saidDate: String?,
    val quote: String,
)

data class WhereIs(val current: Whereabout, val previous: List<Whereabout>, val stale: Boolean)

data class LoanHit(
    val recordId: String,
    val captureId: String,
    val item: String,
    val person: String?,
    val direction: Direction,
    /** "January 5th" as he said it, or null. */
    val saidDate: String?,
    val age: String,
    val quote: String = "",
)

data class EventHit(val recordId: String, val captureId: String, val title: String, val quote: String, val age: String)

data class AboutSubject(val name: String, val counts: Map<RecordKind, Int>, val newest: Map<RecordKind, List<NoteHit>>) {
    val total: Int get() = counts.values.sum()
}

data class CaptureHit(val captureId: String, val title: String, val text: String, val age: String, val recordIds: List<String>)

/**
 * A search's notes, best first, and how many more shared a word with the question but too little of it to be shown
 * ([near] are the best of those). [share] is how much of the question's word weight the first note holds; [covers] is
 * that it holds every word; [leads] that it is the only note, or scores [Lookups.LEAD_RATIO] times the next one.
 */
data class SearchFound(
    val hits: List<NoteHit>,
    val dropped: Int,
    val near: List<NoteHit> = emptyList(),
    val share: Double = 0.0,
    val covers: Boolean = false,
    val leads: Boolean = false,
    /** Card 30: the words of the question that notes in [hits] or [near] were found to hold by sound. */
    val sounds: List<SoundMatch> = emptyList(),
    /** Beside [hits]: the share of the question's word weight each note holds in its own words, not a picture's. */
    val ownShares: List<Double> = emptyList(),
)

/** A newer note an answer must mention: [about] is the name it shares with the answer, or the task it says is done. */
data class Newer(val about: String, val note: NoteHit)

/** Something an answer is about, for [Lookups.newerMentions]: the note it came from, and what it is called. */
data class AboutThing(val captureId: String, val shown: String, val names: List<String>)

/** The index lookups made for one question, so that each word is asked once however often the question is ranked. */
class WordHits(private val source: LookupSource) {
    private val cache = mutableMapOf<String, Set<String>>()

    suspend fun of(word: String): Set<String> = cache[word] ?: source.textHits(word).also { cache[word] = it }
}

/**
 * The read-only lookups (docs/cards/08 section A). Each takes [includeSensitive] with no default (docs/cards/00 rule 4):
 * a Private note, or a note about a Private subject, is returned only when the caller passes true. No app gate exists
 * yet (card 02), so nothing in the app does. Ages are in words; nothing here returns a timestamp to an answer. Nothing
 * here writes.
 */
class Lookups(
    private val source: LookupSource,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
) {
    private val sound = SoundIndex()

    /** Card 62. Only a test sets it. */
    internal var earlierPlaceLeads = WalkRules.EARLIER_PLACE_LEADS

    companion object {
        const val MAX_NOTES = 8

        /**
         * Card 28: a note must score this share of the question's total word weight to be shown, unless it holds a
         * word of the question that no other note holds. A word no note holds at all counts in that total at
         * [UNSEEN_SHARE] of its weight: it is as likely the asker's own phrasing as the thing asked about. Both were
         * tuned on the scorecard's cases that are not held out.
         */
        const val THRESHOLD = 0.30
        const val UNSEEN_SHARE = 0.75

        /** Card 29: the first note is quoted as the answer only when it scores this many times the second. */
        const val LEAD_RATIO = 1.5

        /**
         * Words whose plural is another thing (spectacles are not a glass): a name holding one is mentioned only by a
         * note that says it that way.
         */
        private val ONLY_PLURAL = setOf("glasses")

        /** Card 29: at most this many newer notes are added about one thing, and under one answer. */
        const val NEWER_PER_THING = 2
        const val MAX_NEWER = 3

        /** How much a matched word counts for where it is found: subject or item, title, quote, elsewhere in the capture. */
        private const val IN_SUBJECT = 1.5
        private const val IN_TITLE = 1.2
        private const val IN_QUOTE = 1.0
        private const val ELSEWHERE = 0.9

        /**
         * Card 30: a word found by sound counts for this much of its weight: less than the same word found by spelling
         * anywhere ([ELSEWHERE]).
         */
        private const val BY_SOUND = 0.8

        /** "Recently" lifts notes this new; it never leaves an older one out. */
        const val RECENT_DAYS = 14L
        private const val RECENT_BOOST = 1.25
        const val STALE_DAILY_DAYS = 2L
        const val STALE_NORMAL_DAYS = 90L
        const val STALE_STORED_DAYS = 365L
        private const val DAY_MS = 86_400_000L

        fun staleAfterDays(v: Volatility?): Long = when (v) {
            Volatility.DAILY -> STALE_DAILY_DAYS
            Volatility.STORED -> STALE_STORED_DAYS
            Volatility.NORMAL, null -> STALE_NORMAL_DAYS
        }

        private val LEAD_ARTICLE = Regex("^(?:my|the|our|a|an)\\s+", RegexOption.IGNORE_CASE)

        /** "my reading glasses" as "reading glasses". */
        fun bare(s: String): String = s.trim().replace(LEAD_ARTICLE, "").trim()

        private val SAID_DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
        private val SAID_DAY_AND_YEAR = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.US)

        /** Words that make "I ... did not" of an event. */
        private val NOT_DONE = setOf("not", "never", "no", "didnt", "havent", "hasnt", "forgot", "couldnt", "wasnt", "cant", "cannot")

        /** What comes between a question's verb and the thing it is about. */
        private val BEFORE_THING = setOf("the", "a", "an", "my", "our", "some", "out", "up", "off", "in", "on", "down", "back", "to", "ever", "last")
    }

    private fun age(t: Long) = Age.describe(t, now())

    private fun localDate(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate()

    /** When it happened: the date he said, else when he said it. */
    private fun eventTime(n: NoteRow): Long = n.happenedOn?.let {
        runCatching { LocalDate.parse(it).atTime(12, 0).atZone(zone()).toInstant().toEpochMilli() }.getOrNull()
    }?.coerceAtMost(n.capturedAt) ?: n.capturedAt

    private fun hit(n: NoteRow, inPicture: List<String> = emptyList()) = NoteHit(
        n.recordId, n.captureId, n.kind, n.title, n.quote, age(n.capturedAt), n.place ?: n.whereText, n.pictures > 0, inPicture, n.topic,
    )

    private fun stems(s: String?): Set<String> = if (s.isNullOrBlank()) emptySet() else TaskText.stems(s)

    /** Both non-empty and one holds all of the other: "glasses" finds "reading glasses", and the reverse. */
    private fun names(want: Set<String>, have: Set<String>) = want.isNotEmpty() && have.isNotEmpty() && (have.containsAll(want) || want.containsAll(have))

    // ---- searchNotes

    /**
     * Up to [MAX_NOTES] notes. [query] may be empty when [place] or [on] is given; its words are read by
     * [QuestionReader], and the caller passes any date range as [on]. Ranking (card 28): each of the question's words
     * the full-text index found counts for how rare it is among the notes, times where in the note it is; a note with
     * too little of the question is left out; then best score, current above superseded, newer above older. With
     * [on] and no words, the newest notes of those days.
     *
     * Card 30: a word of the question that looks like a name and that no note holds is also looked for by sound
     * ([SoundIndex]), judged on the question as typed ([asked]). Such a match scores lower, never makes a note hold
     * every word, and is named in [SearchFound.sounds].
     */
    suspend fun searchNotes(
        query: String?,
        kind: RecordKind? = null,
        on: DateRange? = null,
        place: String? = null,
        hasPicture: Boolean? = null,
        includeSensitive: Boolean,
    ): List<NoteHit> = search(query, kind, on, place, hasPicture, includeSensitive).hits

    /** [searchNotes], also saying how many notes the threshold left out (for the trace). */
    suspend fun search(
        query: String?,
        kind: RecordKind? = null,
        on: DateRange? = null,
        place: String? = null,
        hasPicture: Boolean? = null,
        includeSensitive: Boolean,
        words: WordHits = wordHits(),
        asked: String? = query,
        about: String? = null,
    ): SearchFound = searchUpTo(MAX_NOTES, query, kind, on, place, hasPicture, includeSensitive, words, asked, about = about)

    private suspend fun searchUpTo(
        limit: Int, query: String?, kind: RecordKind?, on: DateRange?, place: String?, hasPicture: Boolean?, includeSensitive: Boolean,
        words: WordHits, asked: String?, about: String? = null,
    ): SearchFound {
        val rows = source.notes(includeSensitive)
        val read = read(query)
        val names = QuestionNames.of(asked.orEmpty(), read.words)
        val ranked = rank(rows, rows, read, words, kind, on, place, hasPicture, names, about)
        val first = ranked.rows.firstOrNull()
        val next = ranked.rows.indices.firstOrNull { ranked.rows[it].captureId != first?.captureId }
        fun shown(n: NoteRow) = hit(n, ranked.inPicture[n].orEmpty())
        return SearchFound(
            hits = ranked.rows.take(limit).map(::shown),
            ownShares = ranked.ownShares.take(limit),
            dropped = ranked.dropped.size,
            near = ranked.dropped.take(limit).map(::shown),
            share = ranked.shares.firstOrNull() ?: 0.0,
            covers = ranked.covers.firstOrNull() ?: false,
            sounds = (ranked.rows.take(limit) + ranked.dropped.take(limit)).flatMap { ranked.sounds[it].orEmpty() }.distinct(),
            leads = first != null && (next == null || (ranked.scores.isNotEmpty() && ranked.scores[0] >= LEAD_RATIO * ranked.scores[next])),
        )
    }

    // ---- when a note was said

    /** "Wed 18 Nov", in the zone the note was made in; with the year when it is not this one. */
    private fun saidDay(t: Long, kept: String?): String {
        val z = kept?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone()
        val day = Instant.ofEpochMilli(t).atZone(z).toLocalDate()
        return (if (day.year == localDate(now()).year) SAID_DAY else SAID_DAY_AND_YEAR).format(day)
    }

    /** Each source with how long ago its note was said and on which day, both from the note's own time. */
    suspend fun stamp(sources: List<SourceNote>, includeSensitive: Boolean): List<SourceNote> {
        if (sources.isEmpty()) return sources
        val byCapture = source.notes(includeSensitive).associateBy { it.captureId }
        return sources.map { s ->
            val n = byCapture[s.captureId] ?: return@map s
            s.copy(age = age(n.capturedAt), date = saidDay(n.capturedAt, n.zone))
        }
    }

    // ---- the walks over filed items (card 53)

    /** The answer to [walk] from the filed items, or null when they give none and the question is to go on as before. */
    suspend fun walk(walk: Walk, today: LocalDate, includeSensitive: Boolean): Answer? {
        val rows = source.notes(includeSensitive)
        if (rows.none { it.filed?.byFiler == true }) return null
        val names = source.placeAndThingNames(includeSensitive)
        val tasks = if (walk is Walk.LastOf && walk.place != null) {
            source.tasks(includeSensitive).filter { (it.task.state == TaskState.OPEN || it.task.state == TaskState.SNOOZED) && !TaskSections.isFolded(it) }
        } else emptyList()
        var found = Walks(rows, names, tasks, today, zone(), earlierPlaceLeads).run(walk) ?: return null
        if (found is WalkFound.Last && !includeSensitive && found.doubts.any { it.whole }) {
            // A note with an item that is Private is quoted by the item that is not, never whole (card 55).
            val hidden = source.privateNotesForCounting().map { it.captureId }.toSet()
            found = found.copy(doubts = found.doubts.map { if (it.row.captureId in hidden) it.copy(whole = false) else it })
        }
        // "No note says" would not be true of a Private one, which may not be spoken of.
        if (found is WalkFound.None && privateMatchCount((walk as Walk.LastOf).thing) > 0) return null
        fun usedBy(counted: List<String>) = counted.mapNotNull { name ->
            val ids = names.filter { it.name == name }.map { it.id }.toSet()
            rows.filter { it.filed?.placeId in ids }.maxByOrNull { it.capturedAt }?.captureId
        }
        val tasksAt = tasks.associate { it.record.id to it.capture.createdAt }
        val a = WalkWords.answer(walk, found, today, ::usedBy) { age(it.capturedAt) }
        // Only the "On your list" lines are still without an age: a to-do can also be pointed out as a newer note.
        return a.copy(extras = a.extras.map { e -> tasksAt[e.source.id]?.takeIf { e.source.age.isEmpty() }?.let { t -> e.copy(text = e.text + age(t), source = e.source.copy(age = age(t))) } ?: e })
    }

    // ---- newer notes (card 29)

    /**
     * For each thing an answer is about, the newest notes made after the one it came from that mention it (by one of
     * its names, or the same subject) and are not among the answer's sources. Such a note may change the answer,
     * whether or not it was understood.
     */
    suspend fun newerMentions(things: List<AboutThing>, sourceCaptures: Set<String>, includeSensitive: Boolean): List<Newer> {
        val rows = source.notes(includeSensitive)
        val used = sourceCaptures.toMutableSet()
        val out = mutableListOf<Newer>()
        for (thing in things) {
            val from = rows.filter { it.captureId == thing.captureId }
            val since = from.firstOrNull()?.capturedAt ?: continue
            val subjects = from.flatMap { listOfNotNull(it.itemSubjectId, it.subjectId) }.toSet()
            // Each name as its stems, with the words in it that must be said as they are.
            val wanted = thing.names.map { name -> stems(bare(name)) to Searcher.tokens(name).filter { it in ONLY_PLURAL } }
                .filter { it.first.isNotEmpty() }
            rows.filter { n -> n.captureId !in used && n.capturedAt > since }
                .filter { n ->
                    listOfNotNull(n.itemSubjectId, n.subjectId).any { it in subjects } ||
                        listOfNotNull(n.captureText, n.title, n.quote, n.itemText).joinToString(" ").let { text ->
                            val have = stems(text)
                            val said = Searcher.tokens(text).toSet()
                            wanted.any { (all, asSaid) -> have.containsAll(all) && said.containsAll(asSaid) }
                        }
                }
                .sortedByDescending { it.capturedAt }.distinctBy { it.captureId }
                .take(minOf(NEWER_PER_THING, MAX_NEWER - out.size).coerceAtLeast(0))
                .forEach { n ->
                    used += n.captureId
                    out += Newer(thing.shown, hit(n))
                }
        }
        return out
    }

    /** What a "when did I last" question is about: its words after the verb ("change the furnace filter": "furnace filter"). */
    fun thingAsked(query: String): String {
        val words = Searcher.tokens(query)
        val rest = words.drop(1).dropWhile { it in BEFORE_THING }
        return rest.ifEmpty { words }.joinToString(" ")
    }

    /** For each task, the newest later note that says it was done, if any (card 29). Nothing is changed. */
    suspend fun saidDone(tasks: List<TaskItem>, includeSensitive: Boolean): Map<String, Newer> {
        if (tasks.isEmpty()) return emptyMap()
        val rows = source.notes(includeSensitive).sortedByDescending { it.capturedAt }
        return tasks.mapNotNull { t ->
            val done = rows.firstOrNull {
                it.captureId != t.capture.id && it.capturedAt > t.capture.createdAt && it.kind != RecordKind.TASK &&
                    DonePhrase.says(t.record.title, it.quote.ifBlank { it.captureText })
            } ?: return@mapNotNull null
            t.record.id to Newer(t.record.title, hit(done))
        }.toMap()
    }

    /** [search]'s notes that hold every word of [query], none of them only among the filer's added words. */
    suspend fun searchHolding(query: String, on: DateRange?, includeSensitive: Boolean, words: WordHits = wordHits()): List<NoteHit> {
        val rows = source.notes(includeSensitive)
        val ranked = rank(rows, rows, read(query), words, null, on, null, null)
        return ranked.rows.filterIndexed { i, n -> ranked.covers.getOrElse(i) { false } && n !in ranked.added }.take(MAX_NOTES)
            .map { hit(it, ranked.inPicture[it].orEmpty()) }
    }

    /** A new cache of index lookups, for ranking one question more than once. */
    fun wordHits() = WordHits(source)

    /** What [question] asks about, with its time words read against today on this phone. */
    fun read(question: String?): QuestionRead = QuestionReader.read(question.orEmpty(), localDate(now()))

    /** How many Private notes (counted by capture) match [query]. A number only: no words leave this function. */
    suspend fun privateMatchCount(query: String, on: DateRange? = null, words: WordHits = wordHits()): Int {
        val private = source.privateNotesForCounting()
        if (private.isEmpty()) return 0
        // How rare a word is, is judged over every note: among a few Private ones alone it would mean little.
        val all = source.notes(includeSensitive = false) + private
        return rank(private, all, read(query), words, null, on, null, null).rows.map { it.captureId }.distinct().size
    }

    /**
     * [scores], [shares] and [covers] go with [rows]; [dropped] are the notes under the threshold, best first. [sounds]
     * is what was heard in a note, for the notes matched by sound.
     */
    private class Ranked(
        val rows: List<NoteRow>,
        val dropped: List<NoteRow>,
        val scores: List<Double> = emptyList(),
        val shares: List<Double> = emptyList(),
        val covers: List<Boolean> = emptyList(),
        val sounds: Map<NoteRow, List<SoundMatch>> = emptyMap(),
        /** Beside [rows], like [shares], but counting only what the note's own words hold. */
        val ownShares: List<Double> = emptyList(),
        /** The question's words a note holds only in its picture's text, for the notes that do. */
        val inPicture: Map<NoteRow, List<String>> = emptyMap(),
        /** The indices of the question's words a note holds only among the filer's added words, for the notes that do. */
        val added: Map<NoteRow, List<Int>> = emptyMap(),
    )

    /**
     * [rows] are ranked; [corpus] is what a word's rarity is measured over. [names] may be matched by sound; none are
     * unless the caller gives them (never when counting Private notes). [about] is the thing a "when did I
     * last" or "did I" question asks of: a note that holds words of the question only among the filer's added words
     * ([NoteRow.otherWords]), and none of the thing's, is left out, not even one of the closest. Otherwise an added word
     * ranks as a word found elsewhere in the note: counting it for less lost notes that loose questions found (log,
     * 2026-12-25).
     */
    private suspend fun rank(
        rows: List<NoteRow>,
        corpus: List<NoteRow>,
        read: QuestionRead,
        hits: WordHits,
        kind: RecordKind?,
        on: DateRange?,
        place: String?,
        hasPicture: Boolean?,
        names: List<Name> = emptyList(),
        about: String? = null,
    ): Ranked {
        val words = read.words
        if (words.isEmpty() && on == null && place.isNullOrBlank()) return Ranked(emptyList(), emptyList())
        val wantPlace = stems(place)
        val candidates = rows.filter { n ->
            (kind == null || n.kind == kind) &&
                (on == null || localDate(n.capturedAt) in on || n.happenedOn?.let { d -> runCatching { LocalDate.parse(d) in on }.getOrDefault(false) } == true) &&
                (wantPlace.isEmpty() || names(wantPlace, stems(n.place)) || names(wantPlace, stems(n.whereText))) &&
                (hasPicture == null || (n.pictures > 0) == hasPicture)
        }
        // A day and no words: every note of that day is a whole match.
        if (words.isEmpty()) return candidates.sortedByDescending { it.capturedAt }.let { all -> Ranked(all, emptyList(), shares = all.map { 1.0 }) }

        fun holds(n: NoteRow, found: Set<String>) = n.captureId in found || (n.recordId != null && n.recordId in found)
        // The index is asked for the word as said: it stems it itself.
        val found = words.map { hits.of(it.said) }
        val total = corpus.map { it.captureId }.distinct().size
        val counts = found.map { f -> corpus.filter { holds(it, f) }.map { it.captureId }.distinct().size }
        // BM25's inverse document frequency: a word in no note weighs most, one in every note almost nothing.
        val weights = counts.map { df -> ln(1.0 + (total - df + 0.5) / (df + 0.5)) }
        val needed = THRESHOLD * weights.indices.sumOf { if (counts[it] == 0) UNSEEN_SHARE * weights[it] else weights[it] }
        val recentFrom = now() - RECENT_DAYS * DAY_MS

        fun stemmed(parts: List<String?>) = parts.filterNotNull().flatMap { Searcher.tokens(it) }.map(Searcher::stem)

        val whole = weights.sum()
        val dropped = mutableListOf<Scored>()
        // Card 30: only a word that no note holds as written is listened for.
        val unfound = words.indices.filter { counts[it] == 0 }.toSet()
        val version = source.indexVersion()
        val sounds = mutableMapOf<NoteRow, List<SoundMatch>>()
        val pictured = mutableMapOf<NoteRow, List<Int>>()
        val added = mutableMapOf<NoteRow, List<Int>>()
        // By capture: the index answers for a whole capture, so a record also matches by another record's added words.
        val guessedIn = corpus.filter { it.otherWords.isNotEmpty() }.groupBy({ it.captureId }, { it.otherWords })
            .mapValues { (_, lists) -> stemmed(lists.flatten()) }
        // The question's words that are the thing asked of.
        val thing = about?.let { a -> Searcher.tokens(a).map(Searcher::stem).toSet() }.orEmpty().let { t -> words.indices.filter { words[it].stem in t } }
        val scored = candidates.mapNotNull { n ->
            val matched = words.indices.filter { holds(n, found[it]) }
            val heard = if (unfound.isEmpty()) emptyList() else names.mapNotNull { sound.find(it, unfound, n, version) }
            val bySound = heard.flatMap { it.first }.distinct()
            if (matched.isEmpty() && bySound.isEmpty()) return@mapNotNull null
            if (heard.isNotEmpty()) sounds[n] = heard.map { it.second }
            val fields = listOf(
                IN_SUBJECT to stemmed(listOf(n.subjectName, n.itemText) + n.itemNames + n.subjectAliases),
                IN_TITLE to stemmed(listOf(n.title)),
                IN_QUOTE to stemmed(listOf(n.quote)),
            )
            if (n.pictureText.isNotBlank()) {
                // A title made for a note with no words may come from the picture, so then it does not count as his.
                val own = stemmed(
                    listOf(n.captureText, n.quote, n.title.takeIf { n.captureText.isNotBlank() }, n.subjectName, n.itemText, n.place, n.whereText, n.personText) +
                        n.itemNames + n.subjectAliases,
                )
                val picture = stemmed(listOf(n.pictureText))
                val only = matched.filter { i -> own.none { it.startsWith(words[i].stem) } && picture.any { it.startsWith(words[i].stem) } }
                if (only.isNotEmpty()) pictured[n] = only
            }
            val guessed = guessedIn[n.captureId]
            val addedOnly = if (guessed == null) emptyList() else {
                val own = stemmed(
                    listOf(n.captureText, n.quote, n.title, n.subjectName, n.itemText, n.place, n.whereText, n.personText, n.pictureText) +
                        n.itemNames + n.subjectAliases,
                )
                matched.filter { i -> guessed.any { it.startsWith(words[i].stem) } && own.none { it.startsWith(words[i].stem) } }
            }
            if (addedOnly.isNotEmpty()) added[n] = addedOnly
            // Only the filer's guesses, and none of them for the thing asked of: the note is about something else.
            if (thing.isNotEmpty() && bySound.isEmpty() && matched.all { it in addedOnly } && matched.none { it in thing }) return@mapNotNull null
            val score = matched.sumOf { i ->
                val stem = words[i].stem
                weights[i] * (fields.firstOrNull { (_, have) -> have.any { it.startsWith(stem) } }?.first ?: ELSEWHERE)
            } + bySound.sumOf { weights[it] * BY_SOUND }
            if (score < needed && matched.none { counts[it] == 1 }) {
                // Nothing but a sound, and too little of the question: not even one of the closest.
                if (matched.isEmpty()) return@mapNotNull null
                dropped += Scored(n, score, matched)
                return@mapNotNull null
            }
            Scored(n, if (read.recent && n.capturedAt >= recentFrom) score * RECENT_BOOST else score, matched)
        }
        val best = compareByDescending<Scored> { it.score }
            .thenBy { if (it.row.superseded) 1 else 0 }
            .thenByDescending { it.row.capturedAt }
        val ordered = scored.sortedWith(best)
        return Ranked(
            rows = ordered.map { it.row },
            dropped = dropped.sortedWith(best).map { it.row },
            scores = ordered.map { it.score },
            shares = ordered.map { o -> if (whole == 0.0) 0.0 else o.matched.sumOf { weights[it] } / whole },
            covers = ordered.map { it.matched.size == words.size },
            sounds = sounds,
            ownShares = ordered.map { o ->
                val own = o.matched - (pictured[o.row].orEmpty() + added[o.row].orEmpty()).toSet()
                if (whole == 0.0) 0.0 else own.sumOf { weights[it] } / whole
            },
            inPicture = pictured.mapValues { (_, l) -> l.map { words[it].said } },
            added = added,
        )
    }

    private class Scored(val row: NoteRow, val score: Double, val matched: List<Int>)

    // ---- the lists (card 48)

    /**
     * Every list at once, each in its order. A list is a query over what is stored: notes and tasks Private by the
     * source's rule are left out unless [includeSensitive], and so is an item a later one replaces.
     */
    suspend fun allLists(includeSensitive: Boolean): Map<ListKind, List<ListItem>> {
        val rows = source.notes(includeSensitive)
        val replaced = rows.filter { it.superseded }.mapNotNull { it.recordId }.toSet()
        val tasks = source.tasks(includeSensitive).filter {
            (it.task.state == TaskState.OPEN || it.task.state == TaskState.SNOOZED) && !TaskSections.isFolded(it) && it.record.id !in replaced
        }.map {
            ListItem(it.record.id, it.capture.id, it.record.title, it.record.quote, it.capture.createdAt, it.capture.zone, it.record.topic, it)
        }
        fun of(kind: RecordKind) = rows.filter { it.kind == kind && it.recordId != null && !it.superseded }
            .sortedByDescending { it.capturedAt }
            .map { ListItem(it.recordId!!, it.captureId, it.title, it.quote, it.capturedAt, it.zone, it.topic) }
        val (reminders, todo) = tasks.partition { it.task!!.task.remind }
        return mapOf(
            ListKind.TO_DO to todo.sortedByDescending { it.capturedAt },
            ListKind.REMINDERS to reminders.sortedWith(ReminderOrder.comparator(zone())),
            ListKind.IDEAS to of(RecordKind.IDEA),
            ListKind.MUSINGS to of(RecordKind.MUSING),
            ListKind.SOMEDAY to of(RecordKind.SOMEDAY),
        )
    }

    /** One list, of one [topic] (a `Topics` key) when given. */
    suspend fun listOf(kind: ListKind, topic: String? = null, includeSensitive: Boolean): List<ListItem> =
        allLists(includeSensitive).getValue(kind).filter { topic == null || it.topic == topic }

    // ---- openTasks

    /** Open tasks (not put off, not folded into another), optionally about a subject or at a place. */
    suspend fun openTasks(subject: String?, atPlace: String?, includeSensitive: Boolean): OpenTasks {
        val wantSubject = stems(subject)
        val wantPlace = stems(atPlace)
        val items = source.tasks(includeSensitive).filter { i ->
            i.task.state == TaskState.OPEN && !TaskSections.isFolded(i) &&
                (wantPlace.isEmpty() || isFor(wantPlace, i)) &&
                (wantSubject.isEmpty() || names(wantSubject, stems(i.record.title)) || wantSubject.all { it in stems(i.record.title + " " + i.record.quote) })
        }
        return OpenTasks(items, items.map { TaskHit(it.record.id, it.capture.id, it.record.title, TaskLabels.dueWords(it), age(it.capture.createdAt)) })
    }

    /** An outing ("when I leave the house") is not a place of that name. */
    private fun isFor(place: Set<String>, i: TaskItem) = !Outing.isAny(i.task.atPlaceText) && names(place, stems(i.task.atPlaceText))

    /**
     * Card 59: the open to-dos (as [openTasks] has them) for any outing and, given a place he is at, for that place under
     * every name merged with it. In the order of the "To do" screen. A Private place is no place here.
     */
    suspend fun outingToDos(placeId: String?, includeSensitive: Boolean): OutingToDos {
        val order = TaskRules.comparator(localDate(now()))
        val open = openTasks(null, null, includeSensitive).items.sortedWith { a, b -> order.compare(a.task, b.task) }
        val names = if (placeId == null) emptyList() else source.placeAndThingNames(includeSensitive).filter { it.isPlace }
        val root = names.firstOrNull { it.id == placeId }?.rootId
        val same = names.filter { root != null && it.rootId == root }
        val ids = same.map { it.id }.toSet()
        val spellings = same.flatMap { it.spellings }.map(::stems).filter { it.isNotEmpty() }
        val (outings, rest) = open.partition { Outing.isAny(it.task.atPlaceText) }
        return OutingToDos(
            place = same.firstOrNull()?.name,
            atPlace = rest.filter { i -> i.task.atPlaceSubjectId in ids || spellings.any { isFor(it, i) } },
            anyOuting = outings,
        )
    }

    // ---- readings

    suspend fun catalog(includeSensitive: Boolean): ReadingCatalog = source.readingCatalog(includeSensitive)

    /** The newest [n] values of one metric, newest first. */
    suspend fun metricReadings(metricId: String, n: Int, includeSensitive: Boolean): List<ReadingFact> =
        source.latestReadings(metricId, n, includeSensitive)

    suspend fun lastSession(subjectId: String, includeSensitive: Boolean): ReadingSession? = source.latestSession(subjectId, includeSensitive)

    /** Card 64: the readings with no subject that are newer than the answer [after] would give; newest first. */
    suspend fun looseReadings(subjectId: String, metricId: String?, after: Long, includeSensitive: Boolean): List<ReadingFact> =
        source.looseReadings(subjectId, metricId, after, includeSensitive)

    /**
     * Card 08's `readings(subject, metric?, lastN = 5)`: by name. With a metric, its newest [lastN] values (the subject
     * picks between two metrics of the same name); without one, the subject's newest session. Card 64: asked of a
     * subject, newer readings of the same measure that have no subject come first, with their subject null.
     */
    suspend fun readings(subject: String?, metric: String?, lastN: Int = 5, includeSensitive: Boolean): List<ReadingHit> {
        val cat = source.readingCatalog(includeSensitive)
        val subjectNorm = subject?.let(ReadingQuestions::norm)?.takeIf { it.isNotEmpty() }
        if (!metric.isNullOrBlank()) {
            val m = ReadingQuestions.norm(metric)
            val matches = cat.metrics.filter { mi -> (listOf(mi.label, mi.key) + mi.aliases).any { ReadingQuestions.norm(it) == m } }
                .filter { subjectNorm == null || it.subjectName?.let(ReadingQuestions::norm) == subjectNorm }
            val chosen = matches.maxByOrNull { it.lastAt } ?: return emptyList()
            val rows = source.latestReadings(chosen.metricId, lastN.coerceIn(1, 20), includeSensitive)
            val loose = if (subjectNorm == null) emptyList() else {
                val first = rows.firstOrNull()
                first?.subjectId?.let { looseReadings(it, chosen.metricId, first.measuredAt, includeSensitive) }.orEmpty()
            }
            return (loose.take(lastN.coerceIn(1, 20)) + rows).map(::readingHit)
        }
        val s = cat.subjects.filter { si -> (listOf(si.name) + si.aliases).any { ReadingQuestions.norm(it) == subjectNorm } }
            .maxByOrNull { it.lastAt } ?: return emptyList()
        val session = source.latestSession(s.subjectId, includeSensitive) ?: return emptyList()
        val loose = looseReadings(s.subjectId, null, session.measuredAt, includeSensitive)
        return (loose.take(lastN.coerceIn(1, 20)) + session.rows).map(::readingHit)
    }

    fun readingHit(f: ReadingFact) = ReadingHit(f.recordId, f.captureId, f.subjectName, f.metricLabel, f.valueText, f.unit, age(f.measuredAt))

    // ---- whereIs

    /** Where [item] is now, with up to 2 earlier places, and whether that is old for this kind of thing (card 08 A3). */
    suspend fun whereIs(item: String, includeSensitive: Boolean): WhereIs? {
        val want = stems(bare(item))
        if (want.isEmpty()) return null
        val rows = source.notes(includeSensitive).filter { it.recordId != null && it.direction != null && it.itemText != null }
        val matching = rows.filter { n -> (listOf(n.itemText) + n.itemNames).any { names(want, stems(it)) } }
            .sortedWith(compareBy<NoteRow> { if (it.superseded) 1 else 0 }.thenByDescending { it.capturedAt })
        val first = matching.firstOrNull() ?: return null
        val key = first.itemSubjectId ?: ReadingQuestions.norm(first.itemText!!)
        val same = matching.filter { (it.itemSubjectId ?: ReadingQuestions.norm(it.itemText!!)) == key }.sortedByDescending { it.capturedAt }
        val current = same.firstOrNull { !it.superseded } ?: same.first()
        val previous = same.filter { it !== current }.take(2)
        val days = (now() - current.capturedAt) / DAY_MS
        return WhereIs(whereabout(current), previous.map(::whereabout), days > staleAfterDays(current.volatility))
    }

    private fun whereabout(n: NoteRow) = Whereabout(
        n.recordId!!, n.captureId, n.itemText!!, n.whereText, n.personText, n.direction!!, age(n.capturedAt), n.saidDateText, n.quote,
    )

    // ---- loans

    /** Things lent or borrowed and not back yet, newest first; optionally to or from [person], or of [item]. */
    suspend fun loans(person: String?, includeSensitive: Boolean, item: String? = null): List<LoanHit> {
        val rows = source.notes(includeSensitive).filter { it.recordId != null && it.direction != null && it.itemText != null }
        fun key(n: NoteRow) = n.itemSubjectId ?: ReadingQuestions.norm(n.itemText!!)
        val newestByItem = rows.groupBy(::key).mapValues { (_, l) -> l.maxOf { it.capturedAt } }
        val wantPerson = stems(person)
        val wantItem = stems(item?.let(::bare))
        return rows.filter { n ->
            (n.direction == Direction.LENT || n.direction == Direction.BORROWED) && n.returnedAt == null && !n.superseded &&
                newestByItem[key(n)] == n.capturedAt &&
                (wantPerson.isEmpty() || names(wantPerson, stems(n.personText))) &&
                (wantItem.isEmpty() || (listOf(n.itemText) + n.itemNames).any { names(wantItem, stems(it)) })
        }.sortedByDescending { it.capturedAt }
            .map { LoanHit(it.recordId!!, it.captureId, it.itemText!!, it.personText, it.direction!!, it.saidDateText, age(it.capturedAt), it.quote) }
    }

    // ---- lastEvent

    /** Up to 3 newest events whose words hold the query's words (one may be missing when there are three or more). */
    suspend fun lastEvent(query: String, includeSensitive: Boolean): List<EventHit> {
        val want = stems(query)
        if (want.isEmpty()) return emptyList()
        val need = if (want.size >= 3) want.size - 1 else want.size
        return source.notes(includeSensitive).filter { it.kind == RecordKind.EVENT && it.recordId != null }
            .filter { n -> val have = stems(n.title + " " + n.quote + " " + n.subjectName.orEmpty()); want.count { it in have } >= need }
            .sortedByDescending(::eventTime).take(3)
            .map { EventHit(it.recordId!!, it.captureId, it.title, it.quote, age(eventTime(it))) }
    }

    /**
     * Card 29, "did I ...?": the newest event that holds every word asked about (an irregular past meets its verb:
     * "took" and "take") and does not say it was not done; on [on] when the question named a day. Stricter than
     * [lastEvent], because the answer begins "Yes".
     */
    suspend fun didEvent(query: String, on: DateRange?, includeSensitive: Boolean): List<EventHit> {
        fun based(s: String) = stems(Searcher.tokens(s).joinToString(" ") { PastForms.base(it) })
        val want = based(query)
        if (want.isEmpty()) return emptyList()
        return source.notes(includeSensitive).filter { it.kind == RecordKind.EVENT && it.recordId != null }
            .filter { n -> on == null || localDate(eventTime(n)) in on }
            .filter { n -> Searcher.tokens(n.quote.replace("'", "").replace("\u2019", "")).none { it in NOT_DONE } }
            .filter { n -> based(n.title + " " + n.quote + " " + n.subjectName.orEmpty()).containsAll(want) }
            .sortedByDescending(::eventTime).take(1)
            .map { EventHit(it.recordId!!, it.captureId, it.title, it.quote, age(eventTime(it))) }
    }

    // ---- aboutSubject

    /** Counts by kind of the notes about a subject (by name or alias), and the newest 2 of each kind. */
    suspend fun aboutSubject(name: String, includeSensitive: Boolean): AboutSubject? {
        val want = ReadingQuestions.norm(bare(name))
        if (want.isEmpty()) return null
        val rows = source.notes(includeSensitive).filter { it.recordId != null && it.kind != null }
        val ids = rows.filter { n -> n.subjectId != null && (listOf(n.subjectName.orEmpty()) + n.subjectAliases).any { ReadingQuestions.norm(it) == want } }
            .mapNotNull { it.subjectId }.toSet() +
            rows.filter { n -> n.itemSubjectId != null && n.itemNames.any { ReadingQuestions.norm(it) == want } }.mapNotNull { it.itemSubjectId }
        if (ids.isEmpty()) return null
        val about = rows.filter { it.subjectId in ids || it.itemSubjectId in ids }.sortedByDescending { it.capturedAt }
        if (about.isEmpty()) return null
        val byKind = about.groupBy { it.kind!! }
        val shown = about.firstNotNullOfOrNull { n -> n.subjectName?.takeIf { n.subjectId in ids } ?: n.itemNames.firstOrNull()?.takeIf { n.itemSubjectId in ids } } ?: bare(name)
        return AboutSubject(shown, byKind.mapValues { it.value.size }, byKind.mapValues { e -> e.value.take(2).map { hit(it) } })
    }

    // ---- capturesOn

    /** Notes made on those local dates (the phone's zone), oldest first. */
    suspend fun capturesOn(range: DateRange, includeSensitive: Boolean): List<CaptureHit> =
        source.notes(includeSensitive).filter { localDate(it.capturedAt) in range }
            .sortedBy { it.capturedAt }
            .groupBy { it.captureId }.values // keeps the order of first appearance
            .map { l ->
                val f = l.first()
                CaptureHit(f.captureId, f.title, f.captureText, age(f.capturedAt), l.mapNotNull { it.recordId })
            }

    // ---- sources by id (for the loop's answers, card 08 pass 2)

    /** The notes with these record or capture ids that the caller may draw, in the order given. */
    suspend fun notesById(ids: List<String>, includeSensitive: Boolean): List<NoteHit> {
        val rows = source.notes(includeSensitive)
        val byRecord = rows.filter { it.recordId != null }.associateBy { it.recordId!! }
        val byCapture = rows.groupBy { it.captureId }
        return ids.distinct().mapNotNull { id -> byRecord[id]?.let { hit(it) } ?: byCapture[id]?.firstOrNull()?.let { hit(it) } }
    }

    // ---- what may be sent to a model (card 42)

    private suspend fun privateNames() = PrivateNames(source.privateNames())

    /** True when [text] says the name of a Private subject. */
    suspend fun namesPrivate(text: String): Boolean = privateNames().saidIn(text)

    /**
     * Every note a model may be shown, newest first. A capture is left out whole when it is Private, when any record of
     * it is about a Private subject, or when its words name one; and when it has no words of its own, since its title may
     * then come from its picture.
     */
    suspend fun sendable(): List<SendNote> {
        val private = privateNames()
        val hidden = source.privateNotesForCounting().map { it.captureId }.toSet()
        val tasks = source.tasks(includeSensitive = false).filter { !TaskSections.isFolded(it) }.groupBy { it.capture.id }
        return source.notes(includeSensitive = false).groupBy { it.captureId }
            .filter { (id, rows) -> id !in hidden && rows.first().captureText.isNotBlank() && !private.saidIn(rows.first().captureText) }
            .map { (id, rows) ->
                val n = rows.first()
                val z = n.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone()
                SendNote(id, n.capturedAt, Instant.ofEpochMilli(n.capturedAt).atZone(z).toLocalDate(), n.captureText.trim(), rows, tasks[id].orEmpty())
            }
            .sortedByDescending { it.at }
    }

    /**
     * Captures that hold any of the words of [query], best first: [search]'s ranking, with the notes it would call too
     * weak at the end, since each word may be another way of saying one thing. A note found only by its picture's text is
     * left out.
     */
    suspend fun matching(query: String): List<String> {
        val f = searchUpTo(Int.MAX_VALUE, query, null, null, null, null, includeSensitive = false, words = wordHits(), asked = query)
        val stems = read(query).words.map { it.stem }
        val byCapture = source.notes(includeSensitive = false).groupBy { it.captureId }
        return (f.hits + f.near).filter { h ->
            h.inPicture.isEmpty() || byCapture[h.captureId].orEmpty().any { n ->
                Searcher.tokens((listOf(n.captureText, n.subjectName, n.itemText) + n.itemNames + n.subjectAliases).filterNotNull().joinToString(" "))
                    .map(Searcher::stem).any { have -> stems.any { have.startsWith(it) } }
            }
        }.map { it.captureId }.distinct()
    }
}
