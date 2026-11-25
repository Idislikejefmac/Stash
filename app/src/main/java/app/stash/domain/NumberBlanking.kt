package app.stash.domain

/**
 * Long numbers taken out of text before it may leave the phone (card 31, D90). Every number of
 * [MIN_DIGITS] or more digits becomes `[number 1]`, `[number 2]`... in order; the originals stay on the phone and
 * [Blanked.restore] puts them back into anything that comes back. Pure.
 *
 * "A number" here is read widely, because a missed one leaves the phone and an extra one only costs a model a
 * value it could not have used anyway:
 * - digits with spaces, dashes, dots, commas, colons, brackets, slashes, bars or plus signs between them (up to
 *   three such marks between two parts: "+1 (555) 123-4567", "555.123.4567", "1,250,000", "555 | 0142"), across
 *   line breaks too; "O" between digits is read as a zero ("555-O142");
 * - prices and decimals are not excepted ("$1,250,000" is blanked; "$24.99" has four digits and is not);
 * - spoken digits ("five five five, zero one four two", "double five", "oh"), tens and teens ("fifty five" is two
 *   digits) and spoken magnitudes ("three hundred thousand" is six digits), mixed with written digits.
 */
object NumberBlanking {
    const val MIN_DIGITS = 6

    /** The placeholder for the [n]th number, counting from 1. */
    fun placeholder(n: Int) = "[number $n]"

    private val PLACEHOLDER = Regex("\\[\\s*number\\s+(\\d+)\\s*]", RegexOption.IGNORE_CASE)

    private val UNITS = mapOf(
        "zero" to 0, "oh" to 0, "o" to 0, "nought" to 0, "naught" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
        "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
    )
    private val TEENS = mapOf(
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
        "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
    )
    private val TENS = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fourty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90,
    )
    private val MAGNITUDES = mapOf("thousand" to 1_000L, "million" to 1_000_000L, "billion" to 1_000_000_000L)
    private val REPEATS = mapOf("double" to 2, "triple" to 3)

    /** Letters and digits come apart: "7ABC123" is 7, ABC, 123. */
    private val TOKEN = Regex("\\p{Nd}+|\\p{L}+")

    /** What may stand between two parts of one number. At most [MAX_MARKS] of the marks, and any white space. */
    private const val MARKS = "-‐‑‒–—−.,:;()[]{}<>/\\|+_*#~='’·•"
    private const val MAX_MARKS = 3

    private enum class T { DIGITS, UNIT, TEEN, TENS, HUNDRED, MAGNITUDE, REPEAT, POINT, AND, A }

    private data class Tok(val start: Int, val end: Int, val type: T, val word: String)

    /** Where each long number is in [text]: [start, end) offsets, in order. */
    fun spans(text: String): List<IntRange> {
        val all = TOKEN.findAll(text).toList()
        val out = mutableListOf<IntRange>()
        val run = mutableListOf<Tok>()
        var lastEnd = -1
        fun flush() {
            var items = run.toList()
            // Joining words do not start or end a number.
            while (items.isNotEmpty() && items.first().type in EDGE) items = items.drop(1)
            while (items.isNotEmpty() && items.last().type in EDGE) items = items.dropLast(1)
            if (items.isNotEmpty() && digits(items) >= MIN_DIGITS) out += items.first().start until items.last().end
            run.clear()
        }
        for ((i, m) in all.withIndex()) {
            val type = typeOf(m.value, all.getOrNull(i + 1)?.value)
            if (type == null) { flush(); lastEnd = -1; continue }
            if (run.isNotEmpty() && !joins(text, lastEnd, m.range.first)) flush()
            run += Tok(m.range.first, m.range.last + 1, type, m.value.lowercase())
            lastEnd = m.range.last + 1
        }
        flush()
        return out
    }

    private val EDGE = setOf(T.POINT, T.AND)

    /** True when [text] holds a number of [MIN_DIGITS] or more digits, in any of the forms above. */
    fun holdsLongNumber(text: String): Boolean = spans(text).isNotEmpty()

    private fun joins(text: String, from: Int, to: Int): Boolean {
        if (from < 0) return false
        var marks = 0
        for (i in from until to) {
            val c = text[i]
            if (c.isWhitespace()) continue
            if (c in MARKS) { if (++marks > MAX_MARKS) return false } else return false
        }
        return true
    }

    private fun typeOf(raw: String, next: String?): T? {
        if (raw[0].isDigit()) return T.DIGITS
        val w = raw.lowercase()
        val n = next?.lowercase()
        return when {
            w in UNITS -> T.UNIT
            w in TEENS -> T.TEEN
            w in TENS -> T.TENS
            w == "hundred" -> T.HUNDRED
            w in MAGNITUDES -> T.MAGNITUDE
            // "double five", "triple 0"; not "double check".
            w in REPEATS && n != null && (n in UNITS || (n.length == 1 && n[0].isDigit())) -> T.REPEAT
            w == "point" -> T.POINT
            w == "and" -> T.AND
            // "a hundred thousand"
            (w == "a" || w == "an") && n != null && (n == "hundred" || n in MAGNITUDES) -> T.A
            else -> null
        }
    }

    /**
     * How many digits a run of number words and digits writes. Dictated digits count one each ("five five five" is
     * three); a spoken number counts the digits of its value ("two thousand twenty six" is four).
     */
    private fun digits(run: List<Tok>): Int {
        var count = 0
        var total = 0L
        var cur = 0L
        var open = false
        var state = 0 // 0 start, 1 after a unit or teen, 2 after tens, 3 after hundred, 4 after a magnitude
        fun close() {
            if (open) count += (total + cur).toString().length
            total = 0; cur = 0; open = false; state = 0
        }
        fun start(v: Long, s: Int) { close(); cur = v; open = true; state = s }
        for ((i, t) in run.withIndex()) {
            when (t.type) {
                T.DIGITS -> {
                    val nextType = run.getOrNull(i + 1)?.type
                    if (t.word.length <= 3 && (nextType == T.HUNDRED || nextType == T.MAGNITUDE)) start(t.word.toLong(), 1)
                    else { close(); count += t.word.length }
                }
                T.UNIT -> {
                    val v = UNITS.getValue(t.word).toLong()
                    if (open && v in 1..9 && (state == 2 || state == 3 || state == 4)) { cur += v; state = 1 } else start(v, 1)
                }
                T.TEEN -> {
                    val v = TEENS.getValue(t.word).toLong()
                    if (open && (state == 3 || state == 4)) { cur += v; state = 1 } else start(v, 1)
                }
                T.TENS -> {
                    val v = TENS.getValue(t.word).toLong()
                    if (open && (state == 3 || state == 4)) { cur += v; state = 2 } else start(v, 2)
                }
                T.HUNDRED -> if (open && cur in 1..99 && state != 3) { cur *= 100; state = 3 } else start(100, 3)
                T.MAGNITUDE -> {
                    val m = MAGNITUDES.getValue(t.word)
                    if (open && state != 4) { total += (if (cur == 0L) 1L else cur) * m; cur = 0; state = 4 } else start(m, 4)
                }
                T.REPEAT -> { close(); count += REPEATS.getValue(t.word) - 1 }
                T.A -> start(1, 1)
                T.POINT -> close()
                T.AND -> Unit
            }
        }
        close()
        return count
    }

    /** [text] with every long number blanked, numbered from 1. */
    fun blank(text: String): Blanked = blankFields(listOf(text)).let { Blanked(it.fields.single(), it.originals) }

    /**
     * Several pieces of text that go out together (a note, the word list, names, titles), blanked as one: they share
     * one numbering, and a number whose parts sit at the end of one piece and the start of the next is blanked in
     * both, part by part.
     */
    fun blankFields(fields: List<String>): BlankedFields {
        val joined = fields.joinToString("\n")
        val starts = IntArray(fields.size)
        var off = 0
        for ((i, f) in fields.withIndex()) { starts[i] = off; off += f.length + 1 }
        val originals = mutableListOf<String>()
        val pieces = fields.map { mutableListOf<IntRange>() }
        for (span in spans(joined)) {
            for ((i, f) in fields.withIndex()) {
                val a = maxOf(span.first, starts[i])
                val b = minOf(span.last, starts[i] + f.length - 1)
                if (a <= b) pieces[i] += (a - starts[i])..(b - starts[i])
            }
        }
        val out = fields.mapIndexed { i, f ->
            val sb = StringBuilder()
            var at = 0
            for (r in pieces[i]) {
                sb.append(f, at, r.first)
                originals += f.substring(r.first, r.last + 1)
                sb.append(placeholder(originals.size))
                at = r.last + 1
            }
            sb.append(f, at, f.length)
            sb.toString()
        }
        return BlankedFields(out, originals)
    }

    /** [s] with each `[number k]` that has an original put back. Any other text is left as it is. */
    fun restore(s: String, originals: List<String>): String =
        if (originals.isEmpty()) s else PLACEHOLDER.replace(s) { m ->
            val k = m.groupValues[1].toIntOrNull()
            if (k != null && k in 1..originals.size) originals[k - 1] else m.value
        }

    /** True when [s] holds a placeholder. */
    fun holdsPlaceholder(s: String?): Boolean = s != null && PLACEHOLDER.containsMatchIn(s)
}

/** One text with its long numbers blanked, and the numbers, which never leave the phone. */
class Blanked internal constructor(val text: String, private val originals: List<String>) {
    /** How many numbers were blanked. */
    val count: Int get() = originals.size

    /** Put the numbers back into a quote, title or answer that came back. */
    fun restore(s: String): String = NumberBlanking.restore(s, originals)

    override fun toString() = "Blanked(${text.length} chars, $count numbers)"
}

/** Several texts blanked together (see [NumberBlanking.blankFields]). */
class BlankedFields internal constructor(val fields: List<String>, internal val originals: List<String>) {
    val count: Int get() = originals.size

    fun restore(s: String): String = NumberBlanking.restore(s, originals)

    override fun toString() = "BlankedFields(${fields.size} fields, $count numbers)"
}
