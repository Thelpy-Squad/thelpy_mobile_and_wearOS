package pl.thelpy.core.network.error

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.network.FakeAuthTokenStore
import pl.thelpy.core.network.TOKENS_1
import pl.thelpy.core.network.TestNetwork
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.api.NotesApi
import pl.thelpy.core.network.generated.api.TasksApi
import pl.thelpy.core.network.generated.model.LinkRequest
import pl.thelpy.core.network.generated.model.SharedNoteRequest
import pl.thelpy.core.network.generated.model.TaskCompletionRequest
import pl.thelpy.core.network.jsonResponse
import pl.thelpy.core.network.problem
import java.time.LocalDate
import java.util.UUID
import kotlin.reflect.KClass

class ApiErrorsTest {
    @Test
    fun problemCodesMapToAppErrors() {
        val expected: Map<Pair<Int, String>, KClass<out AppError>> =
            mapOf(
                (404 to ProblemCode.INVALID_CODE) to AppError.InvalidCode::class,
                (410 to ProblemCode.EXPIRED_CODE) to AppError.ExpiredCode::class,
                (409 to ProblemCode.NOT_SESSION_DAY) to AppError.NotSessionDay::class,
                (401 to ProblemCode.INVALID_REFRESH) to AppError.Unauthorized::class,
                (401 to ProblemCode.UNAUTHORIZED) to AppError.Unauthorized::class,
                (429 to ProblemCode.RATE_LIMITED) to AppError.Server::class,
                (404 to ProblemCode.TASK_NOT_FOUND) to AppError.Server::class,
                (422 to ProblemCode.INVALID_WEEK) to AppError.Server::class,
                (500 to ProblemCode.INTERNAL_ERROR) to AppError.Server::class,
                (503 to ProblemCode.UNAVAILABLE) to AppError.Server::class,
                (418 to "SOMETHING_NEW") to AppError.Server::class,
            )

        expected.forEach { (input, type) ->
            val error = problemToAppError(input.first, input.second)
            assertEquals("$input", type, error::class)
        }
    }

    @Test
    fun serverErrorCarriesStatusAndCode() {
        val error = problemToAppError(429, ProblemCode.RATE_LIMITED) as AppError.Server

        assertEquals(429, error.status)
        assertEquals(ProblemCode.RATE_LIMITED, error.code)
    }

    @Test
    fun statusDecidesWhenThereIsNoProblemCode() {
        assertTrue(problemToAppError(401, null) is AppError.Unauthorized)
        val server = problemToAppError(502, null) as AppError.Server
        assertEquals(502, server.status)
        assertNull(server.code)
    }

    @Test
    fun problemCodeIsReadLeniently() {
        assertEquals("EXPIRED_CODE", problemCodeOf("""{"status":410,"code":"EXPIRED_CODE"}"""))
        assertEquals("X", problemCodeOf("""{"type":"about:blank","title":"t","status":1,"code":"X","extra":1}"""))
        assertNull(problemCodeOf("<html>Bad gateway</html>"))
        assertNull(problemCodeOf("""{"code":42}"""))
        assertNull(problemCodeOf(""))
        assertNull(problemCodeOf(null))
    }

    // End to end: Problem JSON from the server → AppError thrown by the response helpers.

    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun network() = TestNetwork(server, FakeAuthTokenStore(TOKENS_1))

    @Test
    fun linkErrorsMapToCodeErrors() =
        runTest {
            server.enqueue(problem(404, ProblemCode.INVALID_CODE))
            server.enqueue(problem(410, ProblemCode.EXPIRED_CODE))
            val api = network().api<AuthApi>()

            val invalid = appResultOf { api.linkPatient(LinkRequest("AAAAAA")).bodyOrThrow() }
            val expired = appResultOf { api.linkPatient(LinkRequest("EXP123")).bodyOrThrow() }

            assertTrue(invalid.exceptionOrNull() is AppError.InvalidCode)
            assertTrue(expired.exceptionOrNull() is AppError.ExpiredCode)
        }

    @Test
    fun sharedNoteOutsideSessionDayMapsToNotSessionDay() =
        runTest {
            server.enqueue(problem(409, ProblemCode.NOT_SESSION_DAY))
            val api = network().api<NotesApi>()

            val result =
                appResultOf {
                    api
                        .putSharedNote(
                            UUID.randomUUID(),
                            SharedNoteRequest(UUID.randomUUID(), emptyList(), emptyList()),
                        ).requireSuccess()
                }

            assertTrue(result.exceptionOrNull() is AppError.NotSessionDay)
        }

    @Test
    fun bodilessSuccessPasses() =
        runTest {
            server.enqueue(jsonResponse(201, ""))
            val api = network().api<TasksApi>()

            val result =
                appResultOf {
                    api
                        .postTaskCompletion(
                            UUID.randomUUID(),
                            TaskCompletionRequest(UUID.randomUUID(), LocalDate.of(2026, 3, 2)),
                        ).requireSuccess()
                }

            assertTrue(result.isSuccess)
            // Optional null fields are omitted on the wire (explicitNulls = false).
            assertEquals(
                false,
                server
                    .takeRequest()
                    .body
                    ?.utf8()
                    ?.contains("note"),
            )
        }

    @Test
    fun connectionFailureIsNetworkError() =
        runTest {
            val api = network().api<TasksApi>()
            server.close()

            val result = appResultOf { api.getPatientTasks().bodyOrThrow() }

            assertTrue(result.exceptionOrNull() is AppError.Network)
        }
}
