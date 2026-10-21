package pl.thelpy.core.notifications

import android.app.Application
import android.app.Notification
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.DarkThelpyColors
import pl.thelpy.core.designsystem.theme.LightThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyColors

/**
 * T-081/T-082: notifications are tinted with the `primary` token of the current theme (calm green, never red or the
 * system default), the public lock-screen version included. The resource mirrors [ThelpyColors]; this keeps it in sync.
 */
@RunWith(AndroidJUnit4::class)
class NotificationColorTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun light_accentIsThePrimaryToken() {
        assertAccent(LightThelpyColors)
    }

    @Test
    @Config(qualifiers = "night")
    fun dark_accentIsThePrimaryToken() {
        assertAccent(DarkThelpyColors)
    }

    private fun assertAccent(tokens: ThelpyColors) {
        val primary = tokens.primary.toArgb()
        assertEquals(primary, app.getColor(R.color.notification_accent))
        val notifier = ThelpyNotifier(app)
        val notifications: List<Notification> =
            listOf(
                notifier.ratingReminder(),
                notifier.taskReminder("t-1", "Oddech 4-7-8"),
                notifier.momentPrompt("m-1"),
            )
        notifications.forEach { notification ->
            assertEquals(primary, notification.color)
            assertEquals(primary, notification.publicVersion.color)
            assertNotEquals(tokens.error.toArgb(), notification.color)
        }
    }
}
