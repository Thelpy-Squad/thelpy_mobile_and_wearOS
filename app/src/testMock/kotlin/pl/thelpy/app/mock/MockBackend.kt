package pl.thelpy.app.mock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.generated.model.GeneralConfig
import pl.thelpy.core.network.generated.model.Helpline
import pl.thelpy.core.network.generated.model.NoteSection
import pl.thelpy.core.network.generated.model.PatientEmotion
import pl.thelpy.core.network.generated.model.ProblemDetail
import pl.thelpy.core.network.generated.model.TaskListResponse
import pl.thelpy.core.network.generated.model.TokenResponse
import pl.thelpy.core.network.generated.model.UpcomingSession
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDateTime

/** [MockInterceptor] behind a plain OkHttp client, as in the app but without Hilt. */
internal class MockBackend(
    val clock: TestClock = TestClock(LocalDateTime.of(2026, 3, 3, 10, 0)),
) {
    private val context: Context = ApplicationProvider.getApplicationContext()
    val settings = MockSettings(context)
    val fixtures = MockFixtures(context)
    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor(MockInterceptor(settings, fixtures, FixturePlaceholders(clock), clock))
            .build()

    data class Reply(
        val status: Int,
        val contentType: String?,
        val body: String,
    )

    fun call(
        method: String,
        path: String,
        json: String? = null,
    ): Reply {
        val body =
            json?.toRequestBody("application/json".toMediaType())
                ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody()
        val request =
            Request
                .Builder()
                .url(BASE + path)
                .method(method, body)
                .build()
        return client.newCall(request).execute().use { response ->
            Reply(response.code, response.header("Content-Type"), response.body.string())
        }
    }

    companion object {
        const val BASE = "https://mock.thelpy.local/"
    }
}

/** Every endpoint of contract v0 with a representative request. */
internal data class EndpointCall(
    val method: String,
    val path: String,
    val json: String? = null,
)

internal val ALL_ENDPOINTS: List<EndpointCall> =
    listOf(
        EndpointCall("POST", "patient/link", """{"code":"${MockLinkCodes.VALID}"}"""),
        EndpointCall("POST", "patient/link", """{"code":"${MockLinkCodes.EXPIRED}"}"""),
        EndpointCall("POST", "patient/link", """{"code":"ZZZ999"}"""),
        EndpointCall("POST", "patient/token/refresh", """{"refreshToken":"mock-refresh-token-p27"}"""),
        EndpointCall("GET", "patient/config"),
        EndpointCall("GET", "patient/config/notes"),
        EndpointCall("GET", "patient/config/emotions"),
        EndpointCall("GET", "patient/sessions/upcoming?limit=20"),
        EndpointCall("GET", "helplines"),
        EndpointCall("GET", "patient/tasks"),
        EndpointCall(
            "POST",
            "patient/tasks/5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01/completions",
            """{"id":"0e1f2a3b-4c5d-4e6f-8a7b-9c0d1e2f3a4b","completionDate":"2026-03-02"}""",
        ),
        EndpointCall("PUT", "patient/moment-stats/2026-03-02", """{"buckets":[]}"""),
        EndpointCall("PUT", "patient/moment-stats/2026-03-03", """{"buckets":[]}"""),
        EndpointCall("DELETE", "patient"),
    )

/** Contract DTO of each fixture with a `2xx` body; every other status carries a [ProblemDetail]. */
internal val SUCCESS_BODIES: Map<String, KSerializer<*>> =
    mapOf(
        FixtureName.LINK to TokenResponse.serializer(),
        FixtureName.TOKEN_REFRESH to TokenResponse.serializer(),
        FixtureName.CONFIG to GeneralConfig.serializer(),
        FixtureName.CONFIG_NOTES to ListSerializer(NoteSection.serializer()),
        FixtureName.CONFIG_EMOTIONS to ListSerializer(PatientEmotion.serializer()),
        FixtureName.SESSIONS_UPCOMING to ListSerializer(UpcomingSession.serializer()),
        FixtureName.HELPLINES to ListSerializer(Helpline.serializer()),
        FixtureName.TASKS to TaskListResponse.serializer(),
    )

/**
 * Decodes [body] strictly (no unknown keys, SPEC §9.1). The generated enum serializers map unknown values to
 * `unknown_default_open_api` even in strict mode, so a re-encoded body containing it fails as well.
 */
@Suppress("UNCHECKED_CAST")
internal fun decodeStrictly(
    serializer: KSerializer<*>,
    body: String,
): Any {
    val typed = serializer as KSerializer<Any>
    val decoded = NetworkJson.strict.decodeFromString(typed, body)
    val reEncoded = NetworkJson.strict.encodeToString(typed, decoded)
    check("unknown_default_open_api" !in reEncoded) { "Unknown enum value in $body" }
    return decoded
}

internal fun serializerFor(
    name: String,
    status: Int,
): KSerializer<*> =
    if (status in 200..299) {
        requireNotNull(SUCCESS_BODIES[name]) { "No contract DTO known for 2xx fixture '$name'" }
    } else {
        ProblemDetail.serializer()
    }
