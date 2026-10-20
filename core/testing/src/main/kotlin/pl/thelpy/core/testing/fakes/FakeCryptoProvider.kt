package pl.thelpy.core.testing.fakes

import pl.thelpy.core.datastore.crypto.CryptoProvider
import java.security.GeneralSecurityException

/**
 * JVM stand-in for the Keystore `CryptoProvider` (no Android Keystore under Robolectric). Not secure: it prefixes a
 * marker and XORs the bytes, which is enough to prove that stores never write plaintext and that a blob from
 * elsewhere is rejected like a real AEAD failure.
 */
public class FakeCryptoProvider : CryptoProvider {
    /** When true, every [decrypt] fails as if the Keystore key were lost. */
    @Volatile
    public var failDecrypt: Boolean = false

    public val encryptCalls: CallRecorder<Int> = CallRecorder()

    override fun encrypt(plaintext: ByteArray): ByteArray {
        encryptCalls.record(plaintext.size)
        return MARKER + plaintext.xor()
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        if (failDecrypt) throw GeneralSecurityException("FakeCryptoProvider: decrypt failure requested")
        if (ciphertext.size < MARKER.size || !ciphertext.copyOfRange(0, MARKER.size).contentEquals(MARKER)) {
            throw GeneralSecurityException("FakeCryptoProvider: not a fake-encrypted blob")
        }
        return ciphertext.copyOfRange(MARKER.size, ciphertext.size).xor()
    }

    private fun ByteArray.xor(): ByteArray = ByteArray(size) { (this[it].toInt() xor KEY).toByte() }

    private companion object {
        val MARKER: ByteArray = "FAKE-AEAD:".encodeToByteArray()
        const val KEY = 0x5A
    }
}
