package app.stash.eval

import app.stash.domain.MemorySpendStore
import app.stash.domain.OutboundGate
import app.stash.domain.SpendGuard
import app.stash.model.Extractor
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.hosted.anthropic.AnthropicFiler
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.time.ZoneOffset

/** How a scorecard run has its notes filed: the real filer over [poster]. */
class Filing(poster: HttpPoster, key: String = "replay", private val spend: SpendGuard? = null) {
    val filer: Extractor = AnthropicFiler(GatedPoster(OutboundGate { }, poster), { key }, { spend?.add(it) })

    /** Notes whose records are the model's. */
    var filed = 0

    fun canSpend() = spend?.atLimit() != true
}

/**
 * Card 49: the scorecard with the corpus notes filed from recorded replies. A reply is kept under the whole request it
 * answered, so a replayed reply can only ever go to exactly the note, day and related items it was given for: its link
 * `to` numbers cannot point at anything else. A request that was not recorded is counted, and the gate fails.
 *
 * A recording made by `scoreFiler` for the `corpus` set cannot be used: it has no held-out notes, so later notes are
 * offered other related items than in the scorecard, and it does not say which request each reply answered.
 */
object FiledScorecard {
    const val MAX_CENTS = 40

    private fun key(body: String) = MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Keeps every good reply; the same request a second time is answered from what is kept, and not paid for again. */
    class Recording(private val inner: HttpPoster) {
        private val kept = linkedMapOf<String, HttpReply>()
        var sent = 0
        var unanswered = 0

        val poster = HttpPoster { r ->
            val k = key(r.body)
            kept[k] ?: try {
                inner.post(r).also { sent++; if (it.status in 200..299) kept[k] = it else unanswered++ }
            } catch (e: IOException) {
                unanswered++
                throw e
            }
        }

        fun json(): String = JSONObject().put("model", AnthropicApi.MODEL).put(
            "byRequest",
            JSONObject().apply { kept.forEach { (k, v) -> put(k, JSONObject().put("status", v.status).put("body", v.body)) } },
        ).toString(1)
    }

    /** Gives recorded replies back. Never opens a connection. */
    class Replay(json: String) {
        private val kept = requireNotNull(JSONObject(json).optJSONObject("byRequest")) {
            "not a scorecard recording: make one with gradlew :app:scoreFiler -Pset=scorecard"
        }
        private val used = mutableSetOf<String>()

        /** Requests the run made that the recording has no reply for. */
        var missing = 0
            private set

        /** Recorded replies the run never asked for. */
        val unused: Int get() = kept.length() - used.size

        val poster = HttpPoster { r ->
            val k = key(r.body)
            val o = kept.optJSONObject(k)
            if (o == null) {
                missing++
                throw IOException("not recorded")
            }
            used += k
            HttpReply(o.getInt("status"), o.getString("body"))
        }
    }

    /** Makes the requests of both scorecard runs, with no question asked. Says only totals. */
    fun record(notes: List<EvalCorpus.Note>, recording: Recording, apiKey: String, maxCents: Int, say: (String) -> Unit) {
        val spend = SpendGuard(MemorySpendStore(), AnthropicApi.PRICES, { UnderstandingScorecard.NOW }, { ZoneOffset.UTC }, maxCents)
        val filing = Filing(recording.poster, apiKey, spend)
        UnderstandingScorecard.run(notes.filter { it.probe }, emptyList(), filing = filing)
        UnderstandingScorecard.run(notes, emptyList(), filing = filing)
        say("requests sent: ${recording.sent}; not answered: ${recording.unanswered}; notes filed by the model (both runs): ${filing.filed}")
        say("cost $" + "%.5f".format(java.util.Locale.ROOT, spend.spentNanos() / 1e9))
        if (spend.atLimit()) say("INCOMPLETE: stopped at the limit of $maxCents cents; record again with a higher -PmaxCents")
        if (recording.unanswered > 0) say("INCOMPLETE: some requests had no good reply; record again")
    }
}
