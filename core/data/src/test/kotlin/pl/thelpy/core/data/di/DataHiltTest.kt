package pl.thelpy.core.data.di

import app.cash.turbine.test
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.Fixtures
import pl.thelpy.core.data.json
import pl.thelpy.core.data.problem
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.HelplineRepository
import pl.thelpy.core.data.repository.LinkedPatient
import pl.thelpy.core.data.repository.LocalDataEraser
import pl.thelpy.core.data.repository.ModelVerdictEraser
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.data.sync.TaskCompletionUploader
import pl.thelpy.core.database.dao.TaskCompletionDao
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.network.auth.AuthTokenStore
import pl.thelpy.core.network.di.BaseUrl
import pl.thelpy.core.sensors.SensorBatchSink
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The whole data layer through Hilt with the real network stack (auth header, single-flight refresh) against a
 * MockWebServer; the Keystore crypto and the database are the `:core:testing` replacements.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class DataHiltTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var configRepository: ConfigRepository

    @Inject lateinit var ratingRepository: RatingRepository

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var helplineRepository: HelplineRepository

    @Inject lateinit var taskRepository: TaskRepository

    @Inject lateinit var notesRepository: NotesRepository

    @Inject lateinit var momentRepository: MomentRepository

    @Inject lateinit var sensorRepository: SensorRepository

    @Inject lateinit var sensorBatchSink: SensorBatchSink

    @Inject lateinit var watchRepository: WatchRepository

    @Inject lateinit var sessionCalendar: SessionCalendar

    @Inject lateinit var erasers: Set<@JvmSuppressWildcards LocalDataEraser>

    @Inject lateinit var authTokenStore: AuthTokenStore

    @Inject lateinit var sessionStore: SessionStore

    @Inject internal lateinit var taskCompletionUploader: TaskCompletionUploader

    @Inject lateinit var taskCompletionDao: TaskCompletionDao

    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @Volatile
    private var respond: (RecordedRequest) -> MockResponse = { problem(500, "INTERNAL_ERROR") }

    @Before
    fun setUp() {
        server =
            MockWebServer().apply {
                dispatcher =
                    object : Dispatcher() {
                        override fun dispatch(request: RecordedRequest): MockResponse {
                            requests += request
                            return respond(request)
                        }
                    }
                start()
            }
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private val RecordedRequest.path: String get() = url.encodedPath

    /** Delete-all reaches the model verdicts' quiet period through the eraser set (arousal field test). */
    @Test
    fun modelVerdictEraserIsInTheDeleteAllSet() {
        assertTrue(erasers.any { it is ModelVerdictEraser })
    }

    @Test
    fun everyRepositoryIsBound() {
        assertNotNull(helplineRepository)
        assertNotNull(taskRepository)
        assertNotNull(notesRepository)
        assertNotNull(momentRepository)
        assertNotNull(sensorRepository)
        // One implementation behind both interfaces; it is also the sensor-data consent gate (D-045).
        assertEquals(sensorRepository::class, sensorBatchSink::class)
        assertEquals(WatchConnection.Disconnected, watchRepository.connection.value)
        assertEquals(LocalDate.of(2026, 3, 2), sessionCalendar.today())
    }

    @Test
    fun linkStoresTheSessionAndAuthenticatesLaterCalls() =
        runTest {
            respond = { request ->
                when (request.path) {
                    "/patient/link" -> json(200, Fixtures.LINK_OK)
                    else -> Fixtures.configResponse(request) ?: problem(404, "NOT_FOUND")
                }
            }

            sessionRepository.state.test {
                assertEquals(SessionState.SignedOut, awaitItem())

                val linked = sessionRepository.link("k7m-4qx").getOrThrow()

                assertEquals(LinkedPatient(Fixtures.PATIENT_ID, "P-27"), linked)
                assertEquals(SessionState.Linked(Fixtures.PATIENT_ID, "P-27"), awaitItem())
            }
            assertEquals("""{"code":"K7M4QX"}""", requests.first().body?.utf8())
            assertNull(requests.first().headers["Authorization"])
            val tokens = checkNotNull(sessionStore.session.first()).tokens
            assertEquals("access-1", tokens.accessToken)
            assertEquals(TestClock.DEFAULT_INSTANT.plusSeconds(900), tokens.accessTokenExpiresAt)

            configRepository.refresh().getOrThrow()
            assertEquals("Bearer access-1", requests.last { it.path == "/patient/config" }.headers["Authorization"])
            assertNull(requests.last { it.path == "/helplines" }.headers["Authorization"])
            assertEquals("Marta Wiśniewska", configRepository.config.first()?.therapistName)
        }

    @Test
    fun linkErrorsAreMapped() =
        runTest {
            respond = { problem(404, "INVALID_CODE") }
            assertTrue(sessionRepository.link("AAAAAA").exceptionOrNull() is AppError.InvalidCode)

            respond = { problem(410, "EXPIRED_CODE") }
            assertTrue(sessionRepository.link("EXP123").exceptionOrNull() is AppError.ExpiredCode)

            server.close()
            assertTrue(sessionRepository.link("K7M4QX").exceptionOrNull() is AppError.Network)
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
        }

    @Test
    fun rejectedRefreshExpiresTheSessionButKeepsPrivateData() =
        runTest {
            respond = { request ->
                when (request.path) {
                    "/patient/link" -> json(200, Fixtures.LINK_OK)

                    "/patient/token/refresh" -> problem(401, "INVALID_REFRESH")

                    // Public endpoint (`security: []`): sent without a token, never 401.
                    "/helplines" -> json(200, Fixtures.DEFAULT_HELPLINES)

                    else -> problem(401, "UNAUTHORIZED")
                }
            }
            sessionRepository.link("K7M4QX").getOrThrow()
            ratingRepository.save(Rating(LocalDate.of(2026, 3, 2), face = 4, feelings = emptySet()))

            sessionRepository.state.test {
                assertTrue(awaitItem() is SessionState.Linked)

                assertTrue(configRepository.refresh().exceptionOrNull() is AppError.Unauthorized)

                assertEquals(SessionState.Expired, expectMostRecentItemAfterExpiry())
            }
            assertNull(authTokenStore.current())
            assertEquals(4, ratingRepository.observeRating(LocalDate.of(2026, 3, 2)).first()?.face)
        }

    /** D-099: `401 PATIENT_DELETED` ends the session as `AccountDeleted` without a refresh; local data stays. */
    @Test
    fun deletedAccountEndsTheSessionAndKeepsPrivateData() =
        runTest {
            respond = { request ->
                when (request.path) {
                    "/patient/link" -> json(200, Fixtures.LINK_OK)
                    "/helplines" -> json(200, Fixtures.DEFAULT_HELPLINES)
                    else -> problem(401, "PATIENT_DELETED")
                }
            }
            sessionRepository.link("K7M4QX").getOrThrow()
            ratingRepository.save(Rating(LocalDate.of(2026, 3, 2), face = 4, feelings = emptySet()))

            sessionRepository.state.test {
                assertTrue(awaitItem() is SessionState.Linked)

                assertTrue(configRepository.refresh().exceptionOrNull() is AppError.Unauthorized)

                var item = awaitItem()
                while (item != SessionState.AccountDeleted) item = awaitItem()
            }
            assertNull(authTokenStore.current())
            assertTrue(requests.none { it.path == "/patient/token/refresh" })
            assertEquals(4, ratingRepository.observeRating(LocalDate.of(2026, 3, 2)).first()?.face)
        }

    /**
     * T-045: a rejected refresh goes straight from `Linked` to `Expired` (a `SignedOut` in between would open P01
     * instead of P03 with the explanation); ratings and the outbox (pending task completion) stay on the phone.
     */
    @Test
    fun expiredSessionNeverPassesThroughSignedOutAndKeepsTheOutbox() =
        runTest {
            respond = { request ->
                when (request.path) {
                    "/patient/link" -> json(200, Fixtures.LINK_OK)

                    "/patient/token/refresh" -> problem(401, "INVALID_REFRESH")

                    // Public endpoint (`security: []`): sent without a token, never 401.
                    "/helplines" -> json(200, Fixtures.DEFAULT_HELPLINES)

                    else -> problem(401, "UNAUTHORIZED")
                }
            }
            sessionRepository.link("K7M4QX").getOrThrow()
            val day = LocalDate.of(2026, 3, 2)
            ratingRepository.save(Rating(day, face = 3, feelings = setOf("calm")))
            taskRepository.complete(taskId = TASK_ID, date = day)

            sessionRepository.state.test {
                assertTrue(awaitItem() is SessionState.Linked)
                assertTrue(configRepository.refresh().exceptionOrNull() is AppError.Unauthorized)
                var item = awaitItem()
                while (item is SessionState.Linked) item = awaitItem()
                assertEquals(SessionState.Expired, item)
                expectNoEvents()
            }

            assertNull(sessionStore.session.first())
            assertEquals(3, ratingRepository.observeRating(day).first()?.face)
            assertTrue(taskCompletionUploader.upload().exceptionOrNull() is AppError.Unauthorized)
            assertEquals(listOf(TASK_ID), taskCompletionDao.pending().map { it.taskId })

            // Linking again with a new code ends the expired state.
            respond = { request ->
                if (request.path == "/patient/link") json(200, Fixtures.LINK_OK) else problem(404, "NOT_FOUND")
            }
            sessionRepository.link("K7M4QX").getOrThrow()
            assertTrue(sessionRepository.state.first() is SessionState.Linked)
            sessionRepository.signOut()
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
        }

    /** Tokens are cleared before the expiry event, so `SignedOut` may be seen briefly before `Expired`. */
    private suspend fun app.cash.turbine.ReceiveTurbine<SessionState>.expectMostRecentItemAfterExpiry(): SessionState {
        var item = awaitItem()
        while (item != SessionState.Expired) item = awaitItem()
        return item
    }

    @Test
    fun refreshedTokensAreStoredEncrypted() =
        runTest {
            respond = { request ->
                when (request.path) {
                    "/patient/link" -> {
                        json(200, Fixtures.LINK_OK)
                    }

                    "/patient/token/refresh" -> {
                        json(
                            200,
                            """{"accessToken":"access-2","refreshToken":"refresh-2","expiresIn":600,"patientId":"7f3e2d1c-0b9a-4c8d-9e7f-6a5b4c3d2e1f","alias":"P-27"}""",
                        )
                    }

                    else -> {
                        if (request.path == "/helplines" || request.headers["Authorization"] == "Bearer access-2") {
                            Fixtures.configResponse(request) ?: problem(404, "NOT_FOUND")
                        } else {
                            problem(401, "UNAUTHORIZED")
                        }
                    }
                }
            }
            sessionRepository.link("K7M4QX").getOrThrow()

            configRepository.refresh().getOrThrow()

            val tokens = checkNotNull(sessionStore.session.first()).tokens
            assertEquals("access-2", tokens.accessToken)
            assertEquals("refresh-2", tokens.refreshToken)
            assertEquals(TestClock.DEFAULT_INSTANT.plusSeconds(600), tokens.accessTokenExpiresAt)
        }

    @Test
    fun deleteAllDataAsksTheServerFirstAndThenErasesEverything() =
        runTest {
            respond = { request ->
                when {
                    request.path == "/patient/link" -> json(200, Fixtures.LINK_OK)
                    request.method == "DELETE" -> json(204)
                    else -> problem(404, "NOT_FOUND")
                }
            }
            sessionRepository.link("K7M4QX").getOrThrow()
            ratingRepository.save(Rating(LocalDate.of(2026, 3, 2), face = 4, feelings = emptySet()))
            settingsRepository.update { it.copy(onboardingCompleted = true) }

            sessionRepository.deleteAllData().getOrThrow()

            assertEquals("DELETE", requests.last().method)
            assertEquals("/patient", requests.last().path)
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
            assertNull(ratingRepository.observeRating(LocalDate.of(2026, 3, 2)).first())
            assertEquals(false, settingsRepository.settings.first().onboardingCompleted)
        }

    @Test
    fun deleteAllDataKeepsEverythingWhenTheServerCannotBeReached() =
        runTest {
            respond = { request ->
                if (request.path == "/patient/link") json(200, Fixtures.LINK_OK) else problem(503, "UNAVAILABLE")
            }
            sessionRepository.link("K7M4QX").getOrThrow()
            ratingRepository.save(Rating(LocalDate.of(2026, 3, 2), face = 4, feelings = emptySet()))

            assertTrue(sessionRepository.deleteAllData().exceptionOrNull() is AppError.Server)

            assertTrue(sessionRepository.state.first() is SessionState.Linked)
            assertNotNull(ratingRepository.observeRating(LocalDate.of(2026, 3, 2)).first())

            sessionRepository.deleteLocalData()
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
            assertNull(ratingRepository.observeRating(LocalDate.of(2026, 3, 2)).first())
        }

    @Test
    fun signOutKeepsLocalData() =
        runTest {
            respond = { json(200, Fixtures.LINK_OK) }
            sessionRepository.link("K7M4QX").getOrThrow()
            ratingRepository.save(Rating(LocalDate.of(2026, 3, 2), face = 4, feelings = emptySet()))

            sessionRepository.signOut()

            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
            assertNotNull(ratingRepository.observeRating(LocalDate.of(2026, 3, 2)).first())
        }

    /** `:app` binds these in production. */
    @Module
    @InstallIn(SingletonComponent::class)
    object TestAppModule {
        @Provides
        @Singleton
        fun clock(): Clock = TestClock()

        @Provides
        @IoDispatcher
        fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

        @Provides
        @DefaultDispatcher
        fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

        @Provides
        @BaseUrl
        fun baseUrl(): String = server.url("/").toString()
    }

    companion object {
        /** Started before injection; Retrofit reads the URL lazily. */
        lateinit var server: MockWebServer

        /** "Oddech 4-7-8" of the persona fixture (a UUID, so the uploader can send it). */
        const val TASK_ID = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01"
    }
}
