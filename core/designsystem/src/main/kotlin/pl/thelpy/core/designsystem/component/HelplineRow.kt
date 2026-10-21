package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C18 helpline row (SPEC §4): [name], the [number] in 28 sp semibold tabular figures, optional [availability], a call
 * button (min 56 dp high = primary button height, calls [onCall]) and an optional chat button ([chatLabel] →
 * [onChat]). [emphasized] (112) uses `primaryContainer` — calm, never red. TalkBack reads name, number and
 * availability as one heading stop; each button is its own labelled action.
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
            // Name, number and availability are one TalkBack stop and a heading, so users can jump between helplines;
            // the call/chat buttons below stay separate, labelled actions.
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) { heading() },
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
            ) {
                Text(text = name, style = ThelpyTheme.typography.titleSmall, color = contentColor)
                Text(text = number, style = helplineNumberStyle(), color = contentColor)
                if (availability != null) {
                    Text(text = availability, style = ThelpyTheme.typography.bodySmall, color = secondaryColor)
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
            ) {
                CallButton(number = number, onCall = onCall)
                if (chatLabel != null) {
                    ChatButton(chatLabel = chatLabel, onChat = onChat)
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

/** Primary call action: C01 Filled, Regular (56 dp high); its description names the [number]. */
@Composable
private fun CallButton(
    number: String,
    onCall: () -> Unit,
) {
    val description = stringResource(R.string.ds_helpline_call_cd, number)
    ThelpyButton(
        text = stringResource(R.string.ds_helpline_call),
        onClick = onCall,
        modifier = Modifier.semantics { contentDescription = description },
        icon = ThelpyIcons.Call,
    )
}

/** Secondary chat action: C01 Tonal, Regular. */
@Composable
private fun ChatButton(
    chatLabel: String,
    onChat: () -> Unit,
) {
    ThelpyButton(
        text = stringResource(R.string.ds_helpline_chat, chatLabel),
        onClick = onChat,
        variant = ThelpyButtonVariant.Tonal,
        icon = ThelpyIcons.Chat,
    )
}

private val NumberFontSize = 28.sp
private val NumberLineHeight = 36.sp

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
