package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Card container of the content components: `surface` (or [containerColor]) with a 1 dp `outline` border and the
 * medium (16 dp) shape, no elevation (SPEC §3.3). Clickable when [onClick] is set.
 */
@Composable
internal fun ContentCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = ThelpyTheme.colors.surface,
    contentColor: Color = ThelpyTheme.colors.textPrimary,
    content: @Composable () -> Unit,
) {
    val shape = ThelpyTheme.shapes.medium
    val border = BorderStroke(ThelpyTheme.sizes.border, ThelpyTheme.colors.outline)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            content = content,
        )
    }
}

/** Round badge with an icon (card headers). Decorative: the title next to it carries the meaning. */
@Composable
internal fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = ThelpyTheme.colors.primaryContainer,
    iconColor: Color = ThelpyTheme.colors.onPrimaryContainer,
) {
    Box(
        modifier =
            modifier
                .size(IconBadgeSize)
                .background(containerColor, ThelpyTheme.shapes.full),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(IconSize))
    }
}

/** Small pill with a caption and an optional leading icon; text always present (state is never color only). */
@Composable
internal fun StatusTag(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = ThelpyTheme.colors.surfaceMuted,
    contentColor: Color = ThelpyTheme.colors.textPrimary,
) {
    Row(
        modifier =
            modifier
                .background(containerColor, ThelpyTheme.shapes.full)
                .padding(horizontal = ThelpyTheme.spacing.s, vertical = ThelpyTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(TagIconSize),
            )
        }
        Text(text = text, style = ThelpyTheme.typography.caption, color = contentColor)
    }
}

/**
 * Small tonal pill action inside cards (40 dp high, 48 dp touch target). Mirrors the C01 Tonal/Small button so the
 * content components do not depend on T-013; swap for `ThelpyButton` once both are merged.
 */
@Composable
internal fun CardActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = ThelpyTheme.sizes.buttonHeightSmall),
        shape = ThelpyTheme.shapes.full,
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = ThelpyTheme.colors.primaryContainer,
                contentColor = ThelpyTheme.colors.onPrimaryContainer,
            ),
        contentPadding = PaddingValues(horizontal = ThelpyTheme.spacing.l, vertical = ThelpyTheme.spacing.s),
    ) {
        Text(text = text, style = ThelpyTheme.typography.label)
    }
}

// Component-intrinsic sizes without a SPEC token.
private val IconBadgeSize = 40.dp
private val IconSize = 24.dp
private val TagIconSize = 16.dp
