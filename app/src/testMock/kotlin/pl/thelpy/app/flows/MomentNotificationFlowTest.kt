package pl.thelpy.app.flows

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.mock.sensors.SensorScenario
import pl.thelpy.app.mock.sensors.SimulatedSensorSource
import pl.thelpy.app.mock.sensors.SimulationPace
import pl.thelpy.app.mock.sensors.awaitDetectionIdle
import pl.thelpy.app.mock.sensors.prepareSimulatedDetection
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.Consents
import pl.thelpy.core.notifications.MomentLaterReceiver
import pl.thelpy.core.notifications.ThelpyNotifier
import java.time.Clock
import java.time.LocalTime
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

/**
 * T-063 on the real app graph (mock flavor): a simulated watch episode → `DetectionWorker` → the P15 notification →
 * its "Opisz teraz" deep link opens P16 for that moment. Quiet hours are switched off (equal start and end) so the
 * test does not depend on the time of day it runs at.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class MomentNotificationFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var configRepository: ConfigRepository

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var sensorRepository: SensorRepository

    @Inject lateinit var momentRepository: MomentRepository

    @Inject lateinit var simulator: SimulatedSensorSource

    @Inject lateinit var workManager: WorkManager

    @Inject lateinit var clock: Clock

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Before
    fun setUp() {
        hiltRule.inject()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun simulatedMomentAsksThroughANotificationThatOpensP16() {
        var deepLink: Intent? = null
        runTest(timeout = 5.minutes) {
            sessionRepository.link("K7M4QX").getOrThrow()
            configRepository.refresh().getOrThrow()
            settingsRepository.update {
                it.copy(
                    consents = Consents(notifications = true, sensorData = true),
                    quietHoursStart = LocalTime.MIDNIGHT,
                    quietHoursEnd = LocalTime.MIDNIGHT,
                )
            }
            prepareSimulatedDetection(sensorRepository, settingsRepository, configRepository, clock)

            simulator.play(SensorScenario.THREE_MOMENTS, SimulationPace.ACCELERATED)
            workManager.awaitDetectionIdle()

            // Episodes 150, 95 and 10 minutes ago: all three are stored, only the one younger than 15 minutes asks.
            val moments = momentRepository.moments.first()
            assertEquals(3, moments.size)
            val prompt = momentPrompts().single()
            val open = shadowOf(prompt.contentIntent).savedIntent
            assertEquals("thelpy://moment/${moments.first().id}", open.dataString)
            assertEquals(app.packageName, open.`package`)
            val (describe, later) = prompt.actions.toList()
            assertEquals("Opisz teraz", describe.title.toString())
            assertEquals(open.dataString, shadowOf(describe.actionIntent).savedIntent.dataString)
            assertEquals("Później", later.title.toString())
            deepLink = open
        }

        // The deep link of our own package opens P16 of that moment in MainActivity. The notification adds NEW_TASK,
        // which makes Navigation restart the task; ActivityScenario cannot follow that, so the link is sent without it.
        val intent = Intent(Intent.ACTION_VIEW, checkNotNull(deepLink).data, app, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            await(hasText("Opis momentu") and isHeading())
            await(hasText("Z zegarka"))
            await(hasText("Zapisz") and hasClickAction())
            await(hasText("Opiszę później") and hasClickAction())
        }
    }

    @Test
    fun laterDismissesTheNotificationAndKeepsTheMomentToDescribe() =
        runTest(timeout = 5.minutes) {
            val moment = momentRepository.markNow()
            ThelpyNotifier(app).showMomentPrompt(moment.id)
            val later = momentPrompts().single().actions[1]

            later.actionIntent.send()
            shadowOf(Looper.getMainLooper()).idle()

            assertTrue(momentPrompts().isEmpty())
            assertEquals(listOf(moment.id), momentRepository.moments.first().map { it.id })
            val receiver = app.packageManager.getReceiverInfo(ComponentName(app, MomentLaterReceiver::class.java), 0)
            assertFalse(receiver.exported)
        }

    private fun momentPrompts(): List<Notification> =
        notifications.allNotifications.filter { it.channelId == ThelpyNotifier.CHANNEL_MOMENTS }

    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
