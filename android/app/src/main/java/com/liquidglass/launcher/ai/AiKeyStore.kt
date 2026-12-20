package com.liquidglass.launcher.ai

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Whether an Anthropic API key is available to the assistant. */
enum class AiKeySource { NONE, STORED }

/** Encrypts and decrypts small secrets; the Android implementation keeps its key in the Keystore. */
interface SecretCipher {
    /** Returns iv and ciphertext. */
    fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray>
    fun decrypt(iv: ByteArray, cipherText: ByteArray): ByteArray
    fun reset()
}

/** AES-256-GCM with a non-exportable key held by the Android Keystore. */
class KeystoreCipher(private val alias: String = "liquidglass_assistant_key") : SecretCipher {
    private fun key(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        return cipher.iv to cipher.doFinal(plain)
    }

    override fun decrypt(iv: ByteArray, cipherText: ByteArray): ByteArray {
        val k = key(create = false) ?: throw GeneralSecurityException("no key")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
        return cipher.doFinal(cipherText)
    }

    override fun reset() {
        try {
            KeyStore.getInstance(PROVIDER).apply { load(null) }.deleteEntry(alias)
        } catch (e: GeneralSecurityException) {
            // Nothing to delete.
        } catch (e: java.io.IOException) {
            // Keystore unavailable; the ciphertext is removed anyway.
        }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/**
 * Stores the user's Anthropic API key encrypted at rest. Calls do disk and Keystore work: run them
 * off the main thread. A key that can no longer be decrypted (Keystore reset, backup restored on
 * another device) is treated as absent and removed.
 */
class AiKeyStore(
    context: Context,
    private val cipher: SecretCipher = KeystoreCipher(),
) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(): String? {
        val iv = prefs.getString(IV, null) ?: return null
        val data = prefs.getString(DATA, null) ?: return null
        return try {
            val plain = cipher.decrypt(Base64.decode(iv, Base64.NO_WRAP), Base64.decode(data, Base64.NO_WRAP))
            String(plain, Charsets.UTF_8).takeIf { looksLikeKey(it) }
        } catch (e: GeneralSecurityException) {
            clear()
            null
        } catch (e: IllegalArgumentException) {
            clear()
            null
        } catch (e: java.security.ProviderException) {
            // Some Keystore implementations fail transiently; keep the data and report no key for now.
            null
        } catch (e: java.io.IOException) {
            null
        }
    }

    fun source(): AiKeySource = if (load() != null) AiKeySource.STORED else AiKeySource.NONE

    /** Returns false when the key is malformed or could not be encrypted. */
    @Synchronized
    fun save(key: String): Boolean {
        val k = key.trim()
        if (!looksLikeKey(k)) return false
        return try {
            val (iv, data) = cipher.encrypt(k.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(DATA, Base64.encodeToString(data, Base64.NO_WRAP))
                .commit()
        } catch (e: GeneralSecurityException) {
            false
        } catch (e: java.io.IOException) {
            false
        } catch (e: java.security.ProviderException) {
            false
        }
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(IV).remove(DATA).commit()
        cipher.reset()
    }

    companion object {
        private const val PREFS = "assistant_secure"
        private const val IV = "iv"
        private const val DATA = "data"

        fun looksLikeKey(key: String): Boolean = key.length in 20..300 && key.none { it.isWhitespace() } && key.startsWith("sk-")
    }
}
