package pl.thelpy.app.arousal

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.data.di.SystemClock
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.VerdictStoreResult
import pl.thelpy.core.data.sensing.ModelMoments
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A step after a verdict message was stored and acked, with the verdict times it inserted. Debug builds add the
 * arousal field test's MODEL survey decision; release builds add none.
 */
internal fun interface StoredVerdictsListener {
    suspend fun onVerdictsStored(inserted: List<Instant>)
}

/**
 * The phone's handler of the on-watch model's verdict messages (D-104), in every build. It decodes, stores and acks the
 * handled times, then decides on [scope] and returns, so the listener waits only for the store and the ack: the newest
 * fresh on-wrist verdict that the filters keep as an alert (mute, persistence, rising edge, cooldown) becomes a moment
 * through [ModelMoments], then the [listeners] run. Garbage is ignored without an ack; a failed store leaves the
 * message unacked, so the watch resends it; a refused store (delete-all in progress) is never acked. A failed decision
 * never undoes the store or the ack. Logs carry counts and outcomes only, never a probability or a sensor value (and
 * release builds plant no log tree).
 */
@Singleton
@Suppress("LongParameterList") // The store, the moments, the hooks, two clocks and the scope.
internal class ModelVerdictIngest
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val modelMoments: ModelMoments,
        private val listeners: Set<@JvmSuppressWildcards StoredVerdictsListener>,
        private val clock: Clock,
        @param:SystemClock private val systemClock: Clock,
        @param:ModelScope private val scope: CoroutineScope,
    ) : ArousalVerdictReceiver {
        override suspend fun onVerdicts(
            sourceNodeId: String,
            payload: ByteArray,
            ack: suspend (ByteArray) -> Boolean,
        ) {
            val decoded = VerdictCodec.decode(payload) ?: return
            val models = decoded.valid.map { it.toModel(clock.instant()) }
            val stored = guarded("store") { arousalTest.storeVerdicts(models) }
            if (stored != null && !stored.refused) {
                acknowledge(decoded, stored, ack)
                decideLater(stored.inserted)
            }
        }

        /** Acks the times of [decoded] that are handled now (stored, stored before, or discarded), in message order. */
        private suspend fun acknowledge(
            decoded: DecodedVerdicts,
            stored: VerdictStoreResult,
            ack: suspend (ByteArray) -> Boolean,
        ) {
            val handled = (stored.handled.map(Instant::toEpochMilli) + decoded.discarded).toSet()
            val times = decoded.times.filter { it in handled }
            if (times.isEmpty()) return
            val acked = ack(VerdictCodec.encodeAck(times))
            Timber.d("verdicts: %d handled, ack sent: %s", times.size, acked)
        }

        /** The moment decision, then the hooks, for the verdicts [inserted], on [scope]: the ack has gone out. */
        private fun decideLater(inserted: List<Instant>) {
            if (inserted.isEmpty()) return
            scope.launch {
                val moment = guarded("moment") { decideMoment(inserted) }
                Timber.d("verdicts: moment %s", moment)
                listeners.forEach { listener -> guarded("listener") { listener.onVerdictsStored(inserted) } }
            }
        }

        /** Whether the newest alert among the fresh on-wrist verdicts [inserted] became a moment. */
        private suspend fun decideMoment(inserted: List<Instant>): Boolean {
            val latest = latestAlert(inserted)
            return latest != null && modelMoments.onModelAlert(latest.t, "${latest.modelId}@${latest.modelVersion}")
        }

        /** The newest fresh on-wrist verdict among [inserted] that every filter keeps as an alert, if any. */
        private suspend fun latestAlert(inserted: List<Instant>): ModelVerdict? {
            // Freshness is judged on the phone's real time: a late or backlog verdict never asks.
            val now = systemClock.instant()
            val times = inserted.toSet()
            val candidates =
                arousalTest
                    .verdictsBetween(inserted.min(), inserted.max().plusMillis(1))
                    .filter { it.t in times && it.onWrist && Duration.between(it.t, now).abs() <= FRESHNESS }
                    .sortedBy { it.t }
            if (candidates.isEmpty()) return null
            val history =
                arousalTest.verdictsBetween(
                    candidates.first().t.minus(LOOKBACK),
                    candidates.last().t.plusMillis(1),
                )
            val alerts = ModelFilters.alerts(history.onWristSteps(), ALL_FILTERS).toSet()
            return candidates.lastOrNull { it.t.toEpochMilli() in alerts }
        }

        companion object {
            /** A verdict becomes a moment only within 5 min of now (phone real time), like a live detection. */
            val FRESHNESS: Duration = Duration.ofMinutes(5)

            /** How far back the filters look: mute and persistence need the verdicts before the newest one. */
            val LOOKBACK: Duration = Duration.ofHours(24)

            /** The product runs every filter of the field test's replay (spec §5.4). */
            val ALL_FILTERS: FilterSwitches = FilterSwitches(mute = true, persistence = true, cooldown = true)
        }
    }

private fun WireVerdict.toModel(receivedAt: Instant): ModelVerdict =
    ModelVerdict(
        t = Instant.ofEpochMilli(t),
        probability = p,
        fired = fired,
        worn = worn,
        onWrist = onWrist,
        imputed = imputed,
        motion = motion,
        modelId = model,
        modelVersion = version,
        computeMs = computeMs,
        receivedAt = receivedAt,
        hrBpm = hrBpm,
    )

/**
 * Runs [block]; a failure other than cancellation is logged by its class name and yields `null`, so the caller stops
 * at that step and the listener never crashes on a verdict.
 */
@Suppress("TooGenericExceptionCaught") // The repository and the decision may fail in any way; the message is then lost.
private inline fun <T : Any> guarded(
    step: String,
    block: () -> T,
): T? =
    try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Exception) {
        Timber.w("verdicts: %s failed (%s)", step, failure.javaClass.simpleName)
        null
    }

/** The model's verdict receiver and its hooks, in every build (D-104). */
@Module
@InstallIn(SingletonComponent::class)
internal interface ModelVerdictModule {
    @Binds
    fun verdictReceiver(impl: ModelVerdictIngest): ArousalVerdictReceiver

    @Multibinds
    fun storedVerdictsListeners(): Set<StoredVerdictsListener>
}

/**
 * The scope of the decisions after a verdict message. One for the app, so a decision outlives the listener call that
 * started it; a separate object because Dagger takes `@Provides` from objects.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object ModelScopeModule {
    @Provides
    @Singleton
    @ModelScope
    fun modelScope(
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ): CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
}
