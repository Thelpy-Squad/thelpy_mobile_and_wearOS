package pl.thelpy.wear.link

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.outbox.OutboxTestRule

/**
 * Arousal test hook: [AckHandler] hands a path it does not own to the [AckRoute] with exactly that path; without a
 * route (release) such a path is ignored, and the batch and raw-file acks never reach a route.
 */
@RunWith(AndroidJUnit4::class)
internal class AckRouteTest {
    @get:Rule
    val db = OutboxTestRule()

    private class RecordingRoute(
        override val path: String,
    ) : AckRoute {
        val payloads = mutableListOf<String>()

        override suspend fun onAck(payload: ByteArray): Boolean {
            payloads += payload.decodeToString()
            return true
        }
    }

    @Test
    fun aPathWithARouteGoesToThatRouteOnly() =
        runTest {
            val route = RecordingRoute("${WatchPaths.ACK}/arousal-verdicts")
            val other = RecordingRoute("${WatchPaths.ACK}/other")
            val acks = AckHandler(db.outbox, db.rawOutbox, setOf(route, other))

            assertTrue(acks.onMessage("${WatchPaths.ACK}/arousal-verdicts", "x".encodeToByteArray()))

            assertEquals(listOf("x"), route.payloads)
            assertEquals(emptyList<String>(), other.payloads)
        }

    @Test
    fun unknownPathsAndTheMainAcksNeverReachARoute() =
        runTest {
            val route = RecordingRoute("${WatchPaths.ACK}/arousal-verdicts")
            val acks = AckHandler(db.outbox, db.rawOutbox, setOf(route))

            assertFalse(acks.onMessage("${WatchPaths.ACK}/unknown", "{}".encodeToByteArray()))
            assertFalse(acks.onMessage(WatchPaths.ACK, "{}".encodeToByteArray()))
            assertFalse(acks.onMessage(WatchPaths.ACK_RAW, "{}".encodeToByteArray()))

            assertEquals(emptyList<String>(), route.payloads)
        }

    @Test
    fun withoutRoutesTheVerdictAckPathIsIgnored() =
        runTest {
            val acks = AckHandler(db.outbox, db.rawOutbox)

            assertFalse(acks.onMessage("${WatchPaths.ACK}/arousal-verdicts", """{"v":1,"t":[1]}""".encodeToByteArray()))
        }
}
