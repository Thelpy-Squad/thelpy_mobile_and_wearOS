package pl.thelpy.wear.arousal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.MessageSender
import pl.thelpy.wear.link.SentMessage
import java.io.File
import java.time.Duration

private const val STEP_MS = 30_000L
private const val BACKLOG = 300
private const val MODEL_NAME = "app_field"
private const val MODEL_VERSION = "step7-2026-11-25"

/** Arousal test: the verdict outbox (persisted, acked by t, resent after 60 s, kept 24 h, nearby phone only). */
@OptIn(ExperimentalCoroutinesApi::class)
internal class VerdictOutboxTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val clock = TestClock()
    private val sender = FakeMessageSender()
    private val t0: Long = clock.millis()
    private val modelDir: File get() = File(folder.root, "arousal-model")
    private val file: File get() = File(modelDir, VerdictOutbox.FILE_NAME)
    private val tempFile: File get() = File(modelDir, VerdictOutbox.FILE_NAME + ".tmp")

    private fun TestScope.outbox(sender: MessageSender = this@VerdictOutboxTest.sender): VerdictOutbox =
        VerdictOutbox(ArousalDirectory(modelDir), sender, clock, StandardTestDispatcher(testScheduler))

    private fun verdict(
        t: Long,
        p: Double? = 0.5,
    ): WireVerdict =
        WireVerdict(
            t = t,
            p = p,
            fired = false,
            worn = true,
            onWrist = true,
            imputed = 0,
            motion = 0.01,
            model = MODEL_NAME,
            version = MODEL_VERSION,
            computeMs = 10,
        )

    private fun decoded(message: SentMessage): List<WireVerdict> =
        ArousalVerdictCodec.decode(message.payload.encodeToByteArray()).orEmpty()

    @Test
    fun verdictsSurviveAReloadInANewInstance() =
        runTest {
            outbox().add(verdict(t0 + STEP_MS))
            outbox().add(verdict(t0))

            assertEquals(listOf(verdict(t0), verdict(t0 + STEP_MS)), outbox().pending())
            assertTrue(file.isFile)
        }

    @Test
    fun aSameTimeReplacesTheStoredVerdict() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0, p = 0.1))
            outbox.add(verdict(t0, p = 0.9))

            assertEquals(listOf(verdict(t0, p = 0.9)), outbox.pending())
        }

    @Test
    fun ackRemovesExactlyTheAckedTimesAndPersists() =
        runTest {
            val outbox = outbox()
            listOf(t0, t0 + STEP_MS, t0 + 2 * STEP_MS).forEach { outbox.add(verdict(it)) }

            assertTrue(outbox.acknowledge(listOf(t0 + STEP_MS)))
            assertFalse(outbox.acknowledge(listOf(t0 + STEP_MS)))
            assertEquals(listOf(t0, t0 + 2 * STEP_MS), outbox().pending().map { it.t })
        }

    @Test
    fun aGarbageAckIsIgnoredThroughTheRoute() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0))
            val route = VerdictAckRoute(outbox)

            assertEquals(ArousalPaths.ACK, route.path)
            assertFalse(route.onAck("not json".encodeToByteArray()))
            assertFalse(route.onAck(byteArrayOf(0xC3.toByte(), 0x28)))
            assertFalse(route.onAck("{}".encodeToByteArray()))
            assertEquals(listOf(verdict(t0)), outbox.pending())
            assertTrue(route.onAck(ArousalVerdictCodec.encodeAck(listOf(t0))))
        }

    @Test
    fun verdictsOlderThan24hAreDroppedOnceThePastTheRetention() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0))
            clock.advanceBy(Duration.ofHours(24))
            outbox.add(verdict(t0 + STEP_MS))
            assertEquals(2, outbox.pending().size)

            clock.advanceBy(Duration.ofMillis(1))
            outbox.add(verdict(t0 + 2 * STEP_MS))

            assertEquals(listOf(t0 + STEP_MS, t0 + 2 * STEP_MS), outbox.pending().map { it.t })
        }

    @Test
    fun aBacklogIsSentInMessagesOf120OldestFirst() =
        runTest {
            val outbox = outbox()
            repeat(BACKLOG) { outbox.add(verdict(t0 + it * STEP_MS)) }

            outbox.sendPending()

            val messages = sender.sent.map { decoded(it) }
            assertEquals(listOf(120, 120, 60), messages.map { it.size })
            assertEquals((0 until BACKLOG).map { t0 + it * STEP_MS }, messages.flatten().map { it.t })
        }

    @Test
    fun aSentVerdictIsResentOnlyAfterSixtySeconds() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0))
            outbox.sendPending()

            clock.advanceBy(Duration.ofSeconds(59))
            outbox.sendPending()
            assertEquals(1, sender.sent.size)

            clock.advanceBy(Duration.ofSeconds(1))
            outbox.sendPending()
            assertEquals(2, sender.sent.size)
            assertEquals(listOf(verdict(t0)), outbox.pending())
        }

    @Test
    fun noNearbyPhoneSendsNothingAndTheNextCallSendsAtOnce() =
        runTest {
            sender.nearbyNode = null
            val outbox = outbox()
            outbox.add(verdict(t0))

            outbox.sendPending()
            assertTrue(sender.sent.isEmpty())

            sender.nearbyNode = FakeMessageSender.PHONE
            outbox.sendPending()
            assertEquals(1, sender.sent.size)
        }

    @Test
    fun aRefusedSendIsNotCountedAndRetriedOnlyAfterSixtySeconds() =
        runTest {
            sender.acceptOnly = 0
            val outbox = outbox()
            outbox.add(verdict(t0))

            outbox.sendPending()
            assertTrue(sender.sent.isEmpty())
            assertEquals(0L, outbox.observeSent().first())

            sender.acceptOnly = null
            clock.advanceBy(Duration.ofSeconds(59))
            outbox.sendPending()
            assertTrue(sender.sent.isEmpty())

            clock.advanceBy(Duration.ofSeconds(1))
            outbox.sendPending()
            assertEquals(1, sender.sent.size)
            assertEquals(1L, outbox.observeSent().first())
        }

    @Test
    fun theSentCounterCountsAcceptedVerdictsAndSurvivesAReload() =
        runTest {
            val firstMessage = ArousalVerdictCodec.MAX_PER_MESSAGE
            val outbox = outbox()
            repeat(firstMessage + 1) { outbox.add(verdict(t0 + it * STEP_MS)) }
            sender.acceptOnly = 1

            outbox.sendPending()

            assertEquals(1, sender.sent.size)
            assertEquals(firstMessage.toLong(), outbox.observeSent().first())
            assertEquals(firstMessage.toLong(), outbox().observeSent().first())
            assertEquals(firstMessage + 1, outbox().pending().size)
        }

    @Test
    fun clearEmptiesTheOutboxAndTheCounterAndDeletesTheFile() =
        runTest {
            val outbox = outbox()
            repeat(3) { outbox.add(verdict(t0 + it * STEP_MS)) }
            outbox.sendPending()
            assertEquals(3L, outbox.observeSent().first())

            outbox.clear()

            assertTrue(outbox.pending().isEmpty())
            assertEquals(0L, outbox.observeSent().first())
            assertFalse(file.exists())
            assertFalse(tempFile.exists())
            assertEquals(0L, outbox().observeSent().first())
        }

    @Test
    fun aSecondSendWhileTheFirstRunsReturnsAtOnce() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0))
            sender.sendDelay = Duration.ofSeconds(1)

            val first = launch { outbox.sendPending() }
            runCurrent()
            val second = launch { outbox.sendPending() }
            second.join()

            assertTrue(sender.sent.isEmpty())
            first.join()
            assertEquals(1, sender.sent.size)
        }

    @Test
    fun writesLeaveNoTmpFileBehind() =
        runTest {
            outbox().add(verdict(t0))
            outbox().add(verdict(t0 + STEP_MS))

            assertTrue(file.isFile)
            assertFalse(tempFile.exists())
            assertEquals(listOf(VerdictOutbox.FILE_NAME), modelDir.list()?.toList())
        }

    @Test
    fun aCorruptFileStartsEmptyAndIsOverwrittenByTheNextWrite() =
        runTest {
            modelDir.mkdirs()
            file.writeText("{not json")
            assertTrue(outbox().pending().isEmpty())
            assertEquals(0L, outbox().observeSent().first())

            file.writeBytes(byteArrayOf(0xC3.toByte(), 0x28))
            assertTrue(outbox().pending().isEmpty())

            outbox().add(verdict(t0))

            assertEquals(listOf(verdict(t0)), outbox().pending())
        }

    @Test
    fun sendsGoOnlyToTheNearbyPhoneOnTheVerdictsPath() =
        runTest {
            val phone = FakeMessageSender(nearbyNode = "phone-node-a")
            val outbox = outbox(phone)
            outbox.add(verdict(t0))

            outbox.sendPending()

            assertEquals(listOf("phone-node-a"), phone.sent.map { it.nodeId })
            assertEquals(listOf(ArousalPaths.VERDICTS), phone.sent.map { it.path })
            assertTrue(phone.sentFiles.isEmpty())
        }
}
