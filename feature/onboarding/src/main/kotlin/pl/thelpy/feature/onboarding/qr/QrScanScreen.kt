package pl.thelpy.feature.onboarding.qr

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold

/**
 * P04 Skanowanie QR (SPEC §5.2). Until T-080 adds CameraX + decoding, the route always shows [QrScanState.Scanning]
 * with an empty frame ([cameraPreview] is the slot for the preview) and "Wpisz kod ręcznie" ([onEnterCode]) is the way
 * back to P03.
 */
@Composable
internal fun QrScanScreen(
    state: QrScanState,
    onBack: () -> Unit,
    onEnterCode: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    cameraPreview: @Composable BoxScope.() -> Unit = {},
) {
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_qr_title),
        onBack = onBack,
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_qr_manual),
                onClick = onEnterCode,
                variant = ThelpyButtonVariant.Text,
            )
        },
    ) {
        when (state) {
            QrScanState.Scanning -> {
                ScanFrame(content = cameraPreview)
                Text(
                    text = stringResource(R.string.onboarding_qr_hint),
                    modifier = Modifier.fillMaxWidth(),
                    style = ThelpyTheme.typography.body,
                    color = ThelpyTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            QrScanState.PermissionDenied -> {
                EmptyState(
                    title = stringResource(R.string.onboarding_qr_denied_title),
                    body = stringResource(R.string.onboarding_qr_denied_body),
                    actionLabel = stringResource(R.string.onboarding_qr_open_settings),
                    onAction = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun ScanFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.large
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(colors.surfaceMuted)
                .border(ThelpyTheme.sizes.border, colors.outlineStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        // Decorative: the hint below says what to do.
        Icon(
            imageVector = ThelpyIcons.QrCode,
            contentDescription = null,
            modifier = Modifier.size(ThelpyTheme.sizes.minTouchTarget),
            tint = colors.textSecondary,
        )
        content()
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun QrScanScreenPreview() {
    ThelpyTheme {
        QrScanScreen(state = QrScanState.Scanning, onBack = {}, onEnterCode = {}, onOpenSettings = {})
    }
}
