package pl.thelpy.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.app.lock.BiometricDeviceAuthenticator
import pl.thelpy.app.lock.DeviceAuthenticator

/** App lock (T-071): the framework `BiometricPrompt`; JVM tests replace this module with a fake authenticator. */
@Module
@InstallIn(SingletonComponent::class)
internal interface AppLockModule {
    @Binds
    fun deviceAuthenticator(impl: BiometricDeviceAuthenticator): DeviceAuthenticator
}
