package pl.thelpy.core.data.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository

@RunWith(RobolectricTestRunner::class)
class WorkSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var workManager: WorkManager
    private lateinit var scheduler: WorkManagerScheduler

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        scheduler = WorkManagerScheduler(workManager, FakeArousalTestRepository(enabled = false))
    }

    private fun unique(name: String): List<WorkInfo> = workManager.getWorkInfosForUniqueWork(name).get()

    @Test
    fun arousalTest_batteryLogEvery15MinutesOnlyWhenOn() {
        scheduler.scheduleOnAppStart()
        assertTrue(unique(WorkNames.BATTERY_LOG_PERIODIC).isEmpty())

        WorkManagerScheduler(workManager, FakeArousalTestRepository(enabled = true)).scheduleOnAppStart()
        val battery = unique(WorkNames.BATTERY_LOG_PERIODIC).single()
        assertEquals(15 * 60 * 1000L, battery.periodicityInfo?.repeatIntervalMillis)
        assertTrue(battery.tags.contains(WorkNames.TAG))
    }

    @Test
    fun appStartSchedulesPeriodicAndImmediateWork() {
        scheduler.scheduleOnAppStart()
        scheduler.scheduleOnAppStart()

        val periodic = unique(WorkNames.CONFIG_REFRESH_PERIODIC).single()
        assertEquals(NetworkType.CONNECTED, periodic.constraints.requiredNetworkType)
        assertEquals(6 * 60 * 60 * 1000L, periodic.periodicityInfo?.repeatIntervalMillis)
        val retention = unique(WorkNames.RETENTION_PERIODIC).single()
        assertEquals(24 * 60 * 60 * 1000L, retention.periodicityInfo?.repeatIntervalMillis)
        val baseline = unique(WorkNames.BASELINE_PERIODIC).single()
        assertEquals(24 * 60 * 60 * 1000L, baseline.periodicityInfo?.repeatIntervalMillis)
        assertEquals(NetworkType.NOT_REQUIRED, baseline.constraints.requiredNetworkType)
        assertTrue(baseline.constraints.requiresDeviceIdle())
        assertTrue(unique(WorkNames.CONFIG_REFRESH_NOW).any { it.state == WorkInfo.State.ENQUEUED })
        assertTrue(unique(WorkNames.SYNC).isNotEmpty())
    }

    @Test
    fun syncNeedsANetwork() {
        scheduler.requestSync()

        val sync = unique(WorkNames.SYNC).single()
        assertEquals(WorkInfo.State.ENQUEUED, sync.state)
        assertEquals(NetworkType.CONNECTED, sync.constraints.requiredNetworkType)
        assertTrue(WorkNames.TAG in sync.tags)
    }

    @Test
    fun cancelAllCancelsEveryJob() {
        scheduler.scheduleOnAppStart()

        scheduler.cancelAll()

        val all = workManager.getWorkInfosByTag(WorkNames.TAG).get()
        assertTrue(all.isNotEmpty())
        assertTrue(all.all { it.state == WorkInfo.State.CANCELLED })
    }
}
