package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.sensors.SensorDataSource
import java.util.Optional
import javax.inject.Inject

/** Watch connection state for features (P06, Dziś); features never touch the sensor source directly (SPEC §10.2). */
public interface WatchRepository {
    public val connection: StateFlow<WatchConnection>
}

/**
 * The sensor source is optional: `:app` binds it per flavor (watch in remote, simulator in mock, T-035a/T-062);
 * without a binding the watch is always [WatchConnection.Disconnected].
 */
internal class DefaultWatchRepository
    @Inject
    constructor(
        source: Optional<SensorDataSource>,
    ) : WatchRepository {
        override val connection: StateFlow<WatchConnection> =
            source.map { it.connection }.orElseGet { MutableStateFlow(WatchConnection.Disconnected).asStateFlow() }
    }
