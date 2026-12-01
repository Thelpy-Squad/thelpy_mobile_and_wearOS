@file:Suppress("ForbiddenImport", "ForbiddenMethodCall") // Debug builds only: counts and timings, never values.

package pl.thelpy.wear.arousal

import android.util.Log
import javax.inject.Inject

/** Arousal field test (debug builds only): one log line. Messages carry counts and timings, never values. */
internal fun interface ArousalLog {
    fun debug(message: String)
}

/** Logcat, under [TAG]. */
internal class AndroidArousalLog
    @Inject
    constructor() : ArousalLog {
        override fun debug(message: String) {
            Log.d(TAG, message)
        }

        private companion object {
            const val TAG: String = "ThelpyArousal"
        }
    }
