package pl.thelpy.feature.onboarding.applock

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ToggleRow
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold
import pl.thelpy.feature.onboarding.ui.announced

/**
 * P08 route: checks whether the phone has a screen lock on every resume and opens the security settings; [onFinish]
 * leaves the onboarding once the completion flag is stored.
 */
@Composable
internal fun AppLockScreenRoute(
    onBack: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppLockViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentOnFinish by rememberUpdatedState(onFinish)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                AppLockEffect.Finished -> currentOnFinish()
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onEvent(AppLockEvent.DeviceLockChecked(context.hasDeviceLock()))
    }
    AppLockScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onOpenSecuritySettings = context::openSecuritySettings,
        onBack = onBack,
        modifier = modifier,
    )
}

/**
 * P08 Blokada aplikacji (SPEC §5.2): device lock / biometrics, default on. Without a screen lock on the phone a
 * neutral banner explains that the app cannot ask for unlocking and links to the security settings.
 */
@Composable
internal fun AppLockScreen(
    state: AppLockUiState,
    onEvent: (AppLockEvent) -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state as? AppLockUiState.Content
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_app_lock_title),
        onBack = onBack,
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_app_lock_finish),
                onClick = { onEvent(AppLockEvent.Finish) },
                enabled = content != null,
                loading = content?.finishing == true,
                fullWidth = true,
            )
        },
    ) {
        Text(
            text = stringResource(R.string.onboarding_app_lock_intro),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
        )
        ToggleRow(
            title = stringResource(R.string.onboarding_app_lock_toggle),
            description = stringResource(R.string.onboarding_app_lock_toggle_body),
            checked = content?.enabled ?: true,
            onCheckedChange = { onEvent(AppLockEvent.EnabledChanged(it)) },
        )
        if (content?.deviceLockSet == false) {
            ThelpyBanner(
                text = stringResource(R.string.onboarding_app_lock_no_device_lock),
                modifier = Modifier.announced(),
                tone = BannerTone.Neutral,
            )
            ThelpyButton(
                text = stringResource(R.string.onboarding_app_lock_set_device_lock),
                onClick = onOpenSecuritySettings,
                variant = ThelpyButtonVariant.Text,
                icon = ThelpyIcons.Privacy,
            )
        }
    }
}

private fun Context.hasDeviceLock(): Boolean = getSystemService(KeyguardManager::class.java)?.isDeviceSecure ?: false

private fun Context.openSecuritySettings() {
    try {
        startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Unit
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun AppLockScreenPreview() {
    ThelpyTheme {
        AppLockScreen(
            state = AppLockUiState.Content(enabled = true, deviceLockSet = false),
            onEvent = {},
            onOpenSecuritySettings = {},
            onBack = {},
        )
    }
}
