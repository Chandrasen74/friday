package com.friday.assistant.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts small secrets (the Remote API key) before storage.
 * Plain Kotlin interface so [ApiConfigStore] stays unit-testable with a fake.
 */
internal interface SecretCodec {
    /** Returns an opaque encoded value, or null when encryption is unavailable. */
    fun encrypt(plainText: String): String?

    /** Returns the original secret, or null when the value cannot be decrypted. */
    fun decrypt(encoded: String): String?
}

/**
 * Android Keystore backed AES-256-GCM codec. The key never leaves the
 * keystore; only the IV + ciphertext (Base64) is stored in prefs.
 */
internal class KeystoreSecretCodec : SecretCodec {

    override fun encrypt(plainText: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    }.getOrElse { failure ->
        Log.w("FRIDAY", "API: secret encryption failed (${failure.javaClass.simpleName})")
        null
    }

    override fun decrypt(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > 1) { "short payload" }
        val ivSize = combined[0].toInt() and 0xFF
        require(ivSize in MIN_IV_SIZE..MAX_IV_SIZE && combined.size > 1 + ivSize) { "bad iv" }
        val iv = combined.copyOfRange(1, 1 + ivSize)
        val ciphertext = combined.copyOfRange(1 + ivSize, combined.size)
        val key = existingKey() ?: error("missing key")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrElse { failure ->
        Log.w("FRIDAY", "API: secret decryption failed (${failure.javaClass.simpleName})")
        null
    }

    private fun secretKey(): SecretKey {
        existingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    companion object {
        const val KEY_ALIAS = "friday_api_key_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val MIN_IV_SIZE = 12
        private const val MAX_IV_SIZE = 16
    }
}
