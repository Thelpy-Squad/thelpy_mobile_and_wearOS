package pl.thelpy.wear.sensing

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** [SensorTrackers] fed by the test ([readings] channel); [collectors] tells whether the trackers are "on". */
internal class FakeSensorTrackers : SensorTrackers {
    val pending = Channel<SensorReading>(Channel.UNLIMITED)
    val collectors = MutableStateFlow(0)

    override val health: StateFlow<Map<TrackerKind, TrackerHealth>> = MutableStateFlow(allTrackers(TrackerHealth.Off))

    override fun readings(): Flow<SensorReading> =
        flow {
            collectors.update { it + 1 }
            try {
                for (reading in pending) emit(reading)
            } finally {
                collectors.update { it - 1 }
            }
        }
}
