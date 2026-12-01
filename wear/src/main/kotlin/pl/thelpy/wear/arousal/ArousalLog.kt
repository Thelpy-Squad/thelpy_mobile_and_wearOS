package pl.thelpy.wear.arousal

/**
 * One diagnostic line of the on-watch model (D-104). Debug builds write it to Logcat (`AndroidArousalLog`, counts and
 * timings, never values); release builds bind a no-op (CLAUDE.md: no sensor values in release logs).
 */
internal fun interface ArousalLog {
    fun debug(message: String)
}
