package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Screen-like backdrop for component previews: [ThelpyTheme] (follows the preview's night mode), background color,
 * screen margin and the card gap between children.
 */
@Composable
internal fun ThelpyPreviewBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    ThelpyTheme {
        Column(
            modifier =
                modifier
                    .background(ThelpyTheme.colors.background)
                    .padding(ThelpyTheme.spacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap),
            content = content,
        )
    }
}
