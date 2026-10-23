package pl.thelpy.wear.service

import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.batch.DeviceIdStore
import pl.thelpy.wear.link.PhoneLink
import javax.inject.Inject

/** "Usuń dane z zegarka" (W-011, W-012): deletes everything the watch holds about the user. */
internal fun interface DeleteWatchData {
    suspend operator fun invoke()
}

/**
 * Deletes, in this order: the open 60 s window ([BatchBuilder.discard]); the outbox with its pending batches, queued
 * moment marks and dropped counters, and the last send time ([PhoneLink.reset], after a running flush ends); and the
 * random `deviceId` ([DeviceIdStore.forget]), so later batches cannot be linked to the deleted ones. The "Zbieraj
 * dane" toggle and the debug send interval are settings, not data, and stay; a running collection continues with
 * an empty window.
 */
internal class DefaultDeleteWatchData
    @Inject
    constructor(
        private val builder: BatchBuilder,
        private val link: PhoneLink,
        private val deviceIds: DeviceIdStore,
    ) : DeleteWatchData {
        override suspend fun invoke() {
            builder.discard()
            link.reset()
            deviceIds.forget()
        }
    }
