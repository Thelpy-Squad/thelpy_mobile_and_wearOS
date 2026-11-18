package pl.thelpy.app.mock

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import pl.thelpy.app.debug.ForcedError
import pl.thelpy.core.common.today
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.generated.model.LinkDeviceRequest
import java.net.UnknownHostException
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Answers every API call of the mock flavor from `assets/api/` (SPEC §9.1): no request leaves the device.
 * Applies the [MockSettings] latency and forced error, picks the fixture via [MockEndpoints] and resolves its
 * date placeholders with the injected clock.
 */
internal class MockInterceptor
    @Inject
    constructor(
        private val settings: MockSettings,
        private val fixtures: MockFixtures,
        private val placeholders: FixturePlaceholders,
        private val clock: Clock,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val current = settings.settings.value
            if (current.latencyMs > 0) TimeUnit.MILLISECONDS.sleep(current.latencyMs)
            if (current.forcedError == ForcedError.OFFLINE) throw UnknownHostException("Mock backend is offline")

            val scenario = settings.scenario
            val endpoint = MockEndpoints.resolve(request.toMockRequest(scenario))
            val allFail = current.forcedError == ForcedError.HTTP_500 || scenario == MockScenario.SERVER_ERROR
            val name = if (allFail) FixtureName.SERVER_ERROR else endpoint.name
            val fixture = fixtures.find(scenario, name)
            return when {
                fixture != null -> request.respond(fixture.status, placeholders.resolve(fixtures.read(fixture)))
                endpoint.bodilessStatus != null -> request.respond(endpoint.bodilessStatus, body = "")
                else -> error("No fixture '$name' for ${request.method} ${request.url.encodedPath}")
            }
        }

        private fun Request.toMockRequest(scenario: MockScenario): MockRequest {
            val segments = url.pathSegments.filter { it.isNotEmpty() }
            val apiIndex = segments.indexOf("api")
            val underApi = apiIndex >= 0 && segments.getOrNull(apiIndex + 1) == "v1"
            val below = if (underApi) segments.drop(apiIndex + 2) else segments
            return MockRequest(
                method = method,
                segments = below,
                linkCode = if (MockEndpoints.isLink(method, below)) linkCode() else null,
                today = clock.today(),
                scenario = scenario,
            )
        }

        private fun Request.linkCode(): String? {
            val json = body?.let { body -> Buffer().also { body.writeTo(it) }.readUtf8() } ?: return null
            return runCatching { NetworkJson.production.decodeFromString(LinkDeviceRequest.serializer(), json) }
                .getOrNull()
                ?.code
        }

        private fun Request.respond(
            status: Int,
            body: String,
        ): Response {
            val type = if (status in SUCCESS) JSON else PROBLEM_JSON
            return Response
                .Builder()
                .request(this)
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message("Mock $status")
                .header("Content-Type", type.toString())
                .body(body.toResponseBody(type))
                .build()
        }

        private companion object {
            val SUCCESS = 200..299
            val JSON = "application/json".toMediaType()
            val PROBLEM_JSON = "application/problem+json".toMediaType()
        }
    }
