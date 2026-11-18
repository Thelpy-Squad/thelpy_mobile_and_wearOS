package pl.thelpy.app.mock

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.network.generated.model.ProblemDetail
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDateTime

/**
 * SPEC §9.1: every fixture of every scenario decodes with the generated DTOs and a strict `Json` after placeholder
 * resolution, so fixtures always match `contracts/openapi.yaml`.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class FixtureContractTest {
    private val fixtures = MockFixtures(ApplicationProvider.getApplicationContext())

    /** Ordinary day, Thursday around the session start, both DST changes. */
    private val clocks =
        listOf(
            LocalDateTime.of(2026, 3, 3, 10, 0),
            LocalDateTime.of(2026, 3, 5, 16, 59),
            LocalDateTime.of(2026, 3, 5, 17, 1),
            LocalDateTime.of(2026, 3, 26, 18, 0),
            LocalDateTime.of(2026, 10, 22, 18, 0),
        ).map(::TestClock)

    private val directories = listOf(Fixture.DEFAULT_DIRECTORY) + MockScenario.entries.map { it.id }

    @Test
    fun everyFixtureFileDecodesStrictly() {
        val all = directories.distinct().flatMap(fixtures::list)
        assertTrue("fixtures found", all.size >= MIN_FIXTURES)

        all.forEach { fixture ->
            clocks.forEach { clock ->
                val body = FixturePlaceholders(clock).resolve(fixtures.read(fixture))
                runCatching { decodeStrictly(serializerFor(fixture.name, fixture.status), body) }
                    .onFailure { throw AssertionError("${fixture.assetPath} at ${clock.localDateTime()}", it) }
            }
        }
    }

    @Test
    fun fixtureDirectoriesAreScenarios() {
        // Robolectric may list nested files ("default/config.200.json") instead of directories.
        val onDisk =
            ApplicationProvider
                .getApplicationContext<Application>()
                .assets
                .list(Fixture.ROOT)
                .orEmpty()
                .map { it.substringBefore('/') }
                .distinct()

        assertEquals(emptyList<String>(), onDisk.filterNot { it in directories })
    }

    @Test
    fun problemFixturesMatchTheirStatus() {
        directories.distinct().flatMap(fixtures::list).filter { it.status !in 200..299 }.forEach { fixture ->
            val problem = decodeStrictly(ProblemDetail.serializer(), fixtures.read(fixture)) as ProblemDetail
            assertEquals(fixture.assetPath, fixture.status, problem.status)
        }
    }

    @Test
    fun everyScenarioServesEveryEndpointWithContractBodies() {
        MockScenario.entries.forEach { scenario ->
            clocks.forEach { clock ->
                val backend = MockBackend(clock)
                backend.settings.setScenario(scenario.id)

                ALL_ENDPOINTS.forEach { call ->
                    val reply = backend.call(call.method, call.path, call.json)
                    val where = "${scenario.id} ${call.method} ${call.path} at ${clock.localDateTime()}"
                    if (reply.body.isEmpty()) {
                        assertTrue("$where: bodiless ${reply.status}", reply.status in BODILESS)
                    } else {
                        val name = fixtureNameOf(call, reply)
                        runCatching { decodeStrictly(serializerFor(name, reply.status), reply.body) }
                            .onFailure { throw AssertionError(where, it) }
                    }
                }
            }
        }
    }

    /** The served body does not carry its fixture name; infer it from the request and the status. */
    private fun fixtureNameOf(
        call: EndpointCall,
        reply: MockBackend.Reply,
    ): String =
        when {
            reply.status !in 200..299 -> "problem"
            call.path == "patient/link" -> FixtureName.LINK
            call.path == "patient/token/refresh" -> FixtureName.TOKEN_REFRESH
            call.path == "patient/config" -> FixtureName.CONFIG
            call.path == "patient/config/notes" -> FixtureName.CONFIG_NOTES
            call.path == "patient/config/emotions" -> FixtureName.CONFIG_EMOTIONS
            call.path.startsWith("patient/sessions/upcoming") -> FixtureName.SESSIONS_UPCOMING
            call.path == "helplines" -> FixtureName.HELPLINES
            else -> FixtureName.TASKS
        }

    private companion object {
        const val MIN_FIXTURES = 10
        val BODILESS = setOf(201, 204)
    }
}
