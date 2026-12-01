package pl.thelpy.app.debug.model

import javax.inject.Qualifier

/**
 * The scope the MODEL prompt decision runs on (arousal field test). The decision starts after the ingest has acked the
 * message, so it never delays the ack; bound in [DebugModelScopeModule].
 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
internal annotation class ModelScope
