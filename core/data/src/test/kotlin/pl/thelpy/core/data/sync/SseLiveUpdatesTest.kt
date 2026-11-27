package pl.thelpy.core.data.sync

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.ConfigRefresh
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.network.auth.AuthTokenStore
import pl.thelpy.core.network.auth.AuthTokens
import pl.thelpy.core.network.auth.SessionEndReason
import pl.thelpy.core.network.generated.model.PatientEventPayload
import pl.thelpy.core.network.generated.model.PatientEventType
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** D-099: the live-update listener refetches what events name, reconnects with backoff and stops when it must. */
class SseLiveUpdatesTest {
    private val session = MutableStateFlow<SessionState>(SessionState.Linked("p", "P-27"))
    private val config = CountingConfig()
    private val tasks = CountingTasks()
    private val tokens = RecordingTokenStore()
    private val clock = MutableClock()
    private var opens = 0
    private var closes = 0
    private var stream: () -> Flow<PatientEventPayload> = { flow { awaitCancellation() } }

    private val source =
        PatientEventSource {
            opens++
            stream().onCompletion { closes++ }
        }

    private fun TestScope.listening() {
        val listener = SseLiveUpdates(source, sessionRepository(session), config, tasks, tokens, clock)
        backgroundScope.launch { listener.listen() }
        runCurrent()
    }

    private fun events(
        vararg types: PatientEventType,
        thenWait: Boolean = true,
    ): () -> Flow<PatientEventPayload> =
        {
            flow {
                types.forEach { emit(PatientEventPayload(type = it, configVersion = 3)) }
                if (thenWait) awaitCancellation()
            }
        }

    @Test
    fun eachEventRefetchesWhatItNames() =
        runTest {
            stream =
                events(
                    PatientEventType.CONNECTED,
                    PatientEventType.CONFIG_UPDATED,
                    PatientEventType.SESSIONS_UPDATED,
                    PatientEventType.TASKS_UPDATED,
                    PatientEventType.unknown_default_open_api,
                )

            listening()

            // CONNECTED catches up on both; config and sessions live in the config, tasks on their own.
            assertEquals(3, config.refreshes)
            assertEquals(2, tasks.refreshes)
            assertEquals(1, opens)
        }

    @Test
    fun patientDeletedEndsTheSessionAsDeleted() =
        runTest {
            stream = events(PatientEventType.PATIENT_DELETED)

            listening()

            assertEquals(SessionEndReason.PATIENT_DELETED, tokens.clearedFor)
        }

    @Test
    fun nothingIsOpenedWhileNotLinked() =
        runTest {
            session.value = SessionState.SignedOut

            listening()
            advanceTimeBy(Duration.ofMinutes(10).toMillis())

            assertEquals(0, opens)
        }

    @Test
    fun leavingTheLinkedStateClosesTheStream() =
        runTest {
            listening()
            assertEquals(1, opens)

            session.value = SessionState.AccountDeleted
            runCurrent()

            assertEquals(1, closes)
            advanceTimeBy(Duration.ofMinutes(10).toMillis())
            assertEquals(1, opens)
        }

    @Test
    fun failuresReconnectWithExponentialBackoff() =
        runTest {
            stream = { flow { throw AppError.Network() } }

            listening()
            assertEquals(1, opens)
            advanceTimeBy(1_001) // after 1 s
            assertEquals(2, opens)
            advanceTimeBy(2_000) // after 2 s more
            assertEquals(3, opens)
            advanceTimeBy(3_999) // the next wait is 4 s
            assertEquals(3, opens)
            advanceTimeBy(2)
            assertEquals(4, opens)
            advanceTimeBy(Duration.ofMinutes(10).toMillis()) // capped at one minute
            assertTrue("$opens", opens in 12..16)
        }

    @Test
    fun aServerWithoutTheStreamOrAnEndedSessionStopsTheListener() =
        runTest {
            stream = { flow { throw AppError.Server(status = 404, code = "NOT_FOUND") } }
            listening()
            advanceTimeBy(Duration.ofMinutes(10).toMillis())
            assertEquals(1, opens)

            stream = { flow { throw AppError.Unauthorized() } }
            session.value = SessionState.SignedOut
            runCurrent()
            session.value = SessionState.Linked("p", "P-27")
            runCurrent()
            advanceTimeBy(Duration.ofMinutes(10).toMillis())
            assertEquals(2, opens)
        }

    @Test
    fun catchUpRunsAtMostOncePerMinute() =
        runTest {
            // The server sends CONNECTED and closes: every reconnect would catch up without the limit.
            stream = events(PatientEventType.CONNECTED, thenWait = false)

            listening()
            advanceTimeBy(Duration.ofSeconds(10).toMillis())
            assertTrue("$opens", opens >= 3)
            assertEquals(1, config.refreshes)

            clock.advance(Duration.ofMinutes(2))
            advanceTimeBy(Duration.ofSeconds(20).toMillis())
            assertEquals(2, config.refreshes)
            assertEquals(2, tasks.refreshes)
        }

    private class MutableClock(
        private var now: Instant = Instant.parse("2026-03-02T09:00:00Z"),
    ) : Clock() {
        fun advance(by: Duration) {
            now = now.plus(by)
        }

        override fun instant(): Instant = now

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this
    }

    private class CountingConfig : ConfigRepository by unused() {
        var refreshes = 0

        override suspend fun refresh(): Result<ConfigRefresh> {
            refreshes++
            return Result.success(ConfigRefresh(version = 3, changed = false))
        }
    }

    private class CountingTasks : TaskRepository by unused() {
        var refreshes = 0

        override suspend fun refresh(): Result<Unit> {
            refreshes++
            return Result.success(Unit)
        }
    }

    private class RecordingTokenStore : AuthTokenStore {
        var clearedFor: SessionEndReason? = null

        override suspend fun current(): AuthTokens? = null

        override suspend fun update(tokens: AuthTokens): Unit = Unit

        override suspend fun clear(reason: SessionEndReason) {
            clearedFor = reason
        }
    }

    private companion object {
        fun sessionRepository(state: Flow<SessionState>): SessionRepository =
            object : SessionRepository by unused() {
                override val state: Flow<SessionState> = state
            }

        /** Members a test does not use fail loudly. */
        inline fun <reified T : Any> unused(): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
                error("Not used in this test: ${method.name}")
            } as T
    }
}
