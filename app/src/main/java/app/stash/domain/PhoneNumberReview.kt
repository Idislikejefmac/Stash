package app.stash.domain

import app.stash.data.CaptureEntity

/**
 * Card 31 item 5: the one-time list of notes that today's rule marked Private only because they hold a long number,
 * and that the new rule (D90) would leave ordinary because every such number is a phone number. Nothing changes
 * until the owner ticks a note and taps; each change is a MADE_PUBLIC revision. Pure.
 */
object PhoneNumberReview {
    /**
     * May [c] be offered? Only when all of these hold:
     * - it is live and Private, and the reason stored is the automatic PERSONAL_CODE (never SAID or AUTO_SECRET);
     * - the owner has never turned Private on or off for it ([privacyTouched]: a MADE_PRIVATE or MADE_PUBLIC revision);
     * - neither its words nor the words as first heard are Private by today's rules, the owner's own private words
     *   ([extraWords]) included, so no code, account, password or spoken marker is in it;
     * - it holds at least one long number and every one of them is a phone number with a phone word before it.
     */
    fun offer(c: CaptureEntity, privacyTouched: Boolean, extraWords: List<String>): Boolean =
        c.deletedAt == null && c.sensitive && c.sensitiveReason == SensitiveReason.PERSONAL_CODE.code && !privacyTouched &&
            Sensitivity.check(c.text, extraWords) == null && Sensitivity.check(c.rawText, extraWords) == null &&
            Sensitivity.onlyPhoneNumbers(c.text)

    fun heading(n: Int): String = if (n == 1) {
        "This note was marked private because it holds a long number. It looks like a phone number. Make it an ordinary note?"
    } else {
        "These $n notes were marked private because they hold a long number. They look like phone numbers. Make them ordinary notes?"
    }

    const val EXPLAIN = "An ordinary note shows in answers, and may be sent to a hosted model if you switch one on. " +
        "Nothing changes unless you tick a note. " +
        "If you made one private yourself, leave it unticked."
    const val MAKE_ORDINARY = "Make the ticked notes ordinary"
    const val KEEP_ALL = "Keep them all private"
    const val NOT_NOW = "Not now"

    fun banner(n: Int): String =
        if (n == 1) "1 private note looks like a phone number." else "$n private notes look like phone numbers."

    const val REVIEW = "Review"

    fun done(n: Int): String = when (n) {
        0 -> "Nothing changed. Those notes stay private."
        1 -> "1 note is now an ordinary note."
        else -> "$n notes are now ordinary notes."
    }
}
