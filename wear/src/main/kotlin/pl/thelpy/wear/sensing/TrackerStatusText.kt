package pl.thelpy.wear.sensing

import androidx.annotation.StringRes
import pl.thelpy.wear.R

/**
 * Status line for a tracker that does not work (W-010; shown by the status screen, W-011). Calm wording, no values,
 * nothing about stress. [TrackerProblem.DEVELOPER_MODE] (SDK_POLICY_ERROR) tells the user what to switch on.
 */
@StringRes
internal fun TrackerProblem.statusText(): Int =
    when (this) {
        TrackerProblem.PERMISSION -> R.string.tracker_problem_permission
        TrackerProblem.DEVELOPER_MODE -> R.string.tracker_problem_developer_mode
        TrackerProblem.SERVICE_UNAVAILABLE -> R.string.tracker_problem_service_unavailable
        TrackerProblem.NO_DATA -> R.string.tracker_problem_no_data
    }
