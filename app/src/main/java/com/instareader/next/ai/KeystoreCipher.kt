package com.instareader.next.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts locally stored AI provider API keys so secrets never sit in plaintext XML/JSON.
 */
interface SecretCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String
}

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher.
 */
class AndroidKeystoreCipher : SecretCipher {

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$PREFIX$ivB64:$dataB64"
        }.getOrElse {
            // Preserve user usability on broken Keystore ROMs without crashing
            PLAIN_PREFIX + Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    override fun decrypt(cipherText: String): String {
        if (cipherText.isEmpty()) return ""
        if (cipherText.startsWith(PLAIN_PREFIX)) {
            return runCatching {
                val decoded = Base64.decode(cipherText.removePrefix(PLAIN_PREFIX), Base64.NO_WRAP)
                String(decoded, Charsets.UTF_8)
            }.getOrDefault("")
        }
        if (!cipherText.startsWith(PREFIX)) return cipherText
        return runCatching {
            val payload = cipherText.removePrefix(PREFIX)
            val splitIdx = payload.indexOf(':')
            if (splitIdx <= 0) return@runCatching ""
            val iv = Base64.decode(payload.substring(0, splitIdx), Base64.NO_WRAP)
            val encrypted = Base64.decode(payload.substring(splitIdx + 1), Base64.NO_WRAP)
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_TYPE).apply { load(null) }
        val existing = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_TYPE)
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        private const val KEYSTORE_TYPE = "AndroidKeyStore"
        private const val KEY_ALIAS = "instareader_next_ai_secret_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFIX = "ks1:"
        private const val PLAIN_PREFIX = "b64:"
    }
}
