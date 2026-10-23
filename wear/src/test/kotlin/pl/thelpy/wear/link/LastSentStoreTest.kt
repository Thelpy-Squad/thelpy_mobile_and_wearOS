package pl.thelpy.wear.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.wear.ui.InMemoryPreferences
import java.io.File
import java.time.Instant

/** W-012 (fix of W-011): "Ostatnia wysyłka" is kept in the settings file, so it survives a process restart. */
class LastSentStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File get() = File(folder.root, "wear_settings.preferences_pb")

    @Test
    fun theLastSendSurvivesARestart() =
        runBlocking {
            val sentAt = Instant.parse("2026-10-23T12:05:00Z")
            assertNull(withStore { LastSentStore(it).lastSentAt.first() })

            withStore { LastSentStore(it).record(sentAt) }

            assertEquals(sentAt, withStore { LastSentStore(it).lastSentAt.first() })
        }

    /** In memory: DataStore cannot replace an existing file on Windows JVMs, so one file takes one write only. */
    @Test
    fun clearingForgetsTheLastSend() =
        runBlocking {
            val store = LastSentStore(InMemoryPreferences())
            store.record(Instant.parse("2026-10-23T12:05:00Z"))

            store.clear()

            assertNull(store.lastSentAt.first())
        }

    /** One "process": a DataStore over [file] that is closed afterwards. */
    private suspend fun <T> withStore(block: suspend (DataStore<Preferences>) -> T): T {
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
