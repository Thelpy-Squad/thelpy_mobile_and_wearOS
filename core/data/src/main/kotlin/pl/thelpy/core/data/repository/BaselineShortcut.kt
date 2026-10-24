package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.today
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.sensing.StressDetector
import java.time.Clock
import java.time.Duration
import javax.inject.Inject

/** Result of [BaselineShortcut.fromRecentData]. */
public sealed interface BaselineShortcutResult {
    /** Stored; the learning period now counts as ended. */
    public data class Computed(
        val baseline: Baseline,
    ) : BaselineShortcutResult

    /** Fewer valid windows than the detector needs (about 30 minutes of wear) in [BaselineShortcut.RECENT]. */
    public data object NotEnoughData : BaselineShortcutResult
}

/**
 * Debug menu only (D-084): skips the learning period for testing with a real watch. Computes a baseline with the
 * detector's own rules from the valid windows of the last [RECENT], stores it and moves the learning period start back
 * so the period has ended today; the moment chart (P16, P18) and detection work at once. Local data only.
 */
public interface BaselineShortcut {
    public suspend fun fromRecentData(): BaselineShortcutResult

    public companion object {
        public val RECENT: Duration = Duration.ofHours(24)
    }
}

internal class DefaultBaselineShortcut
    @Inject
    constructor(
        private val sensorRepository: SensorRepository,
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        private val detector: StressDetector,
        private val clock: Clock,
    ) : BaselineShortcut {
        override suspend fun fromRecentData(): BaselineShortcutResult {
            val now = clock.instant()
            val baseline =
                detector.computeBaseline(sensorRepository.windowsBetween(now.minus(BaselineShortcut.RECENT), now))
                    ?: return BaselineShortcutResult.NotEnoughData
            sensorRepository.saveBaseline(baseline)
            val days =
                configRepository.config.first()?.learningPeriodDays
                    ?: LearningPeriodRepository.DEFAULT_LEARNING_PERIOD_DAYS
            val ended = clock.today().minusDays(days.toLong())
            settingsRepository.update { settings ->
                val start = settings.learningStartDate
                if (start != null && !start.isAfter(ended)) settings else settings.copy(learningStartDate = ended)
            }
            return BaselineShortcutResult.Computed(baseline)
        }
    }
