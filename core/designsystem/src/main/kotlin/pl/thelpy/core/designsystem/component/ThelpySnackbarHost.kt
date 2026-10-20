package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C23 snackbar host (SPEC §4): Material [SnackbarHost] whose snackbars use [ThelpySnackbar] styling. Show messages
 * with `hostState.showSnackbar(message, actionLabel)` at the call site (e.g. "Zapisano moment z 14:32" + "Opisz").
 */
@Composable
public fun ThelpySnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        ThelpySnackbar(
            message = data.visuals.message,
            actionLabel = data.visuals.actionLabel,
            onAction = { data.performAction() },
        )
    }
}

/**
 * One Thelpy snackbar: `inverseSurface` container, small (8 dp) shape, `onInverseSurface` text and an underlined
 * action (not color only). Stateless, so it can be previewed and screenshot-tested without a host.
 */
@Composable
public fun ThelpySnackbar(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = ThelpyTheme.colors
    Snackbar(
        modifier = modifier,
        action =
            actionLabel?.let { label ->
                {
                    TextButton(onClick = onAction) {
                        Text(
                            text = label,
                            style = ThelpyTheme.typography.label,
                            color = colors.onInverseSurface,
                            textDecoration = TextDecoration.Underline,
                        )
                    }
                }
            },
        shape = ThelpyTheme.shapes.small,
        containerColor = colors.inverseSurface,
        contentColor = colors.onInverseSurface,
        actionContentColor = colors.onInverseSurface,
    ) {
        Text(text = message, style = ThelpyTheme.typography.bodySmall)
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpySnackbarPreview() {
    ThelpyPreviewBackdrop {
        ThelpySnackbar(message = "Zapisano moment z 14:32", actionLabel = "Opisz")
        ThelpySnackbar(message = "Zapisano ocenę na dziś")
    }
}
