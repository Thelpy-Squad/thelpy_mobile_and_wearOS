package pl.thelpy.core.common

import javax.inject.Qualifier

/**
 * Arousal field test (branch `feat/arousal-test`): a `Boolean` that is `true` only in debug builds of this branch
 * (`BuildConfig.AROUSAL_TEST` of `:app`, bound there). Everything the test adds (sliders, random prompts, raw watch
 * files, battery log, 30-day retention) checks it; with `false` the app behaves as on `main`.
 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
public annotation class ArousalTestEnabled
