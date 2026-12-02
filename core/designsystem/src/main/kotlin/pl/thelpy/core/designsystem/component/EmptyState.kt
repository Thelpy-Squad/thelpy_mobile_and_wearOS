package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C21 empty state (SPEC §4): logo illustration, [title], optional [body] and an optional tonal action
 * ([actionLabel] → [onAction]). Copy is never blaming ("Nic tu jeszcze nie ma", not "Nie dodano…").
 */
@Composable
public fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = ThelpyTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = ThelpyTheme.spacing.xl, vertical = ThelpyTheme.spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
    ) {
        LogoIllustration(modifier = Modifier.padding(bottom = ThelpyTheme.spacing.s))
        Text(
            text = title,
            style = ThelpyTheme.typography.title,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (body != null) {
            Text(
                text = body,
                style = ThelpyTheme.typography.body,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null) {
            ThelpyButton(
                text = actionLabel,
                onClick = onAction,
                variant = ThelpyButtonVariant.Tonal,
                size = ThelpyButtonSize.Small,
            )
        }
    }
}

/**
 * The Thelpy logo as a decorative illustration (team artwork, `ds_thelpy_logo`, D-104): P01 and the C21 empty states.
 * Has no semantics (decorative).
 */
@Composable
public fun LogoIllustration(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ds_thelpy_logo),
        contentDescription = null,
        modifier = modifier.size(IllustrationSize),
    )
}

private val IllustrationSize = 120.dp

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun EmptyStatePreview() {
    ThelpyPreviewBackdrop {
        EmptyState(
            title = "Nic tu jeszcze nie ma",
            body = "Zadania od terapeuty pojawią się tutaj.",
            actionLabel = "Wróć do Dziś",
        )
    }
}
