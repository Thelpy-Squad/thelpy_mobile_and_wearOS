package pl.thelpy.wear.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import pl.thelpy.wear.R
import pl.thelpy.wear.ui.theme.ThelpyWearTheme
import pl.thelpy.wear.ui.theme.WearSpacing

/**
 * Asks the system permission dialogs one group after another ([PermissionPlan.nextStep]) once the user tapped
 * "Dalej", then tells [viewModel] that everything was asked; [onDone] when it is finished or the user goes back.
 * Every start (for example back from the app settings) re-checks a denial.
 */
@Composable
internal fun PermissionsRoute(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PermissionsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val currentOnDone by rememberUpdatedState(onDone)
    var step by rememberSaveable { mutableIntStateOf(NOT_STARTED) }
    var answers by rememberSaveable { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers++ }

    fun askAfter(index: Int) {
        val next = PermissionPlan.nextStep(viewModel.steps, index) { context.isGranted(it) }
        if (next == null) {
            step = NOT_STARTED
            viewModel.onEvent(PermissionsEvent.AllAsked)
        } else {
            step = next
            launcher.launch(viewModel.steps[next].permissions.toTypedArray())
        }
    }

    LaunchedEffect(answers) {
        if (answers > 0 && step != NOT_STARTED) askAfter(step)
    }
    LaunchedEffect(viewModel) {
        viewModel.onEvent(PermissionsEvent.Opened)
        viewModel.effects.collect { effect ->
            when (effect) {
                PermissionsEffect.Done -> currentOnDone()
            }
        }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onEvent(PermissionsEvent.Resumed)
        onStopOrDispose {}
    }

    PermissionsScreen(
        state = state,
        onContinue = { askAfter(NOT_STARTED) },
        onOpenSettings = { context.openAppSettings() },
        onBack = onDone,
        modifier = modifier,
    )
}

/** Explanation of the permission groups before the system dialogs, or the calm denial state with the settings link. */
@Composable
internal fun PermissionsScreen(
    state: PermissionsUiState,
    onContinue: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    listState: ScalingLazyListState = rememberScalingLazyListState(),
) {
    ScreenScaffold(scrollState = listState, modifier = modifier) { contentPadding ->
        ScalingLazyColumn(
            modifier = Modifier.fillMaxWidth(),
            state = listState,
            contentPadding = contentPadding,
        ) {
            when (state) {
                is PermissionsUiState.Explain -> {
                    item(key = "title") { ListHeader { Text(stringResource(R.string.permissions_title)) } }
                    item(key = "intro") { CenteredText(stringResource(R.string.permissions_intro)) }
                    state.groups.forEach { group ->
                        item(key = group.name) { GroupExplanation(group) }
                    }
                    item(key = "continue") {
                        Button(
                            onClick = onContinue,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.permissions_continue)) },
                        )
                    }
                }

                PermissionsUiState.Denied -> {
                    item(key = "denied_title") {
                        ListHeader {
                            Text(
                                stringResource(R.string.permissions_denied_title),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    item(key = "denied_text") { CenteredText(stringResource(R.string.permissions_denied_text)) }
                    item(key = "settings") {
                        Button(
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.permissions_open_settings)) },
                        )
                    }
                    item(key = "back") {
                        FilledTonalButton(
                            onClick = onBack,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.permissions_back)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupExplanation(
    group: PermissionGroup,
    modifier: Modifier = Modifier,
) {
    val (title, text) = group.texts()
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = WearSpacing.s),
        verticalArrangement = Arrangement.spacedBy(WearSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun CenteredText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(horizontal = WearSpacing.s),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

private fun PermissionGroup.texts(): Pair<Int, Int> =
    when (this) {
        PermissionGroup.SENSORS -> {
            R.string.permissions_sensors_title to R.string.permissions_sensors_text
        }

        PermissionGroup.BACKGROUND -> {
            R.string.permissions_background_title to R.string.permissions_background_text
        }

        PermissionGroup.ACTIVITY -> {
            R.string.permissions_activity_title to R.string.permissions_activity_text
        }

        PermissionGroup.NOTIFICATIONS -> {
            R.string.permissions_notifications_title to R.string.permissions_notifications_text
        }
    }

private fun Context.isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** The app's page in the system settings, where a denied permission can be granted later. */
private fun Context.openAppSettings() {
    val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (
        @Suppress("SwallowedException") e: ActivityNotFoundException,
    ) {
        // No settings page on this watch: the denial text still says where to look.
    }
}

private const val NOT_STARTED = -1

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun PermissionsExplainPreview() {
    ThelpyWearTheme {
        PermissionsScreen(
            state = PermissionsUiState.Explain(PermissionGroup.entries),
            onContinue = {},
            onOpenSettings = {},
            onBack = {},
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun PermissionsDeniedPreview() {
    ThelpyWearTheme {
        PermissionsScreen(state = PermissionsUiState.Denied, onContinue = {}, onOpenSettings = {}, onBack = {})
    }
}
