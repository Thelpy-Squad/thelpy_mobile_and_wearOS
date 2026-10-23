package pl.thelpy.wear.batch

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.wear.WearConfig
import pl.thelpy.wear.sensing.SensorReading
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Packs readings into 60 s [SensorBatch]es (M9 brief §4). Windows follow the injected [Clock]'s wall time, aligned to
 * whole minutes (`[08:00:00, 08:01:00)`): a reading is put in the window open when it arrives, and the first call
 * after the window's end ([add] or the safety loop's [closeIfDue]) closes it. A window without samples produces no
 * batch. A batch's `sentAt` is the end of its window; `deviceId` is the watch's stable random id ([DeviceIdStore]).
 */
@Singleton
internal class BatchBuilder
    @Inject
    constructor(
        private val clock: Clock,
        private val deviceIds: DeviceIdStore,
        private val ids: UuidGenerator,
    ) {
        private val mutex = Mutex()
        private val buffer = SampleBuffer()
        private var windowStart: Instant? = null

        /** Adds [reading] to the open window; returns the batch of the previous window when this closed it. */
        suspend fun add(reading: SensorReading): SensorBatch? =
            mutex.withLock {
                val closed = closeDueLocked()
                buffer.add(reading)
                closed
            }

        /** Closes the open window if its 60 s are over (so a tracker that went quiet still yields its last batch). */
        suspend fun closeIfDue(): SensorBatch? = mutex.withLock { closeDueLocked() }

        /**
         * Closes the open window now, shorter than 60 s (collection stopped); `sentAt` is now. The builder is then like
         * a new one: the next reading opens a window on the clock as it is then (no stale window survives a stop, even
         * if the clock was set back meanwhile). A restart within the same minute yields a second, short batch for the
         * rest of that minute, with only the new samples (the phone orders samples by their own timestamps).
         */
        suspend fun closeNow(): SensorBatch? =
            mutex.withLock {
                val batch = if (buffer.isEmpty) null else batchOf(sentAt = clock.instant())
                windowStart = null
                batch
            }

        /** "Usuń dane z zegarka" (W-012): drops the open window's samples; the next reading opens a new window. */
        @Suppress("RedundantSuspendModifier") // False positive: waits for the mutex.
        suspend fun discard() {
            mutex.withLock {
                buffer.clear()
                windowStart = null
            }
        }

        private suspend fun closeDueLocked(): SensorBatch? {
            val current = clock.instant().truncatedTo(ChronoUnit.MINUTES)
            val start = windowStart
            if (start != null && !current.isAfter(start)) return null
            windowStart = current
            return start?.takeUnless { buffer.isEmpty }?.let { batchOf(sentAt = it.plus(WearConfig.batchWindow)) }
        }

        private suspend fun batchOf(sentAt: Instant): SensorBatch {
            val samples = buffer.drain()
            return SensorBatch(
                batchId = ids.next(),
                deviceId = deviceIds.deviceId(),
                sentAt = sentAt,
                ibi = samples.ibi,
                eda = samples.eda,
                motion = samples.motion,
            )
        }
    }
