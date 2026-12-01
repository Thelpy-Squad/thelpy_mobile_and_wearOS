@file:Suppress("ForbiddenImport", "ForbiddenMethodCall") // Debug builds only: counts and timings, never values.

package pl.thelpy.wear.arousal

import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** Debug builds: the model's diagnostics in Logcat, under [TAG]. Messages carry counts and timings, never values. */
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

@Module
@InstallIn(SingletonComponent::class)
internal interface ArousalLogModule {
    @Binds
    fun log(log: AndroidArousalLog): ArousalLog
}
