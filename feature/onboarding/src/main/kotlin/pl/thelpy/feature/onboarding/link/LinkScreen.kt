package pl.thelpy.feature.onboarding.link

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.CodeInput
import pl.thelpy.core.designsystem.component.CodeInputState
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold
import pl.thelpy.feature.onboarding.ui.announced

/**
 * P03 route: [onLink] fires once after a successful link; [onBack] `null` hides the back arrow. [scannedCode] is a code
 * P04 read from a QR (T-080): it is linked like a typed one, then [onScannedCodeClear] clears it.
 */
@Composable
internal fun LinkScreenRoute(
    onBack: (() -> Unit)?,
    onScanQr: () -> Unit,
    onLink: () -> Unit,
    modifier: Modifier = Modifier,
    scannedCode: String? = null,
    onScannedCodeClear: () -> Unit = {},
    accountDeleted: Boolean = false,
    viewModel: LinkViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnLink by rememberUpdatedState(onLink)
    val currentOnScannedCodeClear by rememberUpdatedState(onScannedCodeClear)
    LaunchedEffect(viewModel, scannedCode) {
        if (scannedCode != null) {
            viewModel.onEvent(LinkEvent.CodeScanned(scannedCode))
            currentOnScannedCodeClear()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                LinkEffect.Linked -> currentOnLink()
            }
        }
    }
    LinkScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onScanQr = onScanQr,
        modifier = modifier,
        accountDeleted = accountDeleted,
    )
}

/**
 * P03 Połącz z terapeutą (SPEC §5.2): code field (3 + 3 cells), "Skanuj kod QR" (→ P04), privacy banner, "Połącz".
 * Invalid and expired codes are explained by the field itself; connection problems by a neutral banner. After an
 * expired session (T-045) a neutral banner on top says why linking is needed again and that the data stayed;
 * [accountDeleted] (D-099) says instead that the therapist deleted the account.
 */
@Composable
internal fun LinkScreen(
    state: LinkUiState,
    onEvent: (LinkEvent) -> Unit,
    onBack: (() -> Unit)?,
    onScanQr: () -> Unit,
    modifier: Modifier = Modifier,
    accountDeleted: Boolean = false,
) {
    val colors = ThelpyTheme.colors
    val error = (state as? LinkUiState.Editing)?.error
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_link_title),
        onBack = onBack,
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_link_connect),
                onClick = { onEvent(LinkEvent.Submit) },
                enabled = state.canSubmit || state is LinkUiState.Linking,
                loading = state is LinkUiState.Linking,
                fullWidth = true,
            )
        },
    ) {
        if (accountDeleted) {
            ThelpyBanner(
                title = stringResource(R.string.onboarding_account_deleted_title),
                text = stringResource(R.string.onboarding_account_deleted_body),
                tone = BannerTone.Neutral,
            )
        } else if (state.sessionExpired) {
            ThelpyBanner(
                title = stringResource(R.string.onboarding_session_expired_title),
                text = stringResource(R.string.onboarding_session_expired_body),
                tone = BannerTone.Neutral,
            )
        }
        Text(
            text = stringResource(R.string.onboarding_link_heading),
            modifier = Modifier.semantics { heading() },
            style = ThelpyTheme.typography.headline,
            color = colors.textPrimary,
        )
        Text(
            text = stringResource(R.string.onboarding_link_hint),
            style = ThelpyTheme.typography.body,
            color = colors.textSecondary,
        )
        CodeInput(
            value = state.code,
            onValueChange = { onEvent(LinkEvent.CodeChanged(it)) },
            modifier = Modifier.fillMaxWidth().align(Alignment.CenterHorizontally),
            state = codeInputState(state.code, error),
            onScanQr = onScanQr,
        )
        connectionMessage(error)?.let { message ->
            ThelpyBanner(
                text = stringResource(message),
                modifier = Modifier.announced(),
                tone = BannerTone.Neutral,
            )
        }
        ThelpyBanner(text = stringResource(R.string.onboarding_link_privacy), tone = BannerTone.Privacy)
    }
}

private fun codeInputState(
    code: String,
    error: LinkError?,
): CodeInputState =
    when (error) {
        LinkError.InvalidCode -> {
            CodeInputState.Error
        }

        LinkError.ExpiredCode -> {
            CodeInputState.Expired
        }

        LinkError.RateLimited, LinkError.Connection, null -> {
            if (code.isEmpty()) CodeInputState.Empty else CodeInputState.Filled
        }
    }

/** Messages the code field does not show itself. */
private fun connectionMessage(error: LinkError?): Int? =
    when (error) {
        LinkError.Connection -> R.string.onboarding_error_network
        LinkError.RateLimited -> R.string.onboarding_error_rate_limited
        LinkError.InvalidCode, LinkError.ExpiredCode, null -> null
    }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun LinkScreenPreview() {
    ThelpyTheme {
        LinkScreen(
            state = LinkUiState.Editing(code = "K7M4QX", error = LinkError.InvalidCode),
            onEvent = {},
            onBack = {},
            onScanQr = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun LinkScreenSessionExpiredPreview() {
    ThelpyTheme {
        LinkScreen(
            state = LinkUiState.Editing(code = "", sessionExpired = true),
            onEvent = {},
            onBack = null,
            onScanQr = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun LinkScreenAccountDeletedPreview() {
    ThelpyTheme {
        LinkScreen(
            state = LinkUiState.Editing(code = "", sessionExpired = true),
            onEvent = {},
            onBack = null,
            onScanQr = {},
            accountDeleted = true,
        )
    }
}
