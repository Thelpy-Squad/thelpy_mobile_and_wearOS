package pl.thelpy.core.data.notifications

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import pl.thelpy.core.common.warsawDate
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** The phone app's first install date in Warsaw time: day 0 of the arousal test's random prompt plan. */
public fun interface InstallDateSource {
    /** `null` when the platform does not report it. */
    public fun firstInstallDate(): LocalDate?
}

/** `firstInstallTime` of this app (`PackageInfo`); needs no permission. */
internal class PackageInstallDateSource
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : InstallDateSource {
        override fun firstInstallDate(): LocalDate? {
            val info =
                try {
                    packageInfo(context.packageManager, context.packageName)
                } catch (_: PackageManager.NameNotFoundException) {
                    return null
                }
            return Instant.ofEpochMilli(info.firstInstallTime).warsawDate()
        }

        private fun packageInfo(
            manager: PackageManager,
            packageName: String,
        ): PackageInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                manager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                legacyPackageInfo(manager, packageName)
            }

        @Suppress("DEPRECATION") // API 30–32 (minSdk 30): the flags-less call is the only one there.
        private fun legacyPackageInfo(
            manager: PackageManager,
            packageName: String,
        ): PackageInfo = manager.getPackageInfo(packageName, 0)
    }
