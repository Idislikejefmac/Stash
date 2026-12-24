package app.stash.ask

import app.stash.data.TaskItem
import app.stash.data.TaskState
import app.stash.domain.OutDay
import app.stash.domain.OutFields
import app.stash.domain.OutFlag
import app.stash.domain.OutList
import app.stash.domain.OutNumber
import app.stash.domain.OutText
import app.stash.domain.OutTexts
import app.stash.domain.OutValue
import app.stash.domain.RecordKind
import app.stash.domain.Searcher
import app.stash.domain.TaskText
import app.stash.domain.Topics
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * A note as the model may be shown it: one capture, in the words he said, with what the phone made of it. Never a
 * Private one, never one that has no words of its own (a picture), never the words read from a picture.
 */
data class SendNote(
    val captureId: String,
    val at: Long,
    /** The day it was said, where it was said. */
    val day: LocalDate,
    val text: String,
    val rows: List<NoteRow>,
    val tasks: List<TaskItem>,
) {
    val replaced: Boolean get() = rows.all { it.superseded }

    /** Days a sentence about this note may name: when it was said, and when it says a thing happened. */
    val days: Set<LocalDate> get() = (listOf(day) + rows.mapNotNull { r -> r.happenedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }).toSet()
}

/**
 * Card 42 items 5 and 6: the first message and the four read-only lookups, over [Lookups] with
 * `includeSensitive = false` throughout. One object for one question: it gives each note a short number the first time
 * it is sent (never a database id), blanks every word through one [OutTexts], and keeps [steps] for the trace.
 */
class AskTools(private val lookups: Lookups, private val today: LocalDate, val texts: OutTexts = OutTexts()) {
    companion object {
        const val SEARCH = "search"
        const val OPEN = "open_note"
        const val LIST = "list"
        const val HISTORY = "history"

        const val MAX_SEARCH = 15
        const val MAX_LIST = 40
        const val MAX_HISTORY = 20

        /** The first message: at most this many recent notes and open to-dos, from this many days. */
        const val RECENT_DAYS = 30L
        const val MAX_RECENT = 60
        const val MAX_OPEN = 40

        /** A longer note is cut, and says so; [OPEN] gives up to [WHOLE]. */
        const val SHORT = 500
        const val WHOLE = 6_000

        /** The most wordings one search takes. */
        private const val MAX_WORDS = 20

        private val KIND_NAMES = mapOf(
            RecordKind.PLACED to "placed", RecordKind.LOAN to "loan", RecordKind.TASK to "to_do", RecordKind.READING to "reading",
            RecordKind.EVENT to "event", RecordKind.REFERENCE to "reference", RecordKind.IDEA to "idea",
            RecordKind.MUSING to "musing", RecordKind.OPINION to "opinion", RecordKind.SOMEDAY to "someday", RecordKind.OTHER to "other",
        )

        /** Card 48: a to-do he asked to be reminded of, asked for as a type of its own. */
        private const val REMINDER = "reminder"

        private fun typeOf(s: String): Wanted? =
            if (s.equals(REMINDER, ignoreCase = true)) Wanted(RecordKind.TASK, true)
            else KIND_NAMES.entries.firstOrNull { it.value.equals(s, ignoreCase = true) }?.let { Wanted(it.key, false) }

        private fun isOpen(t: TaskItem) = t.task.state == TaskState.OPEN || t.task.state == TaskState.SNOOZED
    }

    /** The type a tool call asks for. */
    private data class Wanted(val kind: RecordKind, val reminder: Boolean) {
        val name: String get() = if (reminder) REMINDER else KIND_NAMES.getValue(kind)

        fun isRow(n: SendNote, r: NoteRow) = r.kind == kind && (!reminder || n.tasks.any { it.task.remind && it.record.id == r.recordId })

        /** The to-dos of [n] that "open" and "done" are asked about. */
        fun tasks(n: SendNote) = if (reminder) n.tasks.filter { it.task.remind } else n.tasks
    }

    private val numbers = LinkedHashMap<String, SendNote>()

    /** Every lookup whose notes have left the phone, and the model's turns, for the trace. */
    val steps = mutableListOf<TraceStep>()

    /** Lookups whose notes are in a message that has not gone out yet. */
    private val waiting = mutableListOf<TraceStep>()

    /** Every note that was sent, in order. */
    val sent: List<String> get() = steps.flatMap { it.ids }.distinct()

    /** The message holding what was looked up has gone out. */
    fun wentOut() {
        steps += waiting
        waiting.clear()
    }

    /** The note with this number, as it was when it was sent. */
    fun note(number: Int): SendNote? = numbers.values.elementAtOrNull(number - 1)

    private fun numberOf(n: SendNote): Int {
        numbers[n.captureId] = n // a key that is there keeps its place
        return numbers.keys.indexOf(n.captureId) + 1
    }

    private fun fixed(s: String): OutText = texts.words(s)

    private fun day(d: LocalDate) = fixed(d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH))

    private fun out(n: SendNote, max: Int = SHORT): OutFields {
        val text = texts.words(n.text, max)
        val task = n.tasks.firstOrNull()
        return OutFields(
            "note" to OutNumber(numberOf(n)),
            "date" to OutDay(n.day),
            "day" to day(n.day),
            "types" to OutList(n.rows.mapNotNull { KIND_NAMES[it.kind] }.distinct().ifEmpty { listOf("other") }.map(::fixed)),
            // Card 45: only a word of the code's own list, whatever the column holds.
            "topics" to n.rows.mapNotNull { Topics.orNull(it.topic) }.distinct().takeIf { it.isNotEmpty() }?.let { OutList(it.map(::fixed)) },
            "text" to text,
            "cut_short" to OutFlag(true).takeIf { text.value.length < texts.words(n.text).value.length },
            "to_do" to task?.let { fixed(if (n.tasks.any(::isOpen)) "open" else "not open") },
            "happened_on" to n.days.firstOrNull { it != n.day }?.let(::OutDay),
            "replaced_by_newer_note" to OutFlag(true).takeIf { n.replaced },
        )
    }

    private fun list(name: String, notes: List<SendNote>, leftOut: Int, max: Int = SHORT) = OutFields(
        name to OutList(notes.map { out(it, max) }),
        "left_out" to OutNumber(leftOut.coerceIn(0, 99_999)),
    )

    private fun step(lookup: String, args: Map<String, String?>, notes: List<SendNote>, leftOut: Int = 0) {
        waiting += TraceStep(lookup, args + ("left_out" to leftOut.takeIf { it > 0 }?.toString()), notes.map { it.captureId })
    }

    /** Null when the question names something marked Private: then nothing is sent. */
    suspend fun first(question: String): OutValue? {
        if (lookups.namesPrivate(question)) return null
        val all = lookups.sendable()
        val since = today.minusDays(RECENT_DAYS)
        val recent = all.filter { !it.day.isBefore(since) }
        val shown = recent.take(MAX_RECENT)
        val open = all.filter { n -> n.tasks.any(::isOpen) }
        val openShown = open.take(MAX_OPEN)
        step("model_recent", emptyMap(), shown, recent.size - shown.size)
        step("model_open_items", emptyMap(), openShown, open.size - openShown.size)
        val seen = shown.map { it.captureId }.toSet()
        return OutFields(
            "today" to OutDay(today),
            "weekday" to day(today),
            "question" to texts.words(question),
            "recent_notes" to list("notes", shown, recent.size - shown.size),
            "open_to_dos" to OutFields(
                // One already among the recent notes is given by its number alone.
                "notes" to OutList(openShown.map { if (it.captureId in seen) OutFields("note" to OutNumber(numberOf(it))) else out(it) }),
                "left_out" to OutNumber(open.size - openShown.size),
            ),
        )
    }

    /** False when a note already sent has since been made Private or deleted: the exchange would send it again. */
    suspend fun stillSendable(): Boolean = lookups.sendable().map { it.captureId }.toSet().containsAll(numbers.keys)

    private fun failed(call: ToolCall, why: String) = ToolReply(call.id, OutFields("error" to fixed(why)), failed = true)

    /** A call over the limit: not made, and said so. */
    fun refused(call: ToolCall) = failed(call, "No lookups are left. Answer with what you have.")

    suspend fun run(call: ToolCall): ToolReply = try {
        when (call.name) {
            SEARCH -> search(call)
            OPEN -> open(call)
            LIST -> listKind(call)
            HISTORY -> history(call)
            else -> failed(call, "There is no such tool.")
        }
    } catch (e: BadInput) {
        failed(call, e.why)
    }

    private class BadInput(val why: String) : Exception()

    /** What the model wrote, with blanked numbers put back: the notes on the phone hold the real ones. */
    private fun JSONObject.text(key: String): String? =
        if (!has(key) || isNull(key)) null else (opt(key) as? String ?: throw BadInput("$key must be text.")).let(texts::restore).trim().ifEmpty { null }

    private fun JSONObject.kind(): Wanted? = text("kind")?.let { typeOf(it) ?: throw BadInput("There is no such kind.") }

    private fun JSONObject.day(key: String): LocalDate? =
        text(key)?.let { s -> runCatching { LocalDate.parse(s) }.getOrNull() ?: throw BadInput("$key must be a day such as 2026-01-31.") }

    private fun JSONObject.open(): Boolean? = when (text("status")?.lowercase()) {
        null -> null
        "open" -> true
        "done" -> false
        else -> throw BadInput("status is open or done.")
    }

    private fun fits(n: SendNote, open: Boolean?, wanted: Wanted?) = when (open) {
        null -> true
        true -> (wanted?.tasks(n) ?: n.tasks).any(::isOpen)
        false -> (wanted?.tasks(n) ?: n.tasks).any { it.task.state == TaskState.DONE }
    }

    private suspend fun search(call: ToolCall): ToolReply {
        val i = call.input
        val list = i.opt("words") as? JSONArray ?: throw BadInput("words must be a list.")
        val words = (0 until list.length()).mapNotNull { (list.opt(it) as? String)?.let(texts::restore)?.trim()?.ifEmpty { null } }.take(MAX_WORDS)
        val kind = i.kind()
        val topic = i.text("topic")?.let { Topics.orNull(it) ?: throw BadInput("There is no such topic.") }
        val person = i.text("person")
        val from = i.day("from")
        val to = i.day("to")
        val open = i.open()
        val all = lookups.sendable()
        val range = if (from == null && to == null) null else DateRange(from ?: LocalDate.MIN, to ?: LocalDate.MAX)
        val found = if (words.isEmpty()) all else {
            val byId = all.associateBy { it.captureId }
            lookups.matching(words.joinToString(" ")).mapNotNull { byId[it] }
        }
        val named = person?.let { Searcher.tokens(it).map(Searcher::stem) }.orEmpty()
        val fit = found.filter { n ->
            n.rows.any { (kind == null || kind.isRow(n, it)) && (topic == null || it.topic == topic) } && fits(n, open, kind) &&
                (range == null || n.days.any { it in range }) &&
                (named.isEmpty() || Searcher.tokens((listOf(n.text) + n.rows.mapNotNull { it.personText }).joinToString(" ")).map(Searcher::stem).containsAll(named))
        }
        val shown = fit.take(MAX_SEARCH)
        step(
            "model_search",
            mapOf(
                "words" to words.joinToString(", ").ifEmpty { null }, "kind" to kind?.name, "topic" to topic, "person" to person,
                "from" to from?.toString(), "to" to to?.toString(), "status" to open?.let { if (it) "open" else "done" },
            ),
            shown, fit.size - shown.size,
        )
        return ToolReply(call.id, list("notes", shown, fit.size - shown.size))
    }

    private suspend fun open(call: ToolCall): ToolReply {
        val number = (call.input.opt("number") as? Number)?.toInt() ?: throw BadInput("number must be a note's number.")
        val id = note(number)?.captureId ?: throw BadInput("There is no note with that number.")
        // Read again: it may have been made Private, or deleted, since it was listed.
        val n = lookups.sendable().firstOrNull { it.captureId == id } ?: throw BadInput("That note is gone.")
        step("model_open", emptyMap(), listOf(n))
        return ToolReply(call.id, out(n, WHOLE))
    }

    private suspend fun listKind(call: ToolCall): ToolReply {
        val kind = call.input.kind() ?: throw BadInput("kind is needed.")
        val open = call.input.open()
        val fit = lookups.sendable().filter { n -> n.rows.any { kind.isRow(n, it) } && fits(n, open, kind) }
        val shown = fit.take(MAX_LIST)
        step("model_list", mapOf("kind" to kind.name, "status" to open?.let { if (it) "open" else "done" }), shown, fit.size - shown.size)
        return ToolReply(call.id, list("notes", shown, fit.size - shown.size))
    }

    private suspend fun history(call: ToolCall): ToolReply {
        val thing = call.input.text("thing") ?: throw BadInput("thing is needed.")
        val want = TaskText.stems(Lookups.bare(thing)).ifEmpty { throw BadInput("thing needs a name.") }
        val fit = lookups.sendable().filter { n ->
            TaskText.stems((listOf(n.text) + n.rows.flatMap { listOfNotNull(it.subjectName, it.itemText) + it.itemNames + it.subjectAliases }).joinToString(" ")).containsAll(want)
        }
        val shown = fit.take(MAX_HISTORY).reversed()
        step("model_history", mapOf("thing" to thing), shown, fit.size - shown.size)
        return ToolReply(call.id, list("notes_oldest_first", shown, fit.size - shown.size))
    }
}
