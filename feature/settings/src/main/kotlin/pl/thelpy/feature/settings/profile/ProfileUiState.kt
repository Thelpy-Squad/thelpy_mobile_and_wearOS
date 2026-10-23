package pl.thelpy.feature.settings.profile

import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.WidgetType

/** P29 states. */
internal sealed interface ProfileUiState {
    data object Loading : ProfileUiState

    data class Content(
        /** `null` before the first config arrived (or after delete-all). */
        val therapistName: String?,
        val alias: String?,
        /** P32: the therapist ended the therapy; data is read-only, delete stays available. */
        val therapyEnded: Boolean,
        /** Enabled pilot widgets in a fixed order, shown as locked rows ("Ustawia terapeuta"). */
        val widgets: List<WidgetType>,
        val consents: Consents,
        /** Notifications wanted but not allowed by the system: the toggle stays off and the screen explains why. */
        val notificationsBlocked: Boolean,
        /** Connected watch model, `null` when no watch is connected. */
        val watchModel: String?,
        /**
         * The watch is connected but no data arrived for longer than `WatchStaleness.STALE_AFTER` (W-004); only while
         * the sensor-data consent is on (without it the phone stores nothing, so "no data" is expected).
         */
        val watchStale: Boolean = false,
        val appLockEnabled: Boolean,
        /** `false` when the phone has no screen lock, so the app lock cannot ask for unlocking. */
        val deviceLockSet: Boolean,
    ) : ProfileUiState {
        /** P19 is reachable only while the therapist has the moments widget on. */
        val showMomentSettings: Boolean get() = WidgetType.MOMENTS in widgets
    }
}

/** P29 events. Platform checks (notification permission, screen lock) are done by the route and reported here. */
internal sealed interface ProfileEvent {
    /** The patient turned notifications on and the permission request (or check) finished. */
    data class NotificationPermissionResult(
        val granted: Boolean,
    ) : ProfileEvent

    /** Reported on every resume (the patient may come back from the system settings). */
    data class NotificationPermissionChecked(
        val granted: Boolean,
    ) : ProfileEvent

    data object NotificationsOff : ProfileEvent

    data class SensorDataChanged(
        val enabled: Boolean,
    ) : ProfileEvent

    data class MomentCountersChanged(
        val enabled: Boolean,
    ) : ProfileEvent

    data class AppLockChanged(
        val enabled: Boolean,
    ) : ProfileEvent

    /** Reported on every resume (the patient may come back from the security settings). */
    data class DeviceLockChecked(
        val set: Boolean,
    ) : ProfileEvent
}
