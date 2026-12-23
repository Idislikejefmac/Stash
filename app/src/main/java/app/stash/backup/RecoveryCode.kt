package app.stash.backup

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The backup key as something a person can write down (docs/cards/10 B3): 32 random bytes and a 3-byte check, in
 * Crockford's base 32 (no I, L, O or U), 14 groups of four. The check tells a typing mistake from a wrong code. Never logged.
 */
object RecoveryCode {
    const val KEY_BYTES = 32
    private const val CHECK_BYTES = 3
    private const val CHARS = 56
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun newKey(): ByteArray = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }

    /** "ABCD EFGH ..." */
    fun encode(key: ByteArray): String {
        require(key.size == KEY_BYTES)
        val sb = StringBuilder()
        var buf = 0
        var bits = 0
        for (b in key + check(key)) {
            buf = (buf shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) { bits -= 5; sb.append(ALPHABET[(buf shr bits) and 31]) }
            buf = buf and ((1 shl bits) - 1)
        }
        return sb.chunked(4).joinToString(" ")
    }

    fun groups(code: String): List<String> = code.split(' ')

    /** Upper case, spaces and dashes gone, O read as 0, I and L as 1. */
    fun tidy(typed: String): String = typed.filterNot { it.isWhitespace() || it in "-\u2010\u2011\u2012\u2013\u2014" }
        .uppercase(java.util.Locale.ROOT).map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString("")

    /** The key, or a [BackupFailure] that says what is wrong with what was typed. */
    fun decode(typed: String): ByteArray {
        val s = tidy(typed)
        if (s.any { it !in ALPHABET }) fail(BackupFailure.Why.CODE_CHARACTER)
        if (s.length != CHARS) fail(BackupFailure.Why.CODE_LENGTH)
        val out = ByteArray(KEY_BYTES + CHECK_BYTES)
        var buf = 0
        var bits = 0
        var n = 0
        for (ch in s) {
            buf = (buf shl 5) or ALPHABET.indexOf(ch)
            bits += 5
            if (bits >= 8) { bits -= 8; out[n++] = (buf shr bits).toByte() }
            buf = buf and ((1 shl bits) - 1)
        }
        val key = out.copyOf(KEY_BYTES)
        if (!check(key).contentEquals(out.copyOfRange(KEY_BYTES, out.size))) fail(BackupFailure.Why.CODE_TYPO)
        return key
    }

    private fun check(key: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(key).copyOf(CHECK_BYTES)
}
