package pl.thelpy.core.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.coroutines.cancellation.CancellationException

class AppErrorTest {
    @Test
    fun toAppError_keepsAppErrors() {
        val error = AppError.ExpiredCode()

        assertSame(error, error.toAppError())
    }

    @Test
    fun toAppError_mapsIoToNetwork() {
        val io = SocketTimeoutException("timeout")

        val error = io.toAppError()

        assertInstanceOf(AppError.Network::class.java, error)
        assertSame(io, error.cause)
        assertInstanceOf(AppError.Network::class.java, IOException().toAppError())
    }

    @Test
    fun toAppError_mapsOthersToUnknown() {
        assertInstanceOf(AppError.Unknown::class.java, IllegalStateException().toAppError())
    }

    @Test
    fun server_carriesStatusAndCode() {
        val error = AppError.Server(status = 429, code = "RATE_LIMITED")

        assertEquals(429, error.status)
        assertEquals("RATE_LIMITED", error.code)
    }

    @Test
    fun appResultOf_success() {
        assertEquals(Result.success(42), appResultOf { 42 })
    }

    @Test
    fun appResultOf_mapsFailures() {
        val result = appResultOf<Int> { throw IOException("offline") }

        assertTrue(result.isFailure)
        assertInstanceOf(AppError.Network::class.java, result.exceptionOrNull())
        assertInstanceOf(
            AppError.NotSessionDay::class.java,
            appResultOf<Int> {
                throw AppError.NotSessionDay()
            }.exceptionOrNull(),
        )
    }

    @Test
    fun appResultOf_rethrowsCancellation() {
        assertThrows<CancellationException> { appResultOf<Int> { throw CancellationException("cancelled") } }
    }

    @Test
    fun hierarchyHasTheSubtypesOfPlanT021() {
        val all: List<AppError> =
            listOf(
                AppError.Network(),
                AppError.Unauthorized(),
                AppError.InvalidCode(),
                AppError.ExpiredCode(),
                AppError.NotSessionDay(),
                AppError.Server(status = 500),
                AppError.Unknown(),
            )

        // Exhaustive `when` without `else`: fails to compile if a subtype is added without updating the UI mapping.
        val names =
            all.map {
                when (it) {
                    is AppError.Network -> "Network"
                    is AppError.Unauthorized -> "Unauthorized"
                    is AppError.InvalidCode -> "InvalidCode"
                    is AppError.ExpiredCode -> "ExpiredCode"
                    is AppError.NotSessionDay -> "NotSessionDay"
                    is AppError.Server -> "Server"
                    is AppError.Unknown -> "Unknown"
                }
            }

        assertEquals(7, names.toSet().size)
    }
}
