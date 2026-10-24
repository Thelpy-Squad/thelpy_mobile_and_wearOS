package pl.thelpy.feature.settings.profile

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import pl.thelpy.core.model.WidgetType
import pl.thelpy.feature.settings.R
import pl.thelpy.feature.settings.ui.SettingsScaffold
import pl.thelpy.feature.settings.ui.SettingsSection

/**
 * P29 route: owns the `POST_NOTIFICATIONS` request, the screen-lock check and the system-settings intents; both checks
 * run again on every resume (the patient may come back from the system settings).
 */
@Composable
internal fun ProfileRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenMomentSettings: () -> Unit,
    onPairWatch: () -> Unit,
    onOpenDataInfo: () -> Unit,
    onOpenDelete: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val requestNotifications =
        rememberNotificationPermissionRequest { granted ->
            viewModel.onEvent(ProfileEvent.NotificationPermissionResult(granted))
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onEvent(ProfileEvent.NotificationPermissionChecked(context.notificationsAllowed()))
        viewModel.onEvent(ProfileEvent.DeviceLockChecked(context.hasDeviceLock()))
    }
    ProfileScreen(
        state = state,
        onEvent = viewModel::onEvent,
        actions =
            ProfileActions(
                onBack = onBack,
                onOpenHelp = onOpenHelp,
                onNotificationsChange = { enabled ->
                    if (enabled) requestNotifications() else viewModel.onEvent(ProfileEvent.NotificationsOff)
                },
                onOpenNotificationSettings = context::openNotificationSettings,
                onOpenSecuritySettings = context::openSecuritySettings,
                onOpenMomentSettings = onOpenMomentSettings,
                onPairWatch = onPairWatch,
                onOpenDataInfo = onOpenDataInfo,
                onOpenDelete = onOpenDelete,
            ),
        modifier = modifier,
    )
}

/** Navigation and platform callbacks of [ProfileScreen]. */
internal data class ProfileActions(
    val onBack: () -> Unit = {},
    val onOpenHelp: () -> Unit = {},
    val onNotificationsChange: (Boolean) -> Unit = {},
    val onOpenNotificationSettings: () -> Unit = {},
    val onOpenSecuritySettings: () -> Unit = {},
    val onOpenMomentSettings: () -> Unit = {},
    val onPairWatch: () -> Unit = {},
    val onOpenDataInfo: () -> Unit = {},
    val onOpenDelete: () -> Unit = {},
)

/**
 * P29 Profil i prywatność (SPEC §5.2): connected therapist, enabled widgets as locked rows, consents, the watch with
 * the sensor-data toggle, the link to P19, the app lock, the link to P30 and the destructive "Usuń wszystkie moje
 * dane" (→ P31). After the therapy ended (P32) a neutral banner says the data is read-only; everything here, delete
 * included, stays available. Stateless.
 */
@Composable
internal fun ProfileScreen(
    state: ProfileUiState,
    onEvent: (ProfileEvent) -> Unit,
    actions: ProfileActions,
    modifier: Modifier = Modifier,
) {
    val content = state as? ProfileUiState.Content
    SettingsScaffold(
        title = stringResource(R.string.settings_title_profile),
        onBack = actions.onBack,
        onOpenHelp = actions.onOpenHelp,
        modifier = modifier,
        content =
            content?.let {
                {
                    TherapySection(it)
                    if (it.widgets.isNotEmpty()) WidgetsSection(it.widgets)
                    ConsentsSection(it, onEvent, actions)
                    WatchSection(it, onEvent, actions)
                    SecuritySection(it, onEvent, actions)
                    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
                        ThelpyButton(
                            text = stringResource(R.string.settings_action_data_sent),
                            onClick = actions.onOpenDataInfo,
                            variant = ThelpyButtonVariant.Text,
                            icon = ThelpyIcons.Privacy,
                        )
                        ThelpyButton(
                            text = stringResource(R.string.settings_action_delete),
                            onClick = actions.onOpenDelete,
                            variant = ThelpyButtonVariant.Destructive,
                            fullWidth = true,
                        )
                    }
                }
            },
    )
}

@Composable
private fun TherapySection(state: ProfileUiState.Content) {
    SettingsSection(title = stringResource(R.string.settings_profile_therapy_title)) {
        if (state.therapyEnded) {
            ThelpyBanner(text = stringResource(R.string.settings_therapy_ended), tone = BannerTone.Neutral)
        }
        if (state.therapistName == null) {
            BodyText(stringResource(R.string.settings_profile_no_config), secondary = true)
        } else {
            BodyText(stringResource(R.string.settings_profile_therapist, state.therapistName))
        }
        state.alias?.let { BodyText(stringResource(R.string.settings_profile_alias, it), secondary = true) }
    }
}

@Composable
private fun WidgetsSection(widgets: List<WidgetType>) {
    SettingsSection(
        title = stringResource(R.string.settings_profile_widgets_title),
        description = stringResource(R.string.settings_profile_widgets_body),
    ) {
        widgets.forEach { widget ->
            ToggleRow(title = stringResource(widget.label()), checked = true, onCheckedChange = {}, locked = true)
        }
    }
}

@Composable
private fun ConsentsSection(
    state: ProfileUiState.Content,
    onEvent: (ProfileEvent) -> Unit,
    actions: ProfileActions,
) {
    SettingsSection(title = stringResource(R.string.settings_profile_consents_title)) {
        ToggleRow(
            title = stringResource(R.string.settings_consent_notifications),
            description = stringResource(R.string.settings_consent_notifications_body),
            checked = state.consents.notifications,
            onCheckedChange = actions.onNotificationsChange,
        )
        if (state.notificationsBlocked) {
            // Appears after the system refused the permission: announced, not only shown.
            ThelpyBanner(
                text = stringResource(R.string.settings_consent_notifications_blocked),
                tone = BannerTone.Neutral,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            ThelpyButton(
                text = stringResource(R.string.settings_open_system_settings),
                onClick = actions.onOpenNotificationSettings,
                variant = ThelpyButtonVariant.Text,
                icon = ThelpyIcons.Settings,
            )
        }
        ToggleRow(
            title = stringResource(R.string.settings_consent_moment_counters),
            description = stringResource(R.string.settings_consent_moment_counters_body),
            checked = state.consents.momentCounters,
            onCheckedChange = { onEvent(ProfileEvent.MomentCountersChanged(it)) },
        )
    }
}

@Composable
private fun WatchSection(
    state: ProfileUiState.Content,
    onEvent: (ProfileEvent) -> Unit,
    actions: ProfileActions,
) {
    SettingsSection(title = stringResource(R.string.settings_profile_watch_title)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        ) {
            Icon(
                imageVector = ThelpyIcons.Watch,
                contentDescription = null,
                tint = ThelpyTheme.colors.textSecondary,
                modifier = Modifier.size(WatchIconSize),
            )
            BodyText(
                text =
                    state.watchModel?.let { stringResource(R.string.settings_watch_connected, it) }
                        ?: stringResource(R.string.settings_watch_disconnected),
                secondary = state.watchModel == null,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.watchStale) {
            BodyText(text = stringResource(R.string.settings_watch_stale), secondary = true)
        }
        // P06 outside the onboarding (D-083): the only way back to pairing after "Pomiń na razie".
        ThelpyButton(
            text =
                stringResource(
                    if (state.watchModel == null) R.string.settings_watch_pair else R.string.settings_watch_pair_again,
                ),
            onClick = actions.onPairWatch,
            variant = ThelpyButtonVariant.Text,
            icon = ThelpyIcons.Watch,
        )
        ToggleRow(
            title = stringResource(R.string.settings_consent_sensor_data),
            description = stringResource(R.string.settings_consent_sensor_data_body),
            checked = state.consents.sensorData,
            onCheckedChange = { onEvent(ProfileEvent.SensorDataChanged(it)) },
        )
        if (state.showMomentSettings) {
            ThelpyButton(
                text = stringResource(R.string.settings_moment_settings),
                onClick = actions.onOpenMomentSettings,
                variant = ThelpyButtonVariant.Text,
                icon = ThelpyIcons.Settings,
            )
        }
    }
}

@Composable
private fun SecuritySection(
    state: ProfileUiState.Content,
    onEvent: (ProfileEvent) -> Unit,
    actions: ProfileActions,
) {
    SettingsSection(title = stringResource(R.string.settings_profile_security_title)) {
        ToggleRow(
            title = stringResource(R.string.settings_app_lock),
            description = stringResource(R.string.settings_app_lock_body),
            checked = state.appLockEnabled,
            onCheckedChange = { onEvent(ProfileEvent.AppLockChanged(it)) },
        )
        if (state.appLockEnabled && !state.deviceLockSet) {
            ThelpyBanner(
                text = stringResource(R.string.settings_app_lock_no_device_lock),
                tone = BannerTone.Neutral,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            ThelpyButton(
                text = stringResource(R.string.settings_set_device_lock),
                onClick = actions.onOpenSecuritySettings,
                variant = ThelpyButtonVariant.Text,
                icon = ThelpyIcons.Settings,
            )
        }
    }
}

@Composable
private fun BodyText(
    text: String,
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
) {
    Text(
        text = text,
        style = ThelpyTheme.typography.body,
        color = if (secondary) ThelpyTheme.colors.textSecondary else ThelpyTheme.colors.textPrimary,
        modifier = modifier,
    )
}

private val WatchIconSize = 20.dp

private fun WidgetType.label(): Int =
    when (this) {
        WidgetType.MOMENTS -> R.string.settings_widget_moments
        WidgetType.WELLBEING_RATING -> R.string.settings_widget_rating
        WidgetType.HOMEWORK -> R.string.settings_widget_homework
        else -> R.string.settings_widget_notes
    }

internal object ProfilePreviewData {
    /** Persona P-27 with the default config, a connected watch and the consents of a typical onboarding. */
    val default: ProfileUiState.Content =
        ProfileUiState.Content(
            therapistName = "Marta Wiśniewska",
            alias = "P-27",
            therapyEnded = false,
            widgets = listOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES),
            consents = Consents(notifications = true, sensorData = true, momentCounters = false),
            notificationsBlocked = false,
            watchModel = "Galaxy Watch8",
            appLockEnabled = true,
            deviceLockSet = true,
        )

    /** Notifications blocked by the system, no watch, no screen lock. */
    val attention: ProfileUiState.Content =
        default.copy(
            consents = Consents(notifications = false, sensorData = false, momentCounters = true),
            notificationsBlocked = true,
            watchModel = null,
            deviceLockSet = false,
        )

    /** P32: therapy ended; settings and delete stay available. */
    val therapyEnded: ProfileUiState.Content = default.copy(therapyEnded = true)

    /** The watch is connected but sent no data for a while (W-004). */
    val watchStale: ProfileUiState.Content = default.copy(watchStale = true)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ProfileScreenPreview() {
    ThelpyTheme {
        ProfileScreen(state = ProfilePreviewData.default, onEvent = {}, actions = ProfileActions())
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ProfileScreenAttentionPreview() {
    ThelpyTheme {
        ProfileScreen(state = ProfilePreviewData.attention, onEvent = {}, actions = ProfileActions())
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ProfileScreenWatchStalePreview() {
    ThelpyTheme {
        ProfileScreen(state = ProfilePreviewData.watchStale, onEvent = {}, actions = ProfileActions())
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ProfileScreenTherapyEndedPreview() {
    ThelpyTheme {
        ProfileScreen(state = ProfilePreviewData.therapyEnded, onEvent = {}, actions = ProfileActions())
    }
}
