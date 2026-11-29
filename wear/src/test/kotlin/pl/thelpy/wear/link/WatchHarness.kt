package pl.thelpy.wear.link

import kotlinx.coroutines.CoroutineScope
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.batch.FixedDeviceId
import pl.thelpy.wear.batch.SequentialIds
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.outbox.RawOutbox
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.ui.InMemoryPreferences
import java.time.Duration
import java.time.Instant

/**
 * The watch's send path on a [TestClock] (builder → outbox → link, with [FakeMessageSender]) driven the way the
 * sensing service drives it: a reading every 10 s, and after every closed batch `store` + a policy check (here the
 * awaited `maybeFlush()`, so each check's result is known). [scope] is the link's app scope (a test's
 * `backgroundScope`): marks and requested flushes run there.
 */
internal class WatchHarness(
    val clock: TestClock,
    val outbox: BatchOutbox,
    val rawOutbox: RawOutbox,
    scope: CoroutineScope,
    interval: SendIntervalSource = SendIntervalSource { Duration.ofMinutes(5) },
) {
    val sender = FakeMessageSender()
    val ids = SequentialIds()
    val builder = BatchBuilder(clock, FixedDeviceId("a7e3f1c2-58d4-4b9e-8f26-0d1c3e5b7a90"), ids)
    val lastSent = LastSentStore(InMemoryPreferences())
    val link = PhoneLink(outbox, rawOutbox, sender, clock, interval, ids, lastSent, scope)
    val acks = AckHandler(outbox, rawOutbox)

    /** Flush results of the checks made after closed batches, in order. */
    val results = mutableListOf<FlushResult>()

    /** Readings every 10 s from now until [until] (inclusive), starting with one at the current instant. */
    suspend fun collectUntil(until: Instant) {
        reading()
        while (clock.instant().isBefore(until)) {
            clock.advanceBy(STEP)
            reading()
        }
    }

    private suspend fun reading() {
        val closed = builder.add(HrReading(clock.instant(), ibiMs = listOf(800), ibiStatus = listOf(0))) ?: return
        outbox.enqueue(closed)
        results += link.maybeFlush()
    }

    private companion object {
        val STEP: Duration = Duration.ofSeconds(10)
    }
}
