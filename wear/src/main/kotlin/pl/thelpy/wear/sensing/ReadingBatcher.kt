package pl.thelpy.wear.sensing

/**
 * The readings of one sensor kind, held until a batch is due and then handed to [events] in one call (arousal test):
 * a 50 Hz sensor would otherwise cross a thread and resume a coroutine for every sample. A batch is due at [BATCH_SIZE]
 * readings, or when a new reading comes [MAX_AGE_MS] or more after the batch's first one; [flush] hands over what
 * waits (the backend's timer, a stopped kind). Not thread-safe: [AndroidSensorBackend] calls it under its lock.
 */
internal class ReadingBatcher(
    private val events: TrackerEvents,
) {
    private var pending = ArrayList<SensorReading>(BATCH_SIZE)
    private var firstAtMs = 0L

    /**
     * Adds [reading], which came in at [nowMs] (monotonic milliseconds). Returns `true` when it opened a batch: the
     * caller then arms a timer of [MAX_AGE_MS] that calls [flush].
     */
    fun add(
        reading: SensorReading,
        nowMs: Long,
    ): Boolean {
        val opened = pending.isEmpty()
        if (opened) firstAtMs = nowMs
        pending.add(reading)
        if (pending.size >= BATCH_SIZE || nowMs - firstAtMs >= MAX_AGE_MS) flush()
        return opened
    }

    /** Hands the waiting readings to [events] in one call; nothing when none wait. */
    fun flush() {
        if (pending.isEmpty()) return
        val batch = pending
        pending = ArrayList(BATCH_SIZE)
        events.onReadings(batch)
    }

    companion object {
        /** Most readings in one delivery. */
        const val BATCH_SIZE: Int = 64

        /** Longest a reading waits for its batch, in milliseconds. */
        const val MAX_AGE_MS: Long = 1_000L
    }
}
