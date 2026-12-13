package com.jayra.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object EncryptionHelper {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "JayraMasterSecretKey"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_LENGTH = 128
    private const val PREFS_NAME = "jayra_secure_encrypted_prefs"

    init {
        ensureKeyExists()
    }

    private fun ensureKeyExists() {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                val keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE
                )
                val keyGenParameterSpec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGenerator.init(keyGenParameterSpec)
                keyGenerator.generateKey()
            }
        } catch (_: Exception) { }
    }

    private fun getSecretKey(): SecretKey? {
        return try {
            ensureKeyExists()
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (_: Exception) {
            null
        }
    }

    fun encrypt(plainText: String): Pair<String, String> {
        val secretKey = getSecretKey()
            ?: throw IllegalStateException("AndroidKeyStore master key unavailable")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Pair(
            Base64.encodeToString(cipherBytes, Base64.NO_WRAP),
            Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decrypt(cipherTextBase64: String, ivBase64: String): String {
        if (ivBase64.isEmpty()) {
            throw IllegalArgumentException("Missing IV for encrypted payload")
        }
        val secretKey = getSecretKey()
            ?: throw IllegalStateException("AndroidKeyStore master key unavailable")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val ivBytes = runCatching { Base64.decode(ivBase64, Base64.NO_WRAP) }
            .getOrElse { throw IllegalStateException("IV bukan Base64 valid", it) }
        val cipherBytes = runCatching { Base64.decode(cipherTextBase64, Base64.NO_WRAP) }
            .getOrElse { throw IllegalStateException("Ciphertext bukan Base64 valid", it) }
        require(ivBytes.size == 12) { "IV tidak valid: ${ivBytes.size} byte (wajib 12)" }
        require(cipherBytes.size >= TAG_LENGTH / 8) {
            "Ciphertext terlalu pendek: ${cipherBytes.size} byte (minimum ${TAG_LENGTH / 8} byte tag)"
        }
        val spec = GCMParameterSpec(TAG_LENGTH, ivBytes)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        val decryptedBytes = cipher.doFinal(cipherBytes)
        return String(decryptedBytes, Charsets.UTF_8)
    }

    fun hashPasswordWithSalt(password: String, salt: String = "JayraMilitarySalt2026"): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val combined = (password + salt).toByteArray(Charsets.UTF_8)
        return Base64.encodeToString(digest.digest(combined), Base64.NO_WRAP)
    }

    fun saveEncryptedPref(context: Context, key: String, value: String) {
        val (cipher, iv) = encrypt(value)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // commit() (synchronous disk write) rather than apply(): these prefs hold
        // session credentials, the active account id and Signal ratchet state.
        // apply() only schedules the disk write — killing the process right after
        // a login/switch/encrypt could silently lose them and corrupt the session.
        // Callers of session-critical writes already run on Dispatchers.IO.
        prefs.edit()
            .putString("${key}_cipher", cipher)
            .putString("${key}_iv", iv)
            .commit()
    }

    fun getEncryptedPref(context: Context, key: String): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cipher = prefs.getString("${key}_cipher", null) ?: return null
        val iv = prefs.getString("${key}_iv", null) ?: return null
        return try {
            decrypt(cipher, iv)
        } catch (e: Exception) {
            // Data exists but cannot be decrypted (e.g. AndroidKeyStore key
            // rotated/invalidated): make it loud instead of silently
            // treating the value as absent and regenerating over it.
            android.util.Log.e("CHAT_ERROR", "getEncryptedPref gagal decrypt key=$key: ${e.message}", e)
            null
        }
    }

    fun removeEncryptedPref(context: Context, key: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove("${key}_cipher")
            .remove("${key}_iv")
            .apply()
    }
}
