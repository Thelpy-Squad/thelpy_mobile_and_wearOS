package pl.thelpy.app.arousal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.VerdictStoreResult
import pl.thelpy.core.data.sensing.ModelMoments
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.core.testing.jvm.WearContractExamples
import java.time.Duration
import java.time.Instant

/**
 * The ingest of the watch's verdict messages, in every build (D-104): the golden fixtures byte for byte, garbage and
 * invalid verdicts (an invalid one is acked with its time, as the watch must drop it), failures and refusals (never
 * acked, never thrown), duplicates (acked again), and the decision after the ack: the newest fresh on-wrist alert that
 * every filter keeps becomes a moment, then the listeners hear the inserted times.
 */
@OptIn(ExperimentalCoroutinesApi::class) // advanceUntilIdle runs the decision the ingest launched.
class ModelVerdictIngestTest {
    private val fake = FakeArousalTestRepository()
    private val clock = TestClock(Instant.ofEpochMilli(T1 + ONE_MINUTE_MS))
    private val moments = RecordingModelMoments()
    private val heard = mutableListOf<List<Instant>>()
    private val listener = StoredVerdictsListener { heard += it }

    /** The ingest on the test's scope, so the decision runs under the test's scheduler. */
    private fun TestScope.ingest(
        repository: ArousalTestRepository = fake,
        listeners: Set<StoredVerdictsListener> = setOf(listener),
    ): ModelVerdictIngest = ModelVerdictIngest(repository, moments, listeners, clock, clock, this)

    @Test
    fun goldenMessageIsStoredAndTheGoldenAckIsSent() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest().onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) {
                acks += it
                true
            }

            assertEquals(setOf(Instant.ofEpochMilli(T0), Instant.ofEpochMilli(T1)), fake.verdicts.value.keys)
            assertEquals(1, acks.size)
            assertArrayEquals(WearContractExamples.read(ACK_FILE), acks.single())
        }

    @Test
    fun theOnWristFlagOfEachVerdictIsStored() =
        runTest {
            ingest().onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) { true }

            assertEquals(
                listOf(true, false),
                fake.verdicts.value
                    .toSortedMap()
                    .values
                    .map { it.onWrist },
            )
        }

    @Test
    fun theHeartRateOfEachVerdictIsStored() =
        runTest {
            ingest().onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) { true }

            assertEquals(
                listOf(72.4, null),
                fake.verdicts.value
                    .toSortedMap()
                    .values
                    .map { it.hrBpm },
            )
        }

    @Test
    fun garbageIsIgnoredWithoutAnAckOrAStore() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val garbage =
                listOf(
                    "not json at all",
                    """{"v":2,"verdicts":[]}""",
                    """{"v":1}""",
                    """{"v":1,"verdicts":[{"t":"soon"}]}""",
                    """{"v":1,"verdicts":[{"p":0.5,"fired":false}]}""",
                )

            garbage.forEach { text ->
                ingest().onVerdicts(NODE, text.encodeToByteArray()) {
                    acks += it
                    true
                }
            }
            advanceUntilIdle()

            assertTrue(acks.isEmpty())
            assertTrue(fake.verdicts.value.isEmpty())
            assertTrue(heard.isEmpty())
        }

    @Test
    fun invalidVerdictIsDroppedAndItsTimeIsAckedWithTheGoodOnes() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val payload = VerdictCodec.encode(listOf(wire(T0), wire(T0 + OFF_GRID_MS)))

            ingest().onVerdicts(NODE, payload) {
                acks += it
                true
            }

            assertEquals(setOf(Instant.ofEpochMilli(T0)), fake.verdicts.value.keys)
            assertArrayEquals(VerdictCodec.encodeAck(listOf(T0, T0 + OFF_GRID_MS)), acks.single())
        }

    @Test
    fun theAckKeepsTheElementOrderOfTheMessage() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val payload = VerdictCodec.encode(listOf(wire(T0 + OFF_GRID_MS), wire(T0)))

            ingest().onVerdicts(NODE, payload) {
                acks += it
                true
            }

            assertArrayEquals(VerdictCodec.encodeAck(listOf(T0 + OFF_GRID_MS, T0)), acks.single())
        }

    @Test
    fun aMessageOfOnlyInvalidVerdictsIsAckedSoTheWatchDropsThem() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest().onVerdicts(NODE, VerdictCodec.encode(listOf(wire(T0 + OFF_GRID_MS)))) {
                acks += it
                true
            }

            assertArrayEquals(VerdictCodec.encodeAck(listOf(T0 + OFF_GRID_MS)), acks.single())
            assertTrue(fake.verdicts.value.isEmpty())
        }

    @Test
    fun aBadElementWithoutAReadableTimeAmongGoodOnesIsNotAcked() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val good = """{"t":$T0,"p":0.5,"fired":false,"worn":true,"imputed":0,"model":"app_field","version":"v"}"""
            val payload = """{"v":1,"verdicts":[{"p":0.5},$good]}""".encodeToByteArray()

            ingest().onVerdicts(NODE, payload) {
                acks += it
                true
            }

            assertEquals(setOf(Instant.ofEpochMilli(T0)), fake.verdicts.value.keys)
            assertArrayEquals(VerdictCodec.encodeAck(listOf(T0)), acks.single())
        }

    @Test
    fun aBadNumberAmongGoodOnesIsStoredAroundAndAcked() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val bad = """{"t":$T1,"p":1e400,"fired":false,"worn":true,"imputed":0,"model":"app_field","version":"v"}"""
            val payload = """{"v":1,"verdicts":[$bad,${wireJson(T0)}]}""".encodeToByteArray()

            ingest().onVerdicts(NODE, payload) {
                acks += it
                true
            }

            assertEquals(setOf(Instant.ofEpochMilli(T0)), fake.verdicts.value.keys)
            assertArrayEquals(VerdictCodec.encodeAck(listOf(T1, T0)), acks.single())
        }

    @Test
    fun duplicateMessageIsAckedAgainWithTheSameTimes() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val payload = WearContractExamples.read(VERDICTS_FILE)

            ingest().onVerdicts(NODE, payload) {
                acks += it
                true
            }
            ingest().onVerdicts(NODE, payload) {
                acks += it
                true
            }

            assertEquals(2, acks.size)
            assertArrayEquals(acks[0], acks[1])
            assertEquals(2, fake.verdicts.value.size)
        }

    @Test
    fun aMessageDiscardedWithoutSensorConsentIsAckedAsHandledAndDecidesNothing() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest(DiscardingStore()).onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertArrayEquals(WearContractExamples.read(ACK_FILE), acks.single())
            assertTrue(moments.alerts.isEmpty())
            assertTrue(heard.isEmpty())
        }

    @Test
    fun aFailingStoreLeavesTheMessageUnackedAndDoesNotThrow() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest(FailingStore(fake)).onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) {
                acks += it
                true
            }

            assertTrue(acks.isEmpty())
            assertTrue(fake.verdicts.value.isEmpty())
        }

    @Test
    fun aRefusedStoreIsNeitherAckedNorDecided() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest(RefusingStore(fake)).onVerdicts(NODE, VerdictCodec.encode(firedBurst())) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertTrue(acks.isEmpty())
            assertTrue(fake.verdicts.value.isEmpty())
            assertTrue(moments.alerts.isEmpty())
            assertTrue(heard.isEmpty())
        }

    @Test
    fun withTheFieldTestOffAKeptAlertStillBecomesAMoment() =
        runTest {
            // D-104: the model runs in every build; the field-test flag only gates the debug extras.
            val off = FakeArousalTestRepository(enabled = false)
            val acks = mutableListOf<ByteArray>()

            ingest(off).onVerdicts(NODE, VerdictCodec.encode(firedBurst(END))) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertEquals(3, off.verdicts.value.size)
            assertEquals(1, acks.size)
            assertEquals(listOf(END), moments.alerts.map { it.first })
        }

    @Test
    fun aFailingDecisionDoesNotUndoTheStoreOrTheAckAndTheListenersStillRun() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest(UnreadableHistory(fake)).onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertEquals(setOf(Instant.ofEpochMilli(T0), Instant.ofEpochMilli(T1)), fake.verdicts.value.keys)
            assertEquals(1, acks.size)
            assertTrue(moments.alerts.isEmpty())
            assertEquals(1, heard.size)
        }

    @Test
    fun theAckIsSentBeforeTheMomentIsDecided() =
        runTest {
            var momentsAtAck: Int? = null

            ingest().onVerdicts(NODE, VerdictCodec.encode(firedBurst(END))) {
                momentsAtAck = moments.alerts.size
                true
            }

            assertEquals(0, momentsAtAck)
            assertTrue(moments.alerts.isEmpty())
            advanceUntilIdle()
            assertEquals(1, moments.alerts.size)
        }

    @Test
    fun aKeptAlertBecomesOneMomentNamedAfterTheModel() =
        runTest {
            val fired = firedBurst(END)
            val acks = mutableListOf<ByteArray>()

            ingest().onVerdicts(NODE, VerdictCodec.encode(fired)) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertArrayEquals(VerdictCodec.encodeAck(fired.map { it.t }), acks.single())
            assertEquals(listOf(END to "$MODEL_ID@$MODEL_VERSION"), moments.alerts)
        }

    @Test
    fun theListenersHearTheInsertedTimesAfterTheMoment() =
        runTest {
            val order = mutableListOf<String>()
            val recording = RecordingModelMoments { order += "moment" }
            val fired = firedBurst(END)

            ModelVerdictIngest(
                fake,
                recording,
                setOf(StoredVerdictsListener { order += "listener" }),
                clock,
                clock,
                this,
            ).onVerdicts(NODE, VerdictCodec.encode(fired)) { true }
            advanceUntilIdle()

            assertEquals(listOf("moment", "listener"), order)
        }

    @Test
    fun aListenerHearsWhatTheMessageInserted() =
        runTest {
            val fired = firedBurst(END)

            ingest().onVerdicts(NODE, VerdictCodec.encode(fired)) { true }
            advanceUntilIdle()

            assertEquals(listOf(fired.map { Instant.ofEpochMilli(it.t) }.toSet()), heard.map { it.toSet() })
        }

    @Test
    fun aFailingListenerDoesNotStopTheNextOne() =
        runTest {
            val failing = StoredVerdictsListener { error("survey failed") }

            ingest(listeners = linkedSetOf(failing, listener)).onVerdicts(NODE, VerdictCodec.encode(firedBurst(END))) {
                true
            }
            advanceUntilIdle()

            assertEquals(1, heard.size)
            assertEquals(1, moments.alerts.size)
        }

    @Test
    fun aResentKeptAlertIsAckedAgainAndMakesNoSecondMoment() =
        runTest {
            val payload = VerdictCodec.encode(firedBurst(END))
            val acks = mutableListOf<ByteArray>()
            val receiver = ingest()

            receiver.onVerdicts(NODE, payload) {
                acks += it
                true
            }
            advanceUntilIdle()
            receiver.onVerdicts(NODE, payload) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertEquals(2, acks.size)
            assertArrayEquals(acks[0], acks[1])
            assertEquals(1, moments.alerts.size)
        }

    @Test
    fun aBacklogAlertOlderThanFiveMinutesMakesNoMoment() =
        runTest {
            clock.setTo(END.plus(ModelVerdictIngest.FRESHNESS).plusSeconds(1))

            ingest().onVerdicts(NODE, VerdictCodec.encode(firedBurst(END))) { true }
            advanceUntilIdle()

            assertTrue(moments.alerts.isEmpty())
            assertEquals(1, heard.size)
        }

    @Test
    fun offWristFiredVerdictsMakeNoMoment() =
        runTest {
            val offWrist = firedBurst(END).map { it.copy(onWrist = false) }

            ingest().onVerdicts(NODE, VerdictCodec.encode(offWrist)) { true }
            advanceUntilIdle()

            assertTrue(moments.alerts.isEmpty())
        }

    @Test
    fun aSingleFiredStepIsDroppedByPersistence() =
        runTest {
            ingest().onVerdicts(NODE, VerdictCodec.encode(listOf(wire(END.toEpochMilli(), fired = true)))) { true }
            advanceUntilIdle()

            assertTrue(moments.alerts.isEmpty())
        }

    @Test
    fun aMovingWatchMutesTheAlert() =
        runTest {
            val moving = wire(END.minusSeconds(MOTION_LEAD_S).toEpochMilli(), motion = HIGH_MOTION)

            ingest().onVerdicts(NODE, VerdictCodec.encode(listOf(moving) + firedBurst(END))) { true }
            advanceUntilIdle()

            assertTrue(moments.alerts.isEmpty())
        }

    @Test
    fun aSecondBurstWithinTheCooldownMakesNoSecondMoment() =
        runTest {
            val later = END.plus(Duration.ofMinutes(CALM_MINUTES))
            val receiver = ingest()

            receiver.onVerdicts(NODE, VerdictCodec.encode(firedBurst(END))) { true }
            advanceUntilIdle()
            clock.setTo(later.plusMillis(ONE_MINUTE_MS))
            receiver.onVerdicts(NODE, VerdictCodec.encode(calmSteps(END, later) + firedBurst(later))) { true }
            advanceUntilIdle()

            assertEquals(listOf(END), moments.alerts.map { it.first })
        }

    /** A verdict as the watch sends it; a fired one is worn and has a probability, as the watch sets it. */
    private fun wire(
        t: Long,
        fired: Boolean = false,
        onWrist: Boolean = true,
        motion: Double? = null,
    ): WireVerdict =
        WireVerdict(
            t = t,
            p = 0.5,
            fired = fired,
            worn = true,
            onWrist = onWrist,
            imputed = 0,
            motion = motion,
            model = MODEL_ID,
            version = MODEL_VERSION,
            computeMs = 10,
        )

    /** A verdict as JSON text, for messages that the codec must read element by element. */
    private fun wireJson(t: Long): String =
        """{"t":$t,"p":0.5,"fired":false,"worn":true,"onWrist":true,"imputed":0,"model":"app_field","version":"v"}"""

    /** Three fired steps ending at [end] (the 30 s grid), the last one the first that persistence keeps. */
    private fun firedBurst(end: Instant = Instant.ofEpochMilli(T1)): List<WireVerdict> =
        listOf(end.minusSeconds(60), end.minusSeconds(30), end).map { wire(it.toEpochMilli(), fired = true) }

    /** Calm on-wrist steps after [from] and before the burst ending at [burstEnd], every 30 s. */
    private fun calmSteps(
        from: Instant,
        burstEnd: Instant,
    ): List<WireVerdict> =
        generateSequence(from.plusSeconds(STEP_S)) { it.plusSeconds(STEP_S) }
            .takeWhile { it < burstEnd.minusSeconds(BURST_SPAN_S) }
            .map { wire(it.toEpochMilli()) }
            .toList()

    /** Records each alert handed to the moments ([onAlert] runs first) and accepts it. */
    private class RecordingModelMoments(
        private val onAlert: () -> Unit = {},
    ) : ModelMoments {
        val alerts = mutableListOf<Pair<Instant, String>>()

        override suspend fun onModelAlert(
            alertAt: Instant,
            detectorVersion: String,
        ): Boolean {
            onAlert()
            alerts += alertAt to detectorVersion
            return true
        }
    }

    /** Without the sensor-data consent the repository stores nothing and still reports the verdicts handled. */
    private class DiscardingStore : ArousalTestRepository by FakeArousalTestRepository() {
        override suspend fun storeVerdicts(verdicts: List<ModelVerdict>): VerdictStoreResult =
            VerdictStoreResult(handled = verdicts.map { it.t }.distinct(), inserted = emptyList())
    }

    /** The store refuses the message, as during the quiet period after a delete-all: nothing is acked. */
    private class RefusingStore(
        fake: FakeArousalTestRepository,
    ) : ArousalTestRepository by fake {
        override suspend fun storeVerdicts(verdicts: List<ModelVerdict>): VerdictStoreResult =
            VerdictStoreResult(emptyList(), emptyList(), refused = true)
    }

    /** The store fails, as a database error would. */
    private class FailingStore(
        fake: FakeArousalTestRepository,
    ) : ArousalTestRepository by fake {
        override suspend fun storeVerdicts(verdicts: List<ModelVerdict>): VerdictStoreResult =
            error("database is locked")
    }

    /** The store works, but the decision cannot read the history of the verdicts. */
    private class UnreadableHistory(
        fake: FakeArousalTestRepository,
    ) : ArousalTestRepository by fake {
        override suspend fun verdictsBetween(
            from: Instant,
            until: Instant,
        ): List<ModelVerdict> = error("read failed")
    }

    private companion object {
        const val NODE = "watch-node"
        const val VERDICTS_FILE = "arousal-verdicts.example.json"
        const val ACK_FILE = "arousal-verdicts-ack.example.json"
        const val MODEL_ID = "app_field"
        const val MODEL_VERSION = "step7-2026-11-25"

        /** The two golden verdicts: the first worn and fired, the second not worn (see the fixture). */
        const val T0 = 1_764_331_230_000L
        const val T1 = 1_764_331_260_000L
        const val OFF_GRID_MS = 1_000L
        const val ONE_MINUTE_MS = 60_000L
        const val STEP_S = 30L
        const val BURST_SPAN_S = 60L

        /** A motion above the mute threshold (10.0), two minutes before the burst: inside the 10 min mute. */
        const val HIGH_MOTION = 25.0
        const val MOTION_LEAD_S = 120L

        /** The second burst comes 10 min after the first, inside the 30 min cooldown. */
        const val CALM_MINUTES = 10L

        /** The end of the fired burst of the decision tests; the clock is a minute later, so it is fresh. */
        val END: Instant = Instant.ofEpochMilli(T1)
    }
}
