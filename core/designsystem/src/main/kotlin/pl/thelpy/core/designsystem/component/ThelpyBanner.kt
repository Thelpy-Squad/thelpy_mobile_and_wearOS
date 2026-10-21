package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** C22 banner (SPEC §4): icon, optional [title] and [text] on a small-radius tinted surface. */
@Composable
public fun ThelpyBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: BannerTone = BannerTone.Neutral,
    title: String? = null,
) {
    val colors = ThelpyTheme.colors
    val style = bannerStyle(tone)
    val shape = ThelpyTheme.shapes.small
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                // Icon is decorative; title and text are read as one item.
                .semantics(mergeDescendants = true) {}
                .background(style.container, shape)
                .then(
                    if (tone == BannerTone.Neutral) {
                        Modifier.border(ThelpyTheme.sizes.border, colors.outline, shape)
                    } else {
                        Modifier
                    },
                ).padding(ThelpyTheme.spacing.m),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = style.icon,
            contentDescription = null,
            tint = style.iconColor,
            modifier = Modifier.size(BannerIconSize),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        ) {
            if (title != null) {
                Text(text = title, style = ThelpyTheme.typography.titleSmall, color = style.content)
            }
            Text(text = text, style = ThelpyTheme.typography.bodySmall, color = style.content)
        }
    }
}

private data class BannerStyle(
    val container: Color,
    val content: Color,
    val iconColor: Color,
    val icon: ImageVector,
)

@Composable
private fun bannerStyle(tone: BannerTone): BannerStyle {
    val colors = ThelpyTheme.colors
    return when (tone) {
        BannerTone.Neutral -> {
            BannerStyle(colors.surface, colors.textPrimary, colors.textSecondary, ThelpyIcons.Info)
        }

        BannerTone.Privacy -> {
            BannerStyle(
                colors.primaryContainer,
                colors.onPrimaryContainer,
                colors.onPrimaryContainer,
                ThelpyIcons.Privacy,
            )
        }

        BannerTone.Learning -> {
            BannerStyle(colors.surfaceMuted, colors.textPrimary, colors.primary, ThelpyIcons.Learning)
        }
    }
}

private val BannerIconSize = 20.dp

/** Tone of a [ThelpyBanner]. None of them is a warning: banners inform, they never alarm. */
public enum class BannerTone {
    /** Neutral information ("Thelpy nie jest monitorowane…"): surface with outline, info icon. */
    Neutral,

    /** What stays private: `primaryContainer`, lock icon. */
    Privacy,

    /** Watch learning period: muted surface, leaf icon. */
    Learning,
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyBannerPreview() {
    ThelpyPreviewBackdrop {
        ThelpyBanner(text = "Thelpy nie jest monitorowane i nie jest usługą ratunkową.")
        ThelpyBanner(
            text = "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.",
            tone = BannerTone.Privacy,
        )
        ThelpyBanner(
            title = "Pierwszy tydzień",
            text = "Przez 7 dni zegarek poznaje Twój spokój. Do tego czasu oznaczaj momenty ręcznie.",
            tone = BannerTone.Learning,
        )
    }
}
