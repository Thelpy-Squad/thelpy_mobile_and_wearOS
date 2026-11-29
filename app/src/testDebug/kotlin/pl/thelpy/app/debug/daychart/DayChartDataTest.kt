package pl.thelpy.app.debug.daychart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.model.modelVerdict
import pl.thelpy.app.debug.model.warsaw
import pl.thelpy.app.debug.modelSignals
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** The day chart's data (pure JVM): buckets, Warsaw day bounds, spans, gaps, markers and the axis; see DayChartData.kt. */
class DayChartDataTest {
    private val today = LocalDate.of(2026, 3, 5)
    private val dayStart = at(0, 0).toEpochMilli()

    /** A time on [today] (Warsaw). */
    private fun at(
        hour: Int,
        minute: Int,
        second: Int = 0,
    ): Instant = warsaw(2026, 3, 5, hour, minute, second)

    private fun ms(
        hour: Int,
        minute: Int,
        second: Int = 0,
    ): Long = at(hour, minute, second).toEpochMilli()

    private fun point(
        tMs: Long,
        hr: Double? = null,
        motion: Double? = null,
        probability: Double? = null,
    ) = ChartPoint(tMs, hr, motion, probability, StepState.SCORED)

    private fun assemble(
        verdicts: List<ModelVerdict> = emptyList(),
        responses: List<SurveyResponse> = emptyList(),
        now: Instant = at(23, 59),
        day: LocalDate = today,
    ): DayChartData = assembleDayChart(day, verdicts, responses, now)

    @Test
    fun bucketsGiveTheMeanHeartRateTheMaximaAndNullsForAnEmptyBucket() {
        val points =
            listOf(
                point(dayStart, hr = 60.0, motion = 1.0, probability = 0.2),
                point(dayStart + 30_000, hr = 80.0, motion = 3.0, probability = 0.4),
                point(dayStart + 10 * 60_000 + 30_000, hr = 90.0, probability = 0.1),
            )

        val buckets = bucketize(points, dayStart, dayStart + 12 * 60_000, FULL_DAY_BUCKET_MS)

        assertEquals(3, buckets.size)
        assertEquals(70.0, requireNotNull(buckets[0].hrBpm), TOLERANCE)
        assertEquals(3.0, requireNotNull(buckets[0].motion), TOLERANCE)
        assertEquals(0.4, requireNotNull(buckets[0].probability), TOLERANCE)
        assertNull(buckets[1].hrBpm)
        assertNull(buckets[1].motion)
        assertNull(buckets[1].probability)
        assertEquals(90.0, requireNotNull(buckets[2].hrBpm), TOLERANCE)
        assertNull(buckets[2].motion)
        assertEquals(0.1, requireNotNull(buckets[2].probability), TOLERANCE)
    }

    @Test
    fun theLastBucketIsClippedToTheEndOfTheRange() {
        val buckets = bucketize(emptyList(), dayStart, dayStart + 12 * 60_000, FULL_DAY_BUCKET_MS)

        assertEquals(3, buckets.size)
        assertEquals(dayStart + 5 * 60_000, buckets[1].startMs)
        assertEquals(dayStart + 5 * 60_000, buckets[0].endMs)
        assertEquals(dayStart + 10 * 60_000, buckets.last().startMs)
        assertEquals(dayStart + 12 * 60_000, buckets.last().endMs)
    }

    @Test
    fun aFullDayHasOneBucketPerFiveMinutes() {
        val data = assemble()

        assertEquals(288, bucketize(data.points, data.startMs, data.endMs, FULL_DAY_BUCKET_MS).size)
    }

    @Test
    fun theWarsawDayOfAMarchChangeIsTwentyThreeHoursWithoutAnOhTwo() {
        val data = assembleDayChart(LocalDate.of(2026, 3, 29), emptyList(), emptyList(), warsaw(2026, 3, 30, 12, 0))

        assertEquals(23 * HOUR_MS, data.endMs - data.startMs)
        assertEquals(23, data.hourTicks.size)
        assertEquals("00", data.hourTicks.first().label)
        assertEquals(0, data.hourTicks.count { it.label == "02" })
        assertEquals(1, data.hourTicks.count { it.label == "03" })
    }

    @Test
    fun theWarsawDayOfAnOctoberChangeIsTwentyFiveHoursWithTwoOhTwos() {
        val data = assembleDayChart(LocalDate.of(2026, 10, 25), emptyList(), emptyList(), warsaw(2026, 10, 26, 12, 0))

        assertEquals(25 * HOUR_MS, data.endMs - data.startMs)
        assertEquals(25, data.hourTicks.size)
        assertEquals(2, data.hourTicks.count { it.label == "02" })
    }

    @Test
    fun aVerdictAtTheStartIsInTheDayAndOneAtTheEndIsNot() {
        val verdicts =
            listOf(
                modelVerdict(warsaw(2026, 3, 4, 23, 59, 30)),
                modelVerdict(at(0, 0)),
                modelVerdict(at(23, 59, 30)),
                modelVerdict(warsaw(2026, 3, 6, 0, 0, 0)),
            )

        val data = assemble(verdicts)

        assertEquals(2, data.verdictCount)
        assertEquals(dayStart, data.points.first().tMs)
        assertEquals(ms(23, 59, 30), data.points.last().tMs)
    }

    @Test
    fun consecutiveNotWornStepsMergeIntoOneSpanAndAOneStepGapSplitsThem() {
        val verdicts =
            listOf(
                modelVerdict(at(2, 0), worn = false),
                modelVerdict(at(2, 0, 30), worn = false),
                modelVerdict(at(2, 1), worn = false),
                modelVerdict(at(2, 2), worn = false),
            )

        val data = assemble(verdicts)

        assertEquals(
            listOf(TimeSpan(ms(1, 59, 30), ms(2, 1)), TimeSpan(ms(2, 1, 30), ms(2, 2))),
            data.notWorn,
        )
        assertTrue(data.offWrist.isEmpty())
    }

    @Test
    fun offWristStepsFormTheirOwnSpans() {
        val verdicts =
            listOf(
                modelVerdict(at(10, 0), onWrist = false),
                modelVerdict(at(10, 0, 30), onWrist = false),
                modelVerdict(at(10, 1), onWrist = true),
            )

        val data = assemble(verdicts)

        assertEquals(listOf(TimeSpan(ms(9, 59, 30), ms(10, 0, 30))), data.offWrist)
        assertTrue(data.notWorn.isEmpty())
    }

    @Test
    fun aSpanThatStartsBeforeTheDayIsClippedToNothingAtMidnight() {
        val data = assemble(listOf(modelVerdict(at(0, 0), worn = false)))

        assertTrue(data.notWorn.isEmpty())
    }

    @Test
    fun noDataCoversTheLeadingMiddleAndTrailingGapsUpToNow() {
        val verdicts =
            listOf(
                modelVerdict(at(1, 0)),
                modelVerdict(at(1, 0, 30)),
                modelVerdict(at(3, 0)),
            )

        val data = assemble(verdicts, now = at(12, 0))

        assertEquals(
            listOf(
                TimeSpan(dayStart, ms(0, 59, 30)),
                TimeSpan(ms(1, 0, 30), ms(2, 59, 30)),
                TimeSpan(ms(3, 0), ms(12, 0)),
            ),
            data.noData,
        )
    }

    @Test
    fun aFutureDayHasNoNoDataAndAPastDayWithoutVerdictsIsAllNoData() {
        val future = assemble(day = today.plusDays(1), now = at(12, 0))
        val past = assemble(day = today.minusDays(1), now = at(12, 0))

        assertTrue(future.noData.isEmpty())
        assertEquals(listOf(TimeSpan(past.startMs, past.endMs)), past.noData)
    }

    @Test
    fun aDayWithoutHeartRateLoadsWithZeroHeartRateCount() {
        val verdicts = listOf(modelVerdict(at(10, 0), fired = true), modelVerdict(at(10, 0, 30)))

        val data = assemble(verdicts)

        assertEquals(2, data.verdictCount)
        assertEquals(0, data.hrCount)
        assertTrue(data.points.all { it.hrBpm == null })
    }

    @Test
    fun theHeartRateCountCountsOnlyPointsWithAHeartRate() {
        val verdicts =
            listOf(
                modelVerdict(at(10, 0)).copy(hrBpm = 72.0),
                modelVerdict(at(10, 0, 30)),
            )

        assertEquals(1, assemble(verdicts).hrCount)
    }

    @Test
    fun surveysOfEveryTriggerBecomeMarkersWithTheirFallbackTime() {
        val responses =
            listOf(
                response("random-2026-03-05-1", SurveyTrigger.RANDOM, prompted = at(9, 0), answered = at(9, 10)),
                response("moment-a", SurveyTrigger.ALERT, scheduled = at(10, 0)),
                response("moment-b", SurveyTrigger.MANUAL, answered = at(11, 0)),
                response("model-x", SurveyTrigger.MODEL, scheduled = at(12, 0, 30)),
                response("empty", SurveyTrigger.RANDOM),
                response("other-day", SurveyTrigger.RANDOM, prompted = warsaw(2026, 3, 6, 9, 0)),
            )

        val surveys = assemble(responses = responses).surveys

        assertEquals(listOf("random-2026-03-05-1", "moment-a", "moment-b", "model-x"), surveys.map { it.id })
        assertEquals(
            listOf(SurveyTrigger.RANDOM, SurveyTrigger.ALERT, SurveyTrigger.MANUAL, SurveyTrigger.MODEL),
            surveys.map { it.trigger },
        )
        assertEquals(listOf(true, false, true, false), surveys.map { it.answered })
        assertEquals(ms(9, 10), surveys.first().answeredAtMs)
        assertNull(surveys[1].answeredAtMs)
        assertEquals(ms(11, 0), surveys[2].tMs)
    }

    @Test
    fun signalsAreTheModelSignalsOfTheDayAndIncludeBothPassingAndFailingOnes() {
        val verdicts =
            (0 until 4).map { modelVerdict(at(10, 0).plusSeconds(30L * it), fired = true) } +
                modelVerdict(at(15, 0), fired = true)

        val data = assemble(verdicts)

        assertEquals(modelSignals(verdicts, today), data.signals)
        assertEquals(2, data.signals.size)
        assertTrue(data.signals.first().persistence)
        assertFalse(data.signals.last().persistence)
    }

    @Test
    fun nearestMarkerPicksTheClosestWithinTheTolerance() {
        val markers = listOf(1_000L, 5_000L, 9_000L)

        assertEquals(1, nearestMarker(markers, tapMs = 4_800L, toleranceMs = 300L))
        assertNull(nearestMarker(markers, tapMs = 4_000L, toleranceMs = 300L))
        assertEquals(2, nearestMarker(markers, tapMs = 9_000L, toleranceMs = 300L))
        assertNull(nearestMarker(emptyList(), tapMs = 0L, toleranceMs = 300L))
    }

    @Test
    fun aZoomWindowStaysInsideTheDay() {
        val data = assemble()

        assertEquals(data.startMs, clampWindowStart(data.startMs - HOUR_MS, data))
        assertEquals(data.endMs - ZOOM_WINDOW_MS, clampWindowStart(data.endMs, data))
        assertEquals(data.startMs + 3 * HOUR_MS, clampWindowStart(data.startMs + 3 * HOUR_MS, data))
    }

    @Test
    fun theMotionScaleIsAtLeastOneAndAHalfTheMuteThresholdOrTheNinetyFifthPercentile() {
        assertEquals(15.0, motionScaleMax(emptyList()), TOLERANCE)
        assertEquals(15.0, motionScaleMax(listOf(point(dayStart, motion = 2.0))), TOLERANCE)
        val hundred = (1..100).map { point(dayStart + it, motion = it.toDouble()) }
        assertEquals(95.0, motionScaleMax(hundred), TOLERANCE)
    }

    @Test
    fun theSpringChangeDayHasTwentyThreeHoursOfBucketsAndNoGapAtTheJump() {
        // Verdicts every 30 s of real time from 00:50 UTC to 01:10 UTC: 01:50 to 01:59:30, then 03:00 to 03:10 Warsaw.
        val first = Instant.parse("2026-03-29T00:50:00Z")
        val verdicts = (0..40).map { modelVerdict(first.plusSeconds(30L * it), worn = false) }
        val data = assembleDayChart(LocalDate.of(2026, 3, 29), verdicts, emptyList(), warsaw(2026, 3, 30, 12, 0))
        val lastStep = first.plusSeconds(30L * 40)

        assertEquals(276, bucketize(data.points, data.startMs, data.endMs, FULL_DAY_BUCKET_MS).size)
        assertEquals(listOf(TimeSpan(first.minusSeconds(30).toEpochMilli(), lastStep.toEpochMilli())), data.notWorn)
        assertEquals(
            listOf(
                TimeSpan(data.startMs, first.minusSeconds(30).toEpochMilli()),
                TimeSpan(lastStep.toEpochMilli(), data.endMs),
            ),
            data.noData,
        )
    }

    @Test
    fun theAutumnChangeDayKeepsEveryVerdictOfTheSecondTwoOhHour() {
        // Verdicts every 30 s of real time from 23:50 UTC (01:50 CEST) to 02:10 UTC (03:10 CET). The second 02:xx Warsaw
        // hour is 01:00 to 02:00 UTC.
        val first = Instant.parse("2026-10-24T23:50:00Z")
        val verdicts = (0..280).map { modelVerdict(first.plusSeconds(30L * it), worn = false) }
        val data = assembleDayChart(LocalDate.of(2026, 10, 25), verdicts, emptyList(), warsaw(2026, 10, 26, 12, 0))
        val secondTwoOhFrom = Instant.parse("2026-10-25T01:00:00Z").toEpochMilli()
        val secondTwoOhUntil = Instant.parse("2026-10-25T02:00:00Z").toEpochMilli()
        val lastStep = first.plusSeconds(30L * 280)

        assertEquals(300, bucketize(data.points, data.startMs, data.endMs, FULL_DAY_BUCKET_MS).size)
        assertEquals(120, data.points.count { it.tMs in secondTwoOhFrom until secondTwoOhUntil })
        assertEquals(
            listOf(
                TimeSpan(data.startMs, first.minusSeconds(30).toEpochMilli()),
                TimeSpan(lastStep.toEpochMilli(), data.endMs),
            ),
            data.noData,
        )
    }

    @Test
    fun theThresholdEqualsTheAppFieldModelThreshold() {
        val file =
            listOf(
                File("../wear/src/debug/assets/arousal/app_field.json"),
                File("wear/src/debug/assets/arousal/app_field.json"),
            ).first { it.isFile }

        val declared = Regex(""""threshold"\s*:\s*([0-9.]+)""").find(file.readText())?.groupValues?.get(1)

        assertEquals(MODEL_THRESHOLD, requireNotNull(declared).toDouble(), 0.0)
    }

    private fun response(
        id: String,
        trigger: SurveyTrigger,
        prompted: Instant? = null,
        scheduled: Instant? = null,
        answered: Instant? = null,
    ) = SurveyResponse(
        id = id,
        trigger = trigger,
        momentId = null,
        scheduledAt = scheduled,
        promptedAt = prompted,
        answeredAt = answered,
        updatedAt = answered,
        arousal = if (answered != null) 40 else null,
        valence = if (answered != null) 60 else null,
    )

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val TOLERANCE = 1e-9
    }
}
