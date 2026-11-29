package pl.thelpy.wear.arousal

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import kotlin.time.Duration.Companion.minutes

private const val STEP_MS = 30_000L
private const val BACKLOG = 300
private const val MODEL_NAME = "app_field"
private const val MODEL_VERSION = "step7-2026-11-25"

/** 48 h of 30 s steps. */
private const val STEPS_48_H = 5760

/** Arousal test: the verdict outbox (log, acked by t, resent with backoff, kept 24 h, nearby phone only). */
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
    private val sentFile: File get() = File(modelDir, VerdictOutbox.SENT_FILE_NAME)
    private val sentTempFile: File get() = File(modelDir, VerdictOutbox.SENT_FILE_NAME + ".tmp")
    private val legacyFile: File get() = File(modelDir, VerdictOutbox.LEGACY_FILE_NAME)

    private fun TestScope.outbox(
        sender: MessageSender = this@VerdictOutboxTest.sender,
        io: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
    ): VerdictOutbox = VerdictOutbox(ArousalDirectory(modelDir), sender, clock, backgroundScope, io)

    private fun at(step: Int): Long = t0 + step * STEP_MS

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
    fun verdictsAndTheSentCountSurviveAReloadInANewInstance() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0 + STEP_MS))
            outbox.add(verdict(t0))
            outbox.sendPending()

            assertEquals(listOf(verdict(t0), verdict(t0 + STEP_MS)), outbox().pending())
            assertEquals(2L, outbox().observeSent().first())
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
    fun ackRemovesExactlyTheAckedTimes() =
        runTest {
            val outbox = outbox()
            listOf(t0, t0 + STEP_MS, t0 + 2 * STEP_MS).forEach { outbox.add(verdict(it)) }

            assertTrue(outbox.acknowledge(listOf(t0 + STEP_MS)))
            assertFalse(outbox.acknowledge(listOf(t0 + STEP_MS)))
            assertEquals(listOf(t0, t0 + 2 * STEP_MS), outbox.pending().map { it.t })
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
            repeat(BACKLOG) { outbox.add(verdict(at(it))) }

            outbox.sendPending()

            val messages = sender.sent.map { decoded(it) }
            assertEquals(listOf(120, 120, 60), messages.map { it.size })
            assertEquals((0 until BACKLOG).map { at(it) }, messages.flatten().map { it.t })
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
    fun anAcceptedVerdictIsResentAtEachBackoffStepUpToTenMinutes() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0))
            outbox.sendPending()

            // The wait after the 1st, 2nd, ... accepted send: 1, 2, 4, 8, then 10 min (capped), and 10 min again.
            val waits = listOf(60L, 120L, 240L, 480L, 600L, 600L)
            waits.forEachIndexed { index, wait ->
                clock.advanceBy(Duration.ofSeconds(wait - 1))
                outbox.sendPending()
                assertEquals(index + 1, sender.sent.size)

                clock.advanceBy(Duration.ofSeconds(1))
                outbox.sendPending()
                assertEquals(index + 2, sender.sent.size)
            }
        }

    @Test
    fun aRefusedSendIsTriedEverySixtySecondsAndTheBackoffDoesNotGrow() =
        runTest {
            sender.acceptOnly = 0
            val attemptsAt = mutableListOf<Long>()
            val counting =
                object : MessageSender by sender {
                    override suspend fun send(
                        nodeId: String,
                        path: String,
                        payload: ByteArray,
                    ): Boolean {
                        attemptsAt += clock.millis()
                        return sender.send(nodeId, path, payload)
                    }
                }
            val outbox = outbox(counting)
            outbox.add(verdict(t0))

            repeat(4) {
                outbox.sendPending()
                clock.advanceBy(Duration.ofSeconds(60))
            }
            assertEquals(List(4) { t0 + it * 60_000L }, attemptsAt)
            assertTrue(sender.sent.isEmpty())

            sender.acceptOnly = null
            outbox.sendPending()
            assertEquals(1, sender.sent.size)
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
    fun aVerdictWaitsForThePhoneAndIsSentWhenItReturnsWithoutAnotherSendCall() =
        runTest {
            sender.nearbyNode = null
            val outbox = outbox()
            outbox.add(verdict(t0))

            outbox.sendPending()
            runCurrent()
            assertTrue(sender.sent.isEmpty())
            assertEquals(1, sender.reachabilityListeners.value)

            sender.phoneReturns()
            runCurrent()
            assertEquals(listOf(verdict(t0)), decoded(sender.sent.single()))
            assertEquals(0, sender.reachabilityListeners.value)

            // The listener has ended, so the next time the phone is away it is watched again.
            sender.nearbyNode = null
            outbox.add(verdict(t0 + STEP_MS))
            outbox.sendPending()
            runCurrent()
            assertEquals(1, sender.reachabilityListeners.value)
        }

    @Test
    fun aSecondSendWhileWatchingForThePhoneAddsNoSecondListener() =
        runTest {
            sender.nearbyNode = null
            val outbox = outbox()
            outbox.add(verdict(t0))

            outbox.sendPending()
            runCurrent()
            outbox.sendPending()
            runCurrent()

            assertEquals(1, sender.reachabilityListeners.value)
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
            repeat(firstMessage + 1) { outbox.add(verdict(at(it))) }
            sender.acceptOnly = 1

            outbox.sendPending()

            assertEquals(1, sender.sent.size)
            assertEquals(firstMessage.toLong(), outbox.observeSent().first())
            assertEquals(firstMessage.toLong(), outbox().observeSent().first())
            assertEquals(firstMessage + 1, outbox().pending().size)
        }

    @Test
    fun aSendWithThreeAcceptedMessagesStoresTheTotalInTheCounterFile() =
        runTest {
            val outbox = outbox()
            repeat(BACKLOG) { outbox.add(verdict(at(it))) }

            outbox.sendPending()

            assertEquals(3, sender.sent.size)
            assertEquals(BACKLOG.toString(), sentFile.readText())
            assertFalse(sentTempFile.exists())
            assertEquals(BACKLOG.toLong(), outbox().observeSent().first())
        }

    @Test
    fun clearEmptiesTheOutboxAndTheCounterAndDeletesTheFile() =
        runTest {
            val outbox = outbox()
            repeat(3) { outbox.add(verdict(at(it))) }
            outbox.sendPending()
            assertEquals(3L, outbox.observeSent().first())

            outbox.clear()

            assertTrue(outbox.pending().isEmpty())
            assertEquals(0L, outbox.observeSent().first())
            assertFalse(file.exists())
            assertFalse(tempFile.exists())
            assertFalse(sentFile.exists())
            assertEquals(0L, outbox().observeSent().first())
        }

    @Test
    fun clearDeletesTheLogAndTheCounterWithTheirTempFilesAndTheLegacyFile() =
        runTest {
            val outbox = outbox()
            outbox.add(verdict(t0))
            outbox.sendPending()
            listOf(tempFile, sentTempFile, legacyFile).forEach { it.writeText("left over") }

            outbox.clear()

            assertEquals(emptyList<String>(), modelDir.list()?.toList())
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
    fun aCorruptLogStartsEmptyAndTheNextWriteStillSurvives() =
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
    fun aTornLastLineIsIgnoredOnReloadAndTheOtherVerdictsAreKept() =
        runTest {
            outbox().add(verdict(t0))
            outbox().add(verdict(t0 + STEP_MS))
            file.appendText("""{"t":12""")

            assertEquals(listOf(verdict(t0), verdict(t0 + STEP_MS)), outbox().pending())
        }

    @Test
    fun aVerdictAddedAfterATornLineSurvivesTheNextReload() =
        runTest {
            outbox().add(verdict(t0))
            file.appendText("""{"t":12""")

            outbox().add(verdict(t0 + STEP_MS))

            assertEquals(listOf(verdict(t0), verdict(t0 + STEP_MS)), outbox().pending())
        }

    @Test
    fun aLeftoverTempFileAndTheLegacyFileAreDeletedOnLoad() =
        runTest {
            modelDir.mkdirs()
            tempFile.writeText("left over")
            legacyFile.writeText("""{"verdicts":[]}""")

            outbox().pending()

            assertFalse(tempFile.exists())
            assertFalse(legacyFile.exists())
        }

    @Test
    fun aVerdictLineStaysUnder230Bytes() {
        val wire = verdict(t0, p = 0.4371829051234567).copy(motion = 0.012345678901234567)
        val line = ArousalVerdictCodec.json.encodeToString(WireVerdict.serializer(), wire).encodeToByteArray()

        assertTrue("${line.size} bytes", line.size < 230)
    }

    @Test
    fun aLineWrittenBeforeHrBpmExistedStillLoadsWithNoHeartRate() =
        runTest {
            modelDir.mkdirs()
            val previousBuild =
                """{"t":$t0,"p":0.5,"fired":false,"worn":true,"onWrist":true,"imputed":0,"motion":0.01,""" +
                    """"model":"$MODEL_NAME","version":"$MODEL_VERSION","computeMs":10}"""
            file.writeText(previousBuild + "\n")

            assertEquals(listOf(verdict(t0)), outbox().pending())
        }

    @Test
    fun writesLeaveTheLogLinesIntactAndOneLinePerVerdict() =
        runTest {
            outbox().add(verdict(t0))
            outbox().add(verdict(t0 + STEP_MS))

            assertEquals(2, file.readLines().size)
        }

    @Test
    fun ackingAllOf300CompactsTheLogAndAReloadShowsNoneOfThem() =
        runTest {
            val outbox = outbox()
            repeat(BACKLOG) { outbox.add(verdict(at(it))) }
            assertEquals(BACKLOG, file.readLines().size)

            assertTrue(outbox.acknowledge((0 until BACKLOG).map { at(it) }))

            assertTrue(file.readLines().size <= VerdictOutbox.COMPACT_SLACK)
            assertFalse(tempFile.exists())
            assertTrue(outbox().pending().isEmpty())
        }

    @Test
    fun ackedVerdictsMayComeBackAfterAReloadBecauseAcksAreNotWritten() =
        runTest {
            val outbox = outbox()
            repeat(30) { outbox.add(verdict(at(it))) }
            assertTrue(outbox.acknowledge((0 until 10).map { at(it) }))
            assertEquals(20, outbox.pending().size)

            // 30 lines is not more than 2 * 20 + 120: no rewrite, so a restart reads the 10 acked verdicts again.
            assertEquals((0 until 30).map { at(it) }, outbox().pending().map { it.t })
        }

    @Test
    fun fortyEightHoursAwayFromThePhoneKeepsTheLogBounded() =
        runTest(timeout = 10.minutes) {
            val outbox = outbox(io = UnconfinedTestDispatcher(testScheduler))
            var largest = 0L
            var compactions = 0
            var lines = 0
            repeat(STEPS_48_H) { step ->
                if (step > 0) clock.advanceBy(Duration.ofMillis(STEP_MS))
                outbox.add(verdict(at(step)))

                val before = lines
                lines = file.useLines { it.count() }
                if (lines < before) compactions++
                val live = outbox.pending().size
                val bound = 2 * live + VerdictOutbox.COMPACT_SLACK + 1
                assertTrue("step $step: $lines lines, $live live", lines <= bound)
                largest = maxOf(largest, file.length())
            }

            assertTrue("largest log $largest bytes", largest <= 1_500_000L)
            assertTrue("$compactions compactions", compactions <= 3)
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
