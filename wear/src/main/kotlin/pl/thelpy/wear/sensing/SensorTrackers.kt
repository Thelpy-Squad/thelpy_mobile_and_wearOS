package pl.thelpy.wear.sensing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The watch's sensors (M9 brief §2, W-009): three continuous trackers behind one interface. The sim flavor binds
 * `SimTrackers` (synthetic signals), the samsung flavor [ManagedTrackers] over the Samsung Health Sensor SDK.
 *
 * [readings] is cold: collecting it starts the trackers, cancelling the collection stops them. One collector at a
 * time (the sensing service). [health] tells the status screen how each tracker is doing; it never carries values.
 */
internal interface SensorTrackers {
    /** Readings of all trackers in arrival order (each tracker's own timestamps). */
    fun readings(): Flow<SensorReading>

    /** Health of each tracker; every [TrackerKind] is always present ([TrackerHealth.Off] when not collecting). */
    val health: StateFlow<Map<TrackerKind, TrackerHealth>>
}

/** The trackers the watch uses (M9 brief §1; no skin temperature). */
internal enum class TrackerKind {
    /** HEART_RATE_CONTINUOUS: inter-beat intervals. */
    HEART_RATE,

    /** EDA_CONTINUOUS: skin conductance. */
    EDA,

    /** ACCELEROMETER_CONTINUOUS: about 25 Hz, reduced to motion variance per second. */
    ACCELEROMETER,

    /** PPG_CONTINUOUS, green channel (Samsung SDK; arousal test, debug builds only). */
    PPG,

    /** Android TYPE_ACCELEROMETER, 50 Hz (arousal test). Includes gravity. */
    ANDROID_ACCELEROMETER,

    /** Android TYPE_GYROSCOPE, 50 Hz (arousal test). */
    GYROSCOPE,

    /** Android TYPE_GRAVITY, 50 Hz (arousal test). A framework virtual sensor. */
    GRAVITY,

    /** Android TYPE_PRESSURE, 1 Hz (arousal test). */
    PRESSURE,

    /** Android TYPE_LIGHT (on change, arousal test). */
    LIGHT,

    /** Android TYPE_STEP_COUNTER (arousal test): cumulative steps since boot. */
    STEP_COUNTER,

    /** Android TYPE_HEART_RATE (arousal test): the platform's heart rate, bpm with accuracy. */
    HEART_RATE_ANDROID,

    /** Samsung vendor sensor "HR Raw" (type 69682, arousal test): raw PPG values. */
    PPG_RAW,
}

/** State of one tracker, for the status screen (no values). */
internal sealed interface TrackerHealth {
    /** Not collecting. */
    data object Off : TrackerHealth

    /** Started; data is expected. */
    data object Running : TrackerHealth

    /** This watch cannot track it (not in the platform's capability list). */
    data object Unsupported : TrackerHealth

    /** Started but not working; [problem] says why (the status screen shows its text). */
    data class Failed(
        val problem: TrackerProblem,
    ) : TrackerHealth
}

/** Why a tracker does not deliver data. Mapped to a calm Polish status line by [statusText]. */
internal enum class TrackerProblem {
    /** A sensor permission is missing or was revoked. */
    PERMISSION,

    /** SDK_POLICY_ERROR: the Health Sensor Service accepts this app only in its developer mode. */
    DEVELOPER_MODE,

    /** The platform's sensor service is missing, too old, or the connection to it ended. */
    SERVICE_UNAVAILABLE,

    /** No data for a while and the watchdog's restarts did not help ([TrackerWatchdog]). */
    NO_DATA,
}

/** All trackers in one state (start and end of a collection). */
internal fun allTrackers(health: TrackerHealth): Map<TrackerKind, TrackerHealth> =
    TrackerKind.entries.associateWith { health }
