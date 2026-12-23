package app.stash.backup

import app.stash.backup.BackupFailure.Why
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.InputStream
import java.io.OutputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The encrypted file (docs/cards/10 B4), version 1: `STASHBAK`, one version byte, 8 bytes that name the key, then
 * Tink's streaming AEAD (AES-256-GCM, HKDF-SHA-256, 1 MB segments) over a zip. The 17 header bytes are plain and are
 * the associated data. The key's name is a one-way mark of the key: it lets a wrong code be told from a damaged file, and
 * says which files in a folder belong to this phone's code.
 */
object BackupContainer {
    private val MAGIC = "STASHBAK".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val KEY_NAME_BYTES = 8
    private const val SEGMENT = 1 shl 20
    val HEADER_BYTES = MAGIC.size + 1 + KEY_NAME_BYTES

    fun keyName(key: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal("stash backup key name v1".toByteArray(Charsets.US_ASCII)).copyOf(KEY_NAME_BYTES)
    }

    /** Closing the returned stream finishes the encryption and closes [out]. */
    fun encrypting(out: OutputStream, key: ByteArray): OutputStream {
        val header = MAGIC + VERSION.toByte() + keyName(key)
        out.write(header)
        return aead(key).newEncryptingStream(out, header)
    }

    /** Reads the plain header; the stream is left at the first encrypted byte. */
    fun readHeader(input: InputStream): ByteArray {
        val h = input.readNBytes(HEADER_BYTES)
        if (h.size < MAGIC.size + 1 || !h.copyOf(MAGIC.size).contentEquals(MAGIC)) fail(Why.NOT_A_BACKUP)
        if (h[MAGIC.size].toInt() != VERSION) fail(Why.NEWER_VERSION)
        if (h.size < HEADER_BYTES) fail(Why.DAMAGED)
        return h
    }

    fun isFor(header: ByteArray, key: ByteArray): Boolean =
        header.copyOfRange(MAGIC.size + 1, HEADER_BYTES).contentEquals(keyName(key))

    fun decrypting(input: InputStream, key: ByteArray): InputStream {
        val h = readHeader(input)
        if (!isFor(h, key)) fail(Why.WRONG_CODE)
        return aead(key).newDecryptingStream(input, h)
    }

    private fun aead(key: ByteArray) = AesGcmHkdfStreaming(key, "HmacSha256", 32, SEGMENT, 0)
}
