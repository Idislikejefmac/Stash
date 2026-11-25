package app.stash.domain

import java.text.Normalizer
import kotlin.math.abs

/**
 * A phonetic key for one word (docs/cards/30): a Metaphone-style reduction, written for this app, no dependency.
 * Two spellings of a name that sound alike should share a key ("Dune" and "doon"). **English only**: the rules below
 * are English spelling habits and say little about other languages. These rules are the specification.
 *
 * The word is lower-cased, accents are removed and everything that is not a to z is dropped. Fewer than two letters:
 * no key. The key has three parts, written `CONSONANTS.V` or `CONSONANTS.V+`:
 *
 * **1. Consonant symbols**, in order, at most [MAX_SYMBOLS] (more are cut off). A word that begins with a vowel
 * starts with `*`, which takes one of those places.
 * - Silent first letter: `kn`, `gn`, `wr`, `pn`, `ps` lose it. (The card says "silent initial k, g, w, p before n,
 *   r, s"; read for every pairing that would also silence the g of "Grace" and the p of "Price", so only the pairs
 *   that are silent in English are listed.) A first `x` is `S` (Xavier, Zavier).
 * - `c`, `k`, `q` are `K`; `ck` is `K`. `c` before `e`, `i`, `y` is `S`. `ch` is `S`, except before `r` or `l`,
 *   where it is `K` (Chris, Kris). `sch` before a vowel `e` or `i` is `S`.
 * - `s`, `z` are `S`; `sh` is `S`. `x` elsewhere is `KS`.
 * - `f`, `v`, `ph` are `F`.
 * - `d`, `t`, `th` are `T`; `tch` is `S`; `dg` before `e`, `i`, `y` is `J`.
 * - `j` is `J`; `g` before `e`, `i`, `y` is `J`, otherwise `G`. `gh` is `G` at the start or before a vowel (ghost,
 *   Meghan) and silent otherwise (night). The g of a `gn` that ends a word is silent (sign).
 * - `h` counts only as the first letter.
 * - `w` counts only before a vowel, as the first letter or after a consonant; otherwise it belongs to a vowel.
 * - `y` is a consonant only as the first letter before a vowel; otherwise it is a vowel.
 * - `b`, `p`, `l`, `m`, `n`, `r` are themselves: m and n are kept apart.
 * - The same symbol twice with no vowel between is written once (doubled letters collapse). Vowels are then dropped.
 *
 * **2. The sound of the first vowel** (the card's rule for pairs that differ only by a vowel, such as Tom and Tim).
 * The first run of vowel letters is put in a class by how it begins:
 * - `A`: a, ai, ay, ae, ei, ey ("Hail" and "Hale")
 * - `E`: e, ea, ee
 * - `I`: i, y, ie ("Sid" and "Syd")
 * - `O`: o, oa, oe, au, aw
 * - `U`: u, oo, ou, ew ("Dune" and "doon")
 * - `Q`: oi, oy
 * - `-`: no vowel at all
 *
 * **3. `+` when the word ends in a sounded vowel** (Dana is not Dan; Mary and Marie both do). A single `e` after a
 * consonant is silent ("Hale", "Mike"), and an `h` after a final vowel is ignored (Sarah, Sara).
 */
object SoundKey {
    const val MAX_SYMBOLS = 6

    /** Two words sound alike only if their lengths are this close: a key cut at six symbols says nothing of the rest. */
    const val MAX_LENGTH_GAP = 3

    private fun vowel(c: Char?) = c != null && c in "aeiouy"

    /** The letters a to z of [word], lower case, accents removed. */
    fun letters(word: String): String =
        Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD).filter { it in 'a'..'z' }

    fun of(word: String): String? {
        var w = letters(word)
        if (w.length < 2) return null
        if (listOf("kn", "gn", "wr", "pn", "ps").any { w.startsWith(it) }) w = w.substring(1)
        if (w.startsWith("x")) w = "s" + w.substring(1)

        val out = StringBuilder()
        // Whether a vowel was met since the last symbol: only then may the same symbol be written again.
        var parted = false
        fun add(symbols: String) {
            for (s in symbols) {
                if (parted || out.isEmpty() || out.last() != s) out.append(s)
                parted = false
            }
        }
        val startsWithY = w[0] == 'y' && vowel(w.getOrNull(1))
        if (vowel(w[0]) && !startsWithY) out.append('*')
        var vowelAt = -1
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val next = w.getOrNull(i + 1)
            val after = w.getOrNull(i + 2)
            var used = 1
            val isVowel = when (c) {
                'a', 'e', 'i', 'o', 'u' -> true
                'y' -> !(i == 0 && startsWithY)
                'w' -> !(vowel(next) && (i == 0 || !vowel(w[i - 1])))
                else -> false
            }
            if (isVowel) {
                // A w that belongs to no vowel (the end of "own" is one that does) starts no vowel run.
                if (vowelAt < 0 && c != 'w') vowelAt = i
                parted = true
                i++
                continue
            }
            when (c) {
                'c' -> when {
                    next == 'h' -> { add(if (after == 'r' || after == 'l') "K" else "S"); used = 2 }
                    next == 'k' -> { add("K"); used = 2 }
                    next == 'e' || next == 'i' || next == 'y' -> add("S")
                    else -> add("K")
                }
                'k', 'q' -> add("K")
                's' -> when {
                    next == 'c' && after == 'h' -> { add("S"); used = 3 }
                    next == 'h' -> { add("S"); used = 2 }
                    else -> add("S")
                }
                'z' -> add("S")
                'x' -> add("KS")
                'f', 'v' -> add("F")
                'p' -> if (next == 'h') { add("F"); used = 2 } else add("P")
                't' -> when {
                    next == 'c' && after == 'h' -> { add("S"); used = 3 }
                    next == 'h' -> { add("T"); used = 2 }
                    else -> add("T")
                }
                'd' -> if (next == 'g' && (after == 'e' || after == 'i' || after == 'y')) { add("J"); used = 2 } else add("T")
                'j' -> add("J")
                'g' -> when {
                    next == 'h' -> { if (i == 0 || vowel(after)) add("G"); used = 2 }
                    next == 'n' && i + 2 == w.length -> {}
                    next == 'e' || next == 'i' || next == 'y' -> add("J")
                    else -> add("G")
                }
                'h' -> if (i == 0) add("H")
                'y' -> add("Y")
                'w' -> add("W")
                else -> add(c.uppercase())
            }
            i += used
        }
        return out.take(MAX_SYMBOLS).toString() + "." + vowelClass(w, vowelAt) + if (endsSounded(w)) "+" else ""
    }

    private fun vowelClass(w: String, at: Int): Char {
        if (at < 0) return '-'
        val two = w.substring(at, minOf(at + 2, w.length))
        return when {
            two == "oi" || two == "oy" -> 'Q'
            two == "au" || two == "aw" -> 'O'
            two == "oo" || two == "ou" || two == "ew" -> 'U'
            two == "ei" || two == "ey" -> 'A'
            else -> when (w[at]) {
                'a' -> 'A'
                'e' -> 'E'
                'i', 'y' -> 'I'
                'o' -> 'O'
                else -> 'U'
            }
        }
    }

    private fun endsSounded(word: String): Boolean {
        val w = if (word.length > 1 && word.last() == 'h' && vowel(word[word.length - 2])) word.dropLast(1) else word
        if (!vowel(w.last())) return false
        // A lone e after a consonant is silent.
        return !(w.last() == 'e' && w.length > 1 && !vowel(w[w.length - 2]))
    }

    /** How many consonant sounds a key holds (the `*` of a leading vowel is not one). */
    fun consonants(key: String): Int = key.substringBefore('.').count { it != '*' }

    /** Both have a key, the keys are the same, and neither word is much longer than the other. */
    fun alike(a: String, b: String): Boolean {
        val k = of(a) ?: return false
        return k == of(b) && abs(letters(a).length - letters(b).length) <= MAX_LENGTH_GAP
    }

    /**
     * Whether two names with different spellings sound like one (card 30 item 5): word for word, or run together
     * ("Kate Lynn", "Caitlin"). A pair of ordinary words that sound alike is not enough ("night" and "knight"), and
     * neither is one consonant sound.
     */
    fun sameName(a: List<String>, b: List<String>, isCommon: (String) -> Boolean): Boolean {
        if (a.isEmpty() || b.isEmpty() || a == b) return false
        if (a.size == b.size) {
            val differing = a.indices.filter { a[it] != b[it] }
            val each = differing.all { alike(a[it], b[it]) && !(isCommon(a[it]) && isCommon(b[it])) }
            val sounds = a.sumOf { w -> of(w)?.let(::consonants) ?: 0 }
            if (each && sounds >= 2) return true
        }
        if (a.size == b.size) return false
        val joinedA = a.joinToString("")
        val joinedB = b.joinToString("")
        if (a.all(isCommon) && b.all(isCommon)) return false
        return alike(joinedA, joinedB) && consonants(of(joinedA) ?: return false) >= 3
    }
}
