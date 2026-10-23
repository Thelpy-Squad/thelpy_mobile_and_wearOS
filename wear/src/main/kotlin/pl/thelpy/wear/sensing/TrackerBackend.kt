package pl.thelpy.wear.sensing

/**
 * The platform's tracking service seen by [ManagedTrackers] (W-010). The samsung flavor implements it over the Samsung
 * Health Sensor SDK (`SamsungTrackerBackend`, the only code that touches SDK types); tests use a fake. Calls come on
 * the backend's dispatcher (the main thread on the watch); callbacks may come on any thread.
 */
internal interface TrackerBackend {
    /**
     * Connects to the tracking service and reports which trackers it supports. [onConnectionLost] is called when an
     * established connection ends later.
     */
    suspend fun connect(onConnectionLost: () -> Unit): BackendConnection

    /** Sets the listener of [kind]'s tracker (again, after a watchdog restart). */
    fun start(
        kind: TrackerKind,
        events: TrackerEvents,
    )

    /** Unsets the listener of [kind]'s tracker. */
    fun stop(kind: TrackerKind)

    fun disconnect()
}

/** Result of [TrackerBackend.connect]. */
internal sealed interface BackendConnection {
    /** Connected; [supported] are the trackers in the platform's capability list. */
    data class Connected(
        val supported: Set<TrackerKind>,
    ) : BackendConnection

    /** Not connected (service missing, too old, refused). */
    data class Failed(
        val problem: TrackerProblem,
    ) : BackendConnection
}

/** Callbacks of one started tracker. */
internal interface TrackerEvents {
    /** One delivery of data points, already mapped to readings (may be empty). */
    fun onReadings(readings: List<SensorReading>)

    /** The tracker reported an error (permission, SDK policy). */
    fun onError(problem: TrackerProblem)
}
