package pl.thelpy.wear.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogContent
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import pl.thelpy.wear.R
import pl.thelpy.wear.moment.MarkMomentScreen
import pl.thelpy.wear.moment.MarkMomentUiState
import pl.thelpy.wear.sensing.TrackerProblem
import pl.thelpy.wear.sensing.statusText
import pl.thelpy.wear.ui.theme.ThelpyWearTheme
import pl.thelpy.wear.ui.theme.WearSpacing

/** Debug items of the status list; release builds add none. */
internal typealias DebugItems = ScalingLazyListScope.(info: DebugInfo, onSetSendInterval: (Long) -> Unit) -> Unit

private val NoDebugItems: DebugItems = { _, _ -> }

/**
 * Connects [StatusScreen] to [viewModel]; [onOpenPermissions] when the toggle needs permissions. Every start of the
 * screen (app opened, back from the permissions screen or the settings) is [StatusEvent.Opened]: restore + flush.
 */
@Composable
internal fun StatusRoute(
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier,
    debugItems: DebugItems = NoDebugItems,
    viewModel: StatusViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val currentOnOpenPermissions by rememberUpdatedState(onOpenPermissions)
    LifecycleStartEffect(viewModel) {
        viewModel.onEvent(StatusEvent.Opened)
        onStopOrDispose {}
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                StatusEffect.OpenPermissions -> currentOnOpenPermissions()
            }
        }
    }
    StatusScreen(state = state, onEvent = viewModel::onEvent, modifier = modifier, debugItems = debugItems)
}

/**
 * The watch's home screen (W-011): "Zbieraj dane", the status lines, tracker problems, "Oznacz moment" and
 * "Usuń dane z zegarka" with a confirmation, in a rotary-scrollable [ScalingLazyColumn]. Debug builds append
 * [debugItems]. Shows no sensor values and nothing about stress.
 */
@Composable
internal fun StatusScreen(
    state: StatusUiState,
    onEvent: (StatusEvent) -> Unit,
    modifier: Modifier = Modifier,
    listState: ScalingLazyListState = rememberScalingLazyListState(),
    debugItems: DebugItems = NoDebugItems,
) {
    if (state is StatusUiState.Content && state.momentSaved) {
        MarkMomentScreen(state = MarkMomentUiState.Saved, modifier = modifier.fillMaxSize())
        return
    }
    ScreenScaffold(scrollState = listState, modifier = modifier) { contentPadding ->
        // Rotary input scrolls the list (ScalingLazyColumn's default rotary behavior).
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = contentPadding,
        ) {
            item(key = "title") { ListHeader { Text(stringResource(R.string.status_title)) } }
            if (state is StatusUiState.Content) {
                statusItems(state, onEvent)
                state.debug?.let { info ->
                    debugItems(info) { minutes -> onEvent(StatusEvent.SetSendInterval(minutes)) }
                }
            }
        }
    }
    if (state is StatusUiState.Content) {
        DeleteConfirmationDialog(
            visible = state.confirmDelete,
            onConfirm = { onEvent(StatusEvent.ConfirmDelete) },
            onDismiss = { onEvent(StatusEvent.DismissDelete) },
        )
    }
}

private fun ScalingLazyListScope.statusItems(
    state: StatusUiState.Content,
    onEvent: (StatusEvent) -> Unit,
) {
    item(key = "collect") {
        SwitchButton(
            checked = state.collecting,
            onCheckedChange = { onEvent(StatusEvent.SetCollecting(it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.status_collect)) },
        )
    }
    item(key = "measuring") {
        StatusLine(stringResource(if (state.measuring) R.string.status_measuring_on else R.string.status_measuring_off))
    }
    item(key = "phone") {
        StatusLine(
            stringResource(if (state.phoneConnected) R.string.status_phone_connected else R.string.status_phone_none),
        )
    }
    item(key = "last_sent") {
        StatusLine(stringResource(R.string.status_last_sent, state.lastSent ?: stringResource(R.string.status_never)))
    }
    item(key = "pending") { StatusLine(stringResource(R.string.status_pending, state.pending)) }
    state.trackerProblems.forEach { problem ->
        item(key = "problem_$problem") { ProblemLine(problem) }
    }
    if (state.needsPermissions) {
        item(key = "permissions_text") { ProblemText(stringResource(R.string.status_permissions_needed)) }
        item(key = "permissions_button") {
            FilledTonalButton(
                onClick = { onEvent(StatusEvent.GrantPermissions) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.status_grant_permissions)) },
            )
        }
    }
    item(key = "mark") {
        Button(
            onClick = { onEvent(StatusEvent.MarkMoment) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.mark_moment_button)) },
        )
    }
    item(key = "delete") {
        FilledTonalButton(
            onClick = { onEvent(StatusEvent.RequestDelete) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.status_delete)) },
        )
    }
}

@Composable
private fun StatusLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ProblemLine(
    problem: TrackerProblem,
    modifier: Modifier = Modifier,
) {
    ProblemText(stringResource(problem.statusText()), modifier)
}

/** A calm hint (primary green, never an error color). */
@Composable
private fun ProblemText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(horizontal = WearSpacing.s),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
    )
}

/** "Usunąć dane z zegarka?" with confirm / cancel; [DeleteConfirmationContent] is the same content without a window. */
@Composable
internal fun DeleteConfirmationDialog(
    visible: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val confirm = stringResource(R.string.status_delete_confirm)
    val dismiss = stringResource(R.string.status_delete_dismiss)
    AlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(stringResource(R.string.status_delete_title)) },
        text = { Text(stringResource(R.string.status_delete_text)) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = onConfirm,
                modifier = Modifier.semantics { contentDescription = confirm },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = onDismiss,
                modifier = Modifier.semantics { contentDescription = dismiss },
            )
        },
    )
}

/** The delete confirmation's content (screenshots: a dialog window is not part of the activity's capture). */
@Composable
internal fun DeleteConfirmationContent(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val confirm = stringResource(R.string.status_delete_confirm)
    val dismiss = stringResource(R.string.status_delete_dismiss)
    AlertDialogContent(
        modifier = modifier,
        title = { Text(stringResource(R.string.status_delete_title)) },
        text = { Text(stringResource(R.string.status_delete_text)) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = onConfirm,
                modifier = Modifier.semantics { contentDescription = confirm },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = onDismiss,
                modifier = Modifier.semantics { contentDescription = dismiss },
            )
        },
    )
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun StatusScreenPreview() {
    ThelpyWearTheme {
        StatusScreen(
            state =
                StatusUiState.Content(
                    collecting = true,
                    measuring = true,
                    phoneConnected = true,
                    lastSent = "14:05",
                    pending = 3,
                ),
            onEvent = {},
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun DeleteConfirmationPreview() {
    ThelpyWearTheme {
        DeleteConfirmationContent(onConfirm = {}, onDismiss = {})
    }
}
