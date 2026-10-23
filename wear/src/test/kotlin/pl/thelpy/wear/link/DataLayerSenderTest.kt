package pl.thelpy.wear.link

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration

/** W-007 / brief §7: only a nearby phone node is ever used; release interval is fixed. */
class DataLayerSenderTest {
    @Test
    fun picksANearbyPhoneNodeOnly() {
        assertNull(selectNearbyPhone(emptyList()))
        // A node reached only through the cloud relay (not nearby) is never used.
        assertNull(selectNearbyPhone(listOf(PhoneNode("cloud-phone", nearby = false))))
        assertEquals(
            "b-phone",
            selectNearbyPhone(listOf(PhoneNode("a-cloud", nearby = false), PhoneNode("b-phone", nearby = true))),
        )
        assertEquals(
            "a-phone",
            selectNearbyPhone(listOf(PhoneNode("c-phone", nearby = true), PhoneNode("a-phone", nearby = true))),
        )
    }

    @Test
    fun theReleaseIntervalIsAlwaysFiveMinutes() =
        runBlocking {
            assertEquals(Duration.ofMinutes(5), FixedSendInterval().sendInterval())
        }
}
