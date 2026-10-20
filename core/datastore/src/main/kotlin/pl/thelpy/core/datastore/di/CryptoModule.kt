package pl.thelpy.core.datastore.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.datastore.crypto.CryptoProvider
import pl.thelpy.core.datastore.crypto.KeystoreCryptoProvider

/**
 * Binds the Keystore [CryptoProvider]. Its own module (public) so Robolectric tests can replace exactly this binding:
 * `TestCryptoModule` in `:core:testing` is `@TestInstallIn(replaces = [CryptoModule::class])`.
 */
@Module
@InstallIn(SingletonComponent::class)
public interface CryptoModule {
    @Binds
    public fun cryptoProvider(impl: KeystoreCryptoProvider): CryptoProvider
}
