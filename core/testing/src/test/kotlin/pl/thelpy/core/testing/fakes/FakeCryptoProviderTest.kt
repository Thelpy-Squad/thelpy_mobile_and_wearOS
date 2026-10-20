package pl.thelpy.core.testing.fakes

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.security.GeneralSecurityException

class FakeCryptoProviderTest {
    private val crypto = FakeCryptoProvider()
    private val plaintext = "token-P27".encodeToByteArray()

    @Test
    fun roundTripsAndHidesPlaintext() {
        val blob = crypto.encrypt(plaintext)

        assertFalse(blob.decodeToString().contains("token-P27"))
        assertArrayEquals(plaintext, crypto.decrypt(blob))
    }

    @Test(expected = GeneralSecurityException::class)
    fun rejectsForeignBlob() {
        crypto.decrypt(plaintext)
    }

    @Test(expected = GeneralSecurityException::class)
    fun failDecryptSimulatesLostKey() {
        val blob = crypto.encrypt(plaintext)
        crypto.failDecrypt = true
        crypto.decrypt(blob)
    }
}
