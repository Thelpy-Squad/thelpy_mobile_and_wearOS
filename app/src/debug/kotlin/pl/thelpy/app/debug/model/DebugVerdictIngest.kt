package pl.thelpy.app.debug.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.VerdictStoreResult
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The debug build's handler of the watch's verdict messages (spec §1.1 and §5.2, arousal field test). It decodes,
 * stores and acks the handled times, then starts the MODEL prompt decision on [scope] and returns, so the listener
 * waits only for the store and the ack. Garbage is ignored without an ack. A failed store leaves the message unacked,
 * so the watch resends it; a refused store (delete-all in progress) or a test that is off is never acked either. A
 * failed decision never undoes the store or the ack. Logs carry counts and outcomes only, never a probability or a
 * sensor value.
 */
@Singleton
internal class DebugVerdictIngest
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val evaluator: ModelPromptEvaluator,
        private val clock: Clock,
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
            if (stored != null && !stored.refused && arousalTest.enabled) {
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

        /** The MODEL prompt decision for the verdicts [inserted], on [scope]: the ack has gone out already. */
        private fun decideLater(inserted: List<Instant>) {
            scope.launch {
                val outcome = guarded("decision") { evaluator.evaluate(inserted) }
                Timber.d("verdicts: model prompt %s", outcome)
            }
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
