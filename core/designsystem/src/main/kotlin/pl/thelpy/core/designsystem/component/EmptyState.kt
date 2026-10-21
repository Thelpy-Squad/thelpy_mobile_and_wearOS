package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C21 empty state (SPEC §4): leaf illustration, [title], optional [body] and an optional tonal action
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
        LeafIllustration(modifier = Modifier.padding(bottom = ThelpyTheme.spacing.s))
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
 * Decorative leaf illustration (SPEC §3.3): an organic `primaryContainer` circle, a `secondary` leaf and one `accent`
 * dot. No faces, no people. Has no semantics (decorative).
 */
@Composable
public fun LeafIllustration(modifier: Modifier = Modifier) {
    val colors = ThelpyTheme.colors
    Canvas(modifier = modifier.size(IllustrationSize)) {
        val u = size.minDimension / GRID
        drawCircle(color = colors.primaryContainer, radius = 44 * u, center = Offset(60 * u, 64 * u))
        val leaf =
            Path().apply {
                moveTo(36 * u, 94 * u)
                quadraticTo(26 * u, 46 * u, 90 * u, 28 * u)
                quadraticTo(96 * u, 84 * u, 36 * u, 94 * u)
                close()
            }
        drawPath(path = leaf, color = colors.secondary)
        drawLine(
            color = colors.primaryContainer,
            start = Offset(36 * u, 94 * u),
            end = Offset(80 * u, 40 * u),
            strokeWidth = 3 * u,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.secondary,
            start = Offset(36 * u, 94 * u),
            end = Offset(28 * u, 104 * u),
            strokeWidth = 4 * u,
            cap = StrokeCap.Round,
        )
        drawCircle(color = colors.accent, radius = 6 * u, center = Offset(98 * u, 92 * u))
    }
}

/** Illustration drawn on a 120 × 120 unit grid. */
private const val GRID = 120f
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
