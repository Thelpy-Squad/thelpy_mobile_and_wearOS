package pl.thelpy.feature.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/*
 * T-081 screen checks (a copy lives in each feature module: features never share code). The viewport of the tests is
 * tall (see the `@Config` of the test classes), so scrolled content is laid out and measured too.
 */

/** Minimum touch target of SPEC §3.3. */
internal val MinTouchTarget: Dp = 48.dp

/** Font scale of the large-text checks (SPEC §3.2: layouts must survive font scale 2.0). */
internal const val LARGE_FONT_SCALE: Float = 2f

internal val isHeading: SemanticsMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

internal val hasLiveRegion: SemanticsMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

/** Shows one screen state after another in a single composition (a compose rule can set content only once). */
internal class ScreenSwitcher(
    private val rule: ComposeContentTestRule,
    fontScale: Float,
) {
    private var screen: @Composable () -> Unit by mutableStateOf({})

    init {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ThelpyTheme { screen() }
            }
        }
    }

    fun show(content: @Composable () -> Unit) {
        screen = content
        rule.waitForIdle()
    }
}

/**
 * Checks the screen on display: it has a heading; every node with a click action has a label (text or content
 * description) and a touch target of at least 48 × 48 dp; no text is clipped (visual overflow).
 */
internal fun ComposeContentTestRule.assertScreenAccessible(name: String) {
    assertTrue("$name: no heading", onAllNodes(isHeading).fetchSemanticsNodes().isNotEmpty())
    onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
        val label = node.label()
        assertTrue("$name: a clickable node has no label", label.isNotBlank())
        val (width, height) = node.touchTargetDp()
        assertTrue(
            "$name: touch target of '$label' is ${width}x$height",
            width >= MinTouchTarget && height >= MinTouchTarget,
        )
    }
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.forEach { layout ->
                assertFalse("$name: text '${layout.layoutInput.text}' is clipped", layout.isClipped())
            }
        }
}

/**
 * Text cut off vertically or by `maxLines` (ellipsis). Width overflow is not checked: the layout result handed to
 * semantics may come from an intrinsic measurement (pill buttons in a row), which reports a false width overflow.
 */
private fun TextLayoutResult.isClipped(): Boolean = didOverflowHeight || multiParagraph.didExceedMaxLines

/** What TalkBack reads for a (merged) node: content description, text or edited text. */
internal fun SemanticsNode.label(): String =
    listOfNotNull(
        config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
        config.getOrNull(SemanticsProperties.Text)?.joinToString(" "),
        config.getOrNull(SemanticsProperties.EditableText)?.text,
    ).joinToString(" ")

/**
 * Touch target in dp: the larger of the layout size and the pointer-input touch bounds (which extend small clickable
 * nodes to the platform minimum). The touch bounds are clipped to the viewport, so a node scrolled partly out of a
 * horizontal row (EmotionGroup rows) gets the same extension from its unclipped size.
 */
private fun SemanticsNode.touchTargetDp(): Pair<Dp, Dp> {
    val density = layoutInfo.density
    val touch = touchBoundsInRoot
    val clipped = boundsInRoot.width < size.width || boundsInRoot.height < size.height
    val minimum = if (clipped) layoutInfo.viewConfiguration.minimumTouchTargetSize else DpSize.Zero
    return with(density) {
        maxOf(size.width.toDp(), touch.width.toDp(), minimum.width) to
            maxOf(size.height.toDp(), touch.height.toDp(), minimum.height)
    }
}
