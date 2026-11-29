@file:Suppress("MagicNumber", "LongParameterList") // Synthetic sample values and their builders.

package pl.thelpy.app.debug.daychart

import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sin

// Synthetic day for previews and screenshots: 2026-03-05, one verdict per 30 s (index i is the step at 30 s × (i + 1)).
// Built through assembleDayChart, so the signals and the stages come from the real filters, not from hand-made flags.
// Shows: a night not worn (01:00–03:00), an off-wrist stretch (13:00–13:40), a gap without verdicts (16:00–16:20), two
// bursts of motion, three signals (two pass persistence, mute and cooldown; one isolated one does not), four surveys
// (one of them unanswered).

private const val STEP_SECONDS = 30L
private const val MOTION_BURST = 26.0
private const val MOTION_SMALL_BURST = 14.0
private const val BASE_PROBABILITY = 0.30
private const val PROBABILITY_SWING = 0.08
private const val PROBABILITY_SPEED = 37.0
private const val HEART_RATE_BASE = 78.0
private const val HEART_RATE_SWING = 16.0
private const val HEART_RATE_SPEED = 61.0
private const val MOTION_BASE = 1.2
private const val MOTION_SWING = 0.8
private const val MOTION_SPEED = 23.0
private const val SAMPLE_STEPS = 2_880

private val NOT_WORN = 120 until 360
private val OFF_WRIST = 1_560 until 1_640
private val GAP = 1_920 until 1_960
private val BURST_NIGHT = 480 until 492
private val BURST_MORNING = 1_000 until 1_006

/** The three signals: a run of fired steps at 10:00, an isolated step at 11:40, a run at 18:20. */
private val RUN_AT_TEN = 1_200 until 1_207
private val ISOLATED_AT_ELEVEN = 1_400 until 1_401
private val RUN_AT_EVENING = 2_200 until 2_207

/** The day chart's sample data, see the comment above: the real pipeline over the synthetic verdicts. */
internal fun sampleDayChartData(): DayChartData {
    val day = LocalDate.of(2026, 3, 5)
    val start = day.atStartOfDay(WARSAW_ZONE).toInstant()
    val verdicts = (0 until SAMPLE_STEPS).mapNotNull { sampleVerdict(start, it) }
    return assembleDayChart(day, verdicts, sampleSurveys(start), now = start.plusSeconds(DAY_SECONDS))
}

/** The screen state with the sample day: the zoom starts at 10:00, where the first signal is. */
internal fun sampleDayChartContent(mode: ChartMode = ChartMode.FULL_DAY): DayChartUiState.Content {
    val data = sampleDayChartData()
    return DayChartUiState.Content(
        data = data,
        isToday = false,
        canGoNext = true,
        mode = mode,
        windowStartMs = data.startMs + TEN_HOURS_MS,
        selectedSignal = null,
        selectedSurvey = null,
    )
}

private const val DAY_SECONDS = 86_400L
private const val TEN_HOURS_MS = 36_000_000L

private fun stepTime(
    start: Instant,
    index: Int,
): Instant = start.plusSeconds(STEP_SECONDS * (index + 1))

private fun sampleVerdict(
    start: Instant,
    index: Int,
): ModelVerdict? {
    if (index in GAP) return null
    val t = stepTime(start, index)
    val notWorn = index in NOT_WORN
    val probability =
        when {
            notWorn -> null
            index in RUN_AT_TEN -> 0.62
            index in ISOLATED_AT_ELEVEN -> 0.57
            index in RUN_AT_EVENING -> 0.70
            else -> BASE_PROBABILITY + PROBABILITY_SWING * sin(index / PROBABILITY_SPEED)
        }
    return ModelVerdict(
        t = t,
        probability = probability,
        fired = probability != null && probability >= MODEL_THRESHOLD,
        worn = !notWorn,
        onWrist = !notWorn && index !in OFF_WRIST,
        imputed = 0,
        motion = if (notWorn) null else sampleMotion(index),
        modelId = "app_field",
        modelVersion = "step7-2026-11-25",
        computeMs = SAMPLE_COMPUTE_MS,
        receivedAt = t,
        hrBpm = if (notWorn) null else HEART_RATE_BASE + HEART_RATE_SWING * sin(index / HEART_RATE_SPEED),
    )
}

private fun sampleMotion(index: Int): Double =
    when (index) {
        in BURST_NIGHT -> MOTION_BURST
        in BURST_MORNING -> MOTION_SMALL_BURST
        else -> MOTION_BASE + MOTION_SWING * abs(sin(index / MOTION_SPEED))
    }

/** Three answered surveys and one that was prompted and never answered (the MODEL row of the 10:00 signal). */
private fun sampleSurveys(start: Instant): List<SurveyResponse> {
    val modelAt = stepTime(start, RUN_AT_TEN.first)
    return listOf(
        survey(
            id = "random-2026-03-05-1",
            trigger = SurveyTrigger.RANDOM,
            scheduled = start.plusSeconds(9 * HOUR_SECONDS),
            answered = start.plusSeconds(9 * HOUR_SECONDS + 120),
            arousal = 35,
            valence = 62,
        ),
        survey(
            id = "moment-m1",
            trigger = SurveyTrigger.ALERT,
            scheduled = start.plusSeconds(11 * HOUR_SECONDS + 1_200),
            answered = start.plusSeconds(11 * HOUR_SECONDS + 1_320),
            arousal = 70,
            valence = 40,
        ),
        SurveyResponse(
            id = "model-${modelAt.toEpochMilli()}",
            trigger = SurveyTrigger.MODEL,
            momentId = null,
            scheduledAt = modelAt,
            promptedAt = modelAt,
            answeredAt = null,
            updatedAt = null,
            arousal = null,
            valence = null,
        ),
        survey(
            id = "moment-m2",
            trigger = SurveyTrigger.MANUAL,
            scheduled = start.plusSeconds(18 * HOUR_SECONDS),
            answered = start.plusSeconds(18 * HOUR_SECONDS + 300),
            arousal = 55,
            valence = 50,
        ),
    )
}

private const val HOUR_SECONDS = 3_600L
private const val SAMPLE_COMPUTE_MS = 12

private fun survey(
    id: String,
    trigger: SurveyTrigger,
    scheduled: Instant,
    answered: Instant,
    arousal: Int,
    valence: Int,
) = SurveyResponse(
    id = id,
    trigger = trigger,
    momentId =
        if (trigger == SurveyTrigger.ALERT ||
            trigger == SurveyTrigger.MANUAL
        ) {
            id.removePrefix("moment-")
        } else {
            null
        },
    scheduledAt = scheduled,
    promptedAt = scheduled,
    answeredAt = answered,
    updatedAt = answered,
    arousal = arousal,
    valence = valence,
)
