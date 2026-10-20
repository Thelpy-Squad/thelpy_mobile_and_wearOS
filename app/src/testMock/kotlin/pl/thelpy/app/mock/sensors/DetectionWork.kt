package pl.thelpy.app.mock.sensors

import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import pl.thelpy.core.data.work.WorkNames
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Waits (in real time) until every `DetectionWorker` enqueued after the stored batches has finished. The test
 * WorkManager runs them on its synchronous executor, but a `CoroutineWorker` completes asynchronously.
 */
internal suspend fun WorkManager.awaitDetectionIdle(timeout: Duration = 2.minutes) {
    withContext(Dispatchers.Default) {
        withTimeout(timeout) {
            while (getWorkInfosForUniqueWork(WorkNames.DETECTION).get().any { !it.state.isFinished }) {
                delay(POLL)
            }
        }
    }
}

private val POLL = 20.milliseconds
