package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Lowest value of a [FaceScale] ("Bardzo trudny"). */
public const val FACE_SCALE_MIN: Int = 1

/** Highest value of a [FaceScale] ("Dobry"). */
public const val FACE_SCALE_MAX: Int = 5

/** Labels of the faces, index = value − 1 (SPEC §6 face_1…face_5). */
private val FaceLabels: List<Int> =
    listOf(R.string.ds_face_1, R.string.ds_face_2, R.string.ds_face_3, R.string.ds_face_4, R.string.ds_face_5)

/** Label of face [value] (clamped to 1–5); the single source of face labels, also used by [MoodHistory]. */
@StringRes
internal fun faceLabel(value: Int): Int = FaceLabels[value.coerceIn(FACE_SCALE_MIN, FACE_SCALE_MAX) - FACE_SCALE_MIN]

/** Mouth curvature per value: −1 frown (1) … 0 flat (3) … +1 smile (5). */
private fun mouthCurve(value: Int): Float {
    val middle = (FACE_SCALE_MIN + FACE_SCALE_MAX) / 2f
    return (value - middle) / (middle - FACE_SCALE_MIN)
}

/**
 * Day rating of SPEC §4 C08: five line-drawn faces (1 = "Bardzo trudny" … 5 = "Dobry"), all in `primary` — no
 * traffic-light colors. The chosen face is filled; its label is shown as a caption below. Radio-button semantics
 * (one selectable group, each face labelled). [small] shrinks the faces from 56 dp to 40 dp (touch target 48 dp).
 */
@Composable
public fun FaceScale(
    value: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    require(value == null || value in FACE_SCALE_MIN..FACE_SCALE_MAX) { "value $value not in 1..5" }
    val faceSize = if (small) SMALL_FACE else REGULAR_FACE
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            for (face in FACE_SCALE_MIN..FACE_SCALE_MAX) {
                val label = stringResource(faceLabel(face))
                Box(
                    modifier =
                        Modifier
                            .size(maxOf(faceSize, ThelpyTheme.sizes.minTouchTarget))
                            .selectable(selected = face == value, role = Role.RadioButton, onClick = { onSelect(face) })
                            .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Face(value = face, selected = face == value, size = faceSize)
                }
            }
        }
        Text(
            text = value?.let { stringResource(faceLabel(it)) }.orEmpty(),
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = CAPTION_MIN_HEIGHT),
        )
    }
}

@Composable
private fun Face(
    value: Int,
    selected: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val line = ThelpyTheme.colors.primary
    val onFill = ThelpyTheme.colors.onPrimary
    Canvas(modifier = modifier.size(size)) {
        val stroke = (if (selected) SELECTED_STROKE else STROKE).toPx()
        val radius = this.size.minDimension / 2f - stroke / 2f
        if (selected) drawCircle(color = line, radius = radius)
        drawCircle(color = line, radius = radius, style = Stroke(width = stroke))
        drawFeatures(color = if (selected) onFill else line, curve = mouthCurve(value), stroke = stroke)
    }
}

private fun DrawScope.drawFeatures(
    color: Color,
    curve: Float,
    stroke: Float,
) {
    val w = size.width
    val h = size.height
    val eyeRadius = stroke * EYE_TO_STROKE
    drawCircle(color = color, radius = eyeRadius, center = Offset(w * EYE_X_LEFT, h * EYE_Y))
    drawCircle(color = color, radius = eyeRadius, center = Offset(w * EYE_X_RIGHT, h * EYE_Y))
    val mouthY = h * MOUTH_Y
    val depth = h * MOUTH_DEPTH * curve
    val mouth =
        Path().apply {
            moveTo(w * MOUTH_X_LEFT, mouthY - depth / 2f)
            quadraticTo(w / 2f, mouthY + depth * MOUTH_CONTROL, w * MOUTH_X_RIGHT, mouthY - depth / 2f)
        }
    drawPath(path = mouth, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round))
}

private val REGULAR_FACE = 56.dp
private val SMALL_FACE = 40.dp
private val STROKE = 2.dp
private val SELECTED_STROKE = 3.dp
private val CAPTION_MIN_HEIGHT = 24.dp
private const val EYE_TO_STROKE = 1.2f
private const val EYE_X_LEFT = 0.36f
private const val EYE_X_RIGHT = 0.64f
private const val EYE_Y = 0.40f
private const val MOUTH_X_LEFT = 0.32f
private const val MOUTH_X_RIGHT = 0.68f
private const val MOUTH_Y = 0.64f
private const val MOUTH_DEPTH = 0.10f

/** Bezier control offset: the middle of the mouth lies `depth` away from its ends. */
private const val MOUTH_CONTROL = 1.5f

/** C08: nothing selected, a value selected, small variant. */
@Composable
internal fun FaceScaleShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("None") { FaceScale(value = null, onSelect = {}) }
        ShowcaseItem("Selected 4") { FaceScale(value = 4, onSelect = {}) }
        ShowcaseItem("Selected 1") { FaceScale(value = 1, onSelect = {}) }
        ShowcaseItem("Small, selected 3") { FaceScale(value = 3, onSelect = {}, small = true) }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun FaceScalePreview() {
    ThelpyTheme { FaceScaleShowcase() }
}
