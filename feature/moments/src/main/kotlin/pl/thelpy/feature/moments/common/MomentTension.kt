package pl.thelpy.feature.moments.common

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import pl.thelpy.core.data.repository.SensorRepository
import java.time.Instant

/**
 * The `TensionChart` series (P16, P18) of the moment starting at the latest value of [startedAt]: `null` without a
 * moment, without a baseline or with too little watch data ([TensionSeries.build]). Local data only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun SensorRepository.observeTension(startedAt: Flow<Instant?>): Flow<MomentTension?> =
    startedAt
        .distinctUntilChanged()
        .flatMapLatest { start ->
            if (start == null) {
                flowOf(null)
            } else {
                combine(observeWindows(TensionSeries.from(start), TensionSeries.to(start)), latestBaseline) {
                    windows,
                    baseline,
                    ->
                    TensionSeries.build(windows, baseline, start)
                }
            }
        }
