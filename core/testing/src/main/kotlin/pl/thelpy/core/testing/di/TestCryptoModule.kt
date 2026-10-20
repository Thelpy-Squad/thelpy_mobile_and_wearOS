package pl.thelpy.core.testing.di

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import pl.thelpy.core.datastore.crypto.CryptoProvider
import pl.thelpy.core.datastore.di.CryptoModule
import pl.thelpy.core.testing.fakes.FakeCryptoProvider
import javax.inject.Singleton

/** Hilt tests on the JVM: the Keystore `CryptoProvider` is replaced by [FakeCryptoProvider] (T-024). */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [CryptoModule::class])
public object TestCryptoModule {
    @Provides
    @Singleton
    public fun fakeCryptoProvider(): FakeCryptoProvider = FakeCryptoProvider()

    @Provides
    public fun cryptoProvider(fake: FakeCryptoProvider): CryptoProvider = fake
}
