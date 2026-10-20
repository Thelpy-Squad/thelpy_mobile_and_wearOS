package pl.thelpy.core.datastore.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [CryptoProvider] backed by a non-exportable AES-256-GCM key in Android Keystore (SPEC §12), created on first use.
 * The key is not bound to user authentication: the app lock (T-071) is a separate layer.
 *
 * Not usable on the JVM (no `AndroidKeyStore` provider): Robolectric tests replace it through `TestCryptoModule`
 * in `:core:testing`. The key is looked up lazily, so constructing this class never touches the Keystore.
 */
@Singleton
public class KeystoreCryptoProvider
    @Inject
    constructor() : CryptoProvider {
        private val delegate = AesGcmCryptoProvider(keySource = ::key)

        @Volatile
        private var cachedKey: SecretKey? = null

        override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)

        override fun decrypt(ciphertext: ByteArray): ByteArray = delegate.decrypt(ciphertext)

        private fun key(): SecretKey =
            cachedKey ?: synchronized(this) { cachedKey ?: loadOrCreateKey().also { cachedKey = it } }

        private fun loadOrCreateKey(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

            val spec =
                KeyGenParameterSpec
                    .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_SIZE_BITS)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            return KeyGenerator
                .getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                .apply { init(spec) }
                .generateKey()
        }

        private companion object {
            const val ANDROID_KEYSTORE = "AndroidKeyStore"
            const val KEY_ALIAS = "thelpy_datastore_aes_gcm"
            const val KEY_SIZE_BITS = 256
        }
    }
