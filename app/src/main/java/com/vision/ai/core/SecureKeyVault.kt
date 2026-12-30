package com.vision.ai.core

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
 * Hardware-backed Android Keystore AES-256-GCM vault for API keys and tokens.
 */
object SecureKeyVault {
    private const val PREF_NAME = "vision_encrypted_vault"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "vision_master_aes_key"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    const val KEY_GEMINI = "gemini_api_key"
    const val KEY_OPENAI_COMPAT = "openai_compat_key"
    const val KEY_GITHUB_TOKEN = "github_token"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        kg.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    fun put(context: Context, keyName: String, value: String) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(keyName).apply()
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val enc = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + enc.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(enc, 0, combined, iv.size, enc.size)
            prefs.edit().putString(keyName, "gcm:" + Base64.encodeToString(combined, Base64.NO_WRAP)).apply()
        } catch (_: Exception) {
            // Keystore unavailable: record the fact so the UI can warn the user.
            // Do NOT silently store secrets in plaintext.
            prefs.edit()
                .putString(keyName, "")
                .putBoolean("keystore_unavailable", true)
                .apply()
        }
    }

    fun get(context: Context, keyName: String): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(keyName, "") ?: ""
        if (raw.isEmpty()) return ""
        if (raw.startsWith("plain:")) return raw.removePrefix("plain:")
        if (!raw.startsWith("gcm:")) return raw
        return try {
            val bytes = Base64.decode(raw.removePrefix("gcm:"), Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val ct = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    /** True if the Android Keystore failed and secrets could not be hardware-encrypted. */
    fun isKeystoreUnavailable(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean("keystore_unavailable", false)

    fun summary(context: Context): String {
        val parts = mutableListOf<String>()
        if (get(context, KEY_GEMINI).isNotBlank()) parts.add("Gemini")
        if (get(context, KEY_OPENAI_COMPAT).isNotBlank()) parts.add("OpenAI-Compat")
        if (get(context, KEY_GITHUB_TOKEN).isNotBlank()) parts.add("GitHub")
        return if (parts.isEmpty()) "No Cloud Keys (Offline Ready)" else parts.joinToString(" • ")
    }
}
