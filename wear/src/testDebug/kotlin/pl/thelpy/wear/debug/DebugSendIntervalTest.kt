package pl.thelpy.wear.debug

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import pl.thelpy.wear.link.FlushResult
import pl.thelpy.wear.link.WatchHarness
import pl.thelpy.wear.outbox.OutboxTestRule
import java.io.File
import java.time.Duration

/** W-007 / brief §1: debug builds can override the 5-minute send interval with 1, 5 or 15 minutes. */
@RunWith(AndroidJUnit4::class)
internal class DebugSendIntervalTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val db = OutboxTestRule()

    private val job = SupervisorJob()
    private val settings: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job),
            produceFile = { File(folder.root, "wear_settings.preferences_pb") },
        )
    }
    private val interval by lazy { DebugSendInterval(settings) }

    @After
    fun closeStore() =
        runBlocking {
            job.cancelAndJoin()
        }

    @Test
    fun withoutAnOverrideTheIntervalIsFiveMinutes() =
        runBlocking {
            assertEquals(Duration.ofMinutes(5), interval.sendInterval())
        }

    @Test
    fun theOverrideTakesEachChoiceAndCanBeCleared() =
        runBlocking {
            for (minutes in listOf(1L, 15L, 5L)) {
                interval.setOverrideMinutes(minutes)
                assertEquals(Duration.ofMinutes(minutes), interval.sendInterval())
            }
            interval.setOverrideMinutes(null)
            assertEquals(Duration.ofMinutes(5), interval.sendInterval())
        }

    @Test
    fun onlyTheChoicesAreAccepted() =
        runBlocking {
            val failure = runCatching { interval.setOverrideMinutes(2) }
            assertEquals(IllegalArgumentException::class.java, failure.exceptionOrNull()?.javaClass)

            settings.edit { it[longPreferencesKey("debug_send_interval_minutes")] = 2 }
            assertEquals(Duration.ofMinutes(5), interval.sendInterval())
        }

    @Test
    fun aOneMinuteOverrideSendsEachBatchAfterOneMinute() =
        runBlocking {
            interval.setOverrideMinutes(1)
            val watch = WatchHarness(db.clock, db.outbox, db.rawOutbox, this, interval)
            val start = db.clock.instant()

            watch.collectUntil(start.plus(Duration.ofMinutes(1)))

            assertEquals(listOf(FlushResult.Sent(marks = 0, batches = 1)), watch.results)
            assertEquals(listOf(start.plus(Duration.ofMinutes(1))), watch.sender.batches().map { it.sentAt })
        }
}
