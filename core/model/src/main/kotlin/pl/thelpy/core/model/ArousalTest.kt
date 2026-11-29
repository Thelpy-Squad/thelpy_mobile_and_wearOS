package pl.thelpy.core.model

import java.time.Instant

/*
 * Arousal field test (branch `feat/arousal-test`, debug builds only). Everything here is local: none of these types
 * has a remote path. The export format is `uni-ml-project/docs/test-export-format.md`.
 */

/** Why a survey row exists (`survey_response.trigger`). */
public enum class SurveyTrigger {
    /** A random prompt of the day's plan (`random-<date>-<index>`). */
    RANDOM,

    /** The app's detector asked after a moment (`moment-<id>`, the moment's source is WATCH). */
    ALERT,

    /** A moment without a prompt: "Oznacz moment" on the watch or phone, or a manual answer (`moment-<id>`). */
    MANUAL,

    /**
     * The arousal model on the watch (debug field test): a verdict kept by the enabled filters (`model-<t epoch ms>`,
     * scheduled_at = the verdict's t).
     */
    MODEL,
}

/**
 * One survey row: a prompt (when [promptedAt] is set) and the answer to its two sliders. Both sliders are 0–100 and
 * empty until the first save; [answeredAt] is the first save, [updatedAt] the last one.
 */
public data class SurveyResponse(
    /** `random-<yyyy-MM-dd>-<index>`, `moment-<moment id>` or `model-<epoch ms>` (MODEL). */
    val id: String,
    val trigger: SurveyTrigger,
    /** The moment answered (ALERT, MANUAL); `null` for RANDOM and MODEL. */
    val momentId: String?,
    /** RANDOM: the planned time; ALERT and MANUAL: the moment's start; MODEL: the verdict's time. */
    val scheduledAt: Instant?,
    /** When the notification was posted; `null` when no notification was shown. */
    val promptedAt: Instant?,
    val answeredAt: Instant?,
    val updatedAt: Instant?,
    /** Slider "Pobudzenie": 0 = calm, 100 = strongly activated. */
    val arousal: Int?,
    /** Slider "Nastrój": 0 = very unpleasant, 100 = very pleasant. */
    val valence: Int?,
)

/** A phone battery reading: [level] in percent, [charging] when plugged in or charging. */
public data class BatterySample(
    val ts: Instant,
    val level: Int,
    val charging: Boolean,
)

/**
 * A raw watch file received over the Wear Data Layer and stored under the app's private storage: one watch minute
 * ([windowStart]), kept until the retention deletes it. [path] is the absolute path of the stored file.
 */
public data class RawWatchFile(
    val fileId: String,
    val windowStart: Instant,
    val receivedAt: Instant,
    val sourceNode: String,
    val bytes: Long,
    val path: String,
)

/** Totals of the raw watch files stored on the phone (debug menu). [lastReceivedAt] is `null` when there are none. */
public data class RawWatchFileTotals(
    val count: Int,
    val bytes: Long,
    val lastReceivedAt: Instant?,
)

/**
 * One verdict of the arousal model running on the watch (debug field test, table `model_verdict`): the 150 s window
 * ending at [t] (a multiple of 30 s, unique). [probability] is `null` when the watch was not worn; [fired] = the
 * probability reached the model's threshold (decided on the watch). [imputed] = model inputs that were missing,
 * [motion] the replay motion metric (`null` = no accelerometer data), [computeMs] the watch's compute time.
 * [receivedAt] = when the phone stored it (phone clock).
 */
public data class ModelVerdict(
    val t: Instant,
    val probability: Double?,
    val fired: Boolean,
    val worn: Boolean,
    /**
     * [onWrist]: the watch was on the wrist (not charging and a valid SDK heart rate in the last 60 s); only on-wrist
     * verdicts count in the debug menu, the filters and the MODEL prompts. [worn] keeps the replay meaning (recording).
     */
    val onWrist: Boolean,
    val imputed: Int,
    val motion: Double?,
    val modelId: String,
    val modelVersion: String,
    val computeMs: Int?,
    val receivedAt: Instant,
    /**
     * [hrBpm]: the step's mean heart rate (bpm) from the beats the model's PPG features use, `null` when the window had
     * no valid beat or the verdict came from a watch build that did not send it (verdicts before schema v5).
     */
    val hrBpm: Double? = null,
)
