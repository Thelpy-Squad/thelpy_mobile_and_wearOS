package pl.thelpy.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.sensing.StressDetector
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import javax.inject.Inject

/** What one [BaselineUpdater.update] run did. */
internal sealed interface BaselineUpdate {
    /** No sensor data yet. */
    data object NotStarted : BaselineUpdate

    /** Still in the learning period: nothing computed. */
    data class Learning(
        val endDate: LocalDate,
    ) : BaselineUpdate

    /** A new baseline was stored. */
    data class Computed(
        val baseline: Baseline,
    ) : BaselineUpdate

    /** Not enough valid windows; the previous baseline (if any) stays in use. */
    data object NotEnoughData : BaselineUpdate
}

/**
 * Baseline schedule (SPEC §10.3 step 3): nothing during the learning period; when it ends, the first baseline from
 * the valid windows of the learning period; afterwards a rolling [ROLLING_HISTORY] recomputed nightly. If the learning
 * period alone has too little valid data, the rolling history is used until a baseline can be computed.
 */
internal class BaselineUpdater
    @Inject
    constructor(
        private val learningPeriodRepository: LearningPeriodRepository,
        private val sensorRepository: SensorRepository,
        private val detector: StressDetector,
        private val clock: Clock,
    ) {
        suspend fun update(): BaselineUpdate =
            when (val state = learningPeriodRepository.ensureStarted()) {
                LearningPeriod.NotStarted -> BaselineUpdate.NotStarted
                is LearningPeriod.InProgress -> BaselineUpdate.Learning(state.endDate)
                is LearningPeriod.Completed -> recompute(state)
            }

        private suspend fun recompute(period: LearningPeriod.Completed): BaselineUpdate {
            val now = clock.instant()
            val first =
                if (sensorRepository.latestBaseline.first() == null) {
                    detector.computeBaseline(
                        sensorRepository.windowsBetween(period.startDate.startOfDay(), period.endDate.startOfDay()),
                    )
                } else {
                    null
                }
            val baseline =
                first ?: detector.computeBaseline(sensorRepository.windowsBetween(now.minus(ROLLING_HISTORY), now))
            if (baseline == null) return BaselineUpdate.NotEnoughData
            sensorRepository.saveBaseline(baseline)
            return BaselineUpdate.Computed(baseline)
        }

        private fun LocalDate.startOfDay() = atStartOfDay(WARSAW_ZONE).toInstant()

        companion object {
            val ROLLING_HISTORY: Duration = Duration.ofDays(14)
        }
    }

/** Nightly baseline recomputation and learning period end detection (SPEC §10.3, §11; T-066). Local only. */
@HiltWorker
internal class BaselineWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val baselineUpdater: BaselineUpdater,
    ) : CoroutineWorker(context, params) {
        /**
         * A failure (e.g. the database) ends this run as failed; the next nightly run tries again. No retry/backoff:
         * WorkManager does not allow backoff for device-idle work.
         */
        @Suppress("TooGenericExceptionCaught") // Any failure of the local data must end the run, never crash the app.
        override suspend fun doWork(): Result =
            try {
                baselineUpdater.update()
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.failure()
            }
    }
