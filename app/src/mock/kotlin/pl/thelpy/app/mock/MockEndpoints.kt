package pl.thelpy.app.mock

import java.time.DayOfWeek
import java.time.LocalDate

/** Fixture names (`assets/api/<scenario>/<name>.<status>.json`). */
internal object FixtureName {
    const val LINK = "link"
    const val LINK_EXPIRED = "link-expired"
    const val LINK_INVALID = "link-invalid"
    const val TOKEN_REFRESH = "token-refresh"
    const val CONFIG = "config"
    const val TASKS = "tasks"
    const val TASK_COMPLETION = "task-completion"
    const val MOMENT_STATS = "moment-stats"
    const val MOMENT_STATS_INVALID_WEEK = "moment-stats-invalid-week"
    const val SHARED_NOTE = "shared-note"
    const val SHARED_NOTE_NOT_SESSION_DAY = "shared-note-not-session-day"
    const val DELETE_PATIENT = "delete-patient"
    const val SERVER_ERROR = "server-error"
    const val NOT_FOUND = "not-found"
    const val UNAUTHORIZED = "unauthorized"
}

/** Persona P-27 link codes (SPEC §9.2). */
internal object MockLinkCodes {
    const val VALID = "K7M4QX"
    const val EXPIRED = "EXP123"
}

/**
 * What the mock answers for one request: the fixture [name] and, for endpoints without a response body, the
 * [bodilessStatus] used when no scenario provides a fixture.
 */
internal data class MockEndpoint(
    val name: String,
    val bodilessStatus: Int? = null,
)

/** Request facts the routing needs (decoupled from OkHttp for tests). */
internal data class MockRequest(
    val method: String,
    /** Path segments below `api/v1/`, e.g. `["patient", "config"]`. */
    val segments: List<String>,
    /** `code` of a link request, `null` if absent or unreadable. */
    val linkCode: String?,
    val today: LocalDate,
    val scenario: MockScenario,
)

/** `METHOD path` → fixture (SPEC §8 endpoints, SPEC §9.2 behavior). */
internal object MockEndpoints {
    private const val HTTP_CREATED = 201
    private const val HTTP_NO_CONTENT = 204

    private class Route(
        val method: String,
        /** `null` matches any single segment (a path parameter). */
        val pattern: List<String?>,
        val endpoint: (MockRequest) -> MockEndpoint,
    )

    private val routes =
        listOf(
            Route("POST", listOf("patient", "link")) { MockEndpoint(linkFixture(it.linkCode)) },
            Route("POST", listOf("patient", "token", "refresh")) { MockEndpoint(FixtureName.TOKEN_REFRESH) },
            Route("GET", listOf("patient", "config")) { MockEndpoint(FixtureName.CONFIG) },
            Route("GET", listOf("patient", "tasks")) { MockEndpoint(FixtureName.TASKS) },
            Route("POST", listOf("patient", "tasks", null, "completions")) {
                MockEndpoint(FixtureName.TASK_COMPLETION, HTTP_CREATED)
            },
            Route("PUT", listOf("patient", "moment-stats", null)) { momentStats(it.segments[2]) },
            Route("PUT", listOf("patient", "sessions", null, "shared-note"), ::sharedNote),
            Route("DELETE", listOf("patient")) { MockEndpoint(FixtureName.DELETE_PATIENT, HTTP_NO_CONTENT) },
        )

    /** `true` for `POST patient/link`, whose body decides the answer. */
    fun isLink(
        method: String,
        segments: List<String>,
    ): Boolean = method == "POST" && segments == listOf("patient", "link")

    fun resolve(request: MockRequest): MockEndpoint {
        // The server no longer accepts this phone: every call but linking is rejected, the refresh as well (T-045).
        if (request.scenario == MockScenario.SESSION_EXPIRED && !isLink(request.method, request.segments)) {
            return MockEndpoint(FixtureName.UNAUTHORIZED)
        }
        val route = routes.firstOrNull { it.method == request.method && request.segments.matches(it.pattern) }
        return route?.endpoint?.invoke(request) ?: MockEndpoint(FixtureName.NOT_FOUND)
    }

    private fun linkFixture(code: String?): String =
        when (code) {
            MockLinkCodes.VALID -> FixtureName.LINK
            MockLinkCodes.EXPIRED -> FixtureName.LINK_EXPIRED
            else -> FixtureName.LINK_INVALID
        }

    private fun momentStats(weekStart: String): MockEndpoint {
        val monday = runCatching { LocalDate.parse(weekStart) }.getOrNull()?.dayOfWeek == DayOfWeek.MONDAY
        return if (monday) {
            MockEndpoint(FixtureName.MOMENT_STATS, HTTP_NO_CONTENT)
        } else {
            MockEndpoint(FixtureName.MOMENT_STATS_INVALID_WEEK)
        }
    }

    /** Persona sessions are on Thursdays; the `session-day` scenario makes today a session day. */
    private fun sharedNote(request: MockRequest): MockEndpoint {
        val sessionDay =
            request.scenario == MockScenario.SESSION_DAY || request.today.dayOfWeek == DayOfWeek.THURSDAY
        return if (sessionDay) {
            MockEndpoint(FixtureName.SHARED_NOTE, HTTP_NO_CONTENT)
        } else {
            MockEndpoint(FixtureName.SHARED_NOTE_NOT_SESSION_DAY)
        }
    }

    private fun List<String>.matches(pattern: List<String?>): Boolean =
        size == pattern.size && zip(pattern).all { (segment, expected) -> expected == null || segment == expected }
}
