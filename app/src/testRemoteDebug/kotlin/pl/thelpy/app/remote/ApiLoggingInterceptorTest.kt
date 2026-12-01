package pl.thelpy.app.remote

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import timber.log.Timber
import java.io.IOException

/** D-098: remoteDebug logs each API call (request, response or failure) with tokens and the link code masked. */
class ApiLoggingInterceptorTest {
    private data class Entry(
        val priority: Int,
        val tag: String?,
        val message: String,
    )

    private val entries = mutableListOf<Entry>()
    private val tree =
        object : Timber.Tree() {
            override fun log(
                priority: Int,
                tag: String?,
                message: String,
                t: Throwable?,
            ) {
                entries += Entry(priority, tag, message)
            }
        }

    @Before
    fun plant() {
        Timber.plant(tree)
    }

    @After
    fun uproot() {
        Timber.uproot(tree)
    }

    @Test
    fun linkCallIsLoggedWithTheCodeAndTokensMasked() {
        val reply =
            """{"accessToken":"access-secret","refreshToken":"refresh-secret","expiresIn":900,"alias":"P-27"}"""

        call(
            Request
                .Builder()
                .url("$BASE/patient/link")
                .post("""{"code":"K7M4QX"}""".toRequestBody(JSON))
                .build(),
        ) { respond(it, 200, reply) }

        val (request, response) = entries
        assertEquals(listOf(ApiLoggingInterceptor.TAG, ApiLoggingInterceptor.TAG), entries.map { it.tag })
        assertTrue(request.message, request.message.startsWith("→ POST $BASE/patient/link"))
        assertTrue(request.message, request.message.contains("\"code\": \"***\""))
        assertTrue(response.message, response.message.startsWith("← 200 POST $BASE/patient/link ("))
        assertTrue(response.message, response.message.contains("\"alias\": \"P-27\""))
        assertTrue(response.message, response.message.contains("\"expiresIn\": 900"))
        val all = entries.joinToString("\n") { it.message }
        listOf("K7M4QX", "access-secret", "refresh-secret").forEach { assertFalse(it, all.contains(it)) }
        assertEquals(listOf(INFO, INFO), entries.map { it.priority })
    }

    @Test
    fun authorizationHeaderIsMasked() {
        call(
            Request
                .Builder()
                .url("$BASE/patient/config")
                .header("Authorization", "Bearer token-secret")
                .build(),
        ) { respond(it, 200, "{}") }

        val request = entries.first().message
        assertTrue(request, request.contains("Authorization: Bearer ***"))
        assertFalse(request, request.contains("token-secret"))
    }

    @Test
    fun errorResponseIsAWarningWithTheProblemCodeReadable() {
        call(Request.Builder().url("$BASE/patient/tasks").build()) {
            respond(it, 404, """{"status":404,"code":"NOT_FOUND"}""")
        }

        val response = entries.last()
        assertEquals(WARN, response.priority)
        assertTrue(response.message, response.message.startsWith("← 404 GET $BASE/patient/tasks"))
        assertTrue(response.message, response.message.contains("\"code\": \"NOT_FOUND\""))
    }

    @Test
    fun networkFailureIsLoggedAndRethrown() {
        assertThrows(IOException::class.java) {
            call(Request.Builder().url("$BASE/patient/config").build()) { throw IOException("connection refused") }
        }

        val failure = entries.last()
        assertEquals(WARN, failure.priority)
        assertTrue(failure.message, failure.message.startsWith("✕ GET $BASE/patient/config failed after"))
        assertTrue(failure.message, failure.message.endsWith("IOException: connection refused"))
    }

    /** D-099: the SSE stream never ends; peeking at it blocked every event until the app went to the background. */
    @Test
    fun anEventStreamIsNotReadByTheLogger() {
        val untouched =
            object : ResponseBody() {
                override fun contentType() = "text/event-stream".toMediaType()

                override fun contentLength(): Long = -1L

                override fun source(): BufferedSource = throw AssertionError("the logger read the event stream")

                override fun close() = Unit
            }

        OkHttpClient
            .Builder()
            .addInterceptor(ApiLoggingInterceptor())
            .addInterceptor(
                Interceptor { chain ->
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("")
                        .body(untouched)
                        .build()
                },
            ).build()
            .newCall(Request.Builder().url("$BASE/patient/events").build())
            .execute()

        val response = entries.last()
        assertTrue(response.message, response.message.startsWith("← 200 GET $BASE/patient/events"))
        assertTrue(response.message, response.message.endsWith(ApiLoggingInterceptor.STREAM_NOT_LOGGED))
    }

    @Test
    fun bodyIsReadableByTheCallerAfterLogging() {
        val body =
            call(Request.Builder().url("$BASE/helplines").build()) { respond(it, 200, """[{"number":"112"}]""") }

        assertEquals("""[{"number":"112"}]""", body)
    }

    @Test
    fun nonJsonBodiesStayAsTheyAreAndLongOnesAreCut() {
        assertEquals("plain text", ApiLogFormat.body("plain text", ApiLogFormat.RESPONSE_SECRETS))

        val long = ApiLogFormat.body("x".repeat(ApiLogFormat.MAX_BODY_CHARS + 5), emptySet())
        assertTrue(long.endsWith("… (5 more characters)"))
    }

    @Test
    fun secretsAreMaskedAtAnyDepth() {
        val shown = ApiLogFormat.body("""{"items":[{"refreshToken":"r"}]}""", ApiLogFormat.REQUEST_SECRETS)

        assertTrue(shown, shown.contains("\"refreshToken\": \"***\""))
        assertFalse(shown, shown.contains("\"r\""))
    }

    private fun call(
        request: Request,
        server: (Interceptor.Chain) -> Response,
    ): String =
        OkHttpClient
            .Builder()
            .addInterceptor(ApiLoggingInterceptor())
            .addInterceptor(Interceptor { server(it) })
            .build()
            .newCall(request)
            .execute()
            .use { it.body.string() }

    private fun respond(
        chain: Interceptor.Chain,
        code: Int,
        body: String,
    ): Response =
        Response
            .Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("")
            .body(body.toResponseBody(JSON))
            .build()

    private companion object {
        const val BASE = "https://api.thelpy.test"
        val JSON = "application/json".toMediaType()

        // android.util.Log priorities (the class itself is not used in app code, SPEC §12).
        const val INFO = 4
        const val WARN = 5
    }
}
