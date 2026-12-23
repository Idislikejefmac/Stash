package app.stash.domain

import app.stash.data.CaptureEntity
import app.stash.model.ExtractContext
import app.stash.model.KnownSubject
import app.stash.model.OpenTaskRef

/**
 * Note text that may be sent to a hosted extractor, with the context that may go with it. The constructor is private
 * and the only way in is [Sensitivity.sendable], which refuses a sensitive capture and blanks every number of six or
 * more digits in the note and in the context alike (card 31); a hosted [app.stash.model.Extractor] takes this type,
 * so sending a private note, or an unblanked one, is a compile error. (A test keeps `SendableText.mint` out of every
 * other file.) The numbers themselves stay in this object, on the phone; [restore] puts them back.
 */
class SendableText private constructor(
    /** The note's words, blanked. */
    val value: String,
    /** The word list, names and to-do titles, blanked with the note (one numbering). */
    val context: ExtractContext,
    private val blanked: BlankedFields,
) {
    /** How many numbers were blanked. */
    val numbersBlanked: Int get() = blanked.count

    /** Put the blanked numbers back into a quote, title or field that came back from a model. */
    fun restore(s: String): String = blanked.restore(s)

    override fun toString() = "SendableText(${value.length} chars, $numbersBlanked numbers blanked)"

    companion object {
        /** Only [Sensitivity] calls this. */
        internal fun mint(text: String, context: ExtractContext = ExtractContext()): SendableText {
            val fields = mutableListOf(text)
            fields += context.words
            for (s in context.subjects) { fields += s.name; fields += s.metrics }
            for (t in context.openTasks) fields += t.title
            for (r in context.related) { fields += r.title; fields += r.quote }
            val b = NumberBlanking.blankFields(fields)
            var i = 1
            fun next() = b.fields[i++]
            val words = context.words.map { next() }
            val subjects = context.subjects.map { s -> KnownSubject(next(), s.metrics.map { next() }) }
            val tasks = context.openTasks.map { t -> OpenTaskRef(t.label, next()) }
            val related = context.related.map { r -> r.copy(title = next(), quote = next()) }
            return SendableText(b.fields[0], context.copy(words = words, subjects = subjects, openTasks = tasks, related = related), b)
        }
    }
}

/** Why a capture was (or should be) marked Private. The code is what `capture.sensitive_reason` stores. */
enum class SensitiveReason(val code: String) {
    /** He said so ("private note ..."). */
    SAID("SAID"),

    /** A password, passcode, PIN, combination or an extra word of his. */
    AUTO_SECRET("AUTO_SECRET"),

    /** An account, card, licence or social security number, or a long run of digits. */
    PERSONAL_CODE("PERSONAL_CODE"),
}

/** Softer categories the app only suggests Private for; it never sets the mark itself. */
enum class SuggestCategory { HEALTH, MONEY }

/** The check that keeps private notes on the phone (docs/cards/03 section B). Pure. */
object Sensitivity {
    private val MARKER = Regex(
        "^\\s*(?:(?:ok|okay|um|uh|so)\\b[,.]?\\s+)*(?:this is a private note|this is private|private note|local note|private)\\b[\\s:,.\\-]*",
        RegexOption.IGNORE_CASE,
    )

    private val SECRET_WORDS = listOf(
        Regex("\\bpass ?words?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bpass ?codes?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bPIN\\b"), // capitals only: "pin the map" is not a secret
        Regex("\\bpin (?:number|code)\\b", RegexOption.IGNORE_CASE),
        Regex("\\bcombination\\b", RegexOption.IGNORE_CASE),
        Regex("\\bthe code is\\b", RegexOption.IGNORE_CASE),
        Regex("\\bcode for\\b", RegexOption.IGNORE_CASE),
        Regex("\\bsecurity code\\b", RegexOption.IGNORE_CASE),
    )

    private val PERSONAL_WORDS = listOf(
        Regex("\\bsocial security\\b", RegexOption.IGNORE_CASE),
        Regex("\\bSSN\\b", RegexOption.IGNORE_CASE),
        Regex("\\baccount number\\b", RegexOption.IGNORE_CASE),
        Regex("\\brouting number\\b", RegexOption.IGNORE_CASE),
        Regex("\\bcard number\\b", RegexOption.IGNORE_CASE),
        Regex("\\blicen[cs]e number\\b", RegexOption.IGNORE_CASE),
    )

    /** Six or more digits, with single spaces or dashes allowed between them. A decimal point ends a run. */
    private val DIGIT_RUN = Regex("(?<![\\d.])(?:\\d[ -]?){5,}\\d(?![\\d.]\\d)")

    /** The reason this text must stay on the phone, or null. [extraWords] are the owner's own "always private" words. */
    fun check(text: String, extraWords: List<String> = emptyList()): SensitiveReason? {
        if (removeMarker(text) != null) return SensitiveReason.SAID
        if (SECRET_WORDS.any { it.containsMatchIn(text) }) return SensitiveReason.AUTO_SECRET
        if (extraWords.any { w -> w.isNotBlank() && Regex("\\b" + Regex.escape(w.trim()) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) }) {
            return SensitiveReason.AUTO_SECRET
        }
        if (PERSONAL_WORDS.any { it.containsMatchIn(text) }) return SensitiveReason.PERSONAL_CODE
        if (longRuns(text).any { !isPhoneNumber(text, it) }) return SensitiveReason.PERSONAL_CODE
        return null
    }

    /** The runs of six or more digits that make a note Private unless they are phone numbers (card 03's rule). */
    private fun longRuns(text: String): List<MatchResult> = DIGIT_RUN.findAll(text).filter { m ->
        val prev = text.getOrNull(m.range.first - 1)
        val next = text.getOrNull(m.range.last + 1)
        // "$1,250,000" or "24.99" style numbers are prices and measurements, not codes.
        !(prev == '$' || prev == ',' || next == ',') && m.value.count { it.isDigit() } >= 6
    }.toList()

    /**
     * Card 31 (D90): a run is a phone number, not a code, when it is phone-shaped, a phone word is among the six words
     * before it, and nothing in the note says code, card, account or the like. Deliberately narrow: anything else
     * stays Private as before.
     */
    private fun isPhoneNumber(text: String, m: MatchResult): Boolean {
        if (CODE_WORDS.containsMatchIn(text)) return false
        val groups = m.value.split(' ', '-').filter { it.isNotEmpty() }.map { it.length }
        val digits = m.value.filter { it.isDigit() }
        val shaped = when (groups) {
            listOf(7), listOf(10), listOf(3, 4), listOf(3, 3, 4) -> true
            listOf(11), listOf(1, 3, 3, 4) -> digits.startsWith("1")
            else -> false
        }
        if (!shaped) return false
        val before = WORD.findAll(text.substring(0, m.range.first)).map { it.value.lowercase().removeSuffix("'s").removeSuffix("’s") }.toList()
        return before.takeLast(PHONE_CUE_WORDS).any { PHONE_CUE.matches(it) }
    }

    /** True when every long run in [text] is a phone number by [isPhoneNumber], and there is at least one. */
    fun onlyPhoneNumbers(text: String): Boolean {
        val runs = longRuns(text)
        return runs.isNotEmpty() && runs.all { isPhoneNumber(text, it) }
    }

    private const val PHONE_CUE_WORDS = 6
    private val WORD = Regex("[\\p{L}'’]+")
    private val PHONE_CUE = Regex(
        "numbers?|phones?|cell(?:phone)?s?|mobiles?|call(?:s|ed|ing)?|text(?:s|ed|ing)?|reach(?:es|ed|ing)?|contact(?:s|ed|ing)?",
    )

    /**
     * Words that keep a phone-shaped number Private: it may be a code, an account or an identity number. Wider than
     * [SECRET_WORDS] and [PERSONAL_WORDS] on purpose (any case, whole words).
     */
    private val CODE_WORDS = Regex(
        "\\b(?:codes?|pins?|passwords?|passcodes?|combinations?|accounts?|cards?|ssn|social security|routing|licen[cs]es?|" +
            "policy|policies|member(?:ship)?|serial|ids?|passports?|tax|bank|iban|swift|vin|credit|debit|insurance|" +
            "alarm|gate|locker|lock|safe|door|garage|key ?pad|wifi|wi-fi|secret|private|confidential)\\b",
        RegexOption.IGNORE_CASE,
    )

    /**
     * "private" among the first [EARLY_WORDS] words: the speech engine often garbles the opening
     * ("The private goat cake ..."), so the marker need not be the very first word.
     * Deliberately wide: a note wrongly made Private costs one tap to undo; a secret sent costs far more.
     */
    private const val EARLY_WORDS = 4

    /** A marker said at the end: "make that private", "this is private", "this is a private note". */
    private val TRAILING = Regex(
        "[\\s,.;:\\-]*\\b(?:(?:and|please|ok|okay)\\s+)*(?:(?:make|mark|set|keep)\\s+(?:that|this|it)\\s+(?:as\\s+)?private|this is (?:a )?private(?: note)?)\\b[\\s.!,]*$",
        RegexOption.IGNORE_CASE,
    )

    private val NOTE_AFTER = Regex("^\\s+note\\b[\\s:,.\\-]*", RegexOption.IGNORE_CASE)

    /** The text with every spoken Private marker taken out, or null if it holds none. Pure. */
    private fun removeMarker(text: String): String? {
        var out = text
        var found = false
        if (MARKER.containsMatchIn(out)) {
            out = MARKER.replaceFirst(out, "")
            found = true
        } else {
            val words = Regex("\\S+").findAll(out).take(EARLY_WORDS).toList()
            val i = words.indexOfFirst { w -> w.value.trim { c -> !c.isLetter() }.equals("private", ignoreCase = true) }
            if (i >= 0) {
                var end = words[i].range.last + 1
                NOTE_AFTER.find(out.substring(end))?.let { end += it.value.length }
                out = (out.substring(0, words[i].range.first).trimEnd() + " " + out.substring(end).trimStart()).trim()
                found = true
            }
        }
        if (TRAILING.containsMatchIn(out)) {
            out = TRAILING.replace(out, "")
            found = true
        }
        return if (found) out.trim() else null
    }

    /** Remove the spoken marker phrase. Applied to the stored `text`, never to `raw_text`. */
    fun stripMarker(text: String): String = removeMarker(text) ?: text.trim()

    private val HEALTH = listOf(
        Regex("\\bblood pressure\\b", RegexOption.IGNORE_CASE),
        Regex("\\bblood sugar\\b", RegexOption.IGNORE_CASE),
        Regex("\\bglucose\\b", RegexOption.IGNORE_CASE),
        Regex("\\bi weigh\\b", RegexOption.IGNORE_CASE),
        Regex("\\bdiagnos(?:is|ed)\\b", RegexOption.IGNORE_CASE),
        Regex("\\bprescription\\b", RegexOption.IGNORE_CASE),
        Regex("\\bdoses?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b\\d+(?:\\.\\d+)?\\s?mg\\b", RegexOption.IGNORE_CASE),
    )
    private val MONEY = listOf(
        Regex("\\bsalary\\b", RegexOption.IGNORE_CASE),
        Regex("\\bbalance\\b", RegexOption.IGNORE_CASE),
        Regex("\\bowe[sd]?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bdebt\\b", RegexOption.IGNORE_CASE),
        Regex("\\baccounts?\\b", RegexOption.IGNORE_CASE),
    )

    /** A category to suggest Private for; the note is still filed normally and nothing is set. */
    fun suggest(text: String): SuggestCategory? = when {
        HEALTH.any { it.containsMatchIn(text) } -> SuggestCategory.HEALTH
        MONEY.any { it.containsMatchIn(text) } -> SuggestCategory.MONEY
        else -> null
    }

    /**
     * The only door to [SendableText]: null for a capture marked sensitive, or one [context] says to keep back (it names
     * a Private subject). Otherwise the note and [context] with every
     * number of six or more digits blanked ([NumberBlanking]). Every request to a hosted model starts here.
     */
    fun sendable(capture: CaptureEntity, context: ExtractContext = ExtractContext()): SendableText? =
        if (capture.sensitive || context.keepBack) null else SendableText.mint(capture.text, context)

    /**
     * [text] with every number of six or more digits blanked, for text that goes out with a question (card 40:
     * the question and the note excerpts). The same rule as [sendable].
     */
    fun blank(text: String): Blanked = NumberBlanking.blank(text)

    /** Several pieces that go out in one request, blanked with one numbering (see [NumberBlanking.blankFields]). */
    fun blank(fields: List<String>): BlankedFields = NumberBlanking.blankFields(fields)
}
