package pl.thelpy.wear.link

import pl.thelpy.wear.WearConfig
import java.time.Duration
import javax.inject.Inject

/**
 * The bundled-send interval. Release builds bind [FixedSendInterval] (always [WearConfig.sendInterval]); debug builds
 * bind `DebugSendInterval` (src/debug), which honours a 1/5/15-minute override for battery and end-to-end tests.
 */
internal fun interface SendIntervalSource {
    suspend fun sendInterval(): Duration
}

/** Release: always 5 minutes. */
internal class FixedSendInterval
    @Inject
    constructor() : SendIntervalSource {
        override suspend fun sendInterval(): Duration = WearConfig.sendInterval
    }
