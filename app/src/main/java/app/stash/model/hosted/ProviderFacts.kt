package app.stash.model.hosted

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Card 23 item 6: what the explanation card says about one provider, from one table with the date it was checked
 * (docs/PROVIDERS.md, docs/PRIVACY.md "What Anthropic does with it"). Older than a year, the card adds
 * "Check <provider>'s current terms".
 */
data class ProviderFacts(
    val name: String,
    val model: String,
    /** True if the provider says it may train on what is sent. */
    val mayTrain: Boolean,
    /** How long it keeps what is sent, as the line says it ("up to 30 days"). */
    val keepsFor: String,
    /** "$0.06", or null while not measured: the sentence is then left out rather than guessed. */
    val pricePer1000Notes: String?,
    /** One short caveat, or null. */
    val caveat: String?,
    val termsLink: String,
    val checkedOn: LocalDate,
) {
    /** "<Provider name>: <model>. About <price> per 1,000 notes. Says it <does not train / may train> on what you send and keeps it for <period>. <caveat> Checked <date>." */
    fun line(): String = buildString {
        append("$name: $model.")
        pricePer1000Notes?.let { append(" About $it per 1,000 notes.") }
        append(" Says it ${if (mayTrain) "may train" else "does not train"} on what you send and keeps it for $keepsFor.")
        caveat?.let { append(" $it") }
        append(" Checked ${checkedOn.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK))}.")
    }

    fun needsRecheck(today: LocalDate): Boolean = ChronoUnit.DAYS.between(checkedOn, today) > RECHECK_DAYS

    fun recheckLine(): String = "Check $name's current terms"

    companion object {
        const val RECHECK_DAYS = 365L
    }
}

object Providers {
    /**
     * Read on Anthropic's own pages on 2026-11-11 (docs/PRIVACY.md). The price per 1,000 notes is not set: no note has
     * been sent yet (card 04), so the median request size is not measured. OWNER REVIEW: the caveat is this card's
     * wording of PRIVACY.md's "if a request is flagged" row.
     */
    val ANTHROPIC = ProviderFacts(
        name = "Anthropic",
        model = app.stash.model.hosted.anthropic.AnthropicApi.MODEL,
        mayTrain = false,
        keepsFor = "up to 30 days",
        pricePer1000Notes = null,
        caveat = "If it flags a request as breaking its usage rules, it can keep it for up to 2 years.",
        termsLink = "https://www.anthropic.com/legal/commercial-terms",
        checkedOn = LocalDate.of(2026, 11, 11),
    )

    /** The provider in use. Only Anthropic's adapter exists until card 22. */
    val current: ProviderFacts get() = ANTHROPIC
}
