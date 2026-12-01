package pl.thelpy.wear.arousal.engine

/*
 * Whether the watch was worn at a step (replay/stream._present for raw minutes). Pure: no Android types, no I/O.
 */

/** The wear flag of a step: a raw minute started within the 90 s before it. */
internal object Worn {
    /** A raw minute counts for the steps up to this long after its start (RAW_LOOKBACK_NS). */
    const val LOOKBACK_MS: Long = 90_000L

    /**
     * Whether some minute start lies in [t - 90 s, t). A "minute start" is the wall-clock minute in which the recorder
     * received a reading (the raw file's minute, its file_ms), in epoch ms.
     */
    fun isWorn(
        minuteStartsMs: Collection<Long>,
        tMs: Long,
    ): Boolean = minuteStartsMs.any { it >= tMs - LOOKBACK_MS && it < tMs }
}
