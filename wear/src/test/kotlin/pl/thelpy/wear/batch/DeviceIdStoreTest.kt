package pl.thelpy.wear.batch

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

/** W-006 / brief §4: `deviceId` is a random UUID created once and kept in the settings DataStore. */
class DeviceIdStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theFirstIdIsKeptAcrossCallsAndRestarts() =
        runBlocking {
            val file = File(folder.root, "wear_settings.preferences_pb")
            val ids = SequentialIds()

            val first =
                withStore(file) { store ->
                    DataStoreDeviceIdStore(store, ids).let {
                        it.deviceId() to
                            it.deviceId()
                    }
                }
            val afterRestart = withStore(file) { store -> DataStoreDeviceIdStore(store, ids).deviceId() }

            assertEquals(UUID(0, 1).toString(), first.first)
            assertEquals(first.first, first.second)
            assertEquals(first.first, afterRestart)
            assertEquals(1, ids.issued)
        }

    private suspend fun <T> withStore(
        file: File,
        block: suspend (DataStore<Preferences>) -> T,
    ): T {
        val job = SupervisorJob()
        try {
            return block(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job), produceFile = { file }),
            )
        } finally {
            job.cancelAndJoin()
        }
    }
}
