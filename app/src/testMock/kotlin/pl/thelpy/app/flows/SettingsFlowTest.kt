package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.debug.ForcedError
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.app.mock.sensors.SensorScenario
import pl.thelpy.app.mock.sensors.SimulatedSensorSource
import pl.thelpy.app.mock.sensors.SimulationPace
import pl.thelpy.app.mock.sensors.awaitDetectionIdle
import pl.thelpy.app.mock.sensors.prepareSimulatedDetection
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.model.ModelVerdictEntity
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.SurveyTrigger
import java.io.File
import java.time.Clock
import javax.inject.Inject

/**
 * T-073 P29–P31 on the real app graph with the mock backend: delete-all from the profile empties every table and the
 * DataStore and returns to onboarding; with the server down nothing is erased until "Usuń tylko z telefonu"; P29 leads
 * to P19 and P30.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SettingsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var sessionStore: SessionStore

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var configRepository: ConfigRepository

    @Inject lateinit var taskRepository: TaskRepository

    @Inject lateinit var ratingRepository: RatingRepository

    @Inject lateinit var notesRepository: NotesRepository

    @Inject lateinit var momentRepository: MomentRepository

    @Inject lateinit var sensorRepository: SensorRepository

    @Inject lateinit var simulator: SimulatedSensorSource

    @Inject lateinit var workManager: WorkManager

    @Inject lateinit var mockSettings: MockSettings

    @Inject lateinit var database: ThelpyDatabase

    @Inject lateinit var clock: Clock

    // Where the raw watch store keeps its files (`RawWatchFileStore`): one indexed file, one orphan without a row.
    private val rawWatchDir: File =
        File(ApplicationProvider.getApplicationContext<Context>().filesDir, "arousal-raw")
    private val rawWatchFile: File = File(rawWatchDir, "file-1.csv.gz")
    private val orphanRawFile: File = File(rawWatchDir, "orphan.csv.gz")

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun deleteAllFromTheProfileEmptiesEveryTableAndTheDataStore() {
        linkPersona()
        fillEveryTable()
        val filled = tableCounts()
        assertTrue("tables left empty by the setup: $filled", filled.values.all { it > 0 })

        launch().use {
            await(heading("Dziś"))
            click(hasContentDescription("Profil i prywatność") and hasClickAction())
            await(heading("Profil i prywatność"))
            click(hasText("Usuń wszystkie moje dane") and hasClickAction())

            await(heading("Usuń wszystkie dane"))
            await(hasText("Tego nie da się cofnąć", substring = true))
            click(hasText("Usuń dane") and hasClickAction())

            await(hasText("Zaczynamy") and hasClickAction())
        }

        assertEquals(emptyMap<String, Int>(), tableCounts().filterValues { it > 0 })
        assertFalse("raw watch file left on disk", rawWatchFile.exists())
        assertFalse("orphan raw watch file left on disk", orphanRawFile.exists())
        assertEquals(emptyList<String>(), rawWatchDir.list().orEmpty().toList())
        runBlocking {
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
            assertNull(sessionStore.session.first())
            assertEquals(AppSettings(), settingsRepository.settings.first())
        }
    }

    @Test
    fun serverFailureErasesNothingUntilTheLocalOnlyWipe() {
        linkPersona()
        val today = clock.today()
        runBlocking { ratingRepository.save(Rating(today, face = 4, feelings = setOf(Feelings.CALM))) }
        mockSettings.setForcedError(ForcedError.HTTP_500)

        launch().use {
            await(heading("Dziś"))
            click(hasContentDescription("Profil i prywatność") and hasClickAction())
            click(hasText("Usuń wszystkie moje dane") and hasClickAction())
            click(hasText("Usuń dane") and hasClickAction())

            await(hasText("nic nie zostało usunięte", substring = true))
            runBlocking {
                assertTrue(sessionRepository.state.first() is SessionState.Linked)
                assertNotNull(ratingRepository.observeRating(today).first())
            }
            await(hasText("Spróbuj ponownie") and hasClickAction())
            click(hasText("Usuń tylko z telefonu") and hasClickAction())

            await(hasText("Zaczynamy") and hasClickAction())
        }
        runBlocking {
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
            assertNull(ratingRepository.observeRating(today).first())
        }
    }

    @Test
    fun profileLeadsToMomentSettingsAndToWhatIsSent() {
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            click(hasContentDescription("Profil i prywatność") and hasClickAction())
            await(hasText("Połączono z: Marta Wiśniewska"))
            await(hasText("Ustawia terapeuta", substring = true))

            click(hasText("Ustawienia momentów") and hasClickAction())
            await(heading("Ustawienia momentów"))
            composeRule.onNode(hasContentDescription("Wróć") and hasClickAction()).performClick()

            await(heading("Profil i prywatność"))
            click(hasText("Co jest wysyłane") and hasClickAction())
            await(heading("Co jest wysyłane"))
            await(hasText("Zostaje na telefonie"))
            await(hasText("Z tego telefonu nic jeszcze nie zostało wysłane."))
        }
    }

    @Test
    fun profileReopensWatchPairingWithoutRerunningTheOnboarding() {
        // D-083: after "Pomiń na razie" on P06 the profile is the way back to pairing.
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            click(hasContentDescription("Profil i prywatność") and hasClickAction())
            click(hasText("Połącz zegarek", substring = true) and hasClickAction())
            await(heading("Połącz zegarek"))
            await(hasText("Jak połączyć"))
            composeRule.onAllNodes(hasText("Pomiń na razie")).assertCountEquals(0)

            composeRule.onNode(hasContentDescription("Wróć") and hasClickAction()).performClick()
            await(heading("Profil i prywatność"))
            assertTrue(runBlocking { settingsRepository.settings.first().onboardingCompleted })
        }
    }

    private fun linkPersona() {
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            configRepository.refresh().getOrThrow()
        }
    }

    /** Private data in every table, the way the app writes it. */
    private fun fillEveryTable() =
        runBlocking {
            val today = clock.today()
            taskRepository.refresh().getOrThrow()
            taskRepository.complete(
                taskRepository.tasks
                    .first()
                    .first()
                    .id,
                today,
            )
            ratingRepository.save(Rating(today, face = 4, feelings = setOf(Feelings.CALM)))
            notesRepository.saveSection(key = "week", title = "Co się wydarzyło w tym tygodniu", text = "Spacer.")
            val moment = momentRepository.record(MomentSource.MANUAL, clock.instant().minusSeconds(MOMENT_AGE_S))
            momentRepository.describe(moment.id, "Rozmowa.", setOf(Feelings.UNEASE), takeToSession = true)
            notesRepository.addItem(momentId = moment.id, feeling = null, label = "Moment oznaczony ręcznie")
            // Baseline, raw samples, windows and batch receipts from the simulated watch (sensor consent on).
            prepareSimulatedDetection(sensorRepository, settingsRepository, configRepository, clock)
            simulator.play(SensorScenario.CALM_DAY, SimulationPace.ACCELERATED)
            workManager.awaitDetectionIdle()
            // Arousal field test rows, written straight to the DAOs so the tables are filled whatever the flag: a survey
            // row, a battery reading, and a raw watch file on disk with its index row plus one orphan without a row.
            database.surveyResponseDao().insertIfAbsent(
                SurveyResponseEntity(
                    id = "random-$today-0",
                    trigger = SurveyTrigger.RANDOM,
                    momentId = null,
                    scheduledAt = clock.instant(),
                    promptedAt = clock.instant(),
                    answeredAt = null,
                    updatedAt = null,
                    arousal = null,
                    valence = null,
                ),
            )
            database.phoneBatterySampleDao().insert(
                PhoneBatterySampleEntity(ts = clock.instant(), level = 80, charging = false),
            )
            rawWatchDir.mkdirs()
            rawWatchFile.writeText("raw")
            orphanRawFile.writeText("raw")
            database.rawWatchFileDao().insert(
                RawWatchFileEntity(
                    fileId = "file-1",
                    windowStart = clock.instant(),
                    receivedAt = clock.instant(),
                    sourceNode = "node-1",
                    bytes = rawWatchFile.length(),
                    path = rawWatchFile.absolutePath,
                ),
            )
            database.modelVerdictDao().insertAll(
                listOf(
                    ModelVerdictEntity(
                        t = clock.instant(),
                        probability = 0.5,
                        fired = true,
                        worn = true,
                        onWrist = true,
                        imputed = 0,
                        motion = 0.01,
                        modelId = "app_field",
                        modelVersion = "test",
                        computeMs = 10,
                        receivedAt = clock.instant(),
                        hrBpm = null,
                    ),
                ),
            )
        }

    /** Row count of every app table (Room's own bookkeeping tables excluded). */
    private fun tableCounts(): Map<String, Int> {
        val db = database.openHelper.readableDatabase
        val tables =
            db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
        return tables
            .filterNot { it in ROOM_TABLES || it.startsWith("sqlite_") }
            .associateWith { table ->
                db.query("SELECT COUNT(*) FROM `$table`").use {
                    it.moveToFirst()
                    it.getInt(0)
                }
            }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            Intent(ApplicationProvider.getApplicationContext<Context>(), MainActivity::class.java),
        )

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        val node = composeRule.onNode(matcher)
        val scrollable = composeRule.onAllNodes(matcher and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes()
        if (scrollable.isNotEmpty()) node.performScrollTo()
        node.performClick()
    }

    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val MOMENT_AGE_S = 3_600L
        val ROOM_TABLES = setOf("android_metadata", "room_master_table")
    }
}
