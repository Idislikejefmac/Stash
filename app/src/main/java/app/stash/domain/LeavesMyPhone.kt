package app.stash.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Card 23 item 5: the rules of the "What leaves my phone" screen, apart from drawing. Pure Kotlin. Everything here is
 * drawn from the Outbound register (card 13), so a kind of request the app can make always has a row, and a row
 * exists only for a kind the app can make.
 */
object LeavesMyPhone {
    const val TITLE = "What leaves my phone"

    /** Every capability that gates a kind of request: the switches "Turn everything off" turns off. */
    val sendingCapabilities: Set<Capability> get() = Outbound.entries.map { it.capability }.toSet()

    /** The header, as its bold first sentence and the rest. */
    data class Header(val bold: String, val rest: String)

    /**
     * [kindsOn]: how many kinds of request are allowed now. [readerOn]: the picture reader (Google's ML Kit) is on, which
     * reports usage figures to Google by itself; the "Nothing leaves your phone" header is then not shown (card 16k
     * item 5, built here so that the header cannot say something untrue).
     */
    fun header(kindsOn: Int, readerOn: Boolean): Header = when {
        kindsOn > 0 -> Header(if (kindsOn == 1) "1 thing can leave your phone." else "$kindsOn things can leave your phone.", "They are listed first.")
        readerOn -> Header("Nothing you chose to send leaves your phone.", "One thing leaves by itself: see below.")
        else -> Header("Nothing leaves your phone.", "Every option that sends anything is off.")
    }

    /** One row: a kind of request, where it goes, what is sent, and its state. */
    data class Row(val kind: Outbound, val title: String, val goesTo: String, val sent: String, val on: Boolean, val state: String)

    /** Every kind, the ones that are on first, each in register order. */
    fun rows(
        isOn: (Capability) -> Boolean,
        stats: (Outbound) -> OutboundStats?,
        provider: String,
        nowMs: Long,
        zone: ZoneId,
        /** False while no key for the hosted model is saved: the switch may be on, but nothing can be sent. */
        keyAdded: Boolean = true,
    ): List<Row> = Outbound.entries.map { k ->
        val t = ExplanationTexts.row(k)
        val switchOn = isOn(k.capability)
        // Filing goes with the model's key, which is not handed out while the model switch is off (card 49).
        val blocked = when {
            !switchOn -> null
            k.capability == Capability.MODEL_FILING && !isOn(Capability.HOSTED_MODEL) -> FilingWords.MODEL_OFF
            !keyAdded && k.capability in ExplanationTexts.NEEDS_KEY -> NO_KEY_STATE
            else -> null
        }
        if (blocked != null) {
            Row(k, t.title, ExplanationTexts.destination(k, provider), t.sent, false, blocked)
        } else {
            Row(k, t.title, ExplanationTexts.destination(k, provider), t.sent, switchOn, state(switchOn, stats(k), nowMs, zone))
        }
    }.sortedBy { if (it.on) 0 else 1 }

    /** The switch is on but there is no key, so nothing can leave; said plainly instead of "On". */
    const val NO_KEY_STATE = "Switch on, but no key added, so nothing is sent"

    /** "On · 212 this month · last today 9:14", "On · 0 this month", or "Off". */
    fun state(on: Boolean, s: OutboundStats?, nowMs: Long, zone: ZoneId): String {
        if (!on) return CardState.OFF
        val month = monthOf(nowMs, zone)
        val n = if (s != null && s.month == month) s.countThisMonth else 0
        val last = s?.lastAt?.let { " · last " + whenLast(it, nowMs, zone) } ?: ""
        return "${CardState.ON} · $n this month$last"
    }

    private fun monthOf(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).let { "%04d-%02d".format(it.year, it.monthValue) }

    /** "today 9:14" or "3 Nov". */
    fun whenLast(at: Long, nowMs: Long, zone: ZoneId): String {
        val a = Instant.ofEpochMilli(at).atZone(zone)
        val n = Instant.ofEpochMilli(nowMs).atZone(zone)
        return if (a.toLocalDate() == n.toLocalDate()) "today " + a.format(DateTimeFormatter.ofPattern("H:mm", Locale.UK))
        else a.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
    }

    /** Sets every sending capability off. Card 19, when built, also cancels the watch worker here. */
    fun turnEverythingOff(setSwitch: (Capability, Boolean) -> Unit) {
        sendingCapabilities.forEach { setSwitch(it, false) }
    }

    const val TURN_EVERYTHING_OFF = "Turn everything off"

    // The three paragraphs under the rows, always shown (docs/EXPLANATION_CARDS.md), each as bold start and the rest.
    val NEVER_SENT = Header(
        "Never sent, whatever is switched on:",
        "your voice and any recording of it · your location · the time of day of a note · anything marked Private · " +
            "pictures (unless you agree to one) · usage statistics or crash reports (there are none).",
    )
    val NOT_IN_CONTROL = Header(
        "Sent with any request and not in Stash's control:",
        "the receiving company sees your internet address and the moment the request arrives, and knows which key (so which " +
            "account) it came from.",
    )
    val NO_SERVER = Header("Stash has no server.", "There is no Stash account and nobody at Stash to send anything to.")

    /**
     * Card 16k item 5's paragraph, shown only while the picture reader is on. OWNER REVIEW: the card's text names
     * "text and barcode readers" and "your codes"; no barcode reader is in this build (card 21 is not built), so it is
     * cut to the text reader. Card 21 puts the barcode words back when it adds its reader.
     */
    val READER = Header(
        "Sent without asking each time:",
        "Google's text reader, which runs on your phone, sends Google figures about how it is used. Not your pictures or " +
            "their words. Turn off 'Read the words in pictures' to stop the text reader.",
    )

    /**
     * OWNER REVIEW, added wording: "Export notes as text" in Settings (the prototype's) hands every note, Private ones and
     * places included, to whichever app he picks. Stash itself sends nothing, but "never sent" would read as a promise
     * that covers it. Card 10 replaces that export; this line goes when it does.
     */
    const val EXPORT_NOTE =
        "\"Export notes as text\" in Settings is different: it hands all your notes, Private ones and places included, to the app you pick."
}
