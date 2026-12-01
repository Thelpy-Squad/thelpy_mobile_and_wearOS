package pl.thelpy.app.arousal

import javax.inject.Qualifier

/**
 * The scope of the decisions after a verdict message (the moment, and the debug MODEL survey). They start after the
 * ingest has acked the message, so they never delay the ack; bound in `ModelScopeModule` (D-104).
 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
internal annotation class ModelScope
