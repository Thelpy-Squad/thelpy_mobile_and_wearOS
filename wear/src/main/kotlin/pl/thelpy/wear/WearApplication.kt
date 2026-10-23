package pl.thelpy.wear

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Galaxy Watch app (M9): a background sensor that sends bundled batches to the paired phone only. */
@HiltAndroidApp
internal class WearApplication : Application()
