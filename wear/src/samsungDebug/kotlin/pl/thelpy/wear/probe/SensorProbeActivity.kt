@file:Suppress("ForbiddenImport", "ForbiddenMethodCall")

package pl.thelpy.wear.probe

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.PpgType
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlin.math.sqrt

private const val TAG = "ThelpyProbe"
private const val EXTRA_SECONDS = "seconds"
private const val EXTRA_ONLY = "only"
private const val DEFAULT_SECONDS = 60
private const val WAKE_LOCK_TAG = "thelpy:probe"
private const val CONNECT_TIMEOUT_MS = 15_000L
private const val FLUSH_EVERY_S = 10
private const val NANOS_PER_MS = 1_000_000.0
private const val FAST_US = 20_000
private const val SLOW_US = 1_000_000
private const val SENSOR_DELAY_NORMAL_US = 200_000
private const val HR_RAW_US = 40_000
private val fileStamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

/**
 * Throw-away diagnostic (arousal test, phase B): which sensors this watch has and what rates they really deliver.
 * Debug only: this file lives in the samsungDebug source set and nowhere else. Start it with
 * `adb shell am start -n <applicationId>/pl.thelpy.wear.probe.SensorProbeActivity --ei seconds 5` (default 60 s per
 * sensor). It writes `filesDir/probe/latest.json` (and a timestamped copy) and logs one `ThelpyProbe` line per
 * measurement. The extra `only` (comma-separated measurement names, e.g. `android.hr_raw,android.eda_raw`) runs just
 * those and skips the combined run. A partial wake lock is held for the whole run.
 */
internal class SensorProbeActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var sensors: SensorManager
    private var service: HealthTrackingService? = null
    private var supported: Set<HealthTrackerType> = emptySet()

    /** Trackers of the window in progress; flushed every [FLUSH_EVERY_S] seconds so buffered data arrives. */
    private val activeTrackers = mutableListOf<HealthTracker>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        sensors = getSystemService(SensorManager::class.java)
        status = TextView(this).apply { text = "probe: starting" }
        setContentView(status)
        val seconds = intent.getIntExtra(EXTRA_SECONDS, DEFAULT_SECONDS).coerceAtLeast(1)
        val only =
            intent
                .getStringExtra(EXTRA_ONLY)
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        lifecycleScope.launch {
            val powerManager = getSystemService(PowerManager::class.java)
            val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            wakeLock.acquire()
            try {
                runProbe(seconds, only)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "FAILED ${e.describe()}")
                status.text = "FAILED: ${e.describe()}"
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
            }
        }
    }

    override fun onDestroy() {
        service?.disconnectService()
        service = null
        super.onDestroy()
    }

    private suspend fun runProbe(
        seconds: Int,
        only: Set<String>,
    ) {
        val startedAt = Instant.now()
        val androidSensors = JSONArray(sensors.getSensorList(Sensor.TYPE_ALL).map { sensorJson(it) })
        val samsung = connectSamsung()
        val measurements =
            (androidTargets + samsungTargets).filter { only.isEmpty() || it.name in only }.map { target ->
                runWindow(listOf(target), seconds, target.name).single().also { Log.i(TAG, it.logLine("")) }
            }
        // A run restricted to named measurements skips the combined run.
        val combined = if (only.isEmpty()) runCombined(measurements, seconds) else emptyList()
        service?.disconnectService()
        service = null
        val finishedAt = Instant.now()
        val report =
            JSONObject()
                .put("device", deviceJson())
                .put("startedAt", startedAt.toString())
                .put("finishedAt", finishedAt.toString())
                .put("secondsPerSensor", seconds)
                .put("androidSensors", androidSensors)
                .put("samsung", samsung)
                .put("measurements", JSONArray(measurements.map { it.toJson(seconds) }))
                .put("combined", JSONArray(combined.map { it.toJson(seconds) }))
        val file = writeReport(report, startedAt)
        Log.i(TAG, "DONE ${file.absolutePath}")
        status.text = "DONE"
    }

    /** Step 4: the combined sensors at once. Uses the GREEN-only PPG tracker unless it failed while ppg_all worked. */
    private suspend fun runCombined(
        measurements: List<Recording>,
        seconds: Int,
    ): List<Recording> {
        val green = measurements.first { it.target === ppgGreen }
        val allPpg = measurements.first { it.target === ppgAll }
        val combinedPpg = if (green.failed() && !allPpg.failed()) ppgAll else ppgGreen
        val combinedTargets =
            listOf(
                gyroscope,
                gravity,
                accelerometer,
                pressure,
                light,
                stepCounter,
                hrRaw,
                edaRaw,
                skinTemp,
                heartRateWakeup,
                samsungHeartRate,
                samsungEda,
                samsungAccelerometer,
                combinedPpg,
            )
        return runWindow(combinedTargets, seconds, "combined").onEach { Log.i(TAG, it.logLine("combined ")) }
    }

    /** Step 2: connects to the Health Sensor Service (15 s at most) and returns the `samsung` part of the report. */
    private suspend fun connectSamsung(): JSONObject {
        val outcome =
            withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                suspendCancellableCoroutine<Link> { continuation ->
                    val listener =
                        object : ConnectionListener {
                            override fun onConnectionSuccess() {
                                if (continuation.isActive) continuation.resume(Link.Connected)
                            }

                            override fun onConnectionEnded() {
                                if (continuation.isActive) {
                                    continuation.resume(Link.Failed(null, "connection ended", null))
                                }
                            }

                            override fun onConnectionFailed(error: HealthTrackerException) {
                                if (continuation.isActive) {
                                    val failed = Link.Failed(error.errorCode, error.message, error.hasResolution())
                                    continuation.resume(failed)
                                }
                            }
                        }
                    service = HealthTrackingService(listener, applicationContext).also { it.connectService() }
                }
            } ?: Link.Failed(null, "no answer after ${CONNECT_TIMEOUT_MS / 1000} s", null)
        return when (outcome) {
            is Link.Connected -> {
                val capability = checkNotNull(service).trackingCapability
                supported = capability.supportHealthTrackerTypes.toSet()
                samsungReport(connected = true, version = capability.version, failure = null)
            }

            is Link.Failed -> {
                service?.disconnectService()
                service = null
                samsungReport(connected = false, version = null, failure = outcome)
            }
        }
    }

    /**
     * Starts every target into its own recording, waits [seconds] (updating the status line each second, flushing
     * the Samsung trackers every [FLUSH_EVERY_S] s) and stops them all. Unavailable targets are not waited for.
     */
    private suspend fun runWindow(
        targets: List<Target>,
        seconds: Int,
        label: String,
    ): List<Recording> {
        val recordings = targets.map { Recording(it) }
        val stops = targets.zip(recordings) { target, recording -> start(target, recording) }
        try {
            if (recordings.any { it.isAvailable() }) waitSeconds(seconds, label)
        } finally {
            stops.forEach { it() }
        }
        return recordings
    }

    private suspend fun waitSeconds(
        seconds: Int,
        label: String,
    ) {
        for (second in 1..seconds) {
            delay(1_000L)
            status.text = "probe: $label $second/$seconds s"
            if (second % FLUSH_EVERY_S == 0) flushActiveTrackers()
        }
    }

    private fun flushActiveTrackers() {
        activeTrackers.forEach { tracker ->
            try {
                tracker.flush()
            } catch (e: Exception) {
                // The tracker vanished meanwhile (disconnected); the window keeps whatever it got.
            }
        }
    }

    /** Starts one target; returns the function that stops it. A start that throws is recorded and the probe goes on. */
    private fun start(
        target: Target,
        recording: Recording,
    ): () -> Unit =
        try {
            when (target) {
                is AndroidTarget -> startAndroid(target, recording)
                is SamsungTarget -> startSamsung(target, recording)
            }
        } catch (e: Exception) {
            recording.fail(e.describe())
            noStop
        }

    private fun startAndroid(
        target: AndroidTarget,
        recording: Recording,
    ): () -> Unit {
        val sensor: Sensor? = sensorFor(target)
        if (sensor == null) {
            recording.unavailable()
            return noStop
        }
        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) = readSensorEvent(recording, target, event)

                override fun onAccuracyChanged(
                    sensor: Sensor?,
                    accuracy: Int,
                ) = Unit
            }
        if (!sensors.registerListener(listener, sensor, target.periodUs, 0)) {
            recording.fail("register refused")
            return noStop
        }
        return { sensors.unregisterListener(listener) }
    }

    /**
     * The default sensor of the target's type (the wake-up variant for [AndroidTarget.wakeUp]). A vendor type that has
     * no default falls back to the first sensor of that type in the full list.
     */
    private fun sensorFor(target: AndroidTarget): Sensor? {
        if (target.wakeUp) return sensors.getDefaultSensor(target.type, true)
        return sensors.getDefaultSensor(target.type)
            ?: if (target.type >= Sensor.TYPE_DEVICE_PRIVATE_BASE) {
                sensors.getSensorList(Sensor.TYPE_ALL).firstOrNull { it.type == target.type }
            } else {
                null
            }
    }

    private fun startSamsung(
        target: SamsungTarget,
        recording: Recording,
    ): () -> Unit {
        val connected = service
        if (connected == null) {
            recording.unavailable("skipped: samsung not connected")
            return noStop
        }
        if (target.type !in supported) {
            recording.unavailable("not supported")
            return noStop
        }
        val tracker: HealthTracker =
            if (target.ppg.isEmpty()) {
                connected.getHealthTracker(target.type)
            } else {
                connected.getHealthTracker(target.type, target.ppg)
            }
        activeTrackers += tracker
        tracker.setEventListener(
            object : HealthTracker.TrackerEventListener {
                override fun onDataReceived(points: List<DataPoint>) {
                    recording.delivery()
                    points.forEach { point ->
                        recording.addEvent(point.timestamp.toDouble())
                        target.read(point, recording)
                    }
                }

                override fun onFlushCompleted() = Unit

                override fun onError(error: HealthTracker.TrackerError) = recording.fail(error.name)
            },
        )
        return {
            tracker.unsetEventListener()
            activeTrackers -= tracker
        }
    }

    private fun writeReport(
        report: JSONObject,
        startedAt: Instant,
    ): File {
        val dir = File(filesDir, "probe").apply { mkdirs() }
        val text = report.toString(2)
        val file = File(dir, "sensor-probe-${fileStamp.format(startedAt)}.json").apply { writeText(text) }
        File(dir, "latest.json").writeText(text)
        return file
    }

    private fun deviceJson(): JSONObject =
        JSONObject()
            .put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER)
            .put("sdkInt", Build.VERSION.SDK_INT)
            .put("release", Build.VERSION.RELEASE)
            .put("fingerprint", Build.FINGERPRINT)

    private fun sensorJson(sensor: Sensor): JSONObject =
        JSONObject()
            .put("type", sensor.type)
            .put("stringType", sensor.stringType)
            .put("name", sensor.name)
            .put("vendor", sensor.vendor)
            .put("version", sensor.version)
            .put("minDelayUs", sensor.minDelay)
            .put("maxDelayUs", sensor.maxDelay)
            .put("reportingMode", sensor.reportingMode)
            .put("isWakeUp", sensor.isWakeUpSensor)
            .put("maxRange", sensor.maximumRange.toDouble())
            .put("resolution", sensor.resolution.toDouble())
            .put("powerMa", sensor.power.toDouble())
            .put("fifoMaxEventCount", sensor.fifoMaxEventCount)
            .put("requiredPermission", requiredPermission(sensor).jsonOrNull())

    /** Sensor.getRequiredPermission() is hidden, so it is read by reflection; null when that fails. */
    private fun requiredPermission(sensor: Sensor): String? =
        try {
            Sensor::class.java.getMethod("getRequiredPermission").invoke(sensor) as String?
        } catch (e: Exception) {
            null
        }

    private fun samsungReport(
        connected: Boolean,
        version: String?,
        failure: Link.Failed?,
    ): JSONObject =
        JSONObject()
            .put("connected", connected)
            .put("version", version.jsonOrNull())
            .put("supportedTypes", JSONArray(supported.map { it.name }))
            .put(
                "allTypes",
                JSONArray(
                    HealthTrackerType.values().map { type ->
                        JSONObject().put("type", type.name).put("supported", type in supported)
                    },
                ),
            ).put(
                "connectionError",
                failure
                    ?.let {
                        JSONObject()
                            .put("errorCode", it.code.jsonOrNull())
                            .put("message", it.message.jsonOrNull())
                            .put("hasResolution", it.resolution.jsonOrNull())
                    }.jsonOrNull(),
            )

    /** Outcome of the Health Sensor Service connection (step 2). */
    private sealed interface Link {
        data object Connected : Link

        class Failed(
            val code: Int?,
            val message: String?,
            val resolution: Boolean?,
        ) : Link
    }

    private companion object {
        val noStop: () -> Unit = {}
    }
}

/** What the probe measures: an Android sensor or a Samsung tracker, with its requested configuration. */
private sealed class Target(
    val name: String,
    val source: String,
    val requested: String,
)

private class AndroidTarget(
    name: String,
    val type: Int,
    val periodUs: Int,
    /** The wake-up variant of [type] (its default sensor is not the non-wake-up one). */
    val wakeUp: Boolean = false,
    /** Every value index is a channel `v0..vn`, plus `n_values` and `accuracy`, instead of the named channels. */
    val generic: Boolean = false,
) : Target(name, "android", "samplingPeriodUs=$periodUs")

private class SamsungTarget(
    name: String,
    val type: HealthTrackerType,
    val ppg: Set<PpgType> = emptySet(),
    val read: (DataPoint, Recording) -> Unit,
) : Target(
        name,
        "samsung",
        if (ppg.isEmpty()) type.name else "${type.name}{${ppg.joinToString { it.name }}}",
    )

/** One target's record in one window: its stats, and why it is unavailable or failed, if it is. */
private class Recording(
    val target: Target,
) {
    private val lock = Any()
    private val stats = ProbeStats()
    private var firstTs: Double? = null
    private var lastTs: Double? = null
    private var available = true
    private var error: String? = null
    private var maxValuesLength = 0

    fun delivery() = synchronized(lock) { stats.onDelivery() }

    fun addEvent(tsMs: Double) {
        synchronized(lock) {
            stats.onEvent(tsMs)
            if (tsMs.isFinite()) {
                firstTs = minOf(firstTs ?: tsMs, tsMs)
                lastTs = maxOf(lastTs ?: tsMs, tsMs)
            }
        }
    }

    fun value(
        channel: String,
        v: Double,
        histogram: Boolean = false,
    ) = synchronized(lock) { stats.value(channel, v, histogram) }

    /** The first error wins: it is the most useful one. */
    fun fail(message: String) {
        synchronized(lock) { if (error == null) error = message }
    }

    fun unavailable(reason: String? = null) {
        synchronized(lock) {
            available = false
            if (error == null) error = reason
        }
    }

    fun isAvailable(): Boolean = synchronized(lock) { available }

    /** Unavailable, errored, or no event at all. */
    fun failed(): Boolean = synchronized(lock) { !available || error != null || stats.events == 0 }

    /** The largest number of values one Android event carried. */
    fun valuesSeen(count: Int) = synchronized(lock) { maxValuesLength = maxOf(maxValuesLength, count) }

    fun toJson(seconds: Int): JSONObject =
        synchronized(lock) {
            val meanBatchSize = if (stats.deliveries > 0) stats.events.toDouble() / stats.deliveries else null
            val json =
                JSONObject()
                    .put("name", target.name)
                    .put("source", target.source)
                    .put("available", available)
                    .put("requested", target.requested)
                    .put("events", stats.events)
                    .put("firstTs", firstTs?.toLong().jsonOrNull())
                    .put("lastTs", lastTs?.toLong().jsonOrNull())
                    .put("measuredHz", stats.measuredHz().jsonOrNull())
                    .put("wallHz", stats.events.toDouble() / seconds)
                    .put("deliveries", stats.deliveries)
                    .put("meanBatchSize", meanBatchSize.jsonOrNull())
                    .put("channels", channelsJson())
                    .put("error", error.jsonOrNull())
                    .put("dtMedianMs", stats.dtMedianMs().jsonOrNull())
                    .put("dtP95Ms", stats.dtP95Ms().jsonOrNull())
            if (target is AndroidTarget) json.put("valuesLength", maxValuesLength)
            json
        }

    fun logLine(prefix: String): String =
        synchronized(lock) {
            val ranges = stats.channels().entries.joinToString(" ") { (name, c) -> "$name=${c.min}..${c.max}" }
            "$prefix${target.name} available=$available events=${stats.events} hz=${stats.measuredHz()} " +
                "err=$error ranges=$ranges"
        }

    private fun channelsJson(): JSONObject {
        val json = JSONObject()
        stats.channels().forEach { (name, channel) -> json.put(name, channel.toJson()) }
        return json
    }
}

/** One Android sensor event: its time, its value count and its channels (step 3 and 4). */
private fun readSensorEvent(
    recording: Recording,
    target: AndroidTarget,
    event: SensorEvent,
) {
    val v = event.values
    recording.delivery()
    recording.addEvent(event.timestamp / NANOS_PER_MS)
    recording.valuesSeen(v.size)
    if (target.generic) {
        v.forEachIndexed { i, value -> recording.value("v$i", value.toDouble()) }
        recording.value("n_values", v.size.toDouble())
        recording.value("accuracy", event.accuracy.toDouble())
        return
    }
    when (target.type) {
        Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GRAVITY -> {
            recording.xyz(v)
            recording.value("magnitude", sqrt(v.at(0) * v.at(0) + v.at(1) * v.at(1) + v.at(2) * v.at(2)))
        }

        Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LINEAR_ACCELERATION -> {
            recording.xyz(v)
        }

        Sensor.TYPE_PRESSURE -> {
            recording.value("hPa", v.at(0))
        }

        Sensor.TYPE_LIGHT -> {
            recording.value("lux", v.at(0))
        }

        Sensor.TYPE_STEP_COUNTER -> {
            recording.value("steps", v.at(0))
        }

        Sensor.TYPE_HEART_RATE -> {
            recording.value("bpm", v.at(0))
            recording.value("accuracy", event.accuracy.toDouble())
        }
    }
}

private fun Recording.xyz(v: FloatArray) {
    value("x", v.at(0))
    value("y", v.at(1))
    value("z", v.at(2))
}

/** The i-th value of a sensor event; NaN (ignored by the stats) when the event is shorter. */
private fun FloatArray.at(i: Int): Double = (getOrNull(i) ?: Float.NaN).toDouble()

// Samsung readers: each DataPoint is one event; a key the point does not carry is simply not recorded.

private fun readHeartRate(
    point: DataPoint,
    recording: Recording,
) {
    point.read(ValueKey.HeartRateSet.HEART_RATE)?.let { recording.value("bpm", it.toDouble()) }
    point.read(ValueKey.HeartRateSet.HEART_RATE_STATUS)?.let {
        recording.value("hr_status", it.toDouble(), histogram = true)
    }
    point.read(ValueKey.HeartRateSet.IBI_LIST)?.let { ibis ->
        recording.value("ibi_count", ibis.size.toDouble())
        ibis.forEach { recording.value("ibi_ms", it.toDouble()) }
    }
    point.read(ValueKey.HeartRateSet.IBI_STATUS_LIST)?.forEach {
        recording.value("ibi_status", it.toDouble(), histogram = true)
    }
}

private fun readEda(
    point: DataPoint,
    recording: Recording,
) {
    point.read(ValueKey.EdaSet.SKIN_CONDUCTANCE)?.let { recording.value("skin_conductance", it.toDouble()) }
    point.read(ValueKey.EdaSet.STATUS)?.let { recording.value("status", it.toDouble(), histogram = true) }
}

private fun readAccelerometer(
    point: DataPoint,
    recording: Recording,
) {
    val x = point.read(ValueKey.AccelerometerSet.ACCELEROMETER_X) ?: return
    val y = point.read(ValueKey.AccelerometerSet.ACCELEROMETER_Y) ?: return
    val z = point.read(ValueKey.AccelerometerSet.ACCELEROMETER_Z) ?: return
    recording.value("x", x.toDouble())
    recording.value("y", y.toDouble())
    recording.value("z", z.toDouble())
    recording.value("magnitude_raw", sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z))
}

private fun readPpg(
    point: DataPoint,
    recording: Recording,
) {
    point.read(ValueKey.PpgSet.PPG_GREEN)?.let { recording.value("green", it.toDouble()) }
    point.read(ValueKey.PpgSet.GREEN_STATUS)?.let { recording.value("green_status", it.toDouble(), histogram = true) }
    point.read(ValueKey.PpgSet.PPG_IR)?.let { recording.value("ir", it.toDouble()) }
    point.read(ValueKey.PpgSet.IR_STATUS)?.let { recording.value("ir_status", it.toDouble(), histogram = true) }
    point.read(ValueKey.PpgSet.PPG_RED)?.let { recording.value("red", it.toDouble()) }
    point.read(ValueKey.PpgSet.RED_STATUS)?.let { recording.value("red_status", it.toDouble(), histogram = true) }
}

private fun readSkinTemperature(
    point: DataPoint,
    recording: Recording,
) {
    point.read(ValueKey.SkinTemperatureSet.OBJECT_TEMPERATURE)?.let {
        recording.value("object_temperature", it.toDouble())
    }
    point.read(ValueKey.SkinTemperatureSet.AMBIENT_TEMPERATURE)?.let {
        recording.value("ambient_temperature", it.toDouble())
    }
    point.read(ValueKey.SkinTemperatureSet.STATUS)?.let { recording.value("status", it.toDouble(), histogram = true) }
}

/** The value of [key], null when the point does not carry it: the SDK throws NullPointerException for absent keys. */
private fun <T> DataPoint.read(key: ValueKey<T>): T? =
    try {
        getValue(key)
    } catch (e: NullPointerException) {
        null
    }

private fun Exception.describe(): String = "${this::class.simpleName}: $message"

/** JSON null for an absent value (org.json drops a key whose value is null). */
private fun Any?.jsonOrNull(): Any = this ?: JSONObject.NULL

private fun ChannelStats.toJson(): JSONObject {
    val json =
        JSONObject()
            .put("min", min)
            .put("max", max)
            .put("mean", mean)
            .put("count", count)
    histogram?.let { json.put("histogram", JSONObject(it.mapKeys { entry -> entry.key.toString() })) }
    return json
}

// The probe's targets. Android sensors first (step 3), then the Samsung trackers (step 3); PPG_CONTINUOUS is measured
// once per PPG set.

private val accelerometer = AndroidTarget("android.accelerometer", Sensor.TYPE_ACCELEROMETER, FAST_US)
private val gyroscope = AndroidTarget("android.gyroscope", Sensor.TYPE_GYROSCOPE, FAST_US)
private val gravity = AndroidTarget("android.gravity", Sensor.TYPE_GRAVITY, FAST_US)
private val linearAcceleration = AndroidTarget("android.linear_acceleration", Sensor.TYPE_LINEAR_ACCELERATION, FAST_US)
private val pressure = AndroidTarget("android.pressure", Sensor.TYPE_PRESSURE, SLOW_US)
private val light = AndroidTarget("android.light", Sensor.TYPE_LIGHT, SLOW_US)
private val stepCounter = AndroidTarget("android.step_counter", Sensor.TYPE_STEP_COUNTER, SENSOR_DELAY_NORMAL_US)
private val androidHeartRate = AndroidTarget("android.heart_rate", Sensor.TYPE_HEART_RATE, SENSOR_DELAY_NORMAL_US)

// Samsung vendor sensors (raw heart rate, EDA, skin temperature) and the wake-up heart rate; generic readout.
private val hrRaw = AndroidTarget("android.hr_raw", 69682, HR_RAW_US, generic = true)
private val edaRaw = AndroidTarget("android.eda_raw", 69702, FAST_US, generic = true)
private val skinTemp = AndroidTarget("android.skin_temp", 69686, SLOW_US, generic = true)
private val heartRateWakeup =
    AndroidTarget(
        "android.heart_rate_wakeup",
        Sensor.TYPE_HEART_RATE,
        SENSOR_DELAY_NORMAL_US,
        wakeUp = true,
        generic = true,
    )

private val samsungHeartRate =
    SamsungTarget("samsung.heart_rate", HealthTrackerType.HEART_RATE_CONTINUOUS, read = ::readHeartRate)
private val samsungEda = SamsungTarget("samsung.eda", HealthTrackerType.EDA_CONTINUOUS, read = ::readEda)
private val samsungAccelerometer =
    SamsungTarget("samsung.accelerometer", HealthTrackerType.ACCELEROMETER_CONTINUOUS, read = ::readAccelerometer)
private val ppgGreen =
    SamsungTarget("samsung.ppg_green", HealthTrackerType.PPG_CONTINUOUS, setOf(PpgType.GREEN), ::readPpg)
private val ppgIr = SamsungTarget("samsung.ppg_ir", HealthTrackerType.PPG_CONTINUOUS, setOf(PpgType.IR), ::readPpg)
private val ppgRed = SamsungTarget("samsung.ppg_red", HealthTrackerType.PPG_CONTINUOUS, setOf(PpgType.RED), ::readPpg)
private val ppgAll =
    SamsungTarget(
        "samsung.ppg_all",
        HealthTrackerType.PPG_CONTINUOUS,
        setOf(PpgType.GREEN, PpgType.IR, PpgType.RED),
        ::readPpg,
    )
private val skinTemperature =
    SamsungTarget(
        "samsung.skin_temperature",
        HealthTrackerType.SKIN_TEMPERATURE_CONTINUOUS,
        read = ::readSkinTemperature,
    )

private val androidTargets: List<Target> =
    listOf(
        accelerometer,
        gyroscope,
        gravity,
        linearAcceleration,
        pressure,
        light,
        stepCounter,
        androidHeartRate,
        hrRaw,
        edaRaw,
        skinTemp,
        heartRateWakeup,
    )
private val samsungTargets: List<Target> =
    listOf(samsungHeartRate, samsungEda, samsungAccelerometer, ppgGreen, ppgIr, ppgRed, ppgAll, skinTemperature)
