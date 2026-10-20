package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * "Weź na sesję" toggle of SPEC §4 C14: outlined pill with a plus icon; when [added], a primaryContainer pill with a
 * check icon and "Dodano do sesji" (state shown by icon and text, not color only). Checkbox semantics. The call site
 * shows the snackbar with "Cofnij".
 */
@Composable
public fun TakeToSessionButton(
    added: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.full
    val content = if (added) colors.onPrimaryContainer else colors.primary
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = ThelpyTheme.sizes.buttonHeightSmall)
                .clip(shape)
                .background(if (added) colors.primaryContainer else colors.surface)
                .border(ThelpyTheme.sizes.border, if (added) colors.primaryContainer else colors.outlineStrong, shape)
                .toggleable(value = added, role = Role.Checkbox, onValueChange = onToggle)
                .padding(horizontal = ThelpyTheme.spacing.l, vertical = ThelpyTheme.spacing.s),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (added) ThelpyIcons.Check else ThelpyIcons.Add,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(ICON_SIZE),
        )
        Text(
            text = stringResource(if (added) R.string.ds_take_to_session_added else R.string.ds_take_to_session),
            style = ThelpyTheme.typography.label,
            color = content,
        )
    }
}

private val ICON_SIZE = 20.dp

/** Both C14 states. */
@Composable
internal fun TakeToSessionButtonShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("Not added") { TakeToSessionButton(added = false, onToggle = {}) }
        ShowcaseItem("Added") { TakeToSessionButton(added = true, onToggle = {}) }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun TakeToSessionButtonPreview() {
    ThelpyTheme { TakeToSessionButtonShowcase() }
}
