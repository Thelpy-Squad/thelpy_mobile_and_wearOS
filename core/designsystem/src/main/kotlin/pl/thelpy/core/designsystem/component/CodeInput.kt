package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.util.Locale

/** Number of characters of a link code (SPEC §4 C20). */
public const val CODE_LENGTH: Int = 6

/** Visual state of a [CodeInput]. [Error] and [Expired] show their message as text, not only as color. */
public enum class CodeInputState {
    Empty,
    Filled,
    Error,
    Expired,
}

/** Uppercases [input], keeps ASCII letters and digits only and cuts it to [CODE_LENGTH] characters. */
public fun sanitizeCode(input: String): String =
    input
        .uppercase(Locale.ROOT)
        .filter { it in 'A'..'Z' || it in '0'..'9' }
        .take(CODE_LENGTH)

/**
 * Link code field of SPEC §4 C20: six cells shown as 3 + 3 over one hidden text field. Input is passed through
 * [sanitizeCode] before [onValueChange], so the value is always uppercase alphanumeric, at most 6 characters.
 * [CodeInputState.Error]/[CodeInputState.Expired] outline the cells in `error` (form validation) and show the message
 * below; [onScanQr] adds a "Skanuj kod QR" text button.
 */
@Composable
public fun CodeInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    state: CodeInputState = if (value.isEmpty()) CodeInputState.Empty else CodeInputState.Filled,
    onScanQr: (() -> Unit)? = null,
) {
    val code = sanitizeCode(value)
    val message =
        when (state) {
            CodeInputState.Error -> stringResource(R.string.ds_error_invalid_code)
            CodeInputState.Expired -> stringResource(R.string.ds_error_expired_code)
            CodeInputState.Empty, CodeInputState.Filled -> null
        }
    val label = stringResource(R.string.ds_code_input_label)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicTextField(
            value = code,
            onValueChange = { onValueChange(sanitizeCode(it)) },
            modifier =
                Modifier.semantics {
                    contentDescription = label
                    if (message != null) error(message)
                },
            textStyle = TextStyle(color = Color.Transparent),
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
            interactionSource = interactionSource,
            cursorBrush = SolidColor(Color.Transparent),
            decorationBox = { innerTextField ->
                // The real text field is transparent and covers the cells, which render the characters.
                Box(contentAlignment = Alignment.Center) {
                    CodeCells(code = code, focused = focused, invalid = message != null)
                    Box(Modifier.matchParentSize()) { innerTextField() }
                }
            },
        )
        if (message != null) {
            // Announced when it appears (TalkBack users do not see the red outline of the cells).
            Text(
                text = message,
                style = ThelpyTheme.typography.bodySmall,
                color = ThelpyTheme.colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (onScanQr != null) {
            ThelpyButton(
                text = stringResource(R.string.ds_code_scan_qr),
                onClick = onScanQr,
                variant = ThelpyButtonVariant.Text,
                icon = ThelpyIcons.QrCode,
            )
        }
    }
}

@Composable
private fun CodeCells(
    code: String,
    focused: Boolean,
    invalid: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(CODE_LENGTH) { index ->
            if (index == CODE_LENGTH / 2) Spacer(Modifier.width(spacing.s))
            CodeCell(
                char = code.getOrNull(index),
                active = focused && index == code.length.coerceAtMost(CODE_LENGTH - 1),
                invalid = invalid,
            )
        }
    }
}

@Composable
private fun CodeCell(
    char: Char?,
    active: Boolean,
    invalid: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.small
    val border =
        when {
            invalid -> colors.error
            active -> colors.primary
            else -> colors.outlineStrong
        }
    Box(
        modifier =
            modifier
                .width(CELL_WIDTH)
                .heightIn(min = ThelpyTheme.sizes.buttonHeight)
                .background(colors.surfaceMuted, shape)
                .border(if (active || invalid) ACTIVE_BORDER else ThelpyTheme.sizes.border, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = char?.toString().orEmpty(), style = ThelpyTheme.typography.title, color = colors.textPrimary)
    }
}

private val CELL_WIDTH = 44.dp
private val ACTIVE_BORDER = 2.dp

/** C20 states: empty, filled, invalid, expired (with QR action). */
@Composable
internal fun CodeInputShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("Empty, with QR") { CodeInput(value = "", onValueChange = {}, onScanQr = {}) }
        ShowcaseItem("Partly filled") { CodeInput(value = "K7Q", onValueChange = {}) }
        ShowcaseItem("Filled") { CodeInput(value = "K7Q2MX", onValueChange = {}) }
        ShowcaseItem("Error") { CodeInput(value = "K7Q2MX", onValueChange = {}, state = CodeInputState.Error) }
        ShowcaseItem("Expired") { CodeInput(value = "K7Q2MX", onValueChange = {}, state = CodeInputState.Expired) }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun CodeInputPreview() {
    ThelpyTheme { CodeInputShowcase() }
}
