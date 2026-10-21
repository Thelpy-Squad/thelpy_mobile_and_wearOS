package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.sensors.SensorBatchSink
import javax.inject.Inject

/**
 * Watch data enters the phone only with the "Dane z czujników" consent (P07/P29, T-073). Without it a batch is
 * acknowledged (`true`, so the watch stops resending it) but nothing is stored, so no windows, baseline or automatic
 * moments are produced. "Oznacz moment" from the watch tile is the patient's own action and is always recorded.
 */
internal class ConsentGatedSensorBatchSink
    @Inject
    constructor(
        private val delegate: LocalSensorRepository,
        private val settingsRepository: SettingsRepository,
    ) : SensorBatchSink {
        override suspend fun ingest(batch: SensorBatch): Boolean =
            if (settingsRepository.settings
                    .first()
                    .consents.sensorData
            ) {
                delegate.ingest(batch)
            } else {
                true
            }

        override suspend fun mark(event: MomentMarkEvent) {
            delegate.mark(event)
        }
    }
