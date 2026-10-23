package pl.thelpy.core.data.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchStatus
import pl.thelpy.core.sensors.SensorDataSource
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Optional
import javax.inject.Inject

/** Watch state for features (P06, P29, Dziś); features never touch the sensor source directly (SPEC §10.2). */
public interface WatchRepository {
    /** Connected while a node advertising the Thelpy watch capability (`thelpy_watch`) is reachable. */
    public val connection: StateFlow<WatchConnection>

    /**
     * When the phone last stored a batch from the watch: the receipt time on the phone clock, not the watch's
     * `sentAt` (a backlog flushed after a long disconnect is old data arriving over a live link). `null` when no
     * receipt is stored: none yet, or none within the 7-day retention. Batches discarded without the sensor-data
     * consent leave no receipt.
     */
    public val lastBatchAt: Flow<Instant?>

    /** [connection] and [lastBatchAt] combined; turns [WatchStatus.Stale] by itself once [WatchStaleness] passes. */
    public val status: Flow<WatchStatus>
}

/** When the phone treats the watch data as stale (W-004). */
public object WatchStaleness {
    /** The watch's send interval (`WearConfig.sendIntervalMinutes` in `:wear`): batches arrive in 5-minute bundles. */
    public val SEND_INTERVAL: Duration = Duration.ofMinutes(5)

    /** Three missed bundles: shorter thresholds would flag every normal gap between two bundles. */
    public val STALE_AFTER: Duration = SEND_INTERVAL.multipliedBy(3)
}

/**
 * Pure mapping of the watch state at [now]. Stale only when a stored batch is older than
 * [WatchStaleness.STALE_AFTER] (strictly); without any stored batch a reachable watch counts as connected.
 */
internal fun watchStatus(
    connection: WatchConnection,
    lastBatchAt: Instant?,
    now: Instant,
): WatchStatus =
    when (connection) {
        WatchConnection.Disconnected -> {
            WatchStatus.Disconnected
        }

        is WatchConnection.Connected -> {
            if (lastBatchAt != null && Duration.between(lastBatchAt, now) > WatchStaleness.STALE_AFTER) {
                WatchStatus.Stale(connection.modelName, lastBatchAt)
            } else {
                WatchStatus.Connected(connection.modelName, lastBatchAt)
            }
        }
    }

/**
 * [watchStatus] over time: re-evaluated on every change of [connection] or [lastBatchAt] and, while connected with a
 * recent batch, again just after that batch turns stale (the clock is injected; no ticking while nothing can change).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun watchStatusFlow(
    connection: Flow<WatchConnection>,
    lastBatchAt: Flow<Instant?>,
    clock: Clock,
): Flow<WatchStatus> =
    combine(connection, lastBatchAt.distinctUntilChanged()) { c, last -> c to last }
        .flatMapLatest { (c, last) ->
            flow {
                var status = watchStatus(c, last, clock.instant())
                emit(status)
                var staleAt = status.staleAt()
                while (staleAt != null) {
                    // Wake just after the threshold (stale is strictly older than STALE_AFTER).
                    delay(Duration.between(clock.instant(), staleAt).toMillis().coerceAtLeast(0) + 1)
                    status = watchStatus(c, last, clock.instant())
                    emit(status)
                    staleAt = status.staleAt()
                }
            }
        }.distinctUntilChanged()

/** When a fresh [WatchStatus.Connected] turns stale; `null` when the status cannot change by time alone. */
private fun WatchStatus.staleAt(): Instant? =
    (this as? WatchStatus.Connected)?.lastBatchAt?.plus(WatchStaleness.STALE_AFTER)

/**
 * The sensor source is optional: `:app` binds it per flavor (watch in remote, simulator in mock, T-035a/T-062);
 * without a binding the watch is always [WatchConnection.Disconnected]. [lastBatchAt] comes from the batch receipts in
 * Room (written by `SensorRepository.ingest`), so it works the same for the watch and the simulator.
 */
internal class DefaultWatchRepository
    @Inject
    constructor(
        source: Optional<SensorDataSource>,
        database: ThelpyDatabase,
        clock: Clock,
    ) : WatchRepository {
        override val connection: StateFlow<WatchConnection> =
            source.map { it.connection }.orElseGet { MutableStateFlow(WatchConnection.Disconnected).asStateFlow() }

        override val lastBatchAt: Flow<Instant?> =
            database.sensorBatchDao().observeLastReceivedAt().distinctUntilChanged()

        override val status: Flow<WatchStatus> = watchStatusFlow(connection, lastBatchAt, clock)
    }
