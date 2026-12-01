package pl.thelpy.wear.service

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.ArousalTestEnabled
import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.link.SendIntervalSource
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.raw.RawRecorder
import pl.thelpy.wear.sensing.ImuReading
import pl.thelpy.wear.sensing.PpgRawReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.sensing.SampleCounter
import pl.thelpy.wear.sensing.ScalarReading
import pl.thelpy.wear.sensing.SensorReading
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.sensing.kind
import java.io.IOException
import javax.inject.Inject

/**
 * What the sensing service runs (W-009, wiring contract of W-006/W-007): tracker readings → [BatchBuilder.add]; a
 * closed 60 s batch → [BatchOutbox.store], then [PhoneLink.requestFlush] (the bundled 5-minute send). The flush runs
 * in the link's own worker, so collecting never waits for it (a backlog flush may take minutes). A safety loop (a
 * coroutine delay of the send interval, no exact alarms) closes a window whose tracker went quiet and asks the link
 * again. When the collection stops, the open window is closed early and stored, so no reading is lost. A window
 * closed before "Usuń dane z zegarka" is never stored after it ([BatchOutbox.store]). Every reading is counted per
 * tracker for the debug status ([SampleCounter]; a no-op in release builds).
 *
 * Arousal test ([ArousalTestEnabled] only): every reading also goes to the [RawRecorder], and the same minute closes
 * and stops happen there. A recorder failure (disk full) drops that minute and never stops this pipeline. The arousal
 * test's readings are not batch samples: they skip the builder and the link (the batch would ignore them anyway).
 * Each reading then goes to every [RawReadingListener] (debug: the on-watch model, which only enqueues it); release
 * binds none. A listener that throws loses that reading and never stops the collection.
 */
@Suppress("LongParameterList") // The collection's collaborators, injected; one class per wiring concern.
internal class SensingPipeline
    @Inject
    constructor(
        private val trackers: SensorTrackers,
        private val builder: BatchBuilder,
        private val outbox: BatchOutbox,
        private val link: PhoneLink,
        private val interval: SendIntervalSource,
        private val counter: SampleCounter,
        private val rawRecorder: RawRecorder,
        @param:ArousalTestEnabled private val rawEnabled: Boolean,
        private val rawListeners: Set<@JvmSuppressWildcards RawReadingListener> = emptySet(),
    ) {
        /** Runs until cancelled (or until the trackers' flow ends). */
        suspend fun run() {
            try {
                coroutineScope {
                    val safety = launch { safetyLoop() }
                    trackers.readings().collect { reading ->
                        counter.count(reading.kind)
                        if (!reading.isArousalOnly() && outbox.store { builder.add(reading) }) link.requestFlush()
                        if (rawEnabled) {
                            recordRaw { rawRecorder.add(reading) }
                            rawListeners.forEach { notifyListener(it, reading) }
                        }
                    }
                    safety.cancel()
                }
            } finally {
                withContext(NonCancellable) {
                    outbox.store { builder.closeNow() }
                    if (rawEnabled) recordRaw { rawRecorder.closeNow() }
                }
            }
        }

        private suspend fun safetyLoop() {
            while (true) {
                delay(interval.sendInterval().toMillis())
                outbox.store { builder.closeIfDue() }
                if (rawEnabled) recordRaw { rawRecorder.closeIfDue() }
                link.requestFlush()
            }
        }

        /** A failing listener (a debug hook) loses this reading; collection never stops for it. */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private fun notifyListener(
            listener: RawReadingListener,
            reading: SensorReading,
        ) {
            try {
                listener.onReading(reading)
            } catch (_: Exception) {
                // Fail safe: the batches and the raw files do not depend on the listeners.
            }
        }

        /** The recorder dropped the minute it failed on; sensing goes on. */
        @Suppress("SwallowedException")
        private suspend fun recordRaw(write: suspend () -> Unit) {
            try {
                write()
            } catch (_: IOException) {
                // Disk full or unwritable: the recorder removed that minute's file already.
            }
        }
    }

/** The arousal test's readings, which the batch builder ignores (see SampleBuffer). */
private fun SensorReading.isArousalOnly(): Boolean =
    this is ImuReading || this is ScalarReading || this is PpgRawReading || this is PpgReading
