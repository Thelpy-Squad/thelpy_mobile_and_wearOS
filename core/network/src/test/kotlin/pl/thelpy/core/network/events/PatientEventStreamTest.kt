package pl.thelpy.core.network.events

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.network.FakeAuthTokenStore
import pl.thelpy.core.network.TOKENS_1
import pl.thelpy.core.network.TestNetwork
import pl.thelpy.core.network.error.ProblemCode
import pl.thelpy.core.network.generated.model.PatientEventType
import pl.thelpy.core.network.problem

/** D-099: `GET /patient/events` read as Server-Sent Events with the authenticated client. */
class PatientEventStreamTest {
    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun stream(store: FakeAuthTokenStore = FakeAuthTokenStore(TOKENS_1)): PatientEventStream {
        val network = TestNetwork(server, store)
        return PatientEventStream(network.client, network.origin, Dispatchers.IO)
    }

    private fun sse(body: String): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .headers(headersOf("Content-Type", "text/event-stream"))
            .body(body)
            .build()

    @Test
    fun eventsAreReadUntilTheServerCloses() =
        runBlocking {
            server.enqueue(
                sse(
                    """
                    |event:CONNECTED
                    |data:{"type":"CONNECTED","patientId":"7f3e2d1c-0b9a-4c8d-9e7f-6a5b4c3d2e1f","configVersion":3,"occurredAt":"2026-03-02T09:00:00Z"}
                    |
                    |:ping
                    |
                    |event:TASKS_UPDATED
                    |data:{"type":"TASKS_UPDATED","configVersion":4}
                    |
                    |event:BRAND_NEW
                    |data:{"type":"BRAND_NEW"}
                    |
                    |event:broken
                    |data:not json
                    |
                    |
                    """.trimMargin(),
                ),
            )

            val events = withTimeout(TIMEOUT_MS) { stream().events().toList() }

            assertEquals(
                listOf(
                    PatientEventType.CONNECTED,
                    PatientEventType.TASKS_UPDATED,
                    PatientEventType.unknown_default_open_api,
                ),
                events.map { it.type },
            )
            assertEquals(listOf(3, 4, null), events.map { it.configVersion })
            val request = server.takeRequest()
            assertEquals("/patient/events", request.url.encodedPath)
            assertEquals("Bearer access-1", request.headers["Authorization"])
            assertEquals("text/event-stream", request.headers["Accept"])
            assertNull(request.body)
        }

    @Test
    fun serverWithoutTheStreamFailsWith404() =
        runBlocking {
            server.enqueue(problem(404, ProblemCode.NOT_FOUND))

            val error = withTimeout(TIMEOUT_MS) { runCatching { stream().events().toList() }.exceptionOrNull() }

            assertTrue(error.toString(), error is AppError.Server && error.status == 404)
        }

    @Test
    fun deletedAccountEndsTheSession() =
        runBlocking {
            server.enqueue(problem(401, ProblemCode.PATIENT_DELETED))
            val store = FakeAuthTokenStore(TOKENS_1)

            val error = withTimeout(TIMEOUT_MS) { runCatching { stream(store).events().toList() }.exceptionOrNull() }

            assertTrue(error.toString(), error is AppError.Unauthorized)
            assertNull(store.value)
        }

    @Test
    fun takingTheFirstEventCancelsTheStreamCleanly() =
        runBlocking {
            // The collector stops after one event; cancelling closes the call without an error.
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .headers(headersOf("Content-Type", "text/event-stream"))
                    .body("event:CONNECTED\ndata:{\"type\":\"CONNECTED\"}\n\n")
                    .bodyDelay(0, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .build(),
            )

            val first = withTimeout(TIMEOUT_MS) { stream().events().take(1).first() }

            assertEquals(PatientEventType.CONNECTED, first.type)
        }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
