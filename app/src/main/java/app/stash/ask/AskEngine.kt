package app.stash.ask

import app.stash.data.AnswerTraceEntity
import app.stash.data.AnswerTraceRepository
import app.stash.data.Direction
import app.stash.data.Ids
import app.stash.data.MissReason
import app.stash.data.TraceOutcome
import app.stash.data.TraceRoute
import app.stash.data.WrittenBy
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.ReadingQuestion
import app.stash.domain.Searcher
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Where the bounded tool loop plugs in ([AssistantLoop], card 42). A loop that is not [usable] (no key, switch off, over
 * the monthly limit, no network) is not asked.
 */
interface AskLoop {
    fun usable(): Boolean

    /** Why it is not usable, for the screen to say. */
    fun whyNot(): ModelOff? = null

    /**
     * Lookups it makes must use `includeSensitive = false`. Its steps go into the trace as they are. When it is cancelled
     * it throws [LoopStopped].
     */
    suspend fun answer(question: String): LoopOutcome
}

/** The owner's own words from one note, as an answer quotes them. */
data class NoteQuote(val captureId: String, val text: String)

sealed interface LoopOutcome {
    /** Every note the loop used or sent: the trace names them, so that purging one takes its words out of the trace. */
    val sourceIds: List<String>
    val steps: List<TraceStep>

    /** [quotes] are the notes the answer rests on, shown under it; with none given, [sourceIds] are shown. */
    data class Answered(
        val text: String, override val sourceIds: List<String>, override val steps: List<TraceStep>, val promptVersion: String,
        val quotes: List<NoteQuote> = emptyList(),
    ) : LoopOutcome

    /** The model looked and says no note answers the question. */
    data class NoNote(override val sourceIds: List<String>, override val steps: List<TraceStep>, val promptVersion: String) : LoopOutcome

    /** [reason] is a code (`LIMIT`, `TIMEOUT`, `REFUSED`, `HTTP_429`, ...), never words. */
    data class GaveUp(val reason: String, override val sourceIds: List<String>, override val steps: List<TraceStep>, val promptVersion: String) : LoopOutcome
}

/** What the screen says about the model when it did not write the answer (card 42 item 9). OWNER REVIEW: the sentences. */
enum class ModelNote(val line: String) {
    PHONE_ANSWERED("The model was not asked: the phone answered this from your records."),
    SWITCHED_OFF("The model was not used: it is switched off in Settings."),
    NO_KEY("The model was not used: no API key is saved in Settings."),
    SPEND_LIMIT("The model was not used: this month's $2 limit has been reached."),
    OFFLINE("The model was not used: the phone is offline."),
    PRIVATE_NAME("The model was not asked: your question names something marked Private."),
    NO_NOTE("The model looked too, and found no note that answers this."),
    KEY_REFUSED("The model could not be asked: the API key was not accepted."),
    NO_CREDIT("The model could not be asked: the account behind the API key is out of credit or at its own limit."),
    BUSY("The model is too busy just now, so this is the phone's own search."),
    NOT_REACHED("The model could not be reached, so this is the phone's own search."),
    TOO_SLOW("The model took too long, so this is the phone's own search."),
    NOT_CHECKED("The model's answer did not match your notes, so it is not shown. This is the phone's own search."),
    NO_ANSWER("The model did not give an answer, so this is the phone's own search.");

    companion object {
        fun of(off: ModelOff): ModelNote = when (off) {
            ModelOff.SWITCHED_OFF -> SWITCHED_OFF
            ModelOff.NO_KEY -> NO_KEY
            ModelOff.SPEND_LIMIT -> SPEND_LIMIT
            ModelOff.OFFLINE -> OFFLINE
        }

        /** For a loop's give-up code. */
        fun of(code: String): ModelNote = when {
            code == "SWITCHED_OFF" -> SWITCHED_OFF
            code == "NO_KEY" -> NO_KEY
            code == "SPEND_LIMIT" -> SPEND_LIMIT
            code == "PRIVATE_NAME" -> PRIVATE_NAME
            code == "HTTP_401" || code == "HTTP_403" || code == "BAD_KEY" -> KEY_REFUSED
            code == "HTTP_402" || code == "ACCOUNT_LIMIT" -> NO_CREDIT
            code == "HTTP_429" || code == "HTTP_529" -> BUSY
            code == "NETWORK" || code == "OFFLINE" -> NOT_REACHED
            code == "TIMEOUT" -> TOO_SLOW
            code.startsWith("ANSWER_") -> NOT_CHECKED
            else -> NO_ANSWER
        }
    }
}

/** What the Ask screen shows for one question. */
data class AskResult(
    val traceId: String,
    /** The headline: the answer sentence, the quoted note, the list's heading, or [AnswerWriter.NOTHING]. */
    val text: String,
    val kind: Kind,
    val sources: List<SourceNote>,
    val writtenBy: WrittenBy,
    /** Private notes that also match: a number only (card 08 item 15). */
    val privateCount: Int,
    /** Lines under the headline about newer notes (card 29). */
    val extras: List<ExtraLine> = emptyList(),
    /** Names the shown notes were found to hold by sound rather than spelling (card 30). */
    val sounds: List<SoundMatch> = emptyList(),
    /** Why the model did not write this, when it was wanted (card 42). */
    val model: ModelNote? = null,
    /** The headline says which places it counted as a kind, so "Change" goes under it (card 53c). */
    val counted: Boolean = false,
) {
    /** [QUOTE] is one clear note and no fields: the headline is its words. */
    enum class Kind { ANSWER, QUOTE, LIST, NOTHING }

    /** Every note the answer quotes on screen. */
    val quoted: List<SourceNote> get() = sources + extras.map { it.source }
}

/**
 * One question, one pipeline (docs/cards/08 section E, card 29): router, then the coded answer; if there is none, the
 * loop when it is usable; otherwise, or when it gives up, plain search: the one clear note quoted, or a list, or the
 * closest notes, or "I couldn't find a note about that". Exactly one answer trace is written per question, whatever
 * the path, failures included. Every lookup here passes `includeSensitive = false`: there is no app gate yet
 * (card 02).
 */
class AskEngine(
    private val lookups: Lookups,
    private val traces: AnswerTraceRepository,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
    private val appVersion: String,
    /** Card 42's [AssistantLoop]; null leaves the model out altogether. */
    private val loop: AskLoop? = null,
    private val ticker: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    companion object {
        /**
         * A list is headed "Notes that match" only when its first note holds this share of the question's word weight
         * (or every word); otherwise the closest notes are shown as such. Tuned on the scorecard's cases that are not
         * held out.
         */
        const val CLEAR_SHARE = 0.50

        /** A note of at most this many words may be an "Also:" line on half of the question or less. */
        const val ALSO_SHORT_WORDS = 25

        /** At most this many notes are shown as the closest ones. */
        const val CLOSEST = 3
    }

    private class Run {
        val steps = mutableListOf<TraceStep>()
        var routeName: String? = null
        /** The index lookups of this question, shared by the search and the Private count. */
        var words: WordHits? = null
        var reached = TraceRoute.NONE
        /** What the screen says about the model. */
        var model: ModelNote? = null
    }

    /**
     * [onModel] is called when the question goes to the model, which takes a while: the screen then says so. A spoken
     * question comes here like a typed one (card 43, D102).
     */
    suspend fun ask(question: String, onModel: () -> Unit = {}): AskResult {
        val start = ticker()
        val run = Run()
        val id = Ids.new()
        return try {
            answer(question, run, id, start, onModel)
        } catch (e: CancellationException) {
            // Stopped by the owner, perhaps after something was sent: the trace says what (card 42).
            val stopped = e as? LoopStopped
            stopped?.let { run.steps += it.steps }
            withContext(NonCancellable) {
                runCatching {
                    traces.write(
                        trace(id, question, run, TraceRoute.NONE, stopped?.sourceIds.orEmpty(), "", WrittenBy.CODE, TraceOutcome.GAVE_UP, "CANCELLED",
                            ticker() - start, stopped?.promptVersion),
                    )
                }
            }
            throw e
        } catch (e: Exception) {
            val ms = ticker() - start
            val text = "I couldn't work that out."
            runCatching {
                traces.write(trace(id, question, run, TraceRoute.NONE, emptyList(), text, WrittenBy.CODE, TraceOutcome.GAVE_UP, "THREW", ms, null))
            }
            Dbg.event(DbgComponent.ASK, DbgCode.THREW, n1 = code(run.reached), refId = id, ms = ms)
            AskResult(id, text, AskResult.Kind.NOTHING, emptyList(), WrittenBy.CODE, 0)
        }
    }

    private fun wordHits(run: Run): WordHits = run.words ?: lookups.wordHits().also { run.words = it }

    private suspend fun answer(question: String, run: Run, id: String, start: Long, onModel: () -> Unit): AskResult {
        val t = now()
        val today = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate()
        // Card 53: the filed items first. With nothing filed to answer from, everything below is as it was.
        Router.walk(question)?.let { w ->
            lookups.walk(w, today, includeSensitive = false)?.let { a ->
                run.routeName = w.name
                run.reached = TraceRoute.ROUTER
                run.steps += TraceStep("filed_items", emptyMap(), (a.sources + a.extras.map { it.source }).map { it.id })
                if (loop != null) run.model = ModelNote.PHONE_ANSWERED
                return finish(question, w.words, run, id, start, TraceRoute.ROUTER, a.text, AskResult.Kind.ANSWER, a.sources, WrittenBy.CODE,
                    TraceOutcome.ANSWERED, extras = a.extras, extraIds = a.also, counted = a.counted)
            }
        }
        val route = Router.route(question, lookups.catalog(includeSensitive = false), today)
        run.routeName = route?.name
        if (route != null) {
            run.reached = TraceRoute.ROUTER
            val coded = runRoute(route, question, run, t, today)
            if (coded != null) {
                if (loop != null) run.model = ModelNote.PHONE_ANSWERED
                // Card 64: a list is traced as plain search traces one.
                val traced = if (coded.list) TraceRoute.SEARCH else TraceRoute.ROUTER
                val kind = if (coded.list) AskResult.Kind.LIST else AskResult.Kind.ANSWER
                return finish(question, question, run, id, start, traced, coded.text, kind, coded.sources, WrittenBy.CODE,
                    TraceOutcome.ANSWERED, extras = coded.extras)
            }
        }

        var gaveUp: LoopOutcome.GaveUp? = null
        var noNote: LoopOutcome.NoNote? = null
        val l = loop
        if (l != null && l.usable()) {
            run.reached = TraceRoute.LOOP
            onModel()
            val out = l.answer(question)
            run.steps += out.steps
            when (out) {
                is LoopOutcome.Answered -> {
                    val sources = modelSources(out)
                    if (sources != null) {
                        return finish(question, question, run, id, start, TraceRoute.LOOP, out.text, AskResult.Kind.ANSWER, sources, WrittenBy.MODEL,
                            TraceOutcome.ANSWERED, prompt = out.promptVersion, extraIds = out.sourceIds)
                    }
                    gaveUp = LoopOutcome.GaveUp("ANSWER_NOTE_GONE", out.sourceIds, emptyList(), out.promptVersion)
                }
                is LoopOutcome.GaveUp -> gaveUp = out
                is LoopOutcome.NoNote -> noNote = out
            }
            run.model = gaveUp?.let { ModelNote.of(it.reason) } ?: noNote?.let { ModelNote.NO_NOTE }
        } else {
            run.model = l?.whyNot()?.let(ModelNote::of)
        }

        run.reached = TraceRoute.SEARCH
        return search(question, route, gaveUp, gaveUp ?: noNote, run, id, start)
    }

    /**
     * The notes under a model's answer: his words as cited, with the date and age from the phone's own records. Null when
     * one of them is no longer there to be shown.
     */
    private suspend fun modelSources(out: LoopOutcome.Answered): List<SourceNote>? {
        if (out.quotes.isEmpty()) return lookups.notesById(out.sourceIds, includeSensitive = false).map(AnswerWriter::source)
        val byNote = out.quotes.groupBy({ it.captureId }, { it.text })
        val found = lookups.notesById(byNote.keys.toList(), includeSensitive = false).associateBy { it.captureId }
        return byNote.map { (id, texts) ->
            val n = found[id] ?: return null
            SourceNote(id, id, n.title, texts.joinToString(" \u2026 "), n.age)
        }
    }

    /** The name a route's lookup was asked about, which plain search is then asked about (card 29 item 4). */
    private fun named(route: Route?): String? = when (route) {
        is Route.WhereIs -> route.item
        is Route.Loans -> route.item ?: route.person
        is Route.OpenTasks -> route.atPlace
        is Route.LastEvent -> route.query
        is Route.DidI -> route.query
        is Route.About -> route.subject
        is Route.Search -> route.query
        is Route.LastReading, is Route.OnDate, Route.Errands, null -> null
    }

    private suspend fun search(question: String, route: Route?, gaveUp: LoopOutcome.GaveUp?, asked: LoopOutcome?, run: Run, id: String, start: Long): AskResult {
        val whole = lookups.read(question)
        val name = named(route)?.takeIf { lookups.read(it).words.isNotEmpty() }
        // A date said in the question still counts when only the name is searched for.
        val query = name ?: question
        val on = whole.on
        // "When did I last service the boiler?" is about the boiler.
        val about = (route as? Route.LastEvent)?.query ?: (route as? Route.DidI)?.query
        val found = lookups.search(query, on = on, includeSensitive = false, words = wordHits(run), asked = question, about = about?.let(lookups::thingAsked))
        val place = (route as? Route.OpenTasks)?.atPlace
        val hidden = lookups.privateMatchCount(query, on, wordHits(run))
        // The notes that hold the whole of a place's name, as written.
        val holding = if (place == null) emptyList() else lookups.searchHolding(query, on, includeSensitive = false, words = wordHits(run))

        val kind: AskResult.Kind
        val heading: String
        var shown: List<NoteHit> = emptyList()
        var how = "none"
        when {
            // "Nothing filed" for a place: only notes that hold the whole name mention it. A name that only sounds
            // like one in a note falls through to the closest notes.
            place != null && (holding.isNotEmpty() || found.sounds.isEmpty()) -> {
                shown = holding
                kind = if (shown.isEmpty()) AskResult.Kind.NOTHING else AskResult.Kind.LIST
                heading = if (shown.isEmpty()) AnswerWriter.NOTHING else AnswerWriter.nothingFiledAt(place)
                if (shown.isNotEmpty()) how = "list"
            }
            // One note clearly leads and holds every word asked, and no Private note might answer better. Not when only
            // a name was searched for and what was asked about it was left out.
            // Nor when the note holds a word only in its picture: his words alone would not show why.
            gaveUp == null && found.covers && found.leads && found.hits.first().inPicture.isEmpty() && hidden == 0 &&
                route !is Route.Loans && route !is Route.About -> {
                kind = AskResult.Kind.QUOTE
                // An "Also:" note holds some of what was asked in its own words: more than half of it, or else the note
                // is short. A word or two met somewhere in a long note says little about it.
                val also = found.hits.drop(1).filterIndexed { i, n ->
                    val own = found.ownShares[i + 1]
                    own > CLEAR_SHARE || (own > 0.0 && Searcher.tokens(n.quote).size <= ALSO_SHORT_WORDS)
                }
                shown = (found.hits.take(1) + also).take(AnswerWriter.QUOTED)
                heading = AnswerWriter.quote(shown).text
                how = "quote"
            }
            found.hits.isNotEmpty() && (found.covers || found.share >= CLEAR_SHARE) -> {
                kind = AskResult.Kind.LIST
                heading = if (gaveUp != null) AnswerWriter.LIST_GAVE_UP else AnswerWriter.LIST_MATCHES
                shown = found.hits
                how = "list"
            }
            found.hits.isNotEmpty() || found.near.isNotEmpty() -> {
                kind = AskResult.Kind.LIST
                heading = if (gaveUp != null) AnswerWriter.LIST_GAVE_UP else AnswerWriter.LIST_CLOSEST
                shown = found.hits.ifEmpty { found.near }.take(CLOSEST)
                how = "closest"
            }
            else -> {
                kind = AskResult.Kind.NOTHING
                heading = AnswerWriter.NOTHING
            }
        }
        val read = lookups.read(query)
        // Only what was heard in a note that is shown: the trace names that note, so purging it blanks these words too.
        val sounds = found.sounds.filter { s -> shown.any { it.captureId == s.captureId } }
        val args = mapOf(
            "query" to read.words.joinToString(" ") { it.said },
            "dates" to on?.let(TraceWords::dates),
            "dropped" to found.dropped.toString(),
            "shown" to how,
        )
        val heard = if (sounds.isEmpty()) emptyMap() else mapOf("sound" to sounds.map { it.label }.distinct().joinToString(", "))
        run.steps += TraceStep("search_notes", args + heard, shown.map { it.id })
        // A closest list is not an answer: the question is one that was missed.
        val missed = how == "none" || how == "closest"
        if (missed) traces.recordMiss(question, MissReason.NO_MATCH)
        val outcome = when {
            gaveUp != null -> TraceOutcome.GAVE_UP
            missed -> TraceOutcome.NO_MATCH
            else -> TraceOutcome.ANSWERED
        }
        val traced = if (kind == AskResult.Kind.NOTHING) TraceRoute.NONE else TraceRoute.SEARCH
        return finish(question, query, run, id, start, traced, heading, kind, shown.map(AnswerWriter::source), WrittenBy.CODE, outcome,
            error = gaveUp?.reason, prompt = gaveUp?.promptVersion ?: (asked as? LoopOutcome.NoNote)?.promptVersion, hidden = hidden, sounds = sounds,
            extraIds = asked?.sourceIds.orEmpty())
    }

    /** Card 59: the to-dos for any outing. */
    private suspend fun errandsNow() = lookups.outingToDos(null, includeSensitive = false).anyOuting

    /** The coded answer for a route, or null when its lookup found nothing (the engine then goes on). */
    private suspend fun runRoute(route: Route, question: String, run: Run, t: Long, today: java.time.LocalDate): Answer? {
        fun step(lookup: String, args: Map<String, String?>, ids: List<String>) { run.steps += TraceStep(lookup, args, ids) }
        return when (route) {
            is Route.WhereIs -> {
                val r = lookups.whereIs(route.item, includeSensitive = false)
                step("where_is", mapOf("item" to route.item), listOfNotNull(r?.current?.recordId) + r?.previous?.map { it.recordId }.orEmpty())
                AnswerWriter.whereIs(r)?.let { a ->
                    val c = r!!.current
                    val name = Lookups.bare(c.item)
                    withNewer(a, listOf(AboutThing(c.captureId, owned(c.direction, name), listOf(name, route.item))), run)
                }
            }
            is Route.Loans -> {
                val r = lookups.loans(route.person, includeSensitive = false, item = route.item)
                step("loans", mapOf("person" to route.person, "item" to route.item), r.map { it.recordId })
                AnswerWriter.loans(r)?.let { a ->
                    withNewer(a, r.map { Lookups.bare(it.item).let { name -> AboutThing(it.captureId, owned(it.direction, name), listOf(name)) } }, run)
                }
            }
            is Route.OpenTasks -> {
                val r = lookups.openTasks(subject = null, atPlace = route.atPlace, includeSensitive = false)
                step("open_tasks", mapOf("at_place" to route.atPlace), r.hits.map { it.recordId })
                // Card 59: after what is for the place, what is for any outing.
                val out = if (route.atPlace == null || r.items.isEmpty()) emptyList() else errandsNow()
                if (out.isNotEmpty()) step("open_tasks_while_out", emptyMap(), out.map { it.record.id })
                val done = lookups.saidDone(r.items + out, includeSensitive = false)
                if (done.isNotEmpty()) step("may_be_done", emptyMap(), done.values.map { it.note.id })
                AnswerWriter.openTasks(r, route.atPlace, today, t, done, out)
            }
            Route.Errands -> {
                val out = errandsNow()
                step("open_tasks_while_out", emptyMap(), out.map { it.record.id })
                val done = lookups.saidDone(out, includeSensitive = false)
                if (done.isNotEmpty()) step("may_be_done", emptyMap(), done.values.map { it.note.id })
                AnswerWriter.errands(out, t, done)
            }
            is Route.LastReading -> when (val q = route.question) {
                is ReadingQuestion.LastValue -> {
                    val rows = lookups.metricReadings(q.metricId, 2, includeSensitive = false)
                    val first = rows.firstOrNull()
                    // Card 64: a newer reading with no subject may be this one's, so none is said to be the last.
                    val loose = first?.subjectId?.let { lookups.looseReadings(it, q.metricId, first.measuredAt, includeSensitive = false) }.orEmpty()
                    val used = if (loose.isEmpty()) rows else loose + rows.take(1)
                    step("readings", mapOf("metric" to first?.metricLabel, "subject" to first?.subjectName), used.map { it.recordId }.distinct())
                    if (loose.isEmpty()) AnswerWriter.lastValue(rows, t, q.named) else AnswerWriter.readingList(used, t)
                }
                is ReadingQuestion.LastSession -> {
                    val name = lookups.catalog(includeSensitive = false).subjects.firstOrNull { it.subjectId == q.subjectId }?.name
                    val s = lookups.lastSession(q.subjectId, includeSensitive = false)
                    val loose = s?.let { lookups.looseReadings(q.subjectId, null, it.measuredAt, includeSensitive = false) }.orEmpty()
                    val ids = (loose.map { it.recordId } + listOfNotNull(s?.recordId)).distinct()
                    run.steps += TraceStep("last_session", mapOf("subject" to name), ids, loose.size + (s?.rows?.size ?: 0))
                    when {
                        name == null -> null
                        loose.isEmpty() -> AnswerWriter.lastSession(name, s, t)
                        else -> AnswerWriter.readingList(loose + s!!.rows.take(1), t)
                    }
                }
            }
            is Route.LastEvent -> {
                val r = lookups.lastEvent(route.query, includeSensitive = false)
                step("last_event", mapOf("query" to route.query), r.map { it.recordId })
                AnswerWriter.lastEvent(r)?.let { withNewer(it, listOf(eventThing(r.first(), route.query)), run) }
            }
            is Route.DidI -> {
                // The words without any day said, which is then a filter.
                val read = lookups.read(question)
                val asked = lookups.read(route.query).rest
                val r = lookups.didEvent(asked, read.on, includeSensitive = false)
                step("did_event", mapOf("query" to asked), r.map { it.recordId })
                AnswerWriter.didI(r)?.let { withNewer(it, listOf(eventThing(r.first(), asked)), run) }
            }
            is Route.OnDate -> {
                val r = lookups.capturesOn(route.range, includeSensitive = false)
                step("captures_on", mapOf("said" to route.said, "from" to route.range.from.toString(), "to" to route.range.to.toString()), r.map { it.captureId })
                AnswerWriter.onDate(route.said, r)
            }
            is Route.About -> {
                val r = lookups.aboutSubject(route.subject, includeSensitive = false)
                run.steps += TraceStep("about_subject", mapOf("name" to route.subject), r?.newest?.values?.flatten()?.map { it.id }.orEmpty(), r?.total ?: 0)
                AnswerWriter.about(r)
            }
            is Route.Search -> null
        }
    }

    private fun owned(direction: Direction, name: String) = if (direction == Direction.BORROWED) "the $name" else "your $name"

    private fun eventThing(e: EventHit, query: String): AboutThing {
        val thing = lookups.thingAsked(query)
        return AboutThing(e.captureId, "your $thing", listOf(thing))
    }

    /** Card 29 item 3: newer notes that mention what the answer is about are added under it, and the trace says so. */
    private suspend fun withNewer(a: Answer, things: List<AboutThing>, run: Run): Answer {
        val newer = lookups.newerMentions(things, a.sources.map { it.captureId }.toSet(), includeSensitive = false)
        run.steps += TraceStep("newer_notes", emptyMap(), newer.map { it.note.id })
        return a.copy(extras = a.extras + newer.map(AnswerWriter::newerMention))
    }

    private suspend fun finish(
        question: String, searched: String, run: Run, id: String, start: Long, route: TraceRoute, text: String, kind: AskResult.Kind,
        sources: List<SourceNote>, writtenBy: WrittenBy, outcome: TraceOutcome,
        error: String? = null, prompt: String? = null, extraIds: List<String> = emptyList(),
        extras: List<ExtraLine> = emptyList(), hidden: Int? = null, sounds: List<SoundMatch> = emptyList(),
        counted: Boolean = false,
    ): AskResult {
        // After any answer: how many Private notes also match. A number only; never stored in the trace.
        val privateCount = hidden ?: lookups.privateMatchCount(searched, lookups.read(question).on, wordHits(run))
        val shown = lookups.stamp(sources, includeSensitive = false)
        val added = extras.zip(lookups.stamp(extras.map { it.source }, includeSensitive = false)) { e, s -> e.copy(source = s) }
        val ms = ticker() - start
        // Every quoted note is named, so that purging it takes its words out of this trace.
        val all = shown + added.map { it.source }
        val ids = all.map { it.id } + all.map { it.captureId } + extraIds
        val stored = (listOf(text) + added.map { it.text }).joinToString("\n")
        traces.write(trace(id, question, run, route, ids, stored, writtenBy, outcome, error, ms, prompt))
        Dbg.event(DbgComponent.ASK, DbgCode.ASKED, n1 = code(route), n2 = code(outcome), refId = id, ms = ms)
        return AskResult(id, text, kind, shown, writtenBy, privateCount, added, sounds, run.model, counted)
    }

    private fun trace(
        id: String, question: String, run: Run, route: TraceRoute, sourceIds: List<String>, text: String, writtenBy: WrittenBy,
        outcome: TraceOutcome, error: String?, ms: Long, prompt: String?,
    ): AnswerTraceEntity {
        val t = now()
        return AnswerTraceEntity(
            id = id, at = t, question = question, route = route, routeName = run.routeName, stepsJson = TraceJson.steps(run.steps),
            sourceIds = TraceJson.ids(sourceIds), answerText = text, writtenBy = writtenBy, outcome = outcome, errorCode = error,
            msTotal = ms.coerceAtLeast(0), markedWrong = false, appVersion = appVersion, routerVersion = Router.VERSION,
            promptVersion = prompt, updatedAt = t,
        )
    }

    /** "That's not it" (card 08 item 17): the trace is marked, the question goes to the miss log, and the plain search list comes back. */
    suspend fun markWrong(traceId: String): List<SourceNote> {
        val t = traces.markWrong(traceId) ?: return emptyList()
        Dbg.event(DbgComponent.ASK, DbgCode.MARKED_WRONG, refId = traceId)
        if (t.question.isBlank()) return emptyList()
        val list = lookups.searchNotes(t.question, on = lookups.read(t.question).on, includeSensitive = false).map(AnswerWriter::source)
        return lookups.stamp(list, includeSensitive = false)
    }

    /** "Why this answer?": the trace in plain sentences, or null when it has been deleted. */
    suspend fun why(traceId: String): List<String>? {
        val t = traces.get(traceId) ?: return null
        return TraceWords.explain(t) + sentNotes(t)
    }

    /**
     * Card 42 item 9: every note that was sent to the model for this answer, from the ids in the phone's own trace. One
     * made Private or deleted since is only counted.
     */
    private suspend fun sentNotes(t: AnswerTraceEntity): List<String> {
        val ids = TraceJson.parseSteps(t.stepsJson).filter { it.lookup in TraceWords.SENDS_NOTES }.flatMap { it.ids }.distinct()
        if (ids.isEmpty()) return emptyList()
        val notes = lookups.stamp(lookups.notesById(ids, includeSensitive = false).map(AnswerWriter::source), includeSensitive = false)
        val gone = ids.size - notes.size
        return listOf(if (ids.size == 1) "1 note was sent to the model:" else "${ids.size} notes were sent to the model:") +
            notes.map { "\u2022 ${AnswerWriter.brief(it)}" } +
            if (gone == 0) emptyList() else listOf(if (gone == 1) "1 of them is now deleted or Private." else "$gone of them are now deleted or Private.")
    }

    private fun code(r: TraceRoute) = when (r) { TraceRoute.NONE -> 0; TraceRoute.ROUTER -> 1; TraceRoute.LOOP -> 2; TraceRoute.SEARCH -> 3 }
    private fun code(o: TraceOutcome) = when (o) { TraceOutcome.ANSWERED -> 1; TraceOutcome.GAVE_UP -> 2; TraceOutcome.NO_MATCH -> 3 }
}
