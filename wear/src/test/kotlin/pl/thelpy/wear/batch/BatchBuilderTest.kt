package pl.thelpy.wear.batch

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** W-006 / brief §3–§4: 60 s windows on the injected clock, empty windows, field mapping. */
class BatchBuilderTest {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")
    private val clock = TestClock(t0)
    private val ids = SequentialIds()
    private val builder = BatchBuilder(clock, FixedDeviceId(DEVICE_ID), ids)

    @Test
    fun readingsOfOneMinuteMakeOneBatchClosedByTheFirstCallAfterTheWindow() =
        runTest {
            assertNull(builder.add(hr(t0, 800)))
            clock.setTo(t0.plusMillis(59_999))
            assertNull(builder.add(hr(clock.instant(), 810)))
            assertNull(builder.closeIfDue())

            clock.setTo(t0.plusSeconds(60))
            val batch = checkNotNull(builder.add(hr(clock.instant(), 820)))

            assertEquals(UUID(0, 1), batch.batchId)
            assertEquals(DEVICE_ID, batch.deviceId)
            assertEquals(t0.plusSeconds(60), batch.sentAt)
            assertEquals(listOf(800, 810), batch.ibi.map { it.ms })

            // The reading at 08:01:00 opened the next window.
            clock.setTo(t0.plusSeconds(120))
            assertEquals(listOf(820), checkNotNull(builder.closeIfDue()).ibi.map { it.ms })
        }

    @Test
    fun windowsAreAlignedToWholeMinutesOfTheClock() =
        runTest {
            clock.setTo(t0.plusSeconds(45))
            builder.add(hr(clock.instant(), 800))

            clock.setTo(t0.plusSeconds(61))
            val batch = checkNotNull(builder.add(hr(clock.instant(), 801)))

            // The first window ran 08:00:45–08:01:00 (opened mid-minute), not 60 s from the first reading.
            assertEquals(t0.plusSeconds(60), batch.sentAt)
        }

    @Test
    fun emptyWindowsProduceNoBatch() =
        runTest {
            assertNull(builder.closeIfDue())
            repeat(5) {
                clock.advanceBy(Duration.ofSeconds(60))
                assertNull(builder.closeIfDue())
            }
            // A heart-rate data point without intervals carries no sample.
            builder.add(HrReading(clock.instant(), ibiMs = emptyList(), ibiStatus = emptyList()))
            clock.advanceBy(Duration.ofSeconds(60))
            assertNull(builder.closeIfDue())
            assertNull(builder.closeNow())
            assertEquals(0, ids.issued)
        }

    @Test
    fun aGapClosesTheOldWindowWithItsOwnEndTime() =
        runTest {
            builder.add(hr(t0.plusSeconds(10), 800))

            clock.setTo(t0.plus(Duration.ofMinutes(7)).plusSeconds(3))
            val batch = checkNotNull(builder.add(hr(clock.instant(), 900)))

            assertEquals(t0.plusSeconds(60), batch.sentAt)
            assertEquals(listOf(800), batch.ibi.map { it.ms })
            clock.advanceBy(Duration.ofSeconds(60))
            assertEquals(t0.plus(Duration.ofMinutes(8)), checkNotNull(builder.closeIfDue()).sentAt)
        }

    @Test
    fun everyIntervalGetsTheDataPointTimestampInListOrderWithItsStatus() =
        runTest {
            val ts = t0.plusMillis(12_345)
            builder.add(HrReading(ts, ibiMs = listOf(812, 1_650, 798, 0), ibiStatus = listOf(0, 1, 0, -1)))
            builder.add(HrReading(ts.plusSeconds(1), ibiMs = listOf(805), ibiStatus = listOf(0)))
            clock.advanceBy(Duration.ofSeconds(60))

            val batch = checkNotNull(builder.closeIfDue())

            // Nothing is filtered: implausible values and bad status flags go to the phone as they are.
            assertEquals(
                listOf(
                    IbiSample(ts, ms = 812, status = 0),
                    IbiSample(ts, ms = 1_650, status = 1),
                    IbiSample(ts, ms = 798, status = 0),
                    IbiSample(ts, ms = 0, status = -1),
                    IbiSample(ts.plusSeconds(1), ms = 805, status = 0),
                ),
                batch.ibi,
            )
        }

    @Test
    fun edaPassesValueAndStatusAndMotionIsReducedPerSecond() =
        runTest {
            builder.add(EdaReading(t0, value = 2.14f, status = 0))
            builder.add(EdaReading(t0.plusSeconds(1), value = 2.2f, status = 3))
            builder.add(AccelReading(t0, 0f, 0f, 1f))
            builder.add(AccelReading(t0.plusMillis(500), 0f, 0f, 3f))
            builder.add(AccelReading(t0.plusMillis(1_200), 0f, 0f, 9f))
            clock.advanceBy(Duration.ofSeconds(60))

            val batch = checkNotNull(builder.closeIfDue())

            assertEquals(listOf(EdaSample(t0, 2.14f, 0), EdaSample(t0.plusSeconds(1), 2.2f, 3)), batch.eda)
            assertEquals(listOf(MotionSample(t0, 1f), MotionSample(t0.plusSeconds(1), 0f)), batch.motion)
            assertEquals(emptyList<IbiSample>(), batch.ibi)
        }

    @Test
    fun nonFiniteValuesAreDroppedAndAnEdaPointWithoutStatusKeepsANullStatus() =
        runTest {
            builder.add(EdaReading(t0, value = Float.NaN, status = 0))
            builder.add(EdaReading(t0.plusMillis(250), value = Float.POSITIVE_INFINITY, status = 0))
            builder.add(EdaReading(t0.plusMillis(500), value = 2.15f, status = null))
            builder.add(AccelReading(t0, 0f, Float.NaN, 9.8f))
            builder.add(AccelReading(t0.plusMillis(100), Float.NEGATIVE_INFINITY, 0f, 9.8f))
            builder.add(AccelReading(t0.plusMillis(200), 0f, 0f, 9.8f))
            builder.add(hr(t0.plusSeconds(1), 800))
            clock.advanceBy(Duration.ofSeconds(60))

            val batch = checkNotNull(builder.closeIfDue())

            assertEquals(listOf(EdaSample(t0.plusMillis(500), 2.15f, status = null)), batch.eda)
            assertEquals(listOf(MotionSample(t0, 0f)), batch.motion)
            assertEquals(listOf(800), batch.ibi.map { it.ms })
            // Every value on the wire is finite, so the phone never rejects the batch as malformed.
            assertTrue(batch.eda.all { it.value.isFinite() } && batch.motion.all { it.variance.isFinite() })
        }

    @Test
    fun aStopAndStartInTheSameMinuteStartsAFreshWindowWithOnlyTheNewSamples() =
        runTest {
            builder.add(hr(t0.plusSeconds(5), 800))
            clock.setTo(t0.plusSeconds(30))
            val partial = checkNotNull(builder.closeNow())

            clock.setTo(t0.plusSeconds(40))
            assertNull(builder.add(hr(clock.instant(), 810)))
            clock.setTo(t0.plusSeconds(60))
            val rest = checkNotNull(builder.closeIfDue())

            assertEquals(listOf(800), partial.ibi.map { it.ms })
            assertEquals(listOf(810), rest.ibi.map { it.ms })
            assertEquals(t0.plusSeconds(60), rest.sentAt)
            assertNull(builder.closeNow())
        }

    @Test
    fun aClockSetBackDuringAStopDoesNotKeepAStaleWindowOpen() =
        runTest {
            builder.add(hr(t0.plusSeconds(5), 800))
            clock.setTo(t0.plusSeconds(30))
            checkNotNull(builder.closeNow())

            // The clock went back three minutes while collection was off.
            clock.setTo(t0.minus(Duration.ofMinutes(3)))
            builder.add(hr(clock.instant(), 810))
            clock.advanceBy(Duration.ofSeconds(60))

            assertEquals(t0.minus(Duration.ofMinutes(2)), checkNotNull(builder.closeIfDue()).sentAt)
        }

    @Test
    fun closeNowEmitsThePartialWindow() =
        runTest {
            builder.add(hr(t0, 800))
            clock.setTo(t0.plusSeconds(20))

            val batch = checkNotNull(builder.closeNow())

            assertEquals(t0.plusSeconds(20), batch.sentAt)
            clock.setTo(t0.plusSeconds(60))
            assertNull(builder.closeIfDue())
        }

    @Test
    fun hrReadingRejectsListsOfDifferentLength() {
        val failure = runCatching { HrReading(t0, ibiMs = listOf(800, 810), ibiStatus = listOf(0)) }

        assertEquals(IllegalArgumentException::class.java, failure.exceptionOrNull()?.javaClass)
    }

    private fun hr(
        ts: Instant,
        ms: Int,
    ) = HrReading(ts, ibiMs = listOf(ms), ibiStatus = listOf(0))

    private companion object {
        const val DEVICE_ID = "a7e3f1c2-58d4-4b9e-8f26-0d1c3e5b7a90"
    }
}

/** UUIDs 0-1, 0-2, … in order. */
internal class SequentialIds : UuidGenerator {
    var issued: Int = 0
        private set

    override fun next(): UUID = UUID(0, (++issued).toLong())
}

internal class FixedDeviceId(
    private val id: String,
) : DeviceIdStore {
    override suspend fun deviceId(): String = id

    override suspend fun forget() = Unit
}
