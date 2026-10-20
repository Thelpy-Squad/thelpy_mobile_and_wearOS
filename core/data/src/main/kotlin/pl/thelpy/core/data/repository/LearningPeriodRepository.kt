package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.SensorWindowDao
import pl.thelpy.core.model.LearningPeriod
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/**
 * The learning period (SPEC §10.3, T-066). It starts on the day (Europe/Warsaw) of the first sensor window and lasts
 * `PatientConfig.learningPeriodDays` calendar days ([DEFAULT_LEARNING_PERIOD_DAYS] without a config). The start date is
 * persisted in `AppSettings.learningStartDate` by [ensureStarted] (nightly, `BaselineWorker`); until then it is derived
 * from the earliest stored window. Local only, never leaves the phone.
 */
public interface LearningPeriodRepository {
    /** Re-evaluated whenever its inputs change; the date comparison uses the clock at emission time. */
    public val state: Flow<LearningPeriod>

    /** The state now (workers: detection, baseline). */
    public suspend fun current(): LearningPeriod

    /** Persists the start date once sensor data exists; returns the state now. */
    public suspend fun ensureStarted(): LearningPeriod

    public companion object {
        /** SPEC §10.3 default, used until the first config arrives. */
        public const val DEFAULT_LEARNING_PERIOD_DAYS: Int = 7
    }
}

internal class DefaultLearningPeriodRepository
    @Inject
    constructor(
        database: ThelpyDatabase,
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        private val clock: Clock,
    ) : LearningPeriodRepository {
        private val windowDao: SensorWindowDao = database.sensorWindowDao()

        override val state: Flow<LearningPeriod> =
            combine(
                settingsRepository.settings.map { it.learningStartDate }.distinctUntilChanged(),
                windowDao.observeEarliestWindowStart().distinctUntilChanged(),
                configRepository.config.map { it?.learningPeriodDays }.distinctUntilChanged(),
            ) { stored, earliest, days -> evaluate(stored, earliest, days) }.distinctUntilChanged()

        override suspend fun current(): LearningPeriod =
            evaluate(
                stored = settingsRepository.settings.first().learningStartDate,
                earliestWindow = windowDao.earliestWindowStart(),
                days = configRepository.config.first()?.learningPeriodDays,
            )

        override suspend fun ensureStarted(): LearningPeriod {
            if (settingsRepository.settings.first().learningStartDate == null) {
                val earliest = windowDao.earliestWindowStart()
                if (earliest != null) {
                    settingsRepository.update { settings ->
                        if (settings.learningStartDate !=
                            null
                        ) {
                            settings
                        } else {
                            settings.copy(learningStartDate = earliest.warsawDay())
                        }
                    }
                }
            }
            return current()
        }

        private fun evaluate(
            stored: LocalDate?,
            earliestWindow: Instant?,
            days: Int?,
        ): LearningPeriod {
            val start = stored ?: earliestWindow?.warsawDay()
            val length = (days ?: LearningPeriodRepository.DEFAULT_LEARNING_PERIOD_DAYS).coerceAtLeast(0).toLong()
            return when {
                start == null -> LearningPeriod.NotStarted

                clock.instant().warsawDay().isBefore(
                    start.plusDays(length),
                ) -> LearningPeriod.InProgress(start, start.plusDays(length))

                else -> LearningPeriod.Completed(start, start.plusDays(length))
            }
        }
    }

/**
 * Not `:core:common`'s `warsawDate()`/`today()`: `LocalDate.ofInstant` needs API 34 on Android (minSdk is 30, no
 * desugaring); `atZone().toLocalDate()` exists on every level.
 */
private fun Instant.warsawDay(): LocalDate = atZone(WARSAW_ZONE).toLocalDate()
