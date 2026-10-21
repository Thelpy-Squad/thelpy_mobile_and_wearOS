package pl.thelpy.feature.onboarding.consents

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import pl.thelpy.core.model.Consents
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold
import pl.thelpy.feature.onboarding.ui.announced

/**
 * P07 route: owns the `POST_NOTIFICATIONS` request and the system-settings intent; the ViewModel stores the consents.
 * The permission state is checked again on every resume (the patient may come back from the system settings).
 */
@Composable
internal fun ConsentsScreenRoute(
    onBack: () -> Unit,
    onOpenDataInfo: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConsentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val requestNotifications =
        rememberNotificationPermissionRequest { granted ->
            viewModel.onEvent(ConsentsEvent.NotificationPermissionResult(granted))
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onEvent(ConsentsEvent.NotificationPermissionChecked(context.notificationsAllowed()))
    }
    ConsentsScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onNotificationsChange = { enabled ->
            if (enabled) requestNotifications() else viewModel.onEvent(ConsentsEvent.NotificationsOff)
        },
        onOpenNotificationSettings = context::openNotificationSettings,
        onOpenDataInfo = onOpenDataInfo,
        onBack = onBack,
        onNext = onNext,
        modifier = modifier,
    )
}

/**
 * P07 Zgody (SPEC §5.2): ToggleRows for notifications (turning it on asks for `POST_NOTIFICATIONS`), sensor data
 * (processed on the phone) and moment counters on the server; link "Co jest wysyłane" (→ P30). A blocked notification
 * permission is explained with a neutral banner and a link to the system settings.
 */
@Composable
internal fun ConsentsScreen(
    state: ConsentsUiState,
    onEvent: (ConsentsEvent) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenDataInfo: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_consents_title),
        onBack = onBack,
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_action_next),
                onClick = onNext,
                enabled = state is ConsentsUiState.Content,
                fullWidth = true,
            )
        },
    ) {
        Text(
            text = stringResource(R.string.onboarding_consents_intro),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
        )
        val content = state as? ConsentsUiState.Content
        val consents = content?.consents ?: Consents()
        Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap)) {
            ToggleRow(
                title = stringResource(R.string.onboarding_consent_notifications),
                description = stringResource(R.string.onboarding_consent_notifications_body),
                checked = consents.notifications,
                onCheckedChange = onNotificationsChange,
            )
            if (content?.notificationsBlocked == true) {
                ThelpyBanner(
                    text = stringResource(R.string.onboarding_consent_notifications_blocked),
                    modifier = Modifier.announced(),
                    tone = BannerTone.Neutral,
                )
                ThelpyButton(
                    text = stringResource(R.string.onboarding_consent_open_settings),
                    onClick = onOpenNotificationSettings,
                    variant = ThelpyButtonVariant.Text,
                    icon = ThelpyIcons.Settings,
                )
            }
            ToggleRow(
                title = stringResource(R.string.onboarding_consent_sensor_data),
                description = stringResource(R.string.onboarding_consent_sensor_data_body),
                checked = consents.sensorData,
                onCheckedChange = { onEvent(ConsentsEvent.SensorDataChanged(it)) },
            )
            ToggleRow(
                title = stringResource(R.string.onboarding_consent_moment_counters),
                description = stringResource(R.string.onboarding_consent_moment_counters_body),
                checked = consents.momentCounters,
                onCheckedChange = { onEvent(ConsentsEvent.MomentCountersChanged(it)) },
            )
        }
        ThelpyButton(
            text = stringResource(R.string.onboarding_consents_data_sent),
            onClick = onOpenDataInfo,
            variant = ThelpyButtonVariant.Text,
            icon = ThelpyIcons.Privacy,
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ConsentsScreenPreview() {
    ThelpyTheme {
        ConsentsScreen(
            state =
                ConsentsUiState.Content(
                    consents = Consents(notifications = false, sensorData = true, momentCounters = true),
                    notificationsBlocked = true,
                ),
            onEvent = {},
            onNotificationsChange = {},
            onOpenNotificationSettings = {},
            onOpenDataInfo = {},
            onBack = {},
            onNext = {},
        )
    }
}
