package pl.thelpy.feature.moments.common

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.moments.R
import kotlin.math.roundToInt

/**
 * Arousal field test: the two 0–100 sliders "Pobudzenie" (calm … strongly activated) and "Nastrój" (very unpleasant …
 * very pleasant). A `null` value shows the slider without a thumb and with a hint; the first touch sets the value.
 * The number is never shown, only the position, so the patient is not anchored to a figure. Colours are the `primary`
 * and `secondary` tokens: stress is information, never an alarm.
 */
@Composable
internal fun ArousalValenceSliders(
    arousal: Int?,
    valence: Int?,
    onArousal: (Int) -> Unit,
    onValence: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xl)) {
        ArousalSlider(
            title = stringResource(R.string.arousal_title_arousal),
            lowEnd = stringResource(R.string.arousal_end_arousal_low),
            highEnd = stringResource(R.string.arousal_end_arousal_high),
            value = arousal,
            onValue = onArousal,
            enabled = enabled,
        )
        ArousalSlider(
            title = stringResource(R.string.arousal_title_valence),
            lowEnd = stringResource(R.string.arousal_end_valence_low),
            highEnd = stringResource(R.string.arousal_end_valence_high),
            value = valence,
            onValue = onValence,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArousalSlider(
    title: String,
    lowEnd: String,
    highEnd: String,
    value: Int?,
    onValue: (Int) -> Unit,
    enabled: Boolean,
) {
    val colors = ThelpyTheme.colors
    val spacing = ThelpyTheme.spacing
    val notSet = stringResource(R.string.arousal_not_set)
    val selected = stringResource(R.string.arousal_selected)
    // A touch on an unset track sets the value, also at the far left (value 0). The Slider consumes such a touch
    // without reporting a change (its value already is 0), so the wrapper reads the touch in the Initial pass.
    val tapModifier =
        if (value == null && enabled) {
            Modifier.pointerInput(onValue) {
                awaitEachGesture {
                    val down = awaitFirstDown(pass = PointerEventPass.Initial)
                    onValue(valueAt(down.position.x, size.width))
                }
            }
        } else {
            Modifier
        }
    val sliderModifier =
        Modifier.fillMaxWidth().semantics {
            contentDescription = title
            // Only whether a value exists is read out, never the number (no anchoring).
            stateDescription = if (value == null) notSet else selected
        }
    val sliderColors =
        SliderDefaults.colors(
            thumbColor = colors.primary,
            activeTrackColor = colors.primary,
            inactiveTrackColor = colors.secondary,
        )
    // Unset: one thin neutral line over the whole width, no active part and no stop indicator, so the scale never
    // reads as "set to 100". Set: the Material3 track without the stop indicator.
    val track: @Composable (SliderState) -> Unit = { state ->
        if (value == null) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(ThelpyTheme.sizes.border * 2)
                        .background(colors.outline, CircleShape),
            )
        } else {
            SliderDefaults.Track(
                sliderState = state,
                enabled = enabled,
                colors = sliderColors,
                drawStopIndicator = null,
            )
        }
    }
    // One Slider for both states, so a drag that sets the first value keeps going; only the thumb slot changes.
    val interactionSource = remember { MutableInteractionSource() }
    // Until the patient chooses a position there is no thumb: the track alone shows the scale (no pre-set 50).
    val thumb: @Composable (SliderState) -> Unit =
        if (value == null) {
            { _ -> }
        } else {
            {
                SliderDefaults.Thumb(interactionSource = interactionSource, colors = sliderColors, enabled = enabled)
            }
        }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
        Text(text = title, style = ThelpyTheme.typography.titleSmall, color = colors.textPrimary)
        Box(modifier = Modifier.fillMaxWidth().then(tapModifier)) {
            Slider(
                value = value?.toFloat() ?: 0f,
                onValueChange = { onValue(it.roundToInt()) },
                modifier = sliderModifier,
                enabled = enabled,
                valueRange = SCALE_MIN..SCALE_MAX,
                steps = 0,
                colors = sliderColors,
                interactionSource = interactionSource,
                thumb = thumb,
                track = track,
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = lowEnd, style = ThelpyTheme.typography.bodySmall, color = colors.textSecondary)
            Text(text = highEnd, style = ThelpyTheme.typography.bodySmall, color = colors.textSecondary)
        }
        if (value == null) {
            Text(
                text = stringResource(R.string.arousal_hint_tap),
                style = ThelpyTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

/** The value at horizontal position [x] of a track [width] px wide, on the 0–100 scale. */
private fun valueAt(
    x: Float,
    width: Int,
): Int =
    if (width <= 0) {
        SCALE_MIN.roundToInt()
    } else {
        (x.coerceIn(0f, width.toFloat()) / width * SCALE_MAX).roundToInt()
    }

private const val SCALE_MIN = 0f
private const val SCALE_MAX = 100f

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ArousalValenceSlidersEmptyPreview() {
    ThelpyTheme {
        ArousalValenceSliders(arousal = null, valence = null, onArousal = {}, onValence = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ArousalValenceSlidersSetPreview() {
    ThelpyTheme {
        ArousalValenceSliders(arousal = 35, valence = 72, onArousal = {}, onValence = {})
    }
}
