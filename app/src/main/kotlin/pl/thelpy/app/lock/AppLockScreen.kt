package pl.thelpy.app.lock

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Lock screen (T-071): covers the whole app while it is locked. Calm and neutral in every state (no error color, no
 * alarm wording); "Odblokuj" always reopens the system prompt.
 */
@Composable
internal fun AppLockScreen(
    state: AppLockUiState.Locked,
    onEvent: (AppLockEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val spacing = ThelpyTheme.spacing
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .testTag(APP_LOCK_SCREEN_TAG)
                .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.l),
        ) {
            Box(
                modifier =
                    Modifier
                        .background(colors.primaryContainer, ThelpyTheme.shapes.full)
                        .padding(spacing.l),
            ) {
                Icon(
                    imageVector = ThelpyIcons.Privacy,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(spacing.xxl),
                )
            }
            Text(
                text = stringResource(R.string.app_lock_title),
                style = ThelpyTheme.typography.headline,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(state.status.bodyRes()),
                style = ThelpyTheme.typography.body,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            ThelpyButton(
                text = stringResource(R.string.app_lock_action_unlock),
                onClick = { onEvent(AppLockEvent.UnlockClicked) },
                icon = ThelpyIcons.Privacy,
                fullWidth = true,
                modifier = Modifier.padding(top = spacing.s),
            )
        }
    }
}

/** Test tag of the lock screen's root. */
internal const val APP_LOCK_SCREEN_TAG = "app_lock_screen"

private fun LockStatus.bodyRes(): Int =
    when (this) {
        LockStatus.WAITING -> R.string.app_lock_body
        LockStatus.CANCELED -> R.string.app_lock_body_canceled
        LockStatus.LOCKED_OUT -> R.string.app_lock_body_locked_out
        LockStatus.LOCKED_OUT_PERMANENT -> R.string.app_lock_body_locked_out_permanent
        LockStatus.FAILED -> R.string.app_lock_body_failed
    }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun AppLockScreenPreview() {
    ThelpyTheme {
        AppLockScreen(state = AppLockUiState.Locked(LockStatus.WAITING), onEvent = {})
    }
}

@Preview(name = "locked out, light")
@Preview(name = "locked out, dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "locked out, font 2x", fontScale = 2f)
@Composable
private fun AppLockScreenLockedOutPreview() {
    ThelpyTheme {
        AppLockScreen(state = AppLockUiState.Locked(LockStatus.LOCKED_OUT), onEvent = {})
    }
}
