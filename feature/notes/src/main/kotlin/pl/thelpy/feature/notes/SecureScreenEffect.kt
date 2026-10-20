package pl.thelpy.feature.notes

import androidx.compose.runtime.Composable
import pl.thelpy.core.designsystem.component.SecureScreen

/**
 * `FLAG_SECURE` on the private notes screens (SPEC §12: P24–P27, T-072): call it once in each of their routes.
 * Delegates to [SecureScreen], which counts overlapping screens during navigation.
 */
@Composable
internal fun SecureScreenEffect() {
    SecureScreen()
}
