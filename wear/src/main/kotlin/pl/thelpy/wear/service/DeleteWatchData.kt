package pl.thelpy.wear.service

import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.batch.DeviceIdStore
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.raw.RawRecorder
import javax.inject.Inject

/** "Usuń dane z zegarka" (W-011, W-012): deletes everything the watch holds about the user. */
internal fun interface DeleteWatchData {
    suspend operator fun invoke()
}

/**
 * Deletes, in this order: the open 60 s window ([BatchBuilder.discard]) and the open raw minute of the arousal test
 * ([RawRecorder.discard]); the random `deviceId` ([DeviceIdStore.forget]), so later batches cannot be linked to the
 * deleted ones; and the outbox with its pending batches, raw files, queued moment marks and dropped counters, and the
 * last send time ([PhoneLink.reset]; a running flush stops before its next message). The outbox delete starts a new
 * generation, so a window that was being closed while this ran (it may carry the old `deviceId`) is dropped instead of
 * stored after the delete ([pl.thelpy.wear.outbox.BatchOutbox.store]). The "Zbieraj dane" toggle and the debug send
 * interval are settings, not data, and stay; a running collection continues with an empty window. Last, every
 * [WatchDataEraser] (debug: the on-watch model's verdicts, buffer and baseline; release binds none).
 */
internal class DefaultDeleteWatchData
    @Inject
    constructor(
        private val builder: BatchBuilder,
        private val rawRecorder: RawRecorder,
        private val link: PhoneLink,
        private val deviceIds: DeviceIdStore,
        private val erasers: Set<@JvmSuppressWildcards WatchDataEraser> = emptySet(),
    ) : DeleteWatchData {
        override suspend fun invoke() {
            builder.discard()
            rawRecorder.discard()
            deviceIds.forget()
            link.reset()
            erasers.forEach { it.erase() }
        }
    }
