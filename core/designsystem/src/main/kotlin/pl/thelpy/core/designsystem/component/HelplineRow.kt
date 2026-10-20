package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C18 helpline row (SPEC §4): [name], the [number] in 28 sp semibold tabular figures, optional [availability], a call
 * button (min 56 dp high = primary button height, calls [onCall]) and an optional chat button ([chatLabel] →
 * [onChat]). [emphasized] (112) uses `primaryContainer` — calm, never red.
 */
@Composable
public fun HelplineRow(
    name: String,
    number: String,
    onCall: () -> Unit,
    modifier: Modifier = Modifier,
    availability: String? = null,
    emphasized: Boolean = false,
    chatLabel: String? = null,
    onChat: () -> Unit = {},
) {
    val colors = ThelpyTheme.colors
    val contentColor = if (emphasized) colors.onPrimaryContainer else colors.textPrimary
    val secondaryColor = if (emphasized) colors.onPrimaryContainer else colors.textSecondary
    ContentCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = if (emphasized) colors.primaryContainer else colors.surface,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier.padding(ThelpyTheme.spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        ) {
            Text(text = name, style = ThelpyTheme.typography.titleSmall, color = contentColor)
            Text(text = number, style = helplineNumberStyle(), color = contentColor)
            if (availability != null) {
                Text(text = availability, style = ThelpyTheme.typography.bodySmall, color = secondaryColor)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
            ) {
                CallButton(number = number, onCall = onCall)
                if (chatLabel != null) {
                    ChatButton(chatLabel = chatLabel, onChat = onChat, contentColor = contentColor)
                }
            }
        }
    }
}

/** Title-like number: 28/36 sp, semibold, tabular figures (SPEC §4 C18; not part of the §3.2 type scale). */
@Composable
private fun helplineNumberStyle() =
    ThelpyTheme.typography.headline.copy(
        fontSize = NumberFontSize,
        lineHeight = NumberLineHeight,
        fontFeatureSettings = "tnum",
    )

@Composable
private fun CallButton(
    number: String,
    onCall: () -> Unit,
) {
    val description = stringResource(R.string.helpline_call_cd, number)
    Button(
        onClick = onCall,
        modifier =
            Modifier
                .heightIn(min = ThelpyTheme.sizes.buttonHeight)
                .semantics { contentDescription = description },
        shape = ThelpyTheme.shapes.full,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = ThelpyTheme.colors.primary,
                contentColor = ThelpyTheme.colors.onPrimary,
            ),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(imageVector = ContentIcons.Call, contentDescription = null, modifier = Modifier.size(ButtonIconSize))
        Text(
            text = stringResource(R.string.helpline_call),
            style = ThelpyTheme.typography.label,
            modifier = Modifier.padding(start = ThelpyTheme.spacing.s),
        )
    }
}

@Composable
private fun ChatButton(
    chatLabel: String,
    onChat: () -> Unit,
    contentColor: Color,
) {
    OutlinedButton(
        onClick = onChat,
        modifier = Modifier.heightIn(min = ThelpyTheme.sizes.buttonHeight),
        shape = ThelpyTheme.shapes.full,
        border = BorderStroke(ThelpyTheme.sizes.border, ThelpyTheme.colors.outlineStrong),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(imageVector = ContentIcons.Chat, contentDescription = null, modifier = Modifier.size(ButtonIconSize))
        Text(
            text = stringResource(R.string.helpline_chat, chatLabel),
            style = ThelpyTheme.typography.label,
            modifier = Modifier.padding(start = ThelpyTheme.spacing.s),
        )
    }
}

private val NumberFontSize = 28.sp
private val NumberLineHeight = 36.sp

private val ButtonIconSize = 20.dp

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun HelplineRowPreview() {
    ThelpyPreviewBackdrop {
        HelplineRow(
            name = "Numer alarmowy",
            number = "112",
            availability = "Gdy zagrożone jest zdrowie lub życie",
            emphasized = true,
            onCall = {},
        )
        HelplineRow(
            name = "Kryzysowy Telefon Zaufania dla dorosłych",
            number = "116 123",
            availability = "Bezpłatny i anonimowy",
            chatLabel = "116sos.pl",
            onCall = {},
        )
    }
}
