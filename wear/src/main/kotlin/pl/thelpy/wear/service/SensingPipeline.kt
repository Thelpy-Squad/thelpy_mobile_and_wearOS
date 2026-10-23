package pl.thelpy.wear.service

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.link.SendIntervalSource
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.sensing.SampleCounter
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.sensing.kind
import javax.inject.Inject

/**
 * What the sensing service runs (W-009, wiring contract of W-006/W-007): tracker readings → [BatchBuilder.add]; a
 * closed 60 s batch → [BatchOutbox.store], then [PhoneLink.requestFlush] (the bundled 5-minute send). The flush runs
 * in the link's own worker, so collecting never waits for it (a backlog flush may take minutes). A safety loop (a
 * coroutine delay of the send interval, no exact alarms) closes a window whose tracker went quiet and asks the link
 * again. When the collection stops, the open window is closed early and stored, so no reading is lost. A window
 * closed before "Usuń dane z zegarka" is never stored after it ([BatchOutbox.store]). Every reading is counted per
 * tracker for the debug status ([SampleCounter]; a no-op in release builds).
 */
internal class SensingPipeline
    @Inject
    constructor(
        private val trackers: SensorTrackers,
        private val builder: BatchBuilder,
        private val outbox: BatchOutbox,
        private val link: PhoneLink,
        private val interval: SendIntervalSource,
        private val counter: SampleCounter,
    ) {
        /** Runs until cancelled (or until the trackers' flow ends). */
        suspend fun run() {
            try {
                coroutineScope {
                    val safety = launch { safetyLoop() }
                    trackers.readings().collect { reading ->
                        counter.count(reading.kind)
                        if (outbox.store { builder.add(reading) }) link.requestFlush()
                    }
                    safety.cancel()
                }
            } finally {
                withContext(NonCancellable) { outbox.store { builder.closeNow() } }
            }
        }

        private suspend fun safetyLoop() {
            while (true) {
                delay(interval.sendInterval().toMillis())
                outbox.store { builder.closeIfDue() }
                link.requestFlush()
            }
        }
    }
