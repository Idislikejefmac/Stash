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
    /** Keep the recording (card 26k): the added speech model's name as Settings shows it, or null when none is added. */
    val modelName: String? = null,
    /** Keep the recording (card 26k): a speech model is added and ready, so a note can be recorded and written out. */
    val modelReady: Boolean = false,
    /** Keep the recording (card 26k, check C2): this phone was found to block recording while locked. */
    val lockedMicBlocked: Boolean = false,
    /** ...and "When the phone is locked" is "Ask me to unlock first". */
    val lockedAskUnlock: Boolean = false,
    /** Keep the recording (card 26k, check C1): recordings are written out only while Stash is open or the phone charges. */
    val writtenOutOnlyOpenOrCharging: Boolean = false,
    /** Reminders: "Show the first task on the lock screen" (card 06) is on. */
    val lockScreenFirstTask: Boolean = false,
) {
    companion object {
        /** The size a minute in KB, to the nearest 10, as Settings' quality line rounds it. */
        fun kbPerMinute(bytesPerMinute: Int): Int = (bytesPerMinute + 5_000) / 10_000 * 10
    }
}

object ExplanationTexts {
    const val YOU_GET = "What you get"
    const val SENDS = "What it sends"
    const val IF_OFF = "If it's off"
    const val COSTS = "What it costs"

    const val NOTHING_LEAVES = "Nothing leaves your phone."
    const val NOTHING = "Nothing"

    /** Card 49, "what it sends" for filing: on the card, in "What leaves my phone" and in the register. */
    const val FILING_SENDS =
        "The words of each new note, the day you made it, your word list, and up to ten of your earlier notes that look " +
            "related (your words and their dates). " +
            // OWNER REVIEW (card 50): a change to card 49's approved sentence.
            "An earlier note goes the same way only when you ask for earlier notes to be sorted, with up to three notes " +
            "from the three hours before it. " +
            "Never a Private note, never audio, pictures or your location. Numbers of six or more digits are blanked first."

    /** Who receives it, and Anthropic's keeping: the sentences of the card for questions, shared by both cards. */
    private fun goesTo(live: CardLive) =
        "They go to ${live.provider}, under that company's terms${if (live.termsLink.isBlank()) "" else " (${live.termsLink})"}. " +
            KEPT

    private const val KEPT = "It deletes them within 30 days, or keeps them for up to 2 years if it flags them as breaking its rules."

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

        // Card 26k: the state line is [RecordingCard.stateLine]; the locked-phone and screen-off sentences are added to
        // "What it costs" only when they are true; the card is shown at first use by the capture screen.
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
                if (live.lockedMicBlocked) {
                    append(" ")
                    append(if (live.lockedAskUnlock) RecordingCard.LOCKED_ASK_UNLOCK else RecordingCard.LOCKED_NOT_RECORDED)
                } else if (live.writtenOutOnlyOpenOrCharging) {
                    // Not added while locked notes are not recorded at all: then no note is recorded while locked.
                    append(" ").append(RecordingCard.WRITTEN_OUT_LATER)
                }
                append(" You do not see your words while you speak; they appear a moment after the note is saved.")
                append(" Whoever is nearby hears a recording if you play it aloud.")
            },
        )

        // OWNER REVIEW (card 42, D95 to D98): what a question sends. Sorting notes is the next card, with its own switch.
        Capability.HOSTED_MODEL -> CardText(
            title = "A model to answer your questions",
            youGet = "When the phone cannot answer a question by itself, a model reads your notes and answers in a few sentences, with your " +
                "own words and their dates underneath. It only reads: it cannot change a note.",
            sends = "For each question the phone cannot answer: the question, today's date, your notes of the last 30 days, your open to-dos, and any " +
                "older notes the model searches for, each with its date. A spoken question is sent as the phone heard it, before you " +
                "have seen it. ${goesTo(live)} Notes about health and money are sent like any other unless you mark them " +
                "Private. Numbers of six or more digits are taken out first. Never your voice, your location, pictures or the words " +
                "in them, or anything marked Private.",
            ifOff = "Nothing is sent. The phone still answers what it can by itself, such as where you put something or what is on your " +
                "list. For other questions it shows the notes that match.",
            // OWNER REVIEW (card 49): the second sentence.
            costs = "You pay ${live.provider} with your own API key; your chat subscription does not cover this. Stash stops asking the model " +
                "for the rest of the month once questions and note sorting together have cost \$2.",
        )

        // Card 49. The wording is the card's table; the last two sentences of "What it sends" are the question card's.
        Capability.MODEL_FILING -> CardText(
            title = "Let the model sort new notes",
            youGet = "Each new note is sorted into to-dos, reminders, ideas, musings and more, with a topic, and with extra words so " +
                "that loose questions find it. A note that finishes or corrects an older one is linked to it.",
            sends = "$FILING_SENDS ${goesTo(live)}",
            ifOff = "Notes are still saved and sorted by the phone. Nothing is sent when you add a note.",
            costs = "About a fifteenth of a cent a note, from your own key. It shares the \$2 monthly limit with questions.",
        )

        // OWNER REVIEW: the page's "What you get" and "If it's off" also promise outings and the shopping list at the shop
        // (cards 17, 18, 11), which are not built. Only the sentences that are true now are kept.
        Capability.LOCATION_AT_CAPTURE -> CardText(
            title = "Where you were",
            youGet = "Each note remembers where you made it.",
            // OWNER REVIEW (card 54a): the second and fourth lines changed with the fresh, precise position.
            sends = "Nothing leaves your phone. Positions are stored with your notes and in backups you make, and never go to a model.",
            ifOff = "Notes have no place unless you say one (\"at Costco\").",
            costs = "The Location permission \"while using the app\", set to Precise. When you make a note, Stash asks the phone " +
                "where it is, for up to ten seconds; saving does not wait, and it does not follow you. A position more than two " +
                "minutes from the note is not kept, so some notes have none. A rough one is kept too; with Approximate " +
                "every position is rough.",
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

        // OWNER REVIEW (card 59)
        Capability.OUTING_CARD -> CardText(
            title = c.plainName,
            youGet = "When a note says you are at a shop or on your way out, Stash shows the things you said to do there, or on your next errand.",
            sends = NOTHING_LEAVES,
            ifOff = c.withoutIt,
            costs = NOTHING,
        )
    }

    /** Card 54a, above the card and before Android's dialog. OWNER REVIEW. */
    const val PRECISE_LOCATION_LEAD =
        "To remember where you made a note, Stash asks for your exact position while you are using it. It stays with your " +
            "notes, on this phone and in backups you make."

    private fun recordings(n: Int) = if (n == 1) "1 recording" else "$n recordings"

    // ------------------------------------------------------------------ "What leaves my phone" rows

    /** One row's fixed words: what it is and what is sent. Where it goes comes from [destination]. */
    data class RowText(val title: String, val sent: String)

    fun row(kind: Outbound): RowText = when (kind) {
        Outbound.EXTRACT_NOTE -> RowText("Sorting a note", FILING_SENDS)
        Outbound.ANSWER_QUESTION -> RowText(
            "Answering a question",
            "your question (typed, or spoken as the phone heard it), today's date, your notes of the last 30 days, your open to-dos, and older notes the model searches for, with their dates",
        )
    }

    /** Beside the key and the switch in Settings (card 42). */
    // OWNER REVIEW (card 49)
    const val HOSTED_SETTINGS =
        "With an Anthropic API key, a question the phone cannot answer, typed or spoken, goes to a model, with your notes of the last 30 days, your open to-dos " +
            "and any older notes it searches for. If \"Let the model sort new notes\" is on, each new note goes too, with up to ten earlier notes " +
            "that look related. Never audio, location, pictures or Private notes. Without a key everything stays on the phone."

    /** Where a kind goes: the hosted model's company for a hosted kind, otherwise the register's own words. */
    fun destination(kind: Outbound, provider: String): String =
        if (kind.capability in NEEDS_KEY) provider else kind.destination

    /** The capabilities that need the owner's key: each sends to the hosted model's company. */
    val NEEDS_KEY = setOf(Capability.HOSTED_MODEL, Capability.MODEL_FILING)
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
    /** Card 54a: location is allowed, but not precisely. OWNER REVIEW. */
    const val APPROXIMATE = "On, but approximate only, so notes get a rough position. Tap Allow to choose Precise."

    fun line(switchOn: Boolean, on: Boolean, permission: String?, permissionGranted: Boolean, refusedJustNow: Boolean): String = when {
        on -> ON
        refusedJustNow && permission != null -> "The ${PermissionNames.of(permission)} permission was not allowed, so this stays off."
        switchOn && permission != null && !permissionGranted -> "Not working yet: the ${PermissionNames.of(permission)} permission is not allowed."
        else -> OFF
    }
}

/**
 * Card 26k: "Keep the recording" (Capability.VOICE_RECORDING). Its state line, its two variant sentences (from
 * docs/EXPLANATION_CARDS.md) and the first-use rule. Pure Kotlin.
 */
object RecordingCard {
    /** Card 26k item 5's wording. */
    const val NO_MODEL_LINE = "On, but no speech model is added: voice notes are written down by the phone and nothing is recorded"

    /** Added to "What it costs" only if this phone blocks recording while locked (check C2), as the page gives it. */
    const val LOCKED_NOT_RECORDED =
        "From a locked phone, a note is written down by the phone as you speak and is not recorded. Unlock first to keep a recording."

    /**
     * OWNER REVIEW, added wording: the page's locked sentence is untrue when "When the phone is locked" is "Ask me to
     * unlock first" (Stash then asks to unlock, and offers "Quick note instead").
     */
    const val LOCKED_ASK_UNLOCK =
        "From a locked phone, Stash asks you to unlock first to keep a recording. A quick note instead is written down by the phone and not recorded."

    /** Added to "What it costs" only if recordings are not written out with the screen off (check C1 outcome J3), as the page gives it. */
    const val WRITTEN_OUT_LATER =
        "A note recorded while the phone is locked is sometimes not written out until you next open Stash or charge the phone. " +
            "It is saved and can be played meanwhile."

    /**
     * "On · 214 recordings, 34 MB · <the model's name>"; the no-model line; "Off"; or card 23's permission lines. The counts
     * and the name are left out while they are not known.
     */
    fun stateLine(switchOn: Boolean, permissionGranted: Boolean, refusedJustNow: Boolean, live: CardLive): String {
        val mic = Capability.VOICE_RECORDING.permissions.first()
        if (!switchOn || !permissionGranted) return CardState.line(switchOn, false, mic, permissionGranted, refusedJustNow)
        if (!live.modelReady) return NO_MODEL_LINE
        return buildString {
            append(CardState.ON)
            val n = live.recordingsCount
            val bytes = live.recordingsBytes
            if (n != null && bytes != null) {
                // OWNER REVIEW, added wording: "no recordings yet" (the card gives only the form with a count).
                append(" · ").append(if (n <= 0) "no recordings yet" else "${if (n == 1) "1 recording" else "$n recordings"}, ${RecordingsWords.size(bytes)}")
            }
            live.modelName?.let { append(" · ").append(it) }
        }
    }

    /**
     * Card 23 item 4 for this switch (26k item 3): the card is shown before a recording is made, the first time one would
     * be. Not for someone who has already had a recorded note (26g's one-time line was shown then).
     */
    fun askBeforeRecording(wouldRecord: Boolean, firstUseDue: Boolean, alreadyRecorded: Boolean): Boolean =
        wouldRecord && firstUseDue && !alreadyRecorded
}
