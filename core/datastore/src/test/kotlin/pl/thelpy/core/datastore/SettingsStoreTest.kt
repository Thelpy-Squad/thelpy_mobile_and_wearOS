package pl.thelpy.core.datastore

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.testing.fakes.FakeCryptoProvider
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

class SettingsStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val crypto = FakeCryptoProvider()
    private val file: File by lazy { File(tmp.root, "settings.json.enc") }

    private val changed =
        AppSettings(
            ratingReminderEnabled = false,
            ratingReminderTime = LocalTime.of(21, 30),
            momentPromptLimit = 0,
            quietHoursStart = LocalTime.of(23, 0),
            quietHoursEnd = LocalTime.of(6, 45),
            onlyRecordMode = true,
            consents = Consents(notifications = true, sensorData = true, momentCounters = true),
            appLockEnabled = false,
            onboardingCompleted = true,
            learningStartDate = LocalDate.of(2026, 3, 2),
            sessionDaySheetShownFor = "9c4a1b2d-3e5f-4a6b-8c7d-e9f0a1b2c3d4",
        )

    private fun TestScope.openStore(scope: CoroutineScope = backgroundScope): SettingsStore =
        DataStoreSettingsStore(createSettingsDataStore(crypto, scope) { file })

    @Test
    fun defaultsMatchSpec() =
        runTest {
            val settings = openStore().settings.first()

            assertEquals(AppSettings(), settings)
            assertEquals(LocalTime.of(20, 0), settings.ratingReminderTime)
            assertEquals(true, settings.ratingReminderEnabled)
            assertEquals(true, settings.appLockEnabled)
            assertEquals(Consents(false, false, false), settings.consents)
            assertNull(settings.momentPromptLimit)
            assertNull(settings.learningStartDate)
        }

    @Test
    fun everyFieldRoundTripsThroughTheEncryptedFile() =
        runTest {
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            openStore(scope).update { changed }
            scope.cancel()
            advanceUntilIdle()

            assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("onboardingCompleted"))
            assertEquals(changed, openStore().settings.first())
        }

    @Test
    fun updateTransformsTheCurrentValue() =
        runTest {
            val store = openStore()
            store.update { it.copy(onboardingCompleted = true) }
            store.update { it.copy(consents = it.consents.copy(sensorData = true)) }

            val settings = store.settings.first()
            assertEquals(true, settings.onboardingCompleted)
            assertEquals(Consents(sensorData = true), settings.consents)
        }

    @Test
    fun clearRestoresDefaults() =
        runTest {
            val store = openStore()
            store.update { changed }
            store.clear()
            assertEquals(AppSettings(), store.settings.first())
        }

    @Test
    fun undecryptableFileFallsBackToDefaults() =
        runTest {
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            openStore(scope).update { changed }
            scope.cancel()
            advanceUntilIdle()
            crypto.failDecrypt = true

            assertEquals(AppSettings(), openStore().settings.first())
        }

    @Test
    fun outOfRangeStoredValuesAreClamped() =
        runTest {
            val dataStore = createSettingsDataStore(crypto, backgroundScope) { file }
            dataStore.updateData {
                SettingsDocument(
                    momentPromptLimit = 9,
                    ratingReminderMinuteOfDay = 5_000,
                    quietHoursEndMinuteOfDay = -3,
                )
            }

            val settings = DataStoreSettingsStore(dataStore).settings.first()
            assertEquals(5, settings.momentPromptLimit)
            assertEquals(LocalTime.of(23, 59), settings.ratingReminderTime)
            assertEquals(LocalTime.MIDNIGHT, settings.quietHoursEnd)
        }

    @Test(expected = IllegalArgumentException::class)
    fun promptLimitAboveFiveIsRejected() {
        AppSettings(momentPromptLimit = 6)
    }
}
