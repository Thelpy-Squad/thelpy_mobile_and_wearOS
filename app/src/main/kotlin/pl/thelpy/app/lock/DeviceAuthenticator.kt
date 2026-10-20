package pl.thelpy.app.lock

import androidx.fragment.app.FragmentActivity

/**
 * The phone's own unlocking (biometrics or screen lock) behind a small interface (T-071), so JVM tests replace the
 * framework `BiometricPrompt` with a fake. Implemented by [BiometricDeviceAuthenticator].
 */
internal interface DeviceAuthenticator {
    /** `true` when the phone has a screen lock (PIN, pattern, password). Without one Thelpy does not ask (P08 copy). */
    fun isDeviceSecure(): Boolean

    /**
     * Creates the prompt for [activity]; call it in `onCreate`, so a prompt that survives a configuration change
     * reports to the new activity. [onResult] gets one terminal [AuthResult] per [AuthPrompt.show].
     */
    fun createPrompt(
        activity: FragmentActivity,
        onResult: (AuthResult) -> Unit,
    ): AuthPrompt
}

/** Shows the system unlock prompt. */
internal fun interface AuthPrompt {
    fun show()
}

/** Terminal outcome of one prompt. A single rejected finger or face is not terminal (the prompt stays open). */
internal sealed interface AuthResult {
    data object Success : AuthResult

    /** The patient (or the system, e.g. the app went to the background) closed the prompt. */
    data object Canceled : AuthResult

    /** Too many attempts; biometrics are blocked for a while. */
    data object LockedOut : AuthResult

    /** Biometrics are blocked until the phone is unlocked with its screen lock. */
    data object LockedOutPermanent : AuthResult

    /** The screen lock was removed in the meantime: Thelpy does not ask (P08). */
    data object NoDeviceLock : AuthResult

    /** Anything else (hardware unavailable, vendor error); the patient can try again. */
    data object Failed : AuthResult
}
