package io.github.abhieq31.transitalarm.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class CipherEnvelopeTest {
    private fun testKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun encryptAndDecryptRoundTrip() {
        val key = testKey()
        val plaintext = """{"alarms":[{"id":1,"label":"Home Stop","lat":12.9716,"lon":77.5946}]}"""
            .toByteArray(Charsets.UTF_8)
        val encrypted = CipherEnvelope.encrypt(plaintext, key)
        assertTrue(CipherEnvelope.isEncrypted(encrypted))
        val decrypted = CipherEnvelope.decrypt(encrypted, key)
        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun encryptGeneratesUniqueIvForIdenticalPlaintext() {
        val key = testKey()
        val plaintext = "identical payload".toByteArray(Charsets.UTF_8)
        val e1 = CipherEnvelope.encrypt(plaintext, key)
        val e2 = CipherEnvelope.encrypt(plaintext, key)
        assertFalse(e1.contentEquals(e2))
        assertArrayEquals(plaintext, CipherEnvelope.decrypt(e1, key))
        assertArrayEquals(plaintext, CipherEnvelope.decrypt(e2, key))
    }

    @Test
    fun decryptDetectsTamperedCiphertextIvAndHeader() {
        val key = testKey()
        val encrypted = CipherEnvelope.encrypt("secret location".toByteArray(Charsets.UTF_8), key)

        // Flip a byte in ciphertext/tag
        val badCiphertext = encrypted.copyOf()
        badCiphertext[badCiphertext.lastIndex] = (badCiphertext.last().toInt() xor 0x01).toByte()
        assertThrows(GeneralSecurityException::class.java) {
            CipherEnvelope.decrypt(badCiphertext, key)
        }

        // Flip a byte in IV
        val badIv = encrypted.copyOf()
        badIv[CipherEnvelope.MAGIC.size] = (badIv[CipherEnvelope.MAGIC.size].toInt() xor 0xFF).toByte()
        assertThrows(GeneralSecurityException::class.java) {
            CipherEnvelope.decrypt(badIv, key)
        }

        // Corrupt magic header
        val badHeader = encrypted.copyOf()
        badHeader[0] = 'X'.code.toByte()
        assertFalse(CipherEnvelope.isEncrypted(badHeader))
        assertThrows(GeneralSecurityException::class.java) {
            CipherEnvelope.decrypt(badHeader, key)
        }

        // Wrong key
        assertThrows(GeneralSecurityException::class.java) {
            CipherEnvelope.decrypt(encrypted, testKey())
        }
    }

    @Test
    fun isEncryptedDetectsLegacyPlaintext() {
        assertFalse(CipherEnvelope.isEncrypted("{\"version\":1}".toByteArray(Charsets.UTF_8)))
        assertFalse(CipherEnvelope.isEncrypted(ByteArray(0)))
    }
}
