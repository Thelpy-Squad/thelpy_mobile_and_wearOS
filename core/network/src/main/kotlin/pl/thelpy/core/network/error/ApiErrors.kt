package pl.thelpy.core.network.error

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.thelpy.core.common.AppError
import pl.thelpy.core.network.NetworkJson
import retrofit2.Response

private const val HTTP_UNAUTHORIZED = 401

/**
 * Maps an error response to an [AppError]: the Problem `code` decides first, then the HTTP status
 * (`401` → [AppError.Unauthorized]); everything else is [AppError.Server] carrying status and code.
 */
public fun problemToAppError(
    status: Int,
    code: String?,
): AppError =
    when (code) {
        ProblemCode.INVALID_CODE -> AppError.InvalidCode()
        ProblemCode.EXPIRED_CODE -> AppError.ExpiredCode()
        ProblemCode.NOT_SESSION_DAY -> AppError.NotSessionDay()
        ProblemCode.INVALID_REFRESH, ProblemCode.UNAUTHORIZED, ProblemCode.PATIENT_DELETED -> AppError.Unauthorized()
        else -> if (status == HTTP_UNAUTHORIZED) AppError.Unauthorized() else AppError.Server(status, code)
    }

/**
 * Reads the `code` of an `application/problem+json` body. Lenient on purpose: a Problem missing other fields
 * still carries a usable code; a body that is not JSON yields `null`.
 */
public fun problemCodeOf(body: String?): String? {
    if (body.isNullOrBlank()) return null
    val element = runCatching { NetworkJson.production.parseToJsonElement(body) }.getOrNull()
    val code = (element as? JsonObject)?.get("code") as? JsonPrimitive
    return code?.takeIf { it.isString }?.content
}

/** The [AppError] for this unsuccessful response (consumes the error body). */
public fun Response<*>.toAppError(): AppError {
    val body = runCatching { errorBody()?.string() }.getOrNull()
    return problemToAppError(code(), problemCodeOf(body))
}

/** Body of a successful response; otherwise throws the mapped [AppError]. */
public fun <T : Any> Response<T>.bodyOrThrow(): T {
    if (!isSuccessful) throw toAppError()
    return body() ?: throw AppError.Server(code(), code = null)
}

/** For endpoints without a response body (`201`/`204`): returns on `2xx`, otherwise throws the mapped [AppError]. */
public fun Response<*>.requireSuccess() {
    if (!isSuccessful) throw toAppError()
}
