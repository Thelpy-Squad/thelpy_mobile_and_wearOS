package pl.thelpy.wear.arousal.engine

/*
 * Whether the watch was worn at a step (replay/stream._present for raw minutes). Pure: no Android types, no I/O.
 */

/**
 * The wear flag of a step: a raw minute started within the 90 s before it. It means the recorder was running, not that
 * the watch was on the body: a raw minute is written whenever the recorder runs and any stream writes a row, which also
 * happens on the charger and off the wrist, so `worn` is true there too. The on-body signal is `onWrist` (not charging
 * and a valid heart rate), which gates the person baseline and the phone's counting. The replay uses the same rule
 * (`replay/stream._present`), so watch and replay agree; `worn` is kept as it is.
 */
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
