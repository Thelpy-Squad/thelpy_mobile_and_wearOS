package pl.thelpy.core.datastore.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The framing used by [KeystoreCryptoProvider], exercised with a software AES key (no Keystore on the JVM). */
class AesGcmCryptoProviderTest {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val provider = AesGcmCryptoProvider { key }
    private val plaintext = """{"accessToken":"abc"}""".encodeToByteArray()

    @Test
    fun roundTrip() {
        assertArrayEquals(plaintext, provider.decrypt(provider.encrypt(plaintext)))
    }

    @Test
    fun emptyPlaintextRoundTrips() {
        assertArrayEquals(ByteArray(0), provider.decrypt(provider.encrypt(ByteArray(0))))
    }

    @Test
    fun blobHasVersionIvAndTagAndRandomIv() {
        val first = provider.encrypt(plaintext)
        val second = provider.encrypt(plaintext)

        assertEquals(1 + 12 + plaintext.size + 16, first.size)
        assertEquals(AesGcmCryptoProvider.FORMAT_VERSION, first[0])
        assertFalse(first.contentEquals(second))
        assertFalse(String(first, Charsets.ISO_8859_1).contains("accessToken"))
    }

    @Test(expected = GeneralSecurityException::class)
    fun tamperedCiphertextIsRejected() {
        val blob = provider.encrypt(plaintext)
        blob[blob.lastIndex] = (blob.last().toInt() xor 1).toByte()
        provider.decrypt(blob)
    }

    @Test(expected = GeneralSecurityException::class)
    fun otherKeyIsRejected() {
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        AesGcmCryptoProvider { otherKey }.decrypt(provider.encrypt(plaintext))
    }

    @Test(expected = GeneralSecurityException::class)
    fun tooShortBlobIsRejected() {
        provider.decrypt(ByteArray(10))
    }

    @Test(expected = GeneralSecurityException::class)
    fun unknownVersionIsRejected() {
        val blob = provider.encrypt(plaintext)
        blob[0] = 2
        provider.decrypt(blob)
    }
}
