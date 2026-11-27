package pl.thelpy.app.remote

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Text of the remoteDebug API log (D-098): one entry per request, response or failure, JSON bodies pretty-printed.
 * Tokens, the link code and the `Authorization` value are masked. Pure, so it is tested without OkHttp.
 */
internal object ApiLogFormat {
    const val MASK: String = "***"
    const val MAX_BODY_CHARS: Int = 16_000

    /** Request fields never logged: the one-time link code and the refresh token. */
    val REQUEST_SECRETS: Set<String> = setOf("code", "refreshToken", "accessToken")

    /** Response fields never logged: the tokens (a problem's `code` stays readable). */
    val RESPONSE_SECRETS: Set<String> = setOf("accessToken", "refreshToken")

    private val pretty = Json { prettyPrint = true }

    fun request(
        method: String,
        url: String,
        headers: List<Pair<String, String>>,
        body: String?,
    ): String =
        buildString {
            append("→ ").append(method).append(' ').append(url)
            headers.forEach { (name, value) -> append('\n').append(name).append(": ").append(header(name, value)) }
            appendBody(body, REQUEST_SECRETS)
        }

    fun response(
        code: Int,
        method: String,
        url: String,
        tookMs: Long,
        body: String?,
    ): String =
        buildString {
            append("← ")
                .append(code)
                .append(' ')
                .append(method)
                .append(' ')
                .append(url)
            append(" (").append(tookMs).append(" ms)")
            appendBody(body, RESPONSE_SECRETS)
        }

    fun failure(
        method: String,
        url: String,
        tookMs: Long,
        error: Throwable,
    ): String = "✕ $method $url failed after $tookMs ms: ${error::class.simpleName}: ${error.message}"

    /** `Bearer abc` → `Bearer ***`; other headers unchanged. */
    fun header(
        name: String,
        value: String,
    ): String {
        if (!name.equals("Authorization", ignoreCase = true)) return value
        val scheme = value.substringBefore(' ', missingDelimiterValue = "")
        return if (scheme.isEmpty()) MASK else "$scheme $MASK"
    }

    /** Pretty JSON with [secrets] masked at any depth; anything else as is. Cut at [MAX_BODY_CHARS]. */
    fun body(
        text: String,
        secrets: Set<String>,
    ): String {
        val shown = if (text.trimStart().firstOrNull() in JSON_STARTS) prettyOrNull(text, secrets) ?: text else text
        return if (shown.length <= MAX_BODY_CHARS) {
            shown
        } else {
            shown.take(MAX_BODY_CHARS) + "\n… (${shown.length - MAX_BODY_CHARS} more characters)"
        }
    }

    /** Our API sends objects and arrays only; a body that does not parse is logged as is. */
    private val JSON_STARTS = setOf('{', '[')

    private fun prettyOrNull(
        text: String,
        secrets: Set<String>,
    ): String? =
        try {
            pretty.encodeToString(JsonElement.serializer(), mask(Json.parseToJsonElement(text), secrets))
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun StringBuilder.appendBody(
        body: String?,
        secrets: Set<String>,
    ) {
        if (!body.isNullOrEmpty()) append('\n').append(body(body, secrets))
    }

    private fun mask(
        element: JsonElement,
        secrets: Set<String>,
    ): JsonElement =
        when (element) {
            is JsonObject -> {
                JsonObject(
                    element.mapValues { (key, value) ->
                        if (key in secrets) JsonPrimitive(MASK) else mask(value, secrets)
                    },
                )
            }

            is JsonArray -> {
                JsonArray(element.map { mask(it, secrets) })
            }

            is JsonPrimitive -> {
                element
            }
        }
}
