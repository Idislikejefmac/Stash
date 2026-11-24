package app.stash.domain

/*
 * Card 23: the five lines shown beside every switch, and the row text of "What leaves my phone". Pure Kotlin.
 *
 * The wording is copied from docs/EXPLANATION_CARDS.md (and, for the camera and the picture reader, from
 * docs/cards/16k-picture-explanations.md, which adds those two cards to that page). It is not reworded here. Where a
 * sentence of that page is not true of the app as built, it is left out or replaced by a plain true sentence, and the
 * place is marked "OWNER REVIEW" below; the list is in the card's "What was built, and what differs".
 *
 * Every Capability and every Outbound kind is answered by an exhaustive `when`, so adding an enum value without its
 * text does not compile, and ExplanationCardsTest checks that every line is filled.
 */

/** One card: the title, then the four lines, always in this order. A line that does not apply says "Nothing". */
data class CardText(
    val title: String,
    val youGet: String,
    val sends: String,
    val ifOff: String,
    val costs: String,
) {
    /** The four labelled lines, in the order they are drawn. */
    val lines: List<Pair<String, String>>
        get() = listOf(
            ExplanationTexts.YOU_GET to youGet,
            ExplanationTexts.SENDS to sends,
            ExplanationTexts.IF_OFF to ifOff,
            ExplanationTexts.COSTS to costs,
        )
}

/**
 * The live values a card fills in. Each has a harmless default so a card can always be drawn; the screen passes the
 * real figures it has.
 */
data class CardLive(
    /** The hosted model's company, e.g. "Anthropic" (from ProviderFacts). */
    val provider: String = "the model's company",
    /** The link to that company's terms. */
    val termsLink: String = "",
    /** Voice notes: true when a voice note is recorded and written out by Stash (VOICE_RECORDING on and a model ready). */
    val recordingRoute: Boolean = false,
    /** Keep the recording: the size a minute at the chosen quality, in KB (AudioFormat.approxBytesPerMinute). */
    val recordingKbPerMinute: Int = 90,
    /** Keep the recording: how many recordings are kept, and their bytes. Null when not counted yet. */
    val recordingsCount: Int? = null,
    val recordingsBytes: Long? = null,
    /** Keep the recording: the speech model's size in MB, or null when none is added. */
    val modelMegabytes: Long? = null,
    /** Reminders: "Show the first task on the lock screen" (card 06) is on. */
    val lockScreenFirstTask: Boolean = false,
)

object ExplanationTexts {
    const val YOU_GET = "What you get"
    const val SENDS = "What it sends"
    const val IF_OFF = "If it's off"
    const val COSTS = "What it costs"

    const val NOTHING_LEAVES = "Nothing leaves your phone."
    const val NOTHING = "Nothing"

    /**
     * Voice notes, "What it sends": the sentence "We have not yet confirmed this on your phone model." is shown until the
     * aeroplane-mode test in docs/EXPERIMENT_LOG.md is recorded as passed. Not recorded yet (2026-11-24).
     */
    const val AEROPLANE_TEST_PASSED = false

    fun of(c: Capability, live: CardLive = CardLive()): CardText = when (c) {
        Capability.VOICE_CAPTURE -> CardText(
            title = "Voice notes",
            youGet = "Speak a note instead of typing it, from the lock screen too.",
            sends = buildString {
                append("Nothing leaves your phone. ")
                append(
                    if (live.recordingRoute) {
                        "Your voice is recorded and turned into words by Stash itself, on the phone; see \"Keep the recording\"."
                    } else {
                        "Your voice is turned into words by the phone's own speech recogniser and the sound is not kept."
                    },
                )
                if (!AEROPLANE_TEST_PASSED) append(" We have not yet confirmed this on your phone model.")
            },
            ifOff = "You can still type notes.",
            costs = "The Microphone permission. The microphone is used only while the \"Listening\" or \"Recording\" screen is showing.",
        )

        // Card 26k adds the state line, the locked-phone and screen-off variants, and shows this card at first use.
        Capability.VOICE_RECORDING -> CardText(
            title = "Keep the recording",
            youGet = "Every voice note keeps its sound. If a word was written down wrong, you can listen, fix it, and have the note " +
                "written out again. A long note with pauses is written out whole.",
            sends = "Nothing leaves your phone. Recordings are kept inside Stash, encrypted, where no other app can open them. They " +
                "are never sent to a model and never appear in notifications. Stash's own speech model writes them out on the phone.",
            ifOff = "Voice notes still work. The phone writes down your words as you speak and no sound is kept. You can't listen " +
                "again or have a note written out again.",
            costs = buildString {
                append("About ${live.recordingKbPerMinute} KB of storage a minute of speech, kept until you delete the note or the recording")
                if (live.recordingsCount != null && live.recordingsBytes != null) {
                    append("; so far ${recordings(live.recordingsCount)}, ${RecordingsWords.size(live.recordingsBytes)}")
                }
                append(".")
                live.modelMegabytes?.let { append(" The speech model, $it MB on the phone.") }
                append(" You do not see your words while you speak; they appear a moment after the note is saved.")
                append(" Whoever is nearby hears a recording if you play it aloud.")
            },
        )

        // OWNER REVIEW: the page's card describes card 04 (sorting by a model, answers in a sentence, a monthly limit).
        // None of that is built: no hosted extractor is registered and the Ask screen never calls a model, so nothing is
        // sent even with this switch on and a key saved. These lines say that plainly until card 04 replaces them with
        // the page's text. The "If it's off" line is the page's, less its last sentence (see the card's hand-back).
        Capability.HOSTED_MODEL -> CardText(
            title = "A model to understand your notes",
            youGet = "Nothing yet. This version of Stash does not send notes to a model, even with this switch on and a key saved.",
            sends = "Nothing leaves your phone yet. Once it is connected: the words of a note and your word list, to " +
                "${live.provider}, under that company's terms${if (live.termsLink.isBlank()) "" else " (${live.termsLink})"}. " +
                "Never your voice, your location, the date or time, pictures, or anything marked Private.",
            ifOff = "Notes are saved and searchable by their words. Simple sentences (\"I put X in Y\", \"I need to…\", " +
                "\"pool pH 7.2\") are still sorted by built-in rules. Other notes are kept unsorted and marked \"needs a model\".",
            costs = "Nothing yet: no request is made, so nothing is paid. Once it is connected you pay ${live.provider} with your " +
                "own key; your chat subscription does not cover this.",
        )

        // OWNER REVIEW: the page's "What you get" and "If it's off" also promise outings and the shopping list at the shop
        // (cards 17, 18, 11), which are not built. Only the sentences that are true now are kept.
        Capability.LOCATION_AT_CAPTURE -> CardText(
            title = "Where you were",
            youGet = "Each note remembers where you made it.",
            sends = "Nothing leaves your phone. Positions are stored with your notes and never go to a model.",
            ifOff = "Notes have no place unless you say one (\"at Costco\").",
            costs = "The Location permission \"while using the app\". The app reads the position the phone already has when you " +
                "make a note; it does not follow you.",
        )

        Capability.REMINDERS -> CardText(
            title = "Reminders",
            youGet = "\"You have 3 things you wanted to do\", once on a day when there is something to say.",
            // OWNER REVIEW: the page's sentence is untrue while "Show the first task on the lock screen" is on; the
            // second form is added wording.
            sends = if (live.lockScreenFirstTask) {
                "Nothing leaves your phone. On the lock screen a reminder shows a count and your first task, because you " +
                    "turned on \"Show the first task on the lock screen\"."
            } else {
                "Nothing leaves your phone. On the lock screen a reminder shows a count, not your words."
            },
            ifOff = "Your list is still there when you open the app or ask \"what should I handle?\".",
            costs = "The Notifications permission. Never more than two scheduled reminders a day, none at night, and it backs off " +
                "if you ignore it.",
        )

        // Card 16k item 2 replaces "About 250 KB" with the measured size and the live count.
        Capability.PICTURES -> CardText(
            title = "Pictures",
            youGet = "A photo or screenshot kept with a note. The app reads any printed words in it so you can find it by them later.",
            sends = "Nothing leaves your phone. Pictures are kept inside Stash, not in your gallery, so your photo backup does not " +
                "pick them up. They never appear in notifications.",
            ifOff = "Notes are words only.",
            costs = "About 250 KB of storage a picture. The Camera permission if you take pictures inside Stash; none if you share " +
                "them in from another app. A picture you share in from your gallery is still in your gallery too.",
        )

        // From docs/cards/16k (added to docs/EXPLANATION_CARDS.md with this card).
        Capability.CAMERA -> CardText(
            title = "The camera in Stash",
            youGet = "Take a photo straight into a note. It never goes into your gallery.",
            sends = "Nothing leaves your phone.",
            ifOff = "Share pictures in from another app, or pick them from your gallery.",
            costs = "The Camera permission. The camera is used only while the camera screen is showing.",
        )

        // From docs/cards/16k (added to docs/EXPLANATION_CARDS.md with this card).
        Capability.PICTURE_TEXT -> CardText(
            title = "Read the words in pictures",
            youGet = "Find a picture later by the words printed on it, such as a label or a headline.",
            sends = "Your pictures and their words are not sent. The reader is made by Google and sends Google figures about how " +
                "it is used and how it performs. Stash cannot switch that part off while this is on.",
            ifOff = "Pictures are found by what you said, the place and the date.",
            costs = "About 4 MB of the app's size. Nothing in money.",
        )

        // OWNER REVIEW: docs/EXPLANATION_CARDS.md has no card for this switch. Added wording, checked against
        // triggers/Triggers.kt (an ongoing notification, "Add a note", shown on the lock screen, no note text).
        Capability.CAPTURE_NOTIFICATION -> CardText(
            title = "Add a note from the lock screen",
            youGet = "A notification with an \"Add a note\" button stays in place, so you can start a note from the lock screen.",
            sends = "Nothing leaves your phone. The notification shows no words from your notes.",
            ifOff = "You can still use the Quick Settings tile and the button in the app.",
            costs = "The Notifications permission. The notification stays in your notification list while this is on.",
        )
    }

    private fun recordings(n: Int) = if (n == 1) "1 recording" else "$n recordings"

    // ------------------------------------------------------------------ "What leaves my phone" rows

    /** One row's fixed words: what it is and what is sent. Where it goes comes from [destination]. */
    data class RowText(val title: String, val sent: String)

    fun row(kind: Outbound): RowText = when (kind) {
        // OWNER REVIEW: the page's row also lists "names of things, open to-do titles"; the request as built
        // (model/hosted AnthropicJson.structureRequest) sends only the note's words and the word list.
        Outbound.EXTRACT_NOTE -> RowText("Sorting a note", "the note's words and your word list")
        // OWNER REVIEW: the page says "short excerpts of the notes looked up"; the request as built sends the whole
        // words of up to three matching notes (AnthropicJson.answerRequest).
        Outbound.ANSWER_QUESTION -> RowText("Answering a question", "your question and the words of up to three matching notes")
    }

    /** Where a kind goes: the hosted model's company for a hosted kind, otherwise the register's own words. */
    fun destination(kind: Outbound, provider: String): String =
        if (kind.capability == Capability.HOSTED_MODEL) provider else kind.destination
}

/** Android's own names for the permissions a capability asks for, as its permission screens show them. */
object PermissionNames {
    fun of(permission: String): String = when (permission) {
        "android.permission.RECORD_AUDIO" -> "Microphone"
        "android.permission.POST_NOTIFICATIONS" -> "Notifications"
        "android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION" -> "Location"
        "android.permission.CAMERA" -> "Camera"
        else -> permission.substringAfterLast('.').lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

/**
 * The card's state line (card 23 item 3), in plain words. OWNER REVIEW: the page gives no wording for these; the
 * "not allowed yet" form follows the line Settings already showed.
 */
object CardState {
    const val ON = "On"
    const val OFF = "Off"

    fun line(switchOn: Boolean, on: Boolean, permission: String?, permissionGranted: Boolean, refusedJustNow: Boolean): String = when {
        on -> ON
        refusedJustNow && permission != null -> "The ${PermissionNames.of(permission)} permission was not allowed, so this stays off."
        switchOn && permission != null && !permissionGranted -> "Not working yet: the ${PermissionNames.of(permission)} permission is not allowed."
        else -> OFF
    }
}
