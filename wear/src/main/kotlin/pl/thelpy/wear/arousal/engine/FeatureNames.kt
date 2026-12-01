package pl.thelpy.wear.arousal.engine

/*
 * Arousal field test (debug builds only): the names of the base features the engine computes, exactly as
 * `uni-ml-project/src/sensor_features.py` (window_features, causal) names them. A model file may only use these
 * (plus their `_pdev` and `_excess` derivatives); ModelSpec.parse rejects any other base feature.
 */
internal object FeatureNames {
    val MOTION_PRE: List<String> =
        listOf(
            "motion_linmag_mean_pre",
            "motion_linmag_std_pre",
            "motion_linmag_p90_pre",
            "motion_active_frac_pre",
            "motion_gyro_mean_pre",
            "motion_gyro_std_pre",
            "motion_wrist_z_mean_pre",
            "motion_wrist_z_std_pre",
        )

    val MOTION_EARLY: List<String> = MOTION_PRE.map { it.removeSuffix("_pre") + "_early" }

    /** The mean heart rate of the window's valid beats (bpm); NaN when there is none (`StepResult.hrBpm`). */
    const val HR_MEAN: String = "ppg_hr_mean_pre"

    val PPG: List<String> =
        listOf(
            HR_MEAN,
            "ppg_hr_std_pre",
            "ppg_sdnn_pre",
            "ppg_rmssd_pre",
            "ppg_pnn50_pre",
            "ppg_valid_ibi_frac_pre",
            "ppg_n_beats_pre",
        )

    val OTHER: List<String> =
        listOf("pressure_v1_slope_pre", "light_mean_pre", "light_std_pre", "ped_steps_gain_pre")

    /** Coverage sensors in the training names (window_features' SENSOR_RATE_HZ keys used by the model). */
    val COVERAGE_SENSORS: List<String> = listOf("ACC", "GYR", "GRAV", "HRM_RAW", "PRESSURE", "LIGHT")

    val COVERAGE: List<String> = COVERAGE_SENSORS.flatMap { listOf("cov_${it}_pre", "gapmax_${it}_pre_s") }

    /** Every base feature the engine computes (39), in the order of `app_field.json`'s input_features. */
    val ALL: List<String> = MOTION_PRE + MOTION_EARLY + PPG + OTHER + COVERAGE

    const val PDEV_SUFFIX: String = "_pdev"
    const val EXCESS_SUFFIX: String = "_excess"
}
