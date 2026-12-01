package pl.thelpy.app.debug.model

import pl.thelpy.app.arousal.StoredVerdictsListener
import pl.thelpy.core.data.repository.ArousalTestRepository
import timber.log.Timber
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The arousal field test's MODEL survey decision (spec §5.5), after the product's moment decision for the same message
 * (D-104). It runs only while the field test is on; the ingest guards the call and logs a failure by its class name.
 */
@Singleton
internal class ModelSurveyListener
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val evaluator: ModelPromptEvaluator,
    ) : StoredVerdictsListener {
        override suspend fun onVerdictsStored(inserted: List<Instant>) {
            if (!arousalTest.enabled) return
            val outcome = evaluator.evaluate(inserted)
            Timber.d("verdicts: model prompt %s", outcome)
        }
    }
