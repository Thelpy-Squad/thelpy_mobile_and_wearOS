package pl.thelpy.feature.onboarding.qr

import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold
import pl.thelpy.feature.onboarding.ui.announced

/**
 * P04 route (T-080): asks for the camera permission once per visit, then shows the [camera] preview in the frame.
 * [onCodeScan] fires once with the first link code read ([parseLinkCode]); linking itself happens on P03, exactly
 * like a typed code. A refusal shows the calm denied state; the permission is checked again on every resume (the
 * patient may come back from the system settings). "Wpisz kod ręcznie" ([onEnterCode]) is always available.
 */
@Composable
internal fun QrScanScreenRoute(
    onBack: () -> Unit,
    onEnterCode: () -> Unit,
    onCodeScan: (String) -> Unit,
    modifier: Modifier = Modifier,
    camera: QrCamera = CameraXQrCamera,
) {
    val context = LocalContext.current
    var permission by rememberSaveable { mutableStateOf(CameraPermission.initial(context.hasCameraPermission())) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permission = permission.afterRequest(granted)
        }
    LaunchedEffect(Unit) {
        if (permission == CameraPermission.NotAsked) {
            permission = CameraPermission.Asking
            launcher.launch(CAMERA_PERMISSION)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permission = permission.afterResume(context.hasCameraPermission())
    }
    val currentOnCodeScan by rememberUpdatedState(onCodeScan)
    // Several frames can hold the code before the screen is gone: report it once.
    val reportOnce =
        remember {
            var reported = false
            { code: String ->
                if (!reported) {
                    reported = true
                    currentOnCodeScan(code)
                }
            }
        }
    QrScanScreen(
        state = permission.screenState,
        onBack = onBack,
        onEnterCode = onEnterCode,
        onOpenSettings = context::openAppSettings,
        modifier = modifier,
        cameraPreview = {
            if (permission == CameraPermission.Granted) {
                camera.Preview(onCodeScan = reportOnce, modifier = Modifier.matchParentSize())
            }
        },
    )
}

/**
 * P04 Skanowanie QR (SPEC §5.2): [cameraPreview] fills the rounded frame (empty until the camera may be used), a hint
 * below; [QrScanState.PermissionDenied] explains calmly how to allow the camera. "Wpisz kod ręcznie" ([onEnterCode])
 * goes back to P03 in every state.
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
                    modifier = Modifier.announced(),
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
