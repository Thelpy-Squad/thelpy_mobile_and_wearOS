package pl.thelpy.app.lock

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import pl.thelpy.app.R
import javax.inject.Inject

/**
 * [DeviceAuthenticator] on `androidx.biometric` (SPEC §12): `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`, so the patient can
 * always fall back to the phone's PIN, pattern or password. No negative button: it is not allowed together with
 * `DEVICE_CREDENTIAL` (the system shows its own "use PIN" / cancel controls).
 */
internal class BiometricDeviceAuthenticator
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : DeviceAuthenticator {
        override fun isDeviceSecure(): Boolean =
            context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure ?: false

        override fun createPrompt(
            activity: FragmentActivity,
            onResult: (AuthResult) -> Unit,
        ): AuthPrompt {
            val callback =
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onResult(AuthResult.Success)
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        onResult(authResultForError(errorCode))
                    }
                    // onAuthenticationFailed: one rejected attempt, the prompt stays open; nothing to do.
                }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            val info =
                BiometricPrompt.PromptInfo
                    .Builder()
                    .setTitle(activity.getString(R.string.app_lock_prompt_title))
                    .setSubtitle(activity.getString(R.string.app_lock_prompt_subtitle))
                    .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
                    .setConfirmationRequired(false)
                    .build()
            return AuthPrompt { prompt.authenticate(info) }
        }

        private companion object {
            const val ALLOWED_AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }
    }

/** Maps a `BiometricPrompt.ERROR_*` code to the lock screen state it leads to. */
internal fun authResultForError(errorCode: Int): AuthResult =
    when (errorCode) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
        BiometricPrompt.ERROR_CANCELED,
        BiometricPrompt.ERROR_TIMEOUT,
        -> AuthResult.Canceled

        BiometricPrompt.ERROR_LOCKOUT -> AuthResult.LockedOut

        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> AuthResult.LockedOutPermanent

        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> AuthResult.NoDeviceLock

        else -> AuthResult.Failed
    }
