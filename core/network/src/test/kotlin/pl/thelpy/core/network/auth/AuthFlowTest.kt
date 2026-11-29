package pl.thelpy.core.network.auth

import app.cash.turbine.test
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.network.EMPTY_TASKS
import pl.thelpy.core.network.FakeAuthTokenStore
import pl.thelpy.core.network.TOKENS_1
import pl.thelpy.core.network.TestNetwork
import pl.thelpy.core.network.error.ProblemCode
import pl.thelpy.core.network.error.bodyOrThrow
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.api.TasksApi
import pl.thelpy.core.network.generated.model.LinkDeviceRequest
import pl.thelpy.core.network.jsonResponse
import pl.thelpy.core.network.problem
import pl.thelpy.core.network.tokenPair
import java.util.concurrent.CopyOnWriteArrayList

class AuthFlowTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun route(handler: (RecordedRequest) -> MockResponse) {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return handler(request)
                }
            }
    }

    private val RecordedRequest.path: String get() = url.encodedPath
    private val RecordedRequest.auth: String? get() = headers["Authorization"]
    private val refreshCalls get() = requests.count { it.path == REFRESH_PATH }

    @Test
    fun authHeaderIsAddedToAuthenticatedEndpoints() =
        runTest {
            route { jsonResponse(200, EMPTY_TASKS) }
            val network = TestNetwork(server, FakeAuthTokenStore(TOKENS_1))

            network.api<TasksApi>().getPatientTasks().bodyOrThrow()

            assertEquals(TASKS_PATH, requests.single().path)
            assertEquals("Bearer access-1", requests.single().auth)
        }

    @Test
    fun linkAndRefreshAreSentWithoutAuthHeader() =
        runTest {
            route { request ->
                if (request.path == LINK_PATH) {
                    jsonResponse(
                        200,
                        """{"accessToken":"a","refreshToken":"r","expiresIn":900,""" +
                            """"patientId":"6f1d3c2a-4b5e-4c7d-9a8b-1e2f3a4b5c6d","alias":"P-27"}""",
                    )
                } else {
                    tokenPair("a", "r")
                }
            }
            val network = TestNetwork(server, FakeAuthTokenStore(TOKENS_1))

            network.api<AuthApi>().linkPatient(LinkDeviceRequest(code = "K7M4QX")).bodyOrThrow()

            assertNull(requests.single().auth)
        }

    @Test
    fun unauthorizedTriggersOneRefreshThenRetries() =
        runTest {
            route { request ->
                when {
                    request.path == REFRESH_PATH -> tokenPair("access-2", "refresh-2")
                    request.auth == "Bearer access-2" -> jsonResponse(200, EMPTY_TASKS)
                    else -> problem(401, ProblemCode.UNAUTHORIZED)
                }
            }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            val tasks = network.api<TasksApi>().getPatientTasks().bodyOrThrow()

            assertTrue(tasks.tasks.isEmpty())
            assertEquals(listOf(TASKS_PATH, REFRESH_PATH, TASKS_PATH), requests.map { it.path })
            assertEquals(listOf("Bearer access-1", null, "Bearer access-2"), requests.map { it.auth })
            assertEquals("""{"refreshToken":"refresh-1"}""", requests[1].body?.utf8())
            assertEquals(AuthTokens("access-2", "refresh-2", expiresInSeconds = 900), store.value)
        }

    /** T-045: a `401` answered by a flavor interceptor (the mock backend) also refreshes and expires the session. */
    @Test
    fun unauthorizedFromAnAppInterceptorExpiresSession() =
        runTest {
            route { jsonResponse(200, EMPTY_TASKS) }
            val seen = CopyOnWriteArrayList<String>()
            val rejectAll =
                Interceptor { chain ->
                    val request = chain.request()
                    seen += "${request.url.encodedPath} ${request.header("Authorization")}"
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(401)
                        .message("Unauthorized")
                        .body("""{"status":401,"code":"UNAUTHORIZED"}""".toResponseBody())
                        .build()
                }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store, listOf(rejectAll))

            network.events.sessionEnded.test {
                val result = appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

                assertTrue(result.exceptionOrNull() is AppError.Unauthorized)
                awaitItem()
            }
            assertNull(store.value)
            assertEquals(listOf("$TASKS_PATH Bearer access-1", "$REFRESH_PATH null"), seen.toList())
            assertTrue("nothing reached the network", requests.isEmpty())
        }

    @Test
    fun refreshFailureExpiresSession() =
        runTest {
            route { request ->
                if (request.path == REFRESH_PATH) {
                    problem(401, ProblemCode.INVALID_REFRESH)
                } else {
                    problem(401, ProblemCode.UNAUTHORIZED)
                }
            }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            network.events.sessionEnded.test {
                val result = appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

                assertTrue(result.exceptionOrNull() is AppError.Unauthorized)
                awaitItem()
            }
            assertNull(store.value)
            assertEquals(listOf(TASKS_PATH, REFRESH_PATH), requests.map { it.path })
        }

    @Test
    fun rejectedRefreshedTokenExpiresSessionWithoutSecondRefresh() =
        runTest {
            route { request ->
                if (request.path == REFRESH_PATH) {
                    tokenPair("access-2", "refresh-2")
                } else {
                    problem(401, ProblemCode.UNAUTHORIZED)
                }
            }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            network.events.sessionEnded.test {
                val result = appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

                assertTrue(result.exceptionOrNull() is AppError.Unauthorized)
                awaitItem()
            }
            assertEquals(1, refreshCalls)
            assertNull(store.value)
        }

    @Test
    fun refreshServerErrorIsNetworkErrorAndKeepsSession() =
        runTest {
            route { request ->
                if (request.path == REFRESH_PATH) {
                    problem(503, ProblemCode.UNAVAILABLE)
                } else {
                    problem(401, ProblemCode.UNAUTHORIZED)
                }
            }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            val result = appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

            assertTrue(result.exceptionOrNull() is AppError.Network)
            assertEquals(TOKENS_1, store.value)
        }

    @Test
    fun malformedRefreshBodyIsNetworkErrorAndKeepsSession() =
        runTest {
            route { request ->
                if (request.path == REFRESH_PATH) {
                    jsonResponse(200, """{"accessToken":"only"}""")
                } else {
                    problem(401, ProblemCode.UNAUTHORIZED)
                }
            }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            val result = appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

            assertTrue(result.exceptionOrNull() is AppError.Network)
            assertEquals(TOKENS_1, store.value)
        }

    /** D-099: a deleted account ends the session at once, without a refresh, with its own reason. */
    @Test
    fun patientDeletedEndsTheSessionWithoutARefresh() =
        runTest {
            route { problem(401, ProblemCode.PATIENT_DELETED) }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            network.events.sessionEnded.test {
                val result = appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

                assertTrue(result.exceptionOrNull() is AppError.Unauthorized)
                assertEquals(SessionEndReason.PATIENT_DELETED, awaitItem())
            }
            assertNull(store.value)
            assertEquals(SessionEndReason.PATIENT_DELETED, store.clearedFor)
            assertEquals(0, refreshCalls)
        }

    @Test
    fun rejectedRefreshEndsTheSessionAsExpired() =
        runTest {
            route { request ->
                if (request.path ==
                    REFRESH_PATH
                ) {
                    problem(401, ProblemCode.INVALID_REFRESH)
                } else {
                    problem(401, ProblemCode.UNAUTHORIZED)
                }
            }
            val store = FakeAuthTokenStore(TOKENS_1)
            val network = TestNetwork(server, store)

            network.events.sessionEnded.test {
                appResultOf { network.api<TasksApi>().getPatientTasks().bodyOrThrow() }

                assertEquals(SessionEndReason.EXPIRED, awaitItem())
            }
            assertEquals(SessionEndReason.EXPIRED, store.clearedFor)
        }

    @Test
    fun concurrentUnauthorizedCallsShareOneRefresh() {
        route { request ->
            when {
                request.path == REFRESH_PATH -> tokenPair("access-2", "refresh-2")
                request.auth == "Bearer access-2" -> jsonResponse(200, EMPTY_TASKS)
                else -> problem(401, ProblemCode.UNAUTHORIZED)
            }
        }
        val store = FakeAuthTokenStore(TOKENS_1)
        val network = TestNetwork(server, store)
        val api = network.api<TasksApi>()

        val results =
            runBlocking {
                (1..PARALLEL_CALLS).map { async { api.getPatientTasks().code() } }.awaitAll()
            }

        assertEquals(List(PARALLEL_CALLS) { 200 }, results)
        assertEquals(1, refreshCalls)
        assertEquals(1, store.updates.get())
    }

    private companion object {
        const val TASKS_PATH = "/patient/tasks"
        const val LINK_PATH = "/patient/link"
        const val REFRESH_PATH = "/patient/token/refresh"
        const val PARALLEL_CALLS = 8
    }
}
