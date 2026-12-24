package app.stash.ask

import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.UncheckedText
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

/** Why the model is not asked at all, in the order they are looked at. */
enum class ModelOff { SWITCHED_OFF, NO_KEY, SPEND_LIMIT, OFFLINE }

/** The owner stopped the question. Carries what had been sent by then, for the trace. */
class LoopStopped(val steps: List<TraceStep>, val sourceIds: List<String>, val promptVersion: String) : CancellationException("question stopped")

/**
 * Card 42 item 7: one question, asked of the model with the notes of the last 30 days and four read-only lookups. The
 * limits are kept by this code, not by the model: [Limits]. Whatever the model writes, the only things it can reach are
 * [AskTools]' lookups, which leave Private notes out and change nothing; so an instruction hidden in a note has nothing
 * to act on.
 */
class AssistantLoop(
    private val lookups: Lookups,
    private val model: AskModel,
    /** Null when the model may be asked now. Looked at before the question and before every turn. */
    private val off: () -> ModelOff?,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
    private val limits: Limits = Limits(),
    private val ticker: () -> Long = { System.nanoTime() / 1_000_000 },
) : AskLoop {
    data class Limits(val turns: Int = 5, val calls: Int = 10, val ms: Long = 30_000)

    private val script = AskScript.CURRENT

    override fun usable() = off() == null
    override fun whyNot() = off()

    override suspend fun answer(question: String): LoopOutcome {
        val today = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate()
        val tools = AskTools(lookups, today)
        val start = ticker()
        // Set once the one retry has begun: whatever then goes wrong, the question ends as the turned-down answer would have.
        var turnedDown: String? = null
        val outcome = try {
            withTimeoutOrNull(limits.ms) { exchange(question, tools, today, start) { turnedDown = it } } ?: gaveUp(turnedDown ?: "TIMEOUT", tools)
        } catch (e: CancellationException) {
            throw LoopStopped(tools.steps.toList(), tools.sent, script.version)
        } catch (e: UncheckedText) {
            gaveUp(turnedDown ?: "LONG_NUMBER", tools)
        } catch (e: Exception) {
            gaveUp(turnedDown ?: "LOOP_THREW", tools)
        }
        if (outcome is LoopOutcome.GaveUp) {
            Dbg.event(DbgComponent.ASK, DbgCode.MODEL_GAVE_UP, n1 = tools.steps.count { it.lookup == TURN }, n2 = tools.sent.size)
        }
        return outcome
    }

    private fun gaveUp(code: String, tools: AskTools) = LoopOutcome.GaveUp(code, tools.sent, tools.steps.toList(), script.version)

    private suspend fun exchange(
        question: String, tools: AskTools, today: java.time.LocalDate, start: Long, retrying: (String) -> Unit,
    ): LoopOutcome {
        val first = tools.first(question) ?: return gaveUp("PRIVATE_NAME", tools)
        val talk = model.begin(script, first)
        var results = emptyList<ToolReply>()
        var calls = 0
        for (turn in 1..limits.turns) {
            off()?.let { return gaveUp(it.name, tools) }
            if (!tools.stillSendable()) return gaveUp("NOTE_WITHDRAWN", tools)
            when (val reply = modelTurn(talk, tools, start) { talk.next(results, it) }) {
                is ModelTurn.Failed -> return gaveUp(reply.code, tools)
                is ModelTurn.Reply -> {
                    val first = finish(reply.json, question, tools, today)
                    val fault = (first as? LoopOutcome.GaveUp)?.let { AnswerFault.of(it.reason) }
                    // The retry is one of the model's turns, so there is none after the last.
                    if (fault == null || turn == limits.turns) return first
                    retrying(fault.code)
                    return again(fault, talk, question, tools, today, start) ?: gaveUp(fault.code, tools)
                }
                is ModelTurn.Calls -> {
                    if (turn == limits.turns) break
                    results = reply.calls.map { c -> if (++calls > limits.calls) tools.refused(c) else tools.run(c) }
                }
            }
        }
        return gaveUp("TURN_LIMIT", tools)
    }

    /** One request to the model, for [send] to make with the time that is left, and what is noted about it. */
    private suspend fun modelTurn(talk: AskExchange, tools: AskTools, start: Long, send: suspend (Long) -> ModelTurn): ModelTurn {
        val asked = ticker()
        val reply = try {
            send(limits.ms - (asked - start))
        } finally {
            // Also when the question was stopped or ran out of time: what had gone out is still recorded.
            if (talk.wentOut) tools.wentOut()
        }
        val ms = ticker() - asked
        val code = (reply as? ModelTurn.Failed)?.code
        if (talk.wentOut) tools.steps += TraceStep(
            TURN,
            mapOf("stop" to (code ?: reply.stop), "tokens_in" to reply.usage.prompt.toString(), "tokens_out" to reply.usage.output.toString(), "ms" to ms.toString()),
            emptyList(),
        )
        Dbg.event(DbgComponent.ASK, DbgCode.MODEL_TURN, n1 = reply.usage.prompt, n2 = reply.usage.output, ms = ms)
        return reply
    }

    /**
     * The one retry of an answer the word check turned down, under the rules of any turn and two of its own: the switch,
     * key, limit and connection are looked at again, and so is what is Private. Only an answer that passes the same check
     * counts. No lookup is made for it. Null when there is none.
     */
    private suspend fun again(
        fault: AnswerFault, talk: AskExchange, question: String, tools: AskTools, today: java.time.LocalDate, start: Long,
    ): LoopOutcome.Answered? {
        if (off() != null || !tools.stillSendable() || lookups.namesPrivate(question)) return null
        val reply = modelTurn(talk, tools, start) { talk.again(fault, it) }
        return (reply as? ModelTurn.Reply)?.let { finish(it.json, question, tools, today) as? LoopOutcome.Answered }
    }

    private fun finish(json: String, question: String, tools: AskTools, today: java.time.LocalDate): LoopOutcome {
        val raw = ModelReply.parse(json) ?: return gaveUp(AnswerChecks.BAD_REPLY, tools)
        if (!raw.answered) return LoopOutcome.NoNote(tools.sent, tools.steps.toList(), script.version)
        val restore = tools.texts::restore
        val reply = raw.copy(answer = restore(raw.answer), quotes = raw.quotes.map { it.copy(text = restore(it.text)) })
        return when (val r = AnswerChecks.check(reply, question, today, tools::note)) {
            is AnswerChecks.Result.Failed -> gaveUp(r.code, tools)
            is AnswerChecks.Result.Ok -> LoopOutcome.Answered(
                reply.answer, tools.sent, tools.steps.toList(), script.version,
                quotes = r.cited.map { NoteQuote(checkNotNull(tools.note(it.note)).captureId, it.text) },
            )
        }
    }

    companion object {
        /** The trace step for one reply of the model's. */
        const val TURN = "model_turn"
    }
}
