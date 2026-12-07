package pl.thelpy.app.debug.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** The model switches on disk: defaults, a value that survives a restart, partial files and a failing read. */
@RunWith(AndroidJUnit4::class)
class DataStoreModelSettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File
        get() = File(folder.root, "model.preferences_pb")

    /** A DataStore over [file] in its own scope: cancelling [job] ends it, as an app restart does. */
    private fun dataStore(job: Job): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job),
            produceFile = { file },
        )

    @Test
    fun defaultsWhenNothingIsStored() =
        runTest {
            val job = Job()
            val switches = DataStoreModelSettingsStore(dataStore(job)).switches.first()

            assertEquals(ModelSwitches(), switches)
            assertFalse(switches.dailyLimit)
            assertFalse(switches.surveyGap)
            assertFalse(switches.personal)
            job.cancelAndJoin()
        }

    @Test
    fun noPersonalFitIsStoredByDefault() =
        runTest {
            val job = Job()

            assertNull(DataStoreModelSettingsStore(dataStore(job)).personalFit.first())
            job.cancelAndJoin()
        }

    @Test
    fun anUpdateIsReadBackAndSurvivesARestart() =
        runTest {
            val changed =
                ModelSwitches(
                    notifications = true,
                    mute = false,
                    persistence = false,
                    cooldown = false,
                    dailyLimit = true,
                    surveyGap = true,
                    personal = true,
                )
            val first = Job()
            val store = DataStoreModelSettingsStore(dataStore(first))
            store.update { changed }
            assertEquals(changed, store.switches.first())
            first.cancelAndJoin()

            val restarted = Job()
            assertEquals(changed, DataStoreModelSettingsStore(dataStore(restarted)).switches.first())
            restarted.cancelAndJoin()
        }

    @Test
    fun aMissingKeyReadsAsItsDefault() =
        runTest {
            val job = Job()
            val raw = dataStore(job)
            raw.edit { it[booleanPreferencesKey("mute")] = false }

            assertEquals(ModelSwitches(mute = false), DataStoreModelSettingsStore(raw).switches.first())
            job.cancelAndJoin()
        }

    @Test
    fun aFileWithOnlyTheFourOldKeysReadsTheNewSwitchesOff() =
        runTest {
            val job = Job()
            val raw = dataStore(job)
            raw.edit {
                it[booleanPreferencesKey("notifications")] = true
                it[booleanPreferencesKey("mute")] = true
                it[booleanPreferencesKey("persistence")] = true
                it[booleanPreferencesKey("cooldown")] = true
            }

            assertEquals(
                ModelSwitches(
                    notifications = true,
                    mute = true,
                    persistence = true,
                    cooldown = true,
                    dailyLimit = false,
                    surveyGap = false,
                ),
                DataStoreModelSettingsStore(raw).switches.first(),
            )
            job.cancelAndJoin()
        }

    @Test
    fun aStoredPersonalFitSurvivesARestartAndIsClearedByNull() =
        runTest {
            val fit = StoredPersonalFit(offset = -0.25, fitTimeMs = FIT_TIME_MS, used = 18)
            val first = Job()
            DataStoreModelSettingsStore(dataStore(first)).savePersonalFit(fit)
            first.cancelAndJoin()

            val restarted = Job()
            val store = DataStoreModelSettingsStore(dataStore(restarted))
            assertEquals(fit, store.personalFit.first())

            store.savePersonalFit(null)
            assertNull(store.personalFit.first())
            restarted.cancelAndJoin()
        }

    @Test
    fun aPartialPersonalFitReadsAsNone() =
        runTest {
            val job = Job()
            val raw = dataStore(job)
            raw.edit {
                it[doublePreferencesKey("personal_offset")] = 0.5
                it[longPreferencesKey("personal_fit_time")] = FIT_TIME_MS
            }

            assertNull(DataStoreModelSettingsStore(raw).personalFit.first())
            job.cancelAndJoin()
        }

    @Test
    fun aFailedReadEmitsTheDefaults() =
        runTest {
            assertEquals(ModelSwitches(), DataStoreModelSettingsStore(FailingDataStore).switches.first())
            assertNull(DataStoreModelSettingsStore(FailingDataStore).personalFit.first())
        }

    @Test
    fun theContextStoreStartsWithTheDefaults() =
        runTest {
            val context: Context = ApplicationProvider.getApplicationContext()

            assertEquals(ModelSwitches(), DataStoreModelSettingsStore(context).switches.first())
        }

    private companion object {
        const val FIT_TIME_MS = 1_795_000_000_000L
    }

    /** Every read and write fails with an I/O error, as on a full or unreadable disk. */
    private object FailingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("disk unreadable") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("disk unreadable")
    }
}
