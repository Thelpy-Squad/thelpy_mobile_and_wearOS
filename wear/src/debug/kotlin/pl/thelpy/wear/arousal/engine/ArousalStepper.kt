package pl.thelpy.wear.arousal.engine

/*
 * Arousal field test (debug builds only): one model step at t, the replay's LogRegDetector in steps mode
 * (`uni-ml-project/replay/detectors.py`): the 39 window features, the person baseline (`_pdev`), the HR excess,
 * imputation, scaling and the logistic score, plus the replay stream's motion value for the phone's mute filter.
 * Pure Kotlin: the caller owns threading (one step at a time, with the buffer) and the clock.
 */

/** The spacing of the steps: one every 30 s, at whole multiples of it in epoch ms. */
internal const val STEP_INTERVAL_MS: Long = 30_000L

/**
 * The outcome of one step. [probability] is null when not [worn]; [fired] = worn and probability >= threshold.
 * [worn] means the recorder was running (see [Worn]), so it is true on the charger too; it is not the on-body signal.
 * [imputed] counts the missing feature_order values before imputation. [motion] is NaN when there is no
 * accelerometer sample in the 60 s before t. [features] holds every feature_order value before imputation (base,
 * `_pdev` and `_excess`; NaN = missing). [computeNanos] is the time spent in [ArousalStepper.step]. [hrBpm] is the mean
 * heart rate of the window's valid beats, `ppg_hr_mean_pre`; NaN when none.
 */
internal data class StepResult(
    val tMs: Long,
    val probability: Double?,
    val fired: Boolean,
    val worn: Boolean,
    val imputed: Int,
    val motion: Double,
    val computeNanos: Long,
    val features: Map<String, Double>,
    val hrBpm: Double = Double.NaN,
)

/**
 * Scores steps with [spec] and the person [baseline] (whose columns must be the model's person_baseline columns).
 * Only the on-wrist steps record their base values into the baseline (the replay's `pdev_record = "on_wrist"`): an
 * off-wrist step gets its deviations against the current medians and is not recorded. The caller passes increasing
 * [step] times (multiples of 30 s).
 */
internal class ArousalStepper(
    private val spec: ModelSpec,
    private val baseline: PersonBaseline,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    private val columns: List<String> = spec.personBaseline?.columns.orEmpty()

    init {
        require(baseline.columns == columns) { "baseline columns differ from the model's person_baseline columns" }
        val unknown = spec.baseFeatures.filterNot { it in FeatureNames.ALL }
        require(unknown.isEmpty()) { "model needs features the engine does not compute: ${unknown.joinToString()}" }
    }

    /**
     * The step whose window is [tMs] - 150 s until [tMs]. [worn]: a raw minute started in the 90 s before it.
     * [onWrist]: the step is on the wrist, so its base values are recorded into the baseline; an off-wrist step is
     * scored with the same medians but leaves no trace in the baseline.
     * [tMs] must be a multiple of [STEP_INTERVAL_MS]. The step records into the baseline, which writes its store (the
     * file store can throw an IOException): callers catch it, the engine does not swallow it.
     */
    fun step(
        buffer: RawBuffer,
        tMs: Long,
        worn: Boolean,
        onWrist: Boolean,
    ): StepResult {
        require(tMs % STEP_INTERVAL_MS == 0L) { "step time $tMs ms is not a whole 30 s step" }
        val start = nanoTime()
        val inputs = HashMap<String, Double>(WindowFeatures.compute(buffer, tMs))
        val hrBpm = inputs.getValue(FeatureNames.HR_MEAN)
        val values = DoubleArray(columns.size) { inputs.getValue(columns[it]) }
        val deviations = baseline.deviationsAndRecord(tMs, values, record = onWrist)
        columns.forEachIndexed { i, column -> inputs[column + FeatureNames.PDEV_SUFFIX] = deviations[i] }
        val score = Scorer.score(spec, inputs)
        spec.hrExcess?.hrCols?.forEachIndexed { i, h -> inputs[h + FeatureNames.EXCESS_SUFFIX] = score.excess[i] }
        val motion = MotionMetric.compute(buffer, tMs)
        val probability = if (worn) score.probability else null
        return StepResult(
            tMs = tMs,
            probability = probability,
            fired = probability != null && probability >= spec.threshold,
            worn = worn,
            imputed = score.imputed,
            motion = motion,
            computeNanos = nanoTime() - start,
            features = spec.featureOrder.associateWith { inputs.getValue(it) },
            hrBpm = hrBpm,
        )
    }
}
