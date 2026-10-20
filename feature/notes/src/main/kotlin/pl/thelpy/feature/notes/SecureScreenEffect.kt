package pl.thelpy.feature.notes

import androidx.compose.runtime.Composable

/**
 * Hook for `FLAG_SECURE` on the private screens (SPEC §12: P24–P27). A placeholder until the security task applies the
 * flag to all of them at once; keeping the call in each screen marks it as one of those screens.
 */
@Composable
internal fun SecureScreenEffect() {
    // Intentionally empty (PLAN T-050 "FLAG_SECURE hook placeholder").
}
