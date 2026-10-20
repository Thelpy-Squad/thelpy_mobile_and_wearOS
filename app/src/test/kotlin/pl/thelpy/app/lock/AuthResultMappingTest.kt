package pl.thelpy.app.lock

import androidx.biometric.BiometricPrompt
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-071: `BiometricPrompt` error codes → lock screen states. */
internal class AuthResultMappingTest {
    @Test
    fun cancellationsLetThePatientTryAgain() {
        listOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED,
            BiometricPrompt.ERROR_TIMEOUT,
        ).forEach { assertEquals(AuthResult.Canceled, authResultForError(it)) }
    }

    @Test
    fun lockouts() {
        assertEquals(AuthResult.LockedOut, authResultForError(BiometricPrompt.ERROR_LOCKOUT))
        assertEquals(AuthResult.LockedOutPermanent, authResultForError(BiometricPrompt.ERROR_LOCKOUT_PERMANENT))
    }

    @Test
    fun removedScreenLock() {
        assertEquals(AuthResult.NoDeviceLock, authResultForError(BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL))
    }

    @Test
    fun everythingElseFails() {
        listOf(
            BiometricPrompt.ERROR_HW_UNAVAILABLE,
            BiometricPrompt.ERROR_UNABLE_TO_PROCESS,
            BiometricPrompt.ERROR_VENDOR,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED,
        ).forEach { assertEquals(AuthResult.Failed, authResultForError(it)) }
    }
}
