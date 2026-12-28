package com.velodl.app.ai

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
 * Stores Gemini and Groq API keys encrypted locally with Android Keystore (AES-256-GCM).
 * Keys never leave the device except when calling the official provider endpoint.
 */
class AiKeyStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setGeminiKey(rawKey: String) = saveEncrypted(KEY_GEMINI, rawKey.trim())
    fun getGeminiKey(): String = readDecrypted(KEY_GEMINI)

    fun setGroqKey(rawKey: String) = saveEncrypted(KEY_GROQ, rawKey.trim())
    fun getGroqKey(): String = readDecrypted(KEY_GROQ)

    fun setOpenCodeKey(rawKey: String) = saveEncrypted(KEY_OPENCODE, rawKey.trim())
    fun getOpenCodeKey(): String = readDecrypted(KEY_OPENCODE)

    fun hasGeminiKey(): Boolean = getGeminiKey().isNotBlank()
    fun hasGroqKey(): Boolean = getGroqKey().isNotBlank()
    fun hasOpenCodeKey(): Boolean = getOpenCodeKey().isNotBlank()
    fun hasAnyKey(): Boolean = hasGeminiKey() || hasGroqKey() || hasOpenCodeKey()

    private fun saveEncrypted(slot: String, plaintext: String) {
        if (plaintext.isBlank()) {
            prefs.edit().remove(slot).apply()
            return
        }
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(slot, encoded).apply()
        }
    }

    private fun readDecrypted(slot: String): String {
        val encoded = prefs.getString(slot, null) ?: return ""
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return@runCatching ""
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return@runCatching ""
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "velodl_ai_keys_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "velodl_ai_secrets"
        private const val KEY_GEMINI = "gemini_enc"
        private const val KEY_GROQ = "groq_enc"
        private const val KEY_OPENCODE = "opencode_enc"
    }
}
