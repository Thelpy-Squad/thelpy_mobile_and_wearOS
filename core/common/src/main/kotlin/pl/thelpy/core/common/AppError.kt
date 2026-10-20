package pl.thelpy.core.common

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Errors the UI knows how to explain (CLAUDE.md "Errors"). `:core:network` maps HTTP/IO failures and Problem
 * `code`s to these; features map each subtype to a Polish message in `strings.xml`.
 */
public sealed class AppError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** No connection, timeout or another I/O failure. */
    public class Network(
        cause: Throwable? = null,
    ) : AppError("Network error", cause)

    /** Access token rejected and refresh failed (`401`, `INVALID_REFRESH`): the session has expired. */
    public class Unauthorized(
        cause: Throwable? = null,
    ) : AppError("Unauthorized", cause)

    /** Link code not found (`404 INVALID_CODE`). */
    public class InvalidCode : AppError("Invalid link code")

    /** Link code expired (`410 EXPIRED_CODE`). */
    public class ExpiredCode : AppError("Expired link code")

    /** Sharing a note outside session day (`409 NOT_SESSION_DAY`). */
    public class NotSessionDay : AppError("Not session day")

    /**
     * Any other server response: `5xx`, `429 RATE_LIMITED`, `TASK_NOT_FOUND`, `INVALID_WEEK`, …
     *
     * @property status HTTP status, `null` when unknown.
     * @property code Problem `code`, `null` when the body was not a Problem.
     */
    public class Server(
        public val status: Int?,
        public val code: String? = null,
        cause: Throwable? = null,
    ) : AppError("Server error (status=$status, code=$code)", cause)

    /** Anything else. */
    public class Unknown(
        cause: Throwable? = null,
    ) : AppError("Unknown error", cause)
}

/**
 * Maps any throwable to an [AppError]: an [AppError] stays as it is, an [IOException] becomes
 * [AppError.Network], everything else [AppError.Unknown].
 */
public fun Throwable.toAppError(): AppError =
    when (this) {
        is AppError -> this
        is IOException -> AppError.Network(this)
        else -> AppError.Unknown(this)
    }

/**
 * Runs [block] and wraps its outcome in a [Result] whose failure is always an [AppError]. Unlike
 * [runCatching], coroutine cancellation is rethrown, never turned into a failure.
 */
@Suppress("TooGenericExceptionCaught") // Every failure is mapped to an AppError; cancellation is rethrown.
public inline fun <T> appResultOf(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e.toAppError())
    }
