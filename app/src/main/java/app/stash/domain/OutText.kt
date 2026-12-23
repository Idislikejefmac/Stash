package app.stash.domain

import java.time.LocalDate

/*
 * Card 42 item 2: what a question to the model may be made of. A request body is built from [OutValue]s and from
 * nothing else that holds words of the owner's, and the only maker of an [OutText] is [OutTexts], which blanks every
 * number of six or more digits first. So a request cannot be built from a note's text as it was written: a plain
 * String does not fit. Dates and counts have their own types, because the blanking rule reads "2026-12-03" as one
 * long number.
 */
sealed interface OutValue

/** Words that may leave the phone: blanked, and checked. Only [OutTexts] makes one. */
class OutText private constructor(val value: String) : OutValue {
    override fun toString() = "OutText(${value.length} chars)"

    companion object {
        /** Only [OutTexts] calls this (a test keeps it out of every other file). */
        internal fun mint(value: String): OutText {
            if (NumberBlanking.holdsLongNumber(value)) throw UncheckedText()
            return OutText(value)
        }
    }
}

/** A count or a short note number: at most five digits, so never an owner's long number. */
class OutNumber(val n: Int) : OutValue {
    init { require(n in 0..99_999) { "not a short number" } }
}

/** A day, sent as "2026-12-03". */
class OutDay(val day: LocalDate) : OutValue

class OutFlag(val on: Boolean) : OutValue

class OutList(val items: List<OutValue>) : OutValue

/** Named values. The names are the code's own words. A null value is left out. */
class OutFields(vararg pairs: Pair<String, OutValue?>) : OutValue {
    val fields: List<Pair<String, OutValue>> = pairs.mapNotNull { (k, v) -> v?.let { k to it } }

    init { require(fields.all { (k, _) -> KEY.matches(k) }) { "a name is the code's own word" } }

    private companion object { val KEY = Regex("[a-z_]{1,40}") }
}

/** Every piece of text in a value, for the last check before it is sent. */
fun OutValue.texts(): List<OutText> = when (this) {
    is OutText -> listOf(this)
    is OutList -> items.flatMap { it.texts() }
    is OutFields -> fields.flatMap { it.second.texts() }
    is OutNumber, is OutDay, is OutFlag -> emptyList()
}

/** Text that was about to be sent still held a long number. Carries no words. */
class UncheckedText : IllegalStateException("text for the model still holds a long number")

/**
 * The one maker of [OutText], for one exchange with the model: numbers are blanked as `[number 1]`, `[number 2]`...
 * with one numbering across the exchange (the same number keeps its name), and stay in this object, on the phone.
 * [restore] puts them back into what the model wrote. Not thread-safe: one exchange, one user.
 */
class OutTexts {
    private val originals = mutableListOf<String>()

    /** How many different numbers were blanked. */
    val blanked: Int get() = originals.size

    /** The owner's words (a note, the question), blanked, then cut to [max] characters. */
    fun words(raw: String, max: Int = Int.MAX_VALUE): OutText {
        val spans = NumberBlanking.spans(raw)
        val sb = StringBuilder()
        var at = 0
        for (s in spans) {
            sb.append(raw, at, s.first)
            sb.append(NumberBlanking.placeholder(numberOf(raw.substring(s.first, s.last + 1))))
            at = s.last + 1
        }
        sb.append(raw, at, raw.length)
        val whole = sb.toString()
        return OutText.mint(if (whole.length <= max) whole else cut(whole, max))
    }

    private fun numberOf(original: String): Int {
        val i = originals.indexOf(original)
        if (i >= 0) return i + 1
        originals += original
        return originals.size
    }

    /** At a space when there is one near, and never inside a surrogate pair or a placeholder. */
    private fun cut(s: String, max: Int): String {
        var end = max
        val space = s.lastIndexOf(' ', end)
        if (space > max - 40 && space > 0) end = space
        val open = s.lastIndexOf('[', end - 1)
        if (open >= 0 && s.startsWith("[number ", open) && s.indexOf(']', open) >= end) end = open
        if (end > 0 && s[end - 1].isHighSurrogate()) end--
        return s.substring(0, end).trimEnd()
    }

    /** What the model wrote, with the numbers put back. */
    fun restore(s: String): String = NumberBlanking.restore(s, originals)

    override fun toString() = "OutTexts($blanked numbers)"
}
