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
