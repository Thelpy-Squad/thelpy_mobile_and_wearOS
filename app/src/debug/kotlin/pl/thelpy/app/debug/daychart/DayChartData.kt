@file:Suppress("TooManyFunctions") // One day's assembly is one pipeline; the tests pin it as a whole.

package pl.thelpy.app.debug.daychart

import pl.thelpy.app.debug.ModelSignal
import pl.thelpy.app.debug.model.ModelFilters
import pl.thelpy.app.debug.modelSignals
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// "Wykres dnia" (debug menu, arousal field test): pure functions that turn one Warsaw day of the watch model's verdicts
// and survey rows into what the day chart draws. Nothing here reads a clock, a file or Android: the view model passes
// `now`. The signals are the same as the "Model" counts (ModelDayStats.kt), so the markers match the debug menu list.

/** One verdict step on the 30 s grid; a step at `t` covers `[t − 30 s, t)`. */
internal const val STEP_MS: Long = ModelFilters.STEP_MS

/** The zoomed view of the chart: a window of two hours. */
internal const val ZOOM_WINDOW_MS: Long = 2 * 3_600_000L

/** The full-day chart draws one bucket per five minutes. */
internal const val FULL_DAY_BUCKET_MS: Long = 5 * 60_000L

/**
 * The app_field model's threshold (wear/src/debug/assets/arousal/app_field.json "threshold"); a test keeps them equal.
 */
internal const val MODEL_THRESHOLD: Double = 0.51

private const val MS_PER_HOUR: Long = 3_600_000L
private const val HOUR_DIGITS: Int = 2
private const val PERCENTILE_NUMERATOR: Int = 95
private const val PERCENTILE_DENOMINATOR: Int = 100
private const val MOTION_SCALE_FACTOR: Double = 1.5

/** What a step was: scored (worn and on the wrist), off the wrist (worn), or not worn. */
internal enum class StepState {
    /** Worn and on the wrist: the only steps the filters and the rates count. */
    SCORED,

    /** Worn, but off the wrist: a gap for every filter. */
    OFF_WRIST,

    /** Not worn (the watch was not recording): no probability. */
    NOT_WORN,
}

/** One verdict as the chart draws it. [probability] is `null` when the step was not worn. */
internal data class ChartPoint(
    val tMs: Long,
    val hrBpm: Double?,
    val motion: Double?,
    val probability: Double?,
    val state: StepState,
)

/** A time range `[startMs, endMs)` in epoch ms. */
internal data class TimeSpan(
    val startMs: Long,
    val endMs: Long,
)

/** An hour line of the time axis: [label] is the local hour `HH` in Europe/Warsaw, e.g. "02". */
internal data class HourTick(
    val tMs: Long,
    val label: String,
)

/** A survey row on the chart: [tMs] is its prompt time (or the planned or answer time when it was never prompted). */
internal data class SurveyMarker(
    val id: String,
    val tMs: Long,
    val trigger: SurveyTrigger,
    val answered: Boolean,
    val answeredAtMs: Long?,
    val arousal: Int?,
    val valence: Int?,
)

/** A bucket of the full-day chart: means and maxima of the verdicts inside it; `null` values when it has none. */
internal data class ChartBucket(
    val startMs: Long,
    val endMs: Long,
    val hrBpm: Double?,
    val motion: Double?,
    val probability: Double?,
)

/**
 * Everything the day chart draws for one day. [startMs, endMs) is the Warsaw day (23, 24 or 25 h). [notWorn] and
 * [offWrist] are the shaded stretches; [noData] is the elapsed part of the day that no step covers (left blank).
 * [signals] are the day's raw signals ([modelSignals]); [hrCount] counts the points with a heart rate.
 */
internal data class DayChartData(
    val day: LocalDate,
    val startMs: Long,
    val endMs: Long,
    val points: List<ChartPoint>,
    val notWorn: List<TimeSpan>,
    val offWrist: List<TimeSpan>,
    val noData: List<TimeSpan>,
    val signals: List<ModelSignal>,
    val surveys: List<SurveyMarker>,
    val hourTicks: List<HourTick>,
    val verdictCount: Int,
    val hrCount: Int,
)

/**
 * The chart of [day]. [verdicts] may cover more than the day (the view model loads a day before and an hour after, so
 * the filters see their history); only the steps inside the day are drawn. [responses] are all survey rows; those
 * with a time inside the day become markers.
 */
internal fun assembleDayChart(
    day: LocalDate,
    verdicts: List<ModelVerdict>,
    responses: List<SurveyResponse>,
    now: Instant,
    zone: ZoneId = WARSAW_ZONE,
): DayChartData {
    val startMs = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val endMs =
        day
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    val points =
        verdicts
            .map { it.toChartPoint() }
            .filter { it.tMs in startMs until endMs }
            .sortedBy { it.tMs }
    return DayChartData(
        day = day,
        startMs = startMs,
        endMs = endMs,
        points = points,
        notWorn = spans(points, StepState.NOT_WORN, startMs, endMs),
        offWrist = spans(points, StepState.OFF_WRIST, startMs, endMs),
        noData = noData(points, startMs, endMs, now.toEpochMilli()),
        signals = modelSignals(verdicts, day, zone),
        surveys = surveyMarkers(responses, startMs, endMs),
        hourTicks = hourTicks(startMs, endMs, zone),
        verdictCount = points.size,
        hrCount = points.count { it.hrBpm != null },
    )
}

/**
 * Buckets of [bucketMs] aligned at [startMs] over `[startMs, endMs)`; the last one is clipped to [endMs]. Every bucket
 * is returned, empty ones with `null` values. Points outside the range are ignored.
 */
internal fun bucketize(
    points: List<ChartPoint>,
    startMs: Long,
    endMs: Long,
    bucketMs: Long,
): List<ChartBucket> {
    if (endMs <= startMs) return emptyList()
    val count = ((endMs - startMs + bucketMs - 1) / bucketMs).toInt()
    val byIndex = points.filter { it.tMs in startMs until endMs }.groupBy { ((it.tMs - startMs) / bucketMs).toInt() }
    return (0 until count).map { index ->
        val members = byIndex[index].orEmpty()
        ChartBucket(
            startMs = startMs + index * bucketMs,
            endMs = min(startMs + (index + 1) * bucketMs, endMs),
            hrBpm = members.mapNotNull { it.hrBpm }.takeIf { it.isNotEmpty() }?.average(),
            motion = members.mapNotNull { it.motion }.maxOrNull(),
            probability = members.mapNotNull { it.probability }.maxOrNull(),
        )
    }
}

/**
 * The top of the motion bars: the mute threshold times 1.5, or the 95th percentile of the motions when that is higher
 * (nearest rank). Bars above it are clipped.
 */
internal fun motionScaleMax(points: List<ChartPoint>): Double {
    val motions = points.mapNotNull { it.motion }.sorted()
    if (motions.isEmpty()) return MOTION_SCALE_FACTOR * ModelFilters.MOTION_THRESHOLD
    val rank = (PERCENTILE_NUMERATOR * motions.size + PERCENTILE_DENOMINATOR - 1) / PERCENTILE_DENOMINATOR
    return max(MOTION_SCALE_FACTOR * ModelFilters.MOTION_THRESHOLD, motions[rank - 1])
}

/** The index of the marker nearest to [tapMs] when it is within [toleranceMs]; `null` otherwise. */
internal fun nearestMarker(
    markersMs: List<Long>,
    tapMs: Long,
    toleranceMs: Long,
): Int? {
    val nearest = markersMs.indices.minByOrNull { abs(markersMs[it] - tapMs) }
    return nearest?.takeIf { abs(markersMs[it] - tapMs) <= toleranceMs }
}

/** The start of a zoom window: kept inside the day, so the window ends no later than the day does. */
internal fun clampWindowStart(
    startMs: Long,
    data: DayChartData,
): Long = startMs.coerceIn(data.startMs, data.endMs - ZOOM_WINDOW_MS)

private fun ModelVerdict.toChartPoint(): ChartPoint =
    ChartPoint(
        tMs = t.toEpochMilli(),
        hrBpm = hrBpm,
        motion = motion,
        probability = probability,
        state =
            when {
                !worn -> StepState.NOT_WORN
                onWrist -> StepState.SCORED
                else -> StepState.OFF_WRIST
            },
    )

/**
 * The stretches of one [state]: consecutive steps exactly [STEP_MS] apart merge into `[first.t − 30 s, last.t)`,
 * clipped to the day. A missing step splits a stretch.
 */
private fun spans(
    points: List<ChartPoint>,
    state: StepState,
    startMs: Long,
    endMs: Long,
): List<TimeSpan> {
    val runs = mutableListOf<TimeSpan>()
    points.forEachIndexed { index, point ->
        if (point.state == state) {
            val before = points.getOrNull(index - 1)
            val continues = before != null && before.state == state && point.tMs - before.tMs == STEP_MS
            if (continues) {
                runs[runs.lastIndex] = TimeSpan(runs.last().startMs, point.tMs)
            } else {
                runs += TimeSpan(point.tMs - STEP_MS, point.tMs)
            }
        }
    }
    return runs.mapNotNull { clip(it, startMs, endMs) }
}

/**
 * The parts of `[startMs, min(endMs, now))` that no step covers: before the first step, between steps further apart
 * than one step, and after the last one. [points] must be sorted and inside the day.
 */
private fun noData(
    points: List<ChartPoint>,
    startMs: Long,
    endMs: Long,
    nowMs: Long,
): List<TimeSpan> {
    val gaps = mutableListOf<TimeSpan>()
    var covered = startMs
    for (point in points) {
        val from = max(point.tMs - STEP_MS, startMs)
        if (from > covered) gaps += TimeSpan(covered, from)
        covered = max(covered, point.tMs)
    }
    if (covered < endMs) gaps += TimeSpan(covered, endMs)
    return gaps.mapNotNull { clip(it, startMs, min(endMs, nowMs)) }
}

private fun surveyMarkers(
    responses: List<SurveyResponse>,
    startMs: Long,
    endMs: Long,
): List<SurveyMarker> = responses.mapNotNull { surveyMarker(it, startMs, endMs) }.sortedBy { it.tMs }

/** A survey row as a marker, when it has a time inside the day: its prompt, else its planned or answer time. */
private fun surveyMarker(
    response: SurveyResponse,
    startMs: Long,
    endMs: Long,
): SurveyMarker? {
    val tMs = (response.promptedAt ?: response.scheduledAt ?: response.answeredAt)?.toEpochMilli()
    return if (tMs == null || tMs !in startMs until endMs) {
        null
    } else {
        SurveyMarker(
            id = response.id,
            tMs = tMs,
            trigger = response.trigger,
            answered = response.answeredAt != null,
            answeredAtMs = response.answeredAt?.toEpochMilli(),
            arousal = response.arousal,
            valence = response.valence,
        )
    }
}

/** One tick per real hour from [startMs] while it is before [endMs], labelled with the local hour. */
private fun hourTicks(
    startMs: Long,
    endMs: Long,
    zone: ZoneId,
): List<HourTick> =
    generateSequence(0L) { it + 1 }
        .map { startMs + it * MS_PER_HOUR }
        .takeWhile { it < endMs }
        .map { tMs ->
            HourTick(
                tMs,
                Instant
                    .ofEpochMilli(tMs)
                    .atZone(zone)
                    .hour
                    .toString()
                    .padStart(HOUR_DIGITS, '0'),
            )
        }.toList()

/** [span] inside `[startMs, endMs)`, or `null` when nothing is left of it. */
private fun clip(
    span: TimeSpan,
    startMs: Long,
    endMs: Long,
): TimeSpan? {
    val start = max(span.startMs, startMs)
    val end = min(span.endMs, endMs)
    return if (end > start) TimeSpan(start, end) else null
}
