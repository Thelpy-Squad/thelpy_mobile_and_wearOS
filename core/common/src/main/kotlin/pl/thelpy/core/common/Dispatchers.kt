package pl.thelpy.core.common

import javax.inject.Qualifier

/*
 * Coroutine dispatcher qualifiers (CLAUDE.md "Coroutines"). The bindings live in `:app` (Hilt module); tests
 * inject a `TestDispatcher` directly into constructors.
 */

/** `Dispatchers.IO`: disk, database and network work. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
public annotation class IoDispatcher

/** `Dispatchers.Default`: CPU work (signal pipeline, aggregation). */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
public annotation class DefaultDispatcher
