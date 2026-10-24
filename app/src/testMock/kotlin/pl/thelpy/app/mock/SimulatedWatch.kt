package pl.thelpy.app.mock

import org.junit.Assume.assumeFalse
import pl.thelpy.app.BuildConfig

/**
 * Skips a test that needs the simulated watch (`src/mockSimWatch`) when mockDebug is built with
 * `-Pthelpy.realWatch=true` (D-082): that variant binds the real watch, `WearWiringTest` covers it. The gate runs
 * without the property, so these tests always run there.
 */
internal fun assumeSimulatedWatch() {
    assumeFalse("mockDebug with -Pthelpy.realWatch=true has the real watch (D-082)", BuildConfig.REAL_WATCH)
}
