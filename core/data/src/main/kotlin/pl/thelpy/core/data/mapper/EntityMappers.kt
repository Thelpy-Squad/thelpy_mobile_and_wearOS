@file:Suppress("TooManyFunctions") // One small mapper per entity, kept together.

package pl.thelpy.core.data.mapper

import pl.thelpy.core.database.model.BaselineEntity
import pl.thelpy.core.database.model.EdaSampleEntity
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.ModelVerdictEntity
import pl.thelpy.core.database.model.MomentBucketEntity
import pl.thelpy.core.database.model.MomentEntity
import pl.thelpy.core.database.model.MomentWithFeelings
import pl.thelpy.core.database.model.MotionSampleEntity
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.NoteItemEntity
import pl.thelpy.core.database.model.NoteSectionEntity
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.RatingWithFeelings
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.database.model.RawWatchFileTotalsRow
import pl.thelpy.core.database.model.SensorWindowEntity
import pl.thelpy.core.database.model.ShareMode
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.database.model.TaskEntity
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.NoteItem
import pl.thelpy.core.model.NoteSectionText
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.RawWatchFileTotals
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.TaskCompletion
import java.time.Instant

// Room entities ↔ domain models. Features never see entities (CLAUDE.md "Architecture").

internal fun TaskEntity.toModel(): HomeworkTask =
    HomeworkTask(
        id = id,
        title = title,
        description = description,
        kind = kind,
        daysOfWeek = daysOfWeek,
        dueDate = dueDate,
        reminderTime = reminderTime,
        active = active,
    )

internal fun TaskCompletionEntity.toModel(): TaskCompletion =
    TaskCompletion(id = id, taskId = taskId, date = date, note = note)

/** A stored face outside 1–5 (never written by this app) is clamped instead of crashing the screen. */
internal fun RatingWithFeelings.toModel(): Rating =
    Rating(
        date = rating.date,
        face = rating.face.coerceIn(Rating.FACE_RANGE),
        feelings = feelings.mapTo(LinkedHashSet()) { it.feeling },
    )

internal fun MomentWithFeelings.toModel(): Moment =
    Moment(
        id = moment.id,
        startedAt = moment.startedAt,
        source = moment.source,
        status = moment.status,
        description = moment.description,
        feelings = feelings.mapTo(LinkedHashSet()) { it.feeling },
        takeToSession = moment.takeToSession,
        detectorVersion = moment.detectorVersion,
    )

internal fun Moment.toEntity(): MomentEntity =
    MomentEntity(
        id = id,
        startedAt = startedAt,
        source = source,
        status = status,
        description = description,
        takeToSession = takeToSession,
        detectorVersion = detectorVersion,
    )

internal fun MomentBucketEntity.toModel(): MomentBucket =
    MomentBucket(date = date, partOfDay = partOfDay, source = source, count = count)

internal fun NoteCycleEntity.toModel(): NoteCycle =
    NoteCycle(
        id = id,
        sessionId = sessionId,
        startedAt = startedAt,
        archivedAt = archivedAt,
        shareMode = shareMode.toModel(),
        sharedAt = sharedAt,
    )

internal fun ShareMode.toModel(): NoteShareMode =
    when (this) {
        ShareMode.NONE -> NoteShareMode.NONE
        ShareMode.SHARED -> NoteShareMode.SHARED
        ShareMode.AT_SESSION -> NoteShareMode.AT_SESSION
        ShareMode.PRIVATE -> NoteShareMode.PRIVATE
    }

internal fun NoteShareMode.toEntity(): ShareMode =
    when (this) {
        NoteShareMode.NONE -> ShareMode.NONE
        NoteShareMode.SHARED -> ShareMode.SHARED
        NoteShareMode.AT_SESSION -> ShareMode.AT_SESSION
        NoteShareMode.PRIVATE -> ShareMode.PRIVATE
    }

internal fun NoteSectionEntity.toModel(): NoteSectionText =
    NoteSectionText(key = sectionKey, title = title, text = text, updatedAt = updatedAt)

internal fun NoteItemEntity.toModel(): NoteItem =
    NoteItem(id = id, momentId = momentId, feeling = feeling, label = label, addedAt = addedAt)

internal fun IbiSample.toEntity(seq: Int = 0): IbiSampleEntity =
    IbiSampleEntity(ts = ts, ibiMs = ms, status = status, seq = seq)

/**
 * The IBIs of one batch, keyed by timestamp and position among equal timestamps: the watch stamps the 0–4 IBIs of one
 * heart-rate data point with the same time, in order (W-005).
 */
internal fun List<IbiSample>.toEntities(): List<IbiSampleEntity> {
    val seen = HashMap<Instant, Int>()
    return map { sample ->
        val seq = seen.getOrDefault(sample.ts, 0)
        seen[sample.ts] = seq + 1
        sample.toEntity(seq)
    }
}

internal fun IbiSampleEntity.toModel(): IbiSample = IbiSample(ts = ts, ms = ibiMs, status = status)

internal fun EdaSample.toEntity(): EdaSampleEntity = EdaSampleEntity(ts = ts, value = value)

internal fun EdaSampleEntity.toModel(): EdaSample = EdaSample(ts = ts, value = value)

internal fun MotionSample.toEntity(): MotionSampleEntity = MotionSampleEntity(ts = ts, variance = variance)

internal fun MotionSampleEntity.toModel(): MotionSample = MotionSample(ts = ts, variance = variance)

internal fun SensorWindow.toEntity(): SensorWindowEntity =
    SensorWindowEntity(
        windowStart = windowStart,
        rmssd = rmssd,
        meanHr = meanHr,
        edaLevel = edaLevel,
        motion = motion,
        valid = valid,
    )

internal fun SensorWindowEntity.toModel(): SensorWindow =
    SensorWindow(
        windowStart = windowStart,
        rmssd = rmssd,
        meanHr = meanHr,
        edaLevel = edaLevel,
        motion = motion,
        valid = valid,
    )

internal fun Baseline.toEntity(): BaselineEntity =
    BaselineEntity(
        computedAt = computedAt,
        rmssdMedian = rmssdMedian,
        rmssdMad = rmssdMad,
        hrMedian = hrMedian,
        hrMad = hrMad,
        daysOfData = daysOfData,
    )

internal fun BaselineEntity.toModel(): Baseline =
    Baseline(
        computedAt = computedAt,
        rmssdMedian = rmssdMedian,
        rmssdMad = rmssdMad,
        hrMedian = hrMedian,
        hrMad = hrMad,
        daysOfData = daysOfData,
    )

internal fun SurveyResponseEntity.toModel(): SurveyResponse =
    SurveyResponse(
        id = id,
        trigger = trigger,
        momentId = momentId,
        scheduledAt = scheduledAt,
        promptedAt = promptedAt,
        answeredAt = answeredAt,
        updatedAt = updatedAt,
        arousal = arousal,
        valence = valence,
    )

internal fun PhoneBatterySampleEntity.toModel(): BatterySample =
    BatterySample(ts = ts, level = level, charging = charging)

internal fun RawWatchFileEntity.toModel(): RawWatchFile =
    RawWatchFile(
        fileId = fileId,
        windowStart = windowStart,
        receivedAt = receivedAt,
        sourceNode = sourceNode,
        bytes = bytes,
        path = path,
    )

internal fun RawWatchFileTotalsRow.toModel(): RawWatchFileTotals =
    RawWatchFileTotals(count = count, bytes = bytes, lastReceivedAt = lastReceivedAt)

internal fun ModelVerdictEntity.toModel(): ModelVerdict =
    ModelVerdict(
        t = t,
        probability = probability,
        fired = fired,
        worn = worn,
        onWrist = onWrist,
        imputed = imputed,
        motion = motion,
        modelId = modelId,
        modelVersion = modelVersion,
        computeMs = computeMs,
        receivedAt = receivedAt,
        hrBpm = hrBpm,
    )

internal fun ModelVerdict.toEntity(): ModelVerdictEntity =
    ModelVerdictEntity(
        t = t,
        probability = probability,
        fired = fired,
        worn = worn,
        onWrist = onWrist,
        imputed = imputed,
        motion = motion,
        modelId = modelId,
        modelVersion = modelVersion,
        computeMs = computeMs,
        receivedAt = receivedAt,
        hrBpm = hrBpm,
    )
