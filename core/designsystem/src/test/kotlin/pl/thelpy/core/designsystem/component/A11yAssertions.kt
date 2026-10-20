package pl.thelpy.core.designsystem.component

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue

/** Minimum touch target of SPEC §3.3. */
internal val MinTouchTarget: Dp = 48.dp

/** Matches nodes with the given semantics [role]. */
internal fun hasRole(role: Role): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

/** Matches nodes whose state description is [expected]. */
internal fun hasStateDescription(expected: String): SemanticsMatcher =
    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected)

/**
 * Asserts that the node's touch bounds (layout bounds extended to the platform minimum touch target, as the pointer
 * input system does) are at least [min] in both directions.
 */
internal fun SemanticsNodeInteraction.assertTouchTargetAtLeast(min: Dp = MinTouchTarget): SemanticsNodeInteraction {
    val node = fetchSemanticsNode()
    val bounds = node.touchBoundsInRoot
    val density = node.layoutInfo.density
    val width = with(density) { bounds.width.toDp() }
    val height = with(density) { bounds.height.toDp() }
    assertTrue("touch target ${width}x$height is smaller than $min", width >= min && height >= min)
    return this
}
