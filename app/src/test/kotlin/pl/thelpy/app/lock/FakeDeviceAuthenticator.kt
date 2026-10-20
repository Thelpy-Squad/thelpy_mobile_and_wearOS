package pl.thelpy.app.lock

import androidx.fragment.app.FragmentActivity
import dagger.Binds
import dagger.Module
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import pl.thelpy.app.di.AppLockModule
import javax.inject.Inject
import javax.inject.Singleton

/**
 * JVM stand-in for `BiometricPrompt` (T-071). Defaults to a phone without a screen lock, so Hilt tests that do not care
 * about the lock reach the app directly (P08: no screen lock, no unlock prompt). Lock tests set [deviceSecure] and
 * either an [autoResult] or answer an open prompt with [finish].
 */
@Singleton
internal class FakeDeviceAuthenticator
    @Inject
    constructor() : DeviceAuthenticator {
        var deviceSecure: Boolean = false

        /** Answer given as soon as the prompt is shown; `null` keeps it open until [finish]. */
        var autoResult: AuthResult? = AuthResult.Success

        /** How many times a prompt was shown. */
        var shown: Int = 0
            private set

        private var onResult: ((AuthResult) -> Unit)? = null

        override fun isDeviceSecure(): Boolean = deviceSecure

        override fun createPrompt(
            activity: FragmentActivity,
            onResult: (AuthResult) -> Unit,
        ): AuthPrompt {
            this.onResult = onResult
            return AuthPrompt {
                shown++
                autoResult?.let(onResult)
            }
        }

        /** Answers the open prompt of the latest activity. */
        fun finish(result: AuthResult) {
            checkNotNull(onResult) { "No prompt was created" }.invoke(result)
        }
    }

/** Every `:app` Hilt test gets [FakeDeviceAuthenticator] instead of the framework prompt. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AppLockModule::class])
internal interface TestAppLockModule {
    @Binds
    fun deviceAuthenticator(fake: FakeDeviceAuthenticator): DeviceAuthenticator
}
