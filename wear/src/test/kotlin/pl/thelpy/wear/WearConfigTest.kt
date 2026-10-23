package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.WatchTiming

/** The watch's send interval must match what the phone derives its staleness and prompt-age thresholds from. */
internal class WearConfigTest {
    @Test
    fun sendIntervalMatchesTheSharedWatchTiming() {
        assertEquals(WatchTiming.SEND_INTERVAL, WearConfig.sendInterval)
    }
}
