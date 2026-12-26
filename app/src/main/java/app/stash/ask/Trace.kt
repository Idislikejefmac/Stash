package app.stash.ask

import app.stash.data.AnswerTraceEntity
import app.stash.data.TraceOutcome
import app.stash.data.TraceRoute
import app.stash.data.WrittenBy
import org.json.JSONArray
import org.json.JSONObject
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One lookup in an answer trace (docs/cards/08 16a): its name, its arguments, and the ids and number of what it
 * returned. Ids only: never a note's words, but for the word or name of a shown note that a search matched by sound
 * (card 30), which a purge blanks with the other arguments. Card 08 pass 2 adds the model's turns as their own steps.
 */
data class TraceStep(val lookup: String, val args: Map<String, String?>, val ids: List<String>, val count: Int = ids.size)

object TraceJson {
    fun steps(steps: List<TraceStep>): String = JSONArray().apply {
        for (s in steps) put(
            JSONObject().put("lookup", s.lookup)
                .put("args", JSONObject().apply { for ((k, v) in s.args) put(k, v ?: JSONObject.NULL) })
                .put("ids", JSONArray(s.ids)).put("count", s.count),
        )
    }.toString()

    fun parseSteps(json: String): List<TraceStep> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            val args = o.optJSONObject("args")
            val ids = o.optJSONArray("ids")
            TraceStep(
                o.optString("lookup"),
                args?.keys()?.asSequence()?.associateWith { k -> if (args.isNull(k)) null else args.optString(k) }.orEmpty(),
                ids?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty(),
                o.optInt("count"),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun ids(ids: List<String>): String = JSONArray(ids.distinct()).toString()
}

/**
 * "Why this answer?" (docs/cards/08 16c): the trace in plain sentences. Pure. Arguments blanked by a purge are not
 * shown; the trace then says a note it used has been deleted.
 */
object TraceWords {
    fun routeLabel(name: String?): String? = when (name) {
        "where_is" -> "where is"
        "loans" -> "who has what"
        "open_tasks" -> "what to do"
        "open_tasks_at_place" -> "what to do at a place"
        // OWNER REVIEW (card 59), added wording
        "open_tasks_while_out" -> "what to do while you're out"
        "last_reading" -> "last reading"
        "last_event" -> "when did I last"
        "on_date" -> "what did I note then"
        "last_at" -> "last at a place"
        "last_of" -> "when did I last"
        "by_kind" -> "places of one kind"
        "about" -> "tell me about"
        "did_i" -> "did I"
        "opinion" -> "what did I think"
        "when_is" -> "when is"
        "what_was_that" -> "what was that"
        "recommended" -> "who recommended"
        else -> null
    }

    private fun arg(s: TraceStep, k: String): String? = s.args[k]?.takeIf { it.isNotBlank() }

    private fun found(n: Int, one: String, many: String) = when (n) {
        0 -> "found nothing"
        1 -> "found 1 $one"
        else -> "found $n $many"
    }

    private val DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)

    /** A search's date range as the trace keeps it: "17 November 2026", or "1 October 2026 to 31 October 2026". */
    fun dates(r: DateRange): String = if (r.from == r.to) DATE.format(r.from) else "${DATE.format(r.from)} to ${DATE.format(r.to)}"

    private fun searched(s: TraceStep): String {
        val query = arg(s, "query")
        val dates = arg(s, "dates")?.let { " from $it" }.orEmpty()
        val first = if (query == null && dates.isNotEmpty()) "I looked at your notes$dates and ${found(s.count, "note", "notes")}."
        else "I matched the words of your question" + (query?.let { " (\"$it\")" } ?: "") +
            " against your notes$dates and ${found(s.count, "note", "notes")}."
        val dropped = arg(s, "dropped")?.toIntOrNull() ?: 0
        val left = if (dropped == 0) first else "$first I left out $dropped that had too little of your question."
        return arg(s, "sound")?.let { "$left Matched by sound: $it." } ?: left
    }

    /** The steps that put notes into a message to the model (card 42). */
    val SENDS_NOTES = setOf("model_recent", "model_open_items", "model_search", "model_open", "model_list", "model_history")

    private val KINDS = mapOf(
        "placed" to "where things are", "loan" to "things lent or borrowed", "to_do" to "to-dos", "reading" to "readings", "event" to "things done",
        "reference" to "facts to keep", "idea" to "ideas", "other" to "other notes",
        "musing" to "musings", "opinion" to "opinions", "someday" to "someday things", "reminder" to "reminders",
    )

    private fun leftOut(s: TraceStep) = arg(s, "left_out")?.let { " ($it more left out)" }.orEmpty()

    private fun modelSearch(s: TraceStep): String {
        val limits = listOfNotNull(
            arg(s, "kind")?.let { KINDS[it] ?: it }?.let { "among $it" }, arg(s, "person")?.let { "naming $it" },
            arg(s, "status")?.let { "$it to-dos only" }, arg(s, "from")?.let { "from $it" }, arg(s, "to")?.let { "to $it" },
        ).joinToString(", ").let { if (it.isEmpty()) "" else " ($it)" }
        val what = arg(s, "words")?.let { "for \"$it\"" } ?: "for the newest notes"
        return "The model asked me to search $what$limits: ${found(s.count, "note", "notes")}${leftOut(s)}."
    }

    fun step(s: TraceStep): String = when (s.lookup) {
        "model_recent" -> "I sent the model your question and your notes of the last 30 days: ${s.count}${leftOut(s)}."
        "model_open_items" -> "I sent it your open to-dos: ${s.count}${leftOut(s)}."
        "model_search" -> modelSearch(s)
        "model_open" -> "The model asked to read one note in full."
        "model_list" -> "The model asked for ${arg(s, "status")?.let { "$it " }.orEmpty()}${KINDS[arg(s, "kind")] ?: "one type of note"}: ${found(s.count, "note", "notes")}${leftOut(s)}."
        "model_history" -> "The model asked for every note about ${arg(s, "thing") ?: "one thing"}: ${found(s.count, "note", "notes")}${leftOut(s)}."
        "where_is" -> "I looked up where ${arg(s, "item") ?: "it"} is and ${found(s.count, "note", "notes")}."
        "loans" -> "I looked up things lent or borrowed" + (arg(s, "person")?.let { " with $it" } ?: "") +
            (arg(s, "item")?.let { " ($it)" } ?: "") + " and ${found(s.count, "loan", "loans")}."
        "open_tasks" -> "I looked up your open tasks" + (arg(s, "at_place")?.let { " at $it" } ?: "") + " and ${found(s.count, "task", "tasks")}."
        // OWNER REVIEW (card 59), added wording
        "open_tasks_while_out" -> "I looked up what to do while you're out and ${found(s.count, "task", "tasks")}."
        "readings" -> "I looked up ${arg(s, "metric") ?: "readings"}" + (arg(s, "subject")?.let { " for $it" } ?: "") +
            " and ${found(s.count, "reading", "readings")}."
        "last_session" -> "I looked up the last ${arg(s, "subject") ?: ""} readings".replace("  ", " ") + " and ${found(s.count, "reading", "readings")}."
        "last_event" -> "I looked up events like \"${arg(s, "query") ?: "that"}\" and ${found(s.count, "event", "events")}."
        "captures_on" -> "I looked up what you noted ${arg(s, "said") ?: "then"} and ${found(s.count, "note", "notes")}."
        "about_subject" -> "I looked up notes about ${arg(s, "name") ?: "it"} and ${found(s.count, "note", "notes")}."
        "search_notes" -> searched(s)
        "did_event" -> "I looked for something you did like \"${arg(s, "query") ?: "that"}\" and ${found(s.count, "event", "events")}."
        "filed_items" -> "I went through your sorted notes from the newest day back and ${found(s.count, "note", "notes")}."
        "newer_notes" -> "I checked for newer notes that mention the same thing and ${found(s.count, "note", "notes")}."
        "may_be_done" -> "I checked newer notes for to-dos they say are done and ${found(s.count, "note", "notes")}."
        "model" -> "I asked the model, which asked for the lookups above."
        else -> "I looked something up and ${found(s.count, "note", "notes")}."
    }

    fun explain(t: AnswerTraceEntity): List<String> {
        val out = mutableListOf<String>()
        val label = routeLabel(t.routeName)
        out += if (label != null) "I took this as a '$label' question." else "I didn't recognise the kind of question."
        val all = TraceJson.parseSteps(t.stepsJson)
        val steps = all.filter { it.lookup != AssistantLoop.TURN }
        steps.forEachIndexed { i, s ->
            val line = step(s)
            out += if (i > 0 && s.lookup == "search_notes" && steps[i - 1].count == 0) "That found nothing, so $line" else line
        }
        val turns = all.size - steps.size
        if (turns > 0) out += if (turns == 1) "The model replied once." else "The model replied $turns times."
        if (steps.any { it.lookup in SENDS_NOTES }) when {
            t.errorCode == "CANCELLED" -> out += "You stopped it before there was an answer."
            t.errorCode != null -> out += "The model's reply was not used (code ${t.errorCode})."
            t.writtenBy != WrittenBy.MODEL -> out += "The model said no note answers this."
        }
        if (t.errorCode == "CANCELLED") return out
        val shown = steps.lastOrNull { it.lookup == "search_notes" }?.let { arg(it, "shown") }
        out += when {
            shown == "closest" -> "No note clearly answered it, so the app showed the closest ones."
            t.outcome == TraceOutcome.NO_MATCH -> "Nothing matched, so the answer says I couldn't find a note about that."
            shown == "quote" -> "The answer quotes the one note that matched best, chosen by the app, not the model."
            t.route == TraceRoute.SEARCH -> "The answer is the list of matching notes, made by the app, not the model."
            t.writtenBy == WrittenBy.MODEL -> if (steps.any { it.lookup in SENDS_NOTES }) "The answer was written by the model. The app checked its words and quotes against those notes." else "The answer was written by the model from what the lookups returned."
            t.route == TraceRoute.NONE && t.errorCode != null -> "Something went wrong while answering (code ${t.errorCode})."
            else -> "The answer was written by the app, not the model."
        }
        if (t.question.isBlank() && t.answerText.isBlank()) out += "A note this answer used has since been deleted, so its words are gone from here."
        if (t.markedWrong) out += "You said this was not it."
        return out
    }
}
