package app.stash.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores one secret (the API key) encrypted with an AES-GCM key that lives in the Android Keystore.
 * The ciphertext is kept in private SharedPreferences; the key itself never leaves the Keystore.
 */
/** Open only so that a test, which has no Keystore, can keep a pretend key in memory. */
open class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    open fun put(name: String, value: String?) {
        if (value.isNullOrEmpty()) {
            prefs.edit().remove(name).apply()
            return
        }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        val blob = Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)
        prefs.edit().putString(name, blob).apply()
    }

    open fun get(name: String): String? = try {
        val blob = prefs.getString(name, null) ?: return null
        val raw = Base64.decode(blob, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    /**
     * Card 10: store [value] on disk now and read it back. False means it could not be kept, and whatever was stored under
     * [name] before is still there.
     */
    fun putAndCheck(name: String, value: String): Boolean {
        val before = prefs.getString(name, null)
        try {
            put(name, value)
            if (prefs.edit().commit() && get(name) == value) return true
        } catch (e: Exception) {
            // The Keystore refused; put back what was there.
        }
        prefs.edit().putString(name, before).commit()
        return false
    }

    private companion object {
        const val ALIAS = "stash_secret_key"
    }
}
