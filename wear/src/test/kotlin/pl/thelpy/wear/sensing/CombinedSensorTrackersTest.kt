package pl.thelpy.wear.sensing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/**
 * Arousal test: [CombinedSensorTrackers] merges the readings of its parts, and each kind's health comes from the part
 * that owns it (a kind no part owns is unsupported).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CombinedSensorTrackersTest {
    private val ts = Instant.parse("2026-11-25T08:00:00Z")
    private val samsung = ScriptedTrackers()
    private val android = ScriptedTrackers()

    private fun combined(scope: CoroutineScope) =
        CombinedSensorTrackers(
            listOf(
                samsung to setOf(TrackerKind.HEART_RATE, TrackerKind.EDA),
                android to setOf(TrackerKind.PPG_RAW),
            ),
            scope,
        )

    @Test
    fun readingsOfAllPartsAreMerged() =
        runTest {
            val combined = combined(backgroundScope)
            val hr = HrReading(ts, listOf(800), listOf(0))
            val raw = PpgRawReading(ts, listOf(1, 2))
            samsung.send(hr)
            android.send(raw)

            assertEquals(
                setOf<SensorReading>(hr, raw),
                combined
                    .readings()
                    .take(2)
                    .toList()
                    .toSet(),
            )
        }

    @Test
    fun beforeAnyReportOwnedKindsAreOffAndTheRestUnsupported() =
        runTest {
            val health = combined(backgroundScope).health.value

            assertEquals(TrackerHealth.Off, health[TrackerKind.HEART_RATE])
            assertEquals(TrackerHealth.Off, health[TrackerKind.PPG_RAW])
            assertEquals(TrackerHealth.Unsupported, health[TrackerKind.GYROSCOPE])
        }

    @Test
    fun eachKindsHealthComesFromItsOwnerAndUnownedKindsAreUnsupported() =
        runTest {
            val combined = combined(backgroundScope)
            // Each part reports every kind, the owned ones and the others alike.
            samsung.healthState.value = allTrackers(TrackerHealth.Running)
            android.healthState.value = allTrackers(TrackerHealth.Failed(TrackerProblem.SERVICE_UNAVAILABLE))
            runCurrent()

            val health = combined.health.value
            assertEquals(TrackerHealth.Running, health[TrackerKind.HEART_RATE])
            assertEquals(TrackerHealth.Running, health[TrackerKind.EDA])
            assertEquals(TrackerHealth.Failed(TrackerProblem.SERVICE_UNAVAILABLE), health[TrackerKind.PPG_RAW])
            assertEquals(TrackerHealth.Unsupported, health[TrackerKind.GYROSCOPE])
        }
}

/** A [SensorTrackers] the test drives: readings are sent by hand, health is set by hand. */
private class ScriptedTrackers : SensorTrackers {
    private val pending = Channel<SensorReading>(Channel.UNLIMITED)
    val healthState = MutableStateFlow(allTrackers(TrackerHealth.Off))

    override val health: StateFlow<Map<TrackerKind, TrackerHealth>> = healthState

    fun send(reading: SensorReading) {
        pending.trySend(reading)
    }

    override fun readings(): Flow<SensorReading> = pending.receiveAsFlow()
}
