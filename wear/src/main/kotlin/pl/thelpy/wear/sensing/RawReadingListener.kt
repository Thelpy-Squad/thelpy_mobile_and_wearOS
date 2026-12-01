package pl.thelpy.wear.sensing

/**
 * Arousal field test hook (D-099): gets every tracker reading the sensing pipeline collects, but only while the
 * arousal test is on (`@ArousalTestEnabled`, debug builds). Main declares the empty set (`ArousalHooksModule`); only
 * debug builds contribute a listener (the model runner), so release has none and never calls one. [onReading] runs on
 * the collecting coroutine: it must be cheap and must not block or throw (enqueue and return).
 */
internal fun interface RawReadingListener {
    fun onReading(reading: SensorReading)
}
