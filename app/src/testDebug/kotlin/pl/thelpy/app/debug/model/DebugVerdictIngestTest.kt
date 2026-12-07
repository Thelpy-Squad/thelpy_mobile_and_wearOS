package pl.thelpy.app.debug.model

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
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.core.testing.jvm.WearContractExamples
import java.time.Instant

/**
 * The debug ingest of the watch's verdict messages: the golden fixtures byte for byte, garbage and invalid verdicts (an
 * invalid one is acked with its time, as the watch must drop it), failures and refusals (never acked, never thrown),
 * duplicates (acked again), and the decision, which runs after the ack on the ingest's scope.
 */
@OptIn(ExperimentalCoroutinesApi::class) // advanceUntilIdle runs the decision the ingest launched.
class DebugVerdictIngestTest {
    private val fake = FakeArousalTestRepository()
    private val clock = TestClock(Instant.ofEpochMilli(T1 + ONE_MINUTE_MS))
    private val switches = InMemoryModelSettingsStore()
    private val poster = RecordingSurveyPromptPoster()
    private val settings =
        FakeSettingsRepository(AppSettings(consents = Consents(notifications = true, sensorData = true)))

    /** The ingest on the test's scope, so the decision runs under the test's scheduler. */
    private fun TestScope.ingest(repository: ArousalTestRepository = fake): DebugVerdictIngest =
        DebugVerdictIngest(
            repository,
            ModelPromptEvaluator(
                repository,
                switches,
                PersonalOffsetSource(repository, switches, clock),
                settings,
                FakeConfigRepository(),
                poster,
                clock,
                clock,
            ),
            clock,
            this,
        )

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

            assertTrue(acks.isEmpty())
            assertTrue(fake.verdicts.value.isEmpty())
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
    fun aMessageDiscardedWithoutSensorConsentIsAckedAsHandled() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest(DiscardingStore()).onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) {
                acks += it
                true
            }

            assertArrayEquals(WearContractExamples.read(ACK_FILE), acks.single())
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
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun withTheArousalTestOffNothingIsStoredAckedOrDecided() =
        runTest {
            val acks = mutableListOf<ByteArray>()
            val off = FakeArousalTestRepository(enabled = false)

            ingest(off).onVerdicts(NODE, VerdictCodec.encode(firedBurst() + wire(T0 + OFF_GRID_MS))) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertTrue(acks.isEmpty())
            assertTrue(off.verdicts.value.isEmpty())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aFailingDecisionDoesNotUndoTheStoreOrTheAck() =
        runTest {
            val acks = mutableListOf<ByteArray>()

            ingest(UnreadableHistory(fake)).onVerdicts(NODE, WearContractExamples.read(VERDICTS_FILE)) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertEquals(setOf(Instant.ofEpochMilli(T0), Instant.ofEpochMilli(T1)), fake.verdicts.value.keys)
            assertEquals(1, acks.size)
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun theAckIsSentBeforeTheDecisionRuns() =
        runTest {
            val end = warsaw(2026, 11, 10, 12, 0)
            clock.setTo(end.plusMillis(ONE_MINUTE_MS))
            var promptedAtAck: Int? = null

            ingest().onVerdicts(NODE, VerdictCodec.encode(firedBurst(end))) {
                promptedAtAck = poster.shown.size
                true
            }

            assertEquals(0, promptedAtAck)
            assertTrue(poster.shown.isEmpty())
            advanceUntilIdle()
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun aKeptAlertIsStoredAckedAndPromptedOnce() =
        runTest {
            val end = warsaw(2026, 11, 10, 12, 0)
            clock.setTo(end.plusMillis(ONE_MINUTE_MS))
            val fired = firedBurst(end)
            val acks = mutableListOf<ByteArray>()

            ingest().onVerdicts(NODE, VerdictCodec.encode(fired)) {
                acks += it
                true
            }
            advanceUntilIdle()

            assertArrayEquals(VerdictCodec.encodeAck(fired.map { it.t }), acks.single())
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun aResentKeptAlertIsAckedAgainAndNotPromptedAgain() =
        runTest {
            val end = warsaw(2026, 11, 10, 12, 0)
            clock.setTo(end.plusMillis(ONE_MINUTE_MS))
            val payload = VerdictCodec.encode(firedBurst(end))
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
            assertEquals(1, poster.shown.size)
        }

    /** A verdict as the watch sends it; a fired one is worn and has a probability, as the watch sets it. */
    private fun wire(
        t: Long,
        fired: Boolean = false,
        onWrist: Boolean = true,
    ): WireVerdict =
        WireVerdict(
            t = t,
            p = 0.5,
            fired = fired,
            worn = true,
            onWrist = onWrist,
            imputed = 0,
            motion = null,
            model = "app_field",
            version = "step7-2026-11-25",
            computeMs = 10,
        )

    /** A verdict as JSON text, for messages that the codec must read element by element. */
    private fun wireJson(t: Long): String =
        """{"t":$t,"p":0.5,"fired":false,"worn":true,"onWrist":true,"imputed":0,"model":"app_field","version":"v"}"""

    /** Three fired steps ending at [end] (the 30 s grid), the last one the first that persistence keeps. */
    private fun firedBurst(end: Instant = Instant.ofEpochMilli(T1)): List<WireVerdict> =
        listOf(end.minusSeconds(60), end.minusSeconds(30), end).map { wire(it.toEpochMilli(), fired = true) }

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

        /** The two golden verdicts: the first worn and fired, the second not worn (see the fixture). */
        const val T0 = 1_764_331_230_000L
        const val T1 = 1_764_331_260_000L
        const val OFF_GRID_MS = 1_000L
        const val ONE_MINUTE_MS = 60_000L
    }
}
