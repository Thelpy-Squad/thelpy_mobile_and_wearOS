package pl.thelpy.core.model

import java.time.LocalDate

/**
 * The watch's learning period (SPEC §10.3): the first `PatientConfig.learningPeriodDays` calendar days (Europe/Warsaw)
 * from the first sensor data. During it the phone only collects data — the baseline is computed when it ends and no
 * automatic moments are created (rate limiting, T-063).
 */
public sealed interface LearningPeriod {
    /** No sensor data has arrived yet. */
    public data object NotStarted : LearningPeriod

    /** Collecting data; [endDate] is the first day after the period (exclusive). */
    public data class InProgress(
        val startDate: LocalDate,
        val endDate: LocalDate,
    ) : LearningPeriod

    /** Over since [endDate] (the first day after the period). */
    public data class Completed(
        val startDate: LocalDate,
        val endDate: LocalDate,
    ) : LearningPeriod
}
