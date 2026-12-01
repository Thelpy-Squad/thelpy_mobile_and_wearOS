package pl.thelpy.core.designsystem.component

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * Keeps `FLAG_SECURE` on the activity window while it is in the composition (SPEC §12: P11–P14, P16–P18, P24–P27):
 * no screenshots or screen recording, and Recents shows a blank thumbnail. Call it once in each private screen's route.
 * Dialogs and sheets opened from such a screen inherit the flag (Compose `SecureFlagPolicy.Inherit`).
 *
 * During navigation two screens are composed at once, so holders are counted per window and the flag is cleared only
 * when the last private screen leaves. Emits no UI.
 */
@Composable
public fun SecureScreen() {
    if (!LocalSecureScreens.current) return
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        window?.let(SecureWindows::acquire)
        onDispose { window?.let(SecureWindows::release) }
    }
}

/**
 * Whether [SecureScreen] sets `FLAG_SECURE`: always `true`, except in the demo build (D-103), which provides `false`
 * so the ZPI Day demo can be screen-recorded. Never `false` in a build that is shipped. A CompositionLocal on purpose:
 * one app-wide switch read by every private screen, instead of a parameter through all routes of every feature.
 */
@Suppress("CompositionLocalAllowlist")
public val LocalSecureScreens: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { true }

/** Reference count of [SecureScreen]s per window. Main thread only (composition effects). */
internal object SecureWindows {
    private val holders = WeakHashMap<Window, Int>()

    fun acquire(window: Window) {
        val count = holders[window] ?: 0
        if (count == 0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        holders[window] = count + 1
    }

    fun release(window: Window) {
        val count = holders[window] ?: return
        if (count > 1) {
            holders[window] = count - 1
        } else {
            holders.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
