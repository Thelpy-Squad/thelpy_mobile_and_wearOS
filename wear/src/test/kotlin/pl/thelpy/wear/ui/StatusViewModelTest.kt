package pl.thelpy.wear.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.batch.DataStoreDeviceIdStore
import pl.thelpy.wear.batch.SequentialIds
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.LastSentStore
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.link.SendIntervalSource
import pl.thelpy.wear.moment.DefaultMarkMoment
import pl.thelpy.wear.moment.FakeHaptics
import pl.thelpy.wear.moment.MarkMomentViewModel
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.outbox.OutboxDatabase
import pl.thelpy.wear.outbox.RawDirectory
import pl.thelpy.wear.outbox.RawOutbox
import pl.thelpy.wear.outbox.batchEndingAt
import pl.thelpy.wear.raw.BatteryLevelSource
import pl.thelpy.wear.raw.RawRecorder
import pl.thelpy.wear.sensing.TrackerHealth
import pl.thelpy.wear.sensing.TrackerKind
import pl.thelpy.wear.sensing.TrackerProblem
import pl.thelpy.wear.sensing.allTrackers
import pl.thelpy.wear.service.CollectionController
import pl.thelpy.wear.service.CollectionSettings
import pl.thelpy.wear.service.DefaultDeleteWatchData
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.UUID

/**
 * W-011: the status screen's state and actions on the real controller, settings, outbox and link (Room in memory on
 * the test scheduler), with the service, trackers, Data Layer and phone lookup faked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
internal class StatusViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = TestClock(Instant.parse("2026-10-23T12:05:00Z"))
    private val database =
        Room
            .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OutboxDatabase::class.java)
            .setQueryCoroutineContext(dispatcher)
            .allowMainThreadQueries()
            .build()
    private val outbox = BatchOutbox(database.outboxDao(), clock)
    private val rawFolder =
        File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "raw-${UUID.randomUUID()}")
    private val rawOutbox = RawOutbox(database.outboxDao(), clock, RawDirectory(rawFolder))
    private val rawRecorder =
        RawRecorder(
            clock,
            BatteryLevelSource {
                null
            },
            rawOutbox,
            RawDirectory(rawFolder),
            SequentialIds(),
            Dispatchers.Unconfined,
        )
    private val sender = FakeMessageSender()
    private val ids = SequentialIds()
    private val preferences = InMemoryPreferences()
    private val lastSent = LastSentStore(preferences)
    private val appScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val link =
        PhoneLink(
            outbox,
            rawOutbox,
            sender,
            clock,
            SendIntervalSource { Duration.ofMinutes(5) },
            ids,
            lastSent,
            appScope,
        )
    private val deviceIds = DataStoreDeviceIdStore(preferences, ids)
    private val builder = BatchBuilder(clock, deviceIds, ids)
    private val settings = CollectionSettings(preferences)
    private val permissions = FakeSensingPermissions()
    private val starter = FakeServiceStarter()
    private val trackers = HealthOnlyTrackers()
    private val phone = FakePhonePresence()
    private val haptics = FakeHaptics()
    private var marks = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        appScope.cancel()
        Dispatchers.resetMain()
        database.close()
    }

    private fun viewModel(
        debug: DebugTools? = null,
        link: PhoneLink = this.link,
    ): StatusViewModel {
        val markMoment = DefaultMarkMoment(link, haptics)
        return StatusViewModel(
            controller = CollectionController(settings, permissions, starter),
            settings = settings,
            outbox = outbox,
            link = link,
            trackers = trackers,
            phone = phone,
            markMoment = {
                marks++
                markMoment()
            },
            deleteWatchData = DefaultDeleteWatchData(builder, rawRecorder, link, deviceIds),
            debugTools = Optional.ofNullable(debug),
        )
    }

    private fun TestScope.content(viewModel: StatusViewModel): StatusUiState.Content {
        runCurrent()
        return viewModel.state.value as StatusUiState.Content
    }

    private fun TestScope.subscribe(viewModel: StatusViewModel) {
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
    }

    @Test
    fun startsCalmWithNothingSentAndNothingPending() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            subscribe(viewModel)

            assertEquals(
                StatusUiState.Content(
                    collecting = false,
                    measuring = false,
                    phoneConnected = true,
                    lastSent = null,
                    pending = 0,
                ),
                content(viewModel),
            )
        }

    @Test
    fun theToggleStartsAndStopsTheCollection() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            subscribe(viewModel)

            viewModel.onEvent(StatusEvent.SetCollecting(true))
            assertTrue(content(viewModel).collecting)
            assertTrue(starter.running)
            assertTrue(settings.enabled.first())

            viewModel.onEvent(StatusEvent.SetCollecting(false))
            assertFalse(content(viewModel).collecting)
            assertFalse(starter.running)
        }

    @Test
    fun theToggleWithoutPermissionsOpensThePermissionsScreen() =
        runTest(dispatcher) {
            permissions.missing = listOf("android.permission.ACTIVITY_RECOGNITION")
            val viewModel = viewModel()
            subscribe(viewModel)
            val effects = mutableListOf<StatusEffect>()
            backgroundScope.launch { viewModel.effects.collect { effects += it } }

            viewModel.onEvent(StatusEvent.SetCollecting(true))
            runCurrent()

            assertEquals(listOf(StatusEffect.OpenPermissions), effects)
            assertFalse(starter.running)
            val state = content(viewModel)
            assertTrue(state.collecting)
            assertTrue(state.needsPermissions)
        }

    @Test
    fun measuringAndTrackerProblemsComeFromTheTrackersHealth() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            subscribe(viewModel)

            trackers.health.value =
                allTrackers(TrackerHealth.Running) +
                (TrackerKind.EDA to TrackerHealth.Failed(TrackerProblem.DEVELOPER_MODE)) +
                (TrackerKind.ACCELEROMETER to TrackerHealth.Failed(TrackerProblem.DEVELOPER_MODE))
            val state = content(viewModel)

            assertTrue(state.measuring)
            assertEquals(listOf(TrackerProblem.DEVELOPER_MODE), state.trackerProblems)

            trackers.health.value = allTrackers(TrackerHealth.Off)
            assertFalse(content(viewModel).measuring)
        }

    @Test
    fun openingRestoresTheCollectionAndFlushesWithLastSendInWarsawTime() =
        runTest(dispatcher) {
            settings.setEnabled(true)
            outbox.enqueue(batchEndingAt(clock.instant(), id = 1))
            outbox.enqueue(batchEndingAt(clock.instant(), id = 2))
            val viewModel = viewModel()
            subscribe(viewModel)
            assertEquals(2, content(viewModel).pending)

            viewModel.onEvent(StatusEvent.Opened)
            val state = content(viewModel)

            assertTrue(starter.running)
            assertEquals(2, sender.sent.count { it.path == WatchPaths.SENSOR_BATCH })
            // 12:05 UTC is 14:05 in Warsaw (CEST); batches wait for the phone's ack, so they still count as pending.
            assertEquals("14:05", state.lastSent)
            assertEquals(2, state.pending)
        }

    @Test
    fun theLastSendIsStillShownAfterTheAppRestarts() =
        runTest(dispatcher) {
            outbox.enqueue(batchEndingAt(clock.instant(), id = 1))
            link.flush()

            // A new process: new link and screen over the same settings file (W-012).
            val restarted =
                PhoneLink(
                    outbox,
                    rawOutbox,
                    sender,
                    clock,
                    SendIntervalSource { Duration.ofMinutes(5) },
                    ids,
                    lastSent,
                    appScope,
                )
            val viewModel = viewModel(link = restarted)
            subscribe(viewModel)

            assertEquals("14:05", content(viewModel).lastSent)
        }

    @Test
    fun theDeleteConfirmationClearsTheWatchDataOnlyWhenConfirmed() =
        runTest(dispatcher) {
            outbox.enqueue(batchEndingAt(clock.instant(), id = 1))
            link.flush()
            outbox.enqueueMark(MomentMarkEvent(id = ids.next(), ts = clock.instant()))
            val viewModel = viewModel()
            subscribe(viewModel)

            viewModel.onEvent(StatusEvent.RequestDelete)
            assertTrue(content(viewModel).confirmDelete)
            viewModel.onEvent(StatusEvent.DismissDelete)
            assertFalse(content(viewModel).confirmDelete)
            assertEquals(2, content(viewModel).pending)
            assertEquals("14:05", content(viewModel).lastSent)

            viewModel.onEvent(StatusEvent.RequestDelete)
            viewModel.onEvent(StatusEvent.ConfirmDelete)
            val state = content(viewModel)
            assertFalse(state.confirmDelete)
            assertEquals(0, state.pending)
            assertNull(state.lastSent)
            assertEquals(emptyList<Any>(), outbox.pendingBatches())
            assertEquals(emptyList<Any>(), outbox.pendingMarks())
        }

    @Test
    fun markingConfirmsOnceThenReturnsToTheList() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            subscribe(viewModel)

            viewModel.onEvent(StatusEvent.MarkMoment)
            viewModel.onEvent(StatusEvent.MarkMoment)
            assertTrue(content(viewModel).momentSaved)
            assertEquals(1, marks)
            assertEquals(1, haptics.confirmations)
            assertEquals(1, sender.sent.count { it.path == WatchPaths.MOMENT_MARK })

            advanceTimeBy(MarkMomentViewModel.CONFIRMATION_MILLIS + 1)
            assertFalse(content(viewModel).momentSaved)
        }

    @Test
    fun thePhoneIsLookedUpOnOpenAndThenEveryThirtySeconds() =
        runTest(dispatcher) {
            phone.nearby = false
            val viewModel = viewModel()
            subscribe(viewModel)
            assertFalse(content(viewModel).phoneConnected)
            assertEquals(1, phone.checks)

            phone.nearby = true
            advanceTimeBy(StatusViewModel.PHONE_CHECK_INTERVAL.toMillis() - 1)
            assertFalse(content(viewModel).phoneConnected)
            advanceTimeBy(2)
            assertTrue(content(viewModel).phoneConnected)
            assertEquals(2, phone.checks)
        }

    @Test
    fun debugToolsAddTheirInfoAndTakeTheSendInterval() =
        runTest(dispatcher) {
            val info = DebugInfo(emptyMap(), droppedBatches = 2, droppedMarks = 1, sendIntervalMinutes = 5)
            val tools = RecordingDebugTools(info)
            val viewModel = viewModel(debug = tools)
            subscribe(viewModel)

            assertEquals(info, content(viewModel).debug)
            viewModel.onEvent(StatusEvent.SetSendInterval(1))
            runCurrent()
            assertEquals(listOf(1L), tools.intervals)
        }

    @Test
    fun withoutDebugToolsThereIsNoDebugInfo() =
        runTest(dispatcher) {
            val viewModel = viewModel(debug = null)
            subscribe(viewModel)
            viewModel.onEvent(StatusEvent.SetSendInterval(1))

            assertEquals(null, content(viewModel).debug)
        }

    private class RecordingDebugTools(
        private val info: DebugInfo,
    ) : DebugTools {
        val intervals = mutableListOf<Long>()

        override fun observe(): Flow<DebugInfo> = flowOf(info)

        override suspend fun setSendIntervalMinutes(minutes: Long) {
            intervals += minutes
        }

        override fun androidx.wear.compose.foundation.lazy.ScalingLazyListScope.debugItems(
            info: DebugInfo,
            onSetSendInterval: (Long) -> Unit,
        ) = Unit
    }
}
