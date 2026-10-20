package pl.thelpy.core.designsystem.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** True when the animator duration scale switches animations off (SPEC §3.3 "reduced motion"). */
internal fun isReducedMotion(animatorDurationScale: Float): Boolean = animatorDurationScale == 0f

internal fun ContentResolver.readReducedMotion(): Boolean =
    isReducedMotion(Settings.Global.getFloat(this, Settings.Global.ANIMATOR_DURATION_SCALE, 1f))

/**
 * Whether decorative animation ("breathing", transitions beyond state changes) must be disabled because the user set
 * `Settings.Global.ANIMATOR_DURATION_SCALE` to 0 (SPEC §3.3). Updates while composed if the setting changes.
 */
@Composable
public fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduced by remember(resolver) { mutableStateOf(resolver.readReducedMotion()) }
    DisposableEffect(resolver) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    reduced = resolver.readReducedMotion()
                }
            }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        reduced = resolver.readReducedMotion()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}
