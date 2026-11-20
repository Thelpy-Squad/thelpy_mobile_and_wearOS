package pl.thelpy.app

import org.junit.Assert.assertThrows
import org.junit.Test

/** D-098 / SPEC §12: the API logger exists in remoteDebug only; release never logs network traffic. */
class ReleaseHasNoApiLoggerTest {
    @Test
    fun apiLoggerIsNotCompiledIntoRelease() {
        listOf("pl.thelpy.app.remote.ApiLoggingInterceptor", "pl.thelpy.app.remote.ApiLogFormat").forEach { name ->
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name) }
        }
    }
}
