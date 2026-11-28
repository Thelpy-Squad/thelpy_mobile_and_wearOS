package pl.thelpy.wear.service

/**
 * Arousal field test hook (D-099): more data that "Usuń dane z zegarka" ([DefaultDeleteWatchData]) deletes. Main
 * declares the empty set (`ArousalHooksModule`); only debug builds contribute one (the model's verdict queue, sample
 * buffer and person baseline), so release deletes exactly what it deleted before.
 */
internal fun interface WatchDataEraser {
    suspend fun erase()
}
