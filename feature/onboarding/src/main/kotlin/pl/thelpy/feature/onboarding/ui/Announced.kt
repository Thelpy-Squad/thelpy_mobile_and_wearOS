package pl.thelpy.feature.onboarding.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/**
 * A status or error message that appears or changes while the screen is open (connection error, blocked
 * permission, watch status): TalkBack reads it as one unit (merged; buttons inside stay separate) and announces it
 * politely when it appears or changes.
 */
internal fun Modifier.announced(): Modifier = semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
