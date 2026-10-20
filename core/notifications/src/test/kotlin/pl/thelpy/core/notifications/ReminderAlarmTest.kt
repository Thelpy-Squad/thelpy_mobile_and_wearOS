package pl.thelpy.core.notifications

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Instant

/** One inexact alarm (no exact alarms, SPEC §11) aimed at [ReminderAlarmReceiver]. */
@RunWith(AndroidJUnit4::class)
class ReminderAlarmTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val alarm = ReminderAlarm(app)
    private val shadow = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val at: Instant = Instant.parse("2026-03-02T19:00:00Z")

    @Test
    fun scheduleAt_setsOneInexactWakeUpAlarm_replacingThePreviousOne() {
        alarm.scheduleAt(at.minusSeconds(3_600))
        alarm.scheduleAt(at)
        assertEquals(1, shadow.scheduledAlarms.size)
        val scheduled = requireNotNull(shadow.peekNextScheduledAlarm())
        assertEquals(at.toEpochMilli(), scheduled.triggerAtMs)
        assertEquals(ReminderAlarm.WINDOW_MS, scheduled.windowLengthMs)
        assertEquals(AlarmManager.RTC_WAKEUP, scheduled.type)
        val intent = shadowOf(scheduled.operation).savedIntent
        assertEquals(ReminderAlarmReceiver::class.java.name, intent.component?.className)
        assertEquals(ReminderAlarmReceiver.ACTION_REMINDER, intent.action)
    }

    @Test
    fun cancel_removesTheAlarm() {
        alarm.scheduleAt(at)
        alarm.cancel()
        assertNull(shadow.peekNextScheduledAlarm())
    }

    @Test
    fun lastHandled_isRemembered_andClearedWithTheAlarm() {
        assertNull(alarm.lastHandled)
        alarm.markHandled(at)
        assertEquals(at, ReminderAlarm(app).lastHandled)
        alarm.scheduleAt(at.plusSeconds(60))
        alarm.clear()
        assertNull(alarm.lastHandled)
        assertNull(shadow.peekNextScheduledAlarm())
    }
}
