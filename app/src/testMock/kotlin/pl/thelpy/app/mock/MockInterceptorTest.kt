package pl.thelpy.app.mock

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.debug.ForcedError
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.generated.model.EmotionValence
import pl.thelpy.core.network.generated.model.GeneralConfig
import pl.thelpy.core.network.generated.model.Helpline
import pl.thelpy.core.network.generated.model.NoteSection
import pl.thelpy.core.network.generated.model.PatientEmotion
import pl.thelpy.core.network.generated.model.ProblemDetail
import pl.thelpy.core.network.generated.model.TaskListResponse
import pl.thelpy.core.network.generated.model.TherapyStatus
import pl.thelpy.core.network.generated.model.TokenResponse
import pl.thelpy.core.network.generated.model.UpcomingSession
import pl.thelpy.core.testing.jvm.TestClock
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MockInterceptorTest {
    private val backend = MockBackend()

    private fun link(code: String) = backend.call("POST", "patient/link", """{"code":"$code"}""")

    private fun config(): GeneralConfig =
        NetworkJson.strict.decodeFromString(GeneralConfig.serializer(), backend.call("GET", "patient/config").body)

    private fun sessions(): List<UpcomingSession> =
        NetworkJson.strict.decodeFromString(
            ListSerializer(UpcomingSession.serializer()),
            backend.call("GET", "patient/sessions/upcoming").body,
        )

    private fun problemCode(reply: MockBackend.Reply): String =
        NetworkJson.strict.decodeFromString(ProblemDetail.serializer(), reply.body).code

    @Test
    fun validCodeLinksPersonaP27() {
        val reply = link("K7M4QX")

        assertEquals(200, reply.status)
        assertTrue(reply.contentType.orEmpty().startsWith("application/json"))
        assertEquals("P-27", NetworkJson.strict.decodeFromString(TokenResponse.serializer(), reply.body).alias)
    }

    @Test
    fun expiredCodeIs410() {
        val reply = link("EXP123")

        assertEquals(410, reply.status)
        assertTrue(reply.contentType.orEmpty().startsWith("application/problem+json"))
        assertEquals("EXPIRED_CODE", problemCode(reply))
    }

    @Test
    fun anyOtherCodeIs404() {
        listOf("ABC123", "k7m4qx", "K7M-4QX", "").forEach { code ->
            val reply = link(code)
            assertEquals(code, 404, reply.status)
            assertEquals(code, "INVALID_CODE", problemCode(reply))
        }
        assertEquals(404, backend.call("POST", "patient/link", "not json").status)
    }

    @Test
    fun expiredCodeScenarioRejectsTheValidCode() {
        backend.settings.setScenario(MockScenario.EXPIRED_CODE.id)

        assertEquals(410, link("K7M4QX").status)
    }

    @Test
    fun defaultConfigEnablesTheFourWidgets() {
        val config = config()

        assertEquals(
            listOf(true, true, true, true),
            listOf(config.widgetMoments, config.widgetWellbeingRating, config.widgetTasks, config.widgetNotes),
        )
    }

    @Test
    fun defaultConfigIsPersonaP27WithThursdaySessions() {
        val config = config()

        assertEquals("P-27", config.alias)
        assertEquals("Marta Wiśniewska", config.therapistDisplayName)
        val notes =
            NetworkJson.strict.decodeFromString(
                ListSerializer(NoteSection.serializer()),
                backend.call("GET", "patient/config/notes").body,
            )
        assertEquals(listOf("week", "feelings", "talk", "breathing"), notes.map { it.key })
        assertEquals(
            listOf(LocalDateTime.of(2026, 2, 26, 17, 0), LocalDateTime.of(2026, 3, 5, 17, 0)),
            sessions().map { it.scheduledAt.withOffsetSameInstant(ZoneOffset.ofHours(1)).toLocalDateTime() },
        )
        val helplines =
            NetworkJson.strict.decodeFromString(
                ListSerializer(Helpline.serializer()),
                backend.call("GET", "helplines").body,
            )
        assertEquals(listOf("112", "116 123", "800 70 22 22", "116 111"), helplines.map { it.number })
    }

    @Test
    fun defaultEmotionsAreTheBuiltInTenPlusTen() {
        val emotions =
            NetworkJson.strict.decodeFromString(
                ListSerializer(PatientEmotion.serializer()),
                backend.call("GET", "patient/config/emotions").body,
            )

        assertEquals(10, emotions.count { it.valence == EmotionValence.POSITIVE })
        assertEquals(10, emotions.count { it.valence == EmotionValence.NEGATIVE })
    }

    @Test
    fun scenariosChangeTheServedConfigAndTasks() {
        backend.settings.setScenario(MockScenario.SINGLE_WIDGET.id)
        assertEquals(
            listOf(false, true, false, false),
            config().let {
                listOf(it.widgetMoments, it.widgetWellbeingRating, it.widgetTasks, it.widgetNotes)
            },
        )

        backend.settings.setScenario(MockScenario.THERAPY_ENDED.id)
        assertEquals(TherapyStatus.ENDED, config().therapyStatus)

        backend.settings.setScenario(MockScenario.SESSION_DAY.id)
        assertEquals(
            LocalDate.of(2026, 3, 3),
            sessions()
                .last()
                .scheduledAt
                .toLocalDate(),
        )

        backend.settings.setScenario(MockScenario.EMPTY_TASKS.id)
        val tasks =
            NetworkJson.strict.decodeFromString(
                TaskListResponse.serializer(),
                backend.call("GET", "patient/tasks").body,
            )
        assertTrue(tasks.tasks.isEmpty())
    }

    @Test
    fun defaultTasksDueDateIsNextThursday() {
        val tasks =
            NetworkJson.strict.decodeFromString(
                TaskListResponse.serializer(),
                backend.call("GET", "patient/tasks").body,
            )

        assertEquals(3, tasks.tasks.size)
        assertEquals(LocalDate.of(2026, 3, 5), tasks.tasks[1].dueDate)
    }

    @Test
    fun serverErrorScenarioFailsEveryEndpoint() {
        backend.settings.setScenario(MockScenario.SERVER_ERROR.id)

        ALL_ENDPOINTS.forEach { call ->
            val reply = backend.call(call.method, call.path, call.json)
            assertEquals(call.path, 500, reply.status)
            assertEquals("INTERNAL_ERROR", problemCode(reply))
        }
    }

    @Test
    fun sessionExpiredScenarioRejectsEverythingButLinking() {
        backend.settings.setScenario(MockScenario.SESSION_EXPIRED.id)

        ALL_ENDPOINTS.filterNot { it.path == "patient/link" }.forEach { call ->
            val reply = backend.call(call.method, call.path, call.json)
            assertEquals(call.path, 401, reply.status)
            assertEquals("UNAUTHORIZED", problemCode(reply))
        }
        assertEquals(200, link(MockLinkCodes.VALID).status)
        assertEquals(410, link(MockLinkCodes.EXPIRED).status)
    }

    @Test
    fun forcedErrors() {
        backend.settings.setForcedError(ForcedError.HTTP_500)
        assertEquals(500, backend.call("GET", "patient/config").status)

        backend.settings.setForcedError(ForcedError.OFFLINE)
        val offline = runCatching { backend.call("GET", "patient/config") }.exceptionOrNull()
        assertTrue("$offline", offline is UnknownHostException)

        backend.settings.setForcedError(ForcedError.NONE)
        assertEquals(200, backend.call("GET", "patient/config").status)
    }

    @Test
    fun bodilessEndpoints() {
        assertEquals(
            201,
            backend.call("POST", "patient/tasks/5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01/completions", "{}").status,
        )
        assertEquals(204, backend.call("PUT", "patient/moment-stats/2026-03-02", """{"buckets":[]}""").status)
        assertEquals(204, backend.call("DELETE", "patient").status)
    }

    @Test
    fun momentStatsRequireAMonday() {
        val reply = backend.call("PUT", "patient/moment-stats/2026-03-03", """{"buckets":[]}""")

        assertEquals(422, reply.status)
        assertEquals("INVALID_INPUT", problemCode(reply))
    }

    @Test
    fun unknownEndpointIs404() {
        assertEquals(404, backend.call("GET", "patient/ratings").status)
    }

    @Test
    fun settingsPersistAcrossInstances() {
        backend.settings.setScenario(MockScenario.THERAPY_ENDED.id)
        backend.settings.setLatency(300)
        backend.settings.setForcedError(ForcedError.OFFLINE)

        val reloaded = MockSettings(ApplicationProvider.getApplicationContext()).settings.value

        assertEquals(MockScenario.THERAPY_ENDED.id, reloaded.scenario)
        assertEquals(300L, reloaded.latencyMs)
        assertEquals(ForcedError.OFFLINE, reloaded.forcedError)
    }

    @Test
    fun unknownScenarioFallsBackToDefault() {
        backend.settings.setScenario("no-such-scenario")

        assertEquals(MockScenario.DEFAULT.id, backend.settings.settings.value.scenario)
    }
}
