package pl.thelpy.app.debug.model

import kotlinx.coroutines.CancellationException
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The debug build's handler of the watch's verdict messages (spec §1.1 and §5.2, arousal field test): decodes, stores,
 * acks the stored times to the sending node, then runs the MODEL prompt decision. Garbage is ignored without an ack. A
 * failed store leaves the message unacked, so the watch resends it. A failed decision never undoes the store or the
 * ack. Logs carry counts and outcomes only, never a probability or a sensor value.
 */
@Singleton
internal class DebugVerdictIngest
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val evaluator: ModelPromptEvaluator,
        private val clock: Clock,
    ) : ArousalVerdictReceiver {
        override suspend fun onVerdicts(
            sourceNodeId: String,
            payload: ByteArray,
            ack: suspend (ByteArray) -> Boolean,
        ) {
            val verdicts = VerdictCodec.decode(payload)?.map { it.toModel(clock.instant()) }.orEmpty()
            if (verdicts.isEmpty()) return

            val stored = guarded("store") { arousalTest.storeVerdicts(verdicts) } ?: return
            if (stored.isNotEmpty()) {
                val acked = ack(VerdictCodec.encodeAck(stored.map(Instant::toEpochMilli)))
                Timber.d("verdicts: %d handled, ack sent: %s", stored.size, acked)
            }
            val outcome = guarded("decision") { evaluator.evaluate() }
            Timber.d("verdicts: model prompt %s", outcome)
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
