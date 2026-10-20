package pl.thelpy.app

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.core.data.work.WorkNames
import pl.thelpy.core.data.work.WorkScheduler
import java.util.UUID
import javax.inject.Inject

/** Hilt workers are created by the injected worker factory (the test WorkManager from `:core:testing`). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class WorkWiringTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var workScheduler: WorkScheduler

    @Inject
    lateinit var workManager: WorkManager

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun syncWorkerRunsThroughTheHiltWorkerFactory() {
        workScheduler.requestSync()
        val sync = workManager.getWorkInfosForUniqueWork(WorkNames.SYNC).get().single()

        val context = ApplicationProvider.getApplicationContext<Context>()
        checkNotNull(WorkManagerTestInitHelper.getTestDriver(context)).setAllConstraintsMet(sync.id)

        // A worker the factory could not create would be FAILED at once. The CoroutineWorker finishes asynchronously;
        // not linked, it has nothing to upload and succeeds.
        assertEquals(WorkInfo.State.SUCCEEDED, awaitFinished(sync.id))
    }

    private fun awaitFinished(id: UUID): WorkInfo.State? {
        repeat(POLL_ATTEMPTS) {
            shadowOf(Looper.getMainLooper()).idle()
            val state = workManager.getWorkInfoById(id).get()?.state
            if (state?.isFinished == true) return state
            Thread.sleep(POLL_INTERVAL_MS)
        }
        return workManager.getWorkInfoById(id).get()?.state
    }

    private companion object {
        const val POLL_ATTEMPTS = 100
        const val POLL_INTERVAL_MS = 50L
    }
}
