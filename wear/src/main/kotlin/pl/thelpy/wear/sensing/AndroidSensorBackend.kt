package pl.thelpy.wear.sensing

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/**
 * [TrackerBackend] over Android's SensorManager (arousal test, debug builds only): the accelerometer, gyroscope,
 * gravity, pressure, light, step counter, the platform's heart rate and the Samsung vendor "HR Raw" sensor. The table
 * in [SPECS] gives each its sampling period and report latency. Events come on a dedicated [HandlerThread], are mapped
 * one by one ([mapAndroidSample]) and go out in batches per kind ([ReadingBatcher]: up to 64 readings or 1 s of them).
 *
 * The watch has no wake-up IMU sensors and gravity is a virtual sensor, so with the screen off the samples are lost
 * unless the CPU stays awake: a partial wake lock (timeout 15 min, renewed at every start and at most once a minute
 * while samples arrive). The lock needs `WAKE_LOCK`, declared in the debug manifest only. Logs nothing.
 *
 * The release build never binds this class (see the samsung flavor's `SensorsModule`).
 */
internal class AndroidSensorBackend
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val clock: Clock,
    ) : TrackerBackend {
        private val sensorManager: SensorManager = context.getSystemService(SensorManager::class.java)
        private val powerManager: PowerManager = context.getSystemService(PowerManager::class.java)
        private var thread: HandlerThread? = null
        private var handler: Handler? = null
        private val listeners = mutableMapOf<TrackerKind, KindListener>()

        /** Guards every listener's batch and `closed` flag: the listener thread and the caller's thread meet there. */
        private val batchGuard = Any()

        /** Guards [wakeLock] and [lastAcquire]: the listener thread renews the lock too. */
        private val wakeLockGuard = Any()
        private var wakeLock: PowerManager.WakeLock? = null
        private var lastAcquire: Long? = null

        override suspend fun connect(onConnectionLost: () -> Unit): BackendConnection {
            val worker = HandlerThread(THREAD_NAME).apply { start() }
            thread = worker
            handler = Handler(worker.looper)
            synchronized(wakeLockGuard) {
                wakeLock =
                    powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                        setReferenceCounted(false)
                    }
            }
            return BackendConnection.Connected(SPECS.keys.filter { sensorFor(it) != null }.toSet())
        }

        override fun start(
            kind: TrackerKind,
            events: TrackerEvents,
        ) {
            val spec = SPECS[kind]
            val sensor = sensorFor(kind)
            val handler = handler
            if (spec == null || sensor == null || handler == null) {
                // Not connected, or this device has no such sensor.
                events.onError(TrackerProblem.SERVICE_UNAVAILABLE)
                return
            }
            stop(kind)
            val listener = KindListener(kind, spec.minValues, events, handler)
            listeners[kind] = listener
            if (sensorManager.registerListener(
                    listener,
                    sensor,
                    spec.samplingPeriodUs,
                    spec.maxReportLatencyUs,
                    handler,
                )
            ) {
                acquireWakeLock(force = true)
            } else {
                listeners.remove(kind)
                events.onError(TrackerProblem.SERVICE_UNAVAILABLE)
            }
        }

        override fun stop(kind: TrackerKind) {
            listeners.remove(kind)?.let { release(it) }
        }

        override fun disconnect() {
            listeners.values.forEach { release(it) }
            listeners.clear()
            thread?.quitSafely()
            thread = null
            handler = null
            releaseWakeLock()
        }

        /** Hands over the readings the listener still holds, ignores its later samples, then unregisters it. */
        private fun release(listener: KindListener) {
            listener.close()
            sensorManager.unregisterListener(listener)
        }

        /** The listener of one kind: its readings wait in [batcher] until a batch is due (see [ReadingBatcher]). */
        private inner class KindListener(
            private val kind: TrackerKind,
            private val minValues: Int,
            events: TrackerEvents,
            private val handler: Handler,
        ) : SensorEventListener {
            private val batcher = ReadingBatcher(events)

            /** Delivers the batch after [ReadingBatcher.MAX_AGE_MS], so a sensor that goes quiet is not held back. */
            private val flushLater = Runnable { synchronized(batchGuard) { batcher.flush() } }

            /** Set by [close] under [batchGuard]: a sample arriving after it is dropped. */
            private var closed = false

            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size < minValues) return
                acquireWakeLock(force = false)
                val tsMs = clock.millis() - (SystemClock.elapsedRealtimeNanos() - event.timestamp) / NANOS_PER_MILLI
                val reading = mapAndroidSample(kind, event.values, event.accuracy, tsMs)
                synchronized(batchGuard) {
                    if (closed) return
                    if (batcher.add(reading, SystemClock.elapsedRealtime())) {
                        handler.removeCallbacks(flushLater)
                        handler.postDelayed(flushLater, ReadingBatcher.MAX_AGE_MS)
                    }
                }
            }

            override fun onAccuracyChanged(
                sensor: Sensor?,
                accuracy: Int,
            ) = Unit

            /** Delivers what waits and drops the samples that come later. */
            fun close() {
                synchronized(batchGuard) {
                    closed = true
                    batcher.flush()
                }
                handler.removeCallbacks(flushLater)
            }
        }

        /** The platform's default sensor of [kind]; the vendor "HR Raw" sensor also in the full list. */
        private fun sensorFor(kind: TrackerKind): Sensor? {
            val type = SPECS[kind]?.sensorType ?: return null
            return sensorManager.getDefaultSensor(type)
                ?: if (kind == TrackerKind.PPG_RAW) {
                    sensorManager.getSensorList(Sensor.TYPE_ALL).firstOrNull { it.type == type }
                } else {
                    null
                }
        }

        /** Takes the lock for [WAKE_LOCK_TIMEOUT_MS]; without [force] only when the last take is over a minute old. */
        private fun acquireWakeLock(force: Boolean) {
            synchronized(wakeLockGuard) {
                val lock = wakeLock ?: return
                val now = SystemClock.elapsedRealtime()
                val last = lastAcquire
                if (!force && last != null && now - last < REACQUIRE_EVERY_MS) return
                lock.acquire(WAKE_LOCK_TIMEOUT_MS)
                lastAcquire = now
            }
        }

        private fun releaseWakeLock() {
            synchronized(wakeLockGuard) {
                wakeLock?.takeIf { it.isHeld }?.release()
                wakeLock = null
                lastAcquire = null
            }
        }

        private class Spec(
            val sensorType: Int,
            val samplingPeriodUs: Int,
            val maxReportLatencyUs: Int,
            /** Values an event must carry to be mapped (the mapping reads the first ones). */
            val minValues: Int,
        )

        companion object {
            /** Samsung vendor sensor "HR Raw" (arousal test). */
            const val VENDOR_PPG_RAW_TYPE: Int = 69682

            private const val THREAD_NAME = "thelpy-raw-sensors"
            private const val WAKE_LOCK_TAG = "thelpy:raw-sensors"
            private const val NANOS_PER_MILLI = 1_000_000L
            private const val WAKE_LOCK_TIMEOUT_MS = 15 * 60 * 1000L
            private const val REACQUIRE_EVERY_MS = 60 * 1000L

            /** Sensor, rate and latency of each kind this backend owns (arousal test table). */
            private val SPECS: Map<TrackerKind, Spec> =
                mapOf(
                    TrackerKind.ANDROID_ACCELEROMETER to
                        Spec(Sensor.TYPE_ACCELEROMETER, 20_000, 2_000_000, minValues = 3),
                    TrackerKind.GYROSCOPE to Spec(Sensor.TYPE_GYROSCOPE, 20_000, 2_000_000, minValues = 3),
                    TrackerKind.GRAVITY to Spec(Sensor.TYPE_GRAVITY, 20_000, 2_000_000, minValues = 3),
                    TrackerKind.PRESSURE to Spec(Sensor.TYPE_PRESSURE, 1_000_000, 5_000_000, minValues = 1),
                    TrackerKind.LIGHT to Spec(Sensor.TYPE_LIGHT, 1_000_000, 5_000_000, minValues = 1),
                    TrackerKind.STEP_COUNTER to Spec(Sensor.TYPE_STEP_COUNTER, 1_000_000, 5_000_000, minValues = 1),
                    TrackerKind.HEART_RATE_ANDROID to Spec(Sensor.TYPE_HEART_RATE, 1_000_000, 5_000_000, minValues = 1),
                    TrackerKind.PPG_RAW to Spec(VENDOR_PPG_RAW_TYPE, 40_000, 2_000_000, minValues = 1),
                )
        }
    }

/**
 * The pure part of the Android listener (arousal test): one sensor event's [values] and [accuracy] at [tsMs] (epoch
 * milliseconds) as the reading of [kind]. [kind] must be one of the Android kinds of [AndroidSensorBackend].
 */
internal fun mapAndroidSample(
    kind: TrackerKind,
    values: FloatArray,
    accuracy: Int,
    tsMs: Long,
): SensorReading {
    val ts = Instant.ofEpochMilli(tsMs)
    return when (kind) {
        TrackerKind.ANDROID_ACCELEROMETER, TrackerKind.GYROSCOPE, TrackerKind.GRAVITY -> {
            ImuReading(ts, kind, values[0], values[1], values[2])
        }

        TrackerKind.PRESSURE, TrackerKind.LIGHT, TrackerKind.STEP_COUNTER -> {
            ScalarReading(ts, kind, values[0])
        }

        TrackerKind.HEART_RATE_ANDROID -> {
            ScalarReading(ts, kind, values[0], accuracy = accuracy)
        }

        TrackerKind.PPG_RAW -> {
            PpgRawReading(ts, values.map { it.toRawBits() })
        }

        TrackerKind.HEART_RATE, TrackerKind.EDA, TrackerKind.ACCELEROMETER, TrackerKind.PPG -> {
            throw IllegalArgumentException("$kind is not an Android sensor")
        }
    }
}
