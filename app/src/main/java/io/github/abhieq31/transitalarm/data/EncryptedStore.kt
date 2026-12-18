package io.github.abhieq31.transitalarm.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Authenticated encryption envelope ("TAENC1" || 12-byte IV || AES-GCM ciphertext + 128-bit tag),
 * pure-JVM testable without Android Keystore.
 */
object CipherEnvelope {
    val MAGIC: ByteArray = "TAENC1".toByteArray(Charsets.US_ASCII)
    const val IV_LENGTH = 12
    const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun isEncrypted(data: ByteArray): Boolean {
        if (data.size < MAGIC.size) return false
        for (i in MAGIC.indices) {
            if (data[i] != MAGIC[i]) return false
        }
        return true
    }

    fun pack(iv: ByteArray, ciphertextAndTag: ByteArray): ByteArray {
        require(iv.size == IV_LENGTH) { "Invalid IV length: ${iv.size}" }
        val out = ByteArray(MAGIC.size + IV_LENGTH + ciphertextAndTag.size)
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
        System.arraycopy(iv, 0, out, MAGIC.size, IV_LENGTH)
        System.arraycopy(ciphertextAndTag, 0, out, MAGIC.size + IV_LENGTH, ciphertextAndTag.size)
        return out
    }

    fun encrypt(plaintext: ByteArray, key: SecretKey, random: SecureRandom = SecureRandom()): ByteArray {
        val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        return pack(iv, cipher.doFinal(plaintext))
    }

    fun decrypt(data: ByteArray, key: SecretKey): ByteArray {
        if (!isEncrypted(data) || data.size <= MAGIC.size + IV_LENGTH + TAG_BYTES) {
            throw GeneralSecurityException("Invalid encrypted envelope")
        }
        val iv = data.copyOfRange(MAGIC.size, MAGIC.size + IV_LENGTH)
        val ciphertext = data.copyOfRange(MAGIC.size + IV_LENGTH, data.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(ciphertext)
    }
}

/**
 * Hardware/OS-backed AES-256-GCM key in AndroidKeyStore to encrypt saved places and schedules at rest.
 */
object EncryptedStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "transit_alarm_storage_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        kg.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return kg.generateKey()
    }

    fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // AndroidKeyStore requires Keystore-generated IV when randomized encryption is enabled.
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(CipherEnvelope.MAGIC)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return CipherEnvelope.pack(iv, ciphertext)
    }

    fun decrypt(data: ByteArray): ByteArray = CipherEnvelope.decrypt(data, getOrCreateKey())
}
