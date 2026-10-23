package pl.thelpy.wear.service

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * Runtime permissions of the sensing service (W-009/W-010), per flavor (bound in each flavor's `PermissionsModule`).
 * The service starts only when [missingRequired] is empty: a foreground service of type `health` needs a granted
 * health or activity permission on API 34+, and the trackers need theirs.
 */
internal interface SensingPermissions {
    /** Every runtime permission the permissions screen asks for (W-011), in asking order. */
    val requested: List<String>

    /** Required permissions not granted now; empty when the service may start. */
    fun missingRequired(): List<String>
}

/** [SensingPermissions] checked with the platform. [required] must be a subset of [requested]. */
internal class PlatformSensingPermissions(
    context: Context,
    override val requested: List<String>,
    private val required: List<String>,
) : SensingPermissions {
    private val appContext = context.applicationContext

    init {
        require(requested.containsAll(required)) { "required permissions must be requested" }
    }

    override fun missingRequired(): List<String> =
        required.filter { ContextCompat.checkSelfPermission(appContext, it) != PackageManager.PERMISSION_GRANTED }
}
