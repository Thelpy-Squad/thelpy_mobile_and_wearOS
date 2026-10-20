package pl.thelpy.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber

@HiltAndroidApp
internal class ThelpyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        plantLoggingTrees(isDebug = BuildConfig.DEBUG)
    }
}

/** Release builds plant no Timber tree, so nothing is logged (SPEC §12). Idempotent. */
internal fun plantLoggingTrees(isDebug: Boolean) {
    if (isDebug && Timber.treeCount == 0) {
        Timber.plant(Timber.DebugTree())
    }
}
