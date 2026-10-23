package pl.thelpy.wear.debug

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.thelpy.wear.WearConfig
import pl.thelpy.wear.link.SendIntervalSource
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug builds only: the send interval with an optional override of 1, 5 or 15 minutes kept in the settings
 * DataStore (W-011 debug status sets it), for battery and end-to-end tests. Without an override, or with a stored
 * value outside the choices, it is [WearConfig.sendInterval]. Release builds have no such class.
 */
@Singleton
internal class DebugSendInterval
    @Inject
    constructor(
        private val settings: DataStore<Preferences>,
    ) : SendIntervalSource {
        /** The override in minutes, `null` when none is set. */
        val overrideMinutes: Flow<Long?> =
            settings.data.map { prefs ->
                prefs[OVERRIDE_MINUTES]?.takeIf {
                    it in
                        WearConfig.debugSendIntervalChoicesMinutes
                }
            }

        override suspend fun sendInterval(): Duration =
            overrideMinutes.first()?.let(Duration::ofMinutes) ?: WearConfig.sendInterval

        /** Sets the override to one of [WearConfig.debugSendIntervalChoicesMinutes], or clears it with `null`. */
        suspend fun setOverrideMinutes(minutes: Long?) {
            require(
                minutes == null || minutes in WearConfig.debugSendIntervalChoicesMinutes,
            ) { "not a choice: $minutes" }
            settings.edit { prefs ->
                if (minutes == null) prefs.remove(OVERRIDE_MINUTES) else prefs[OVERRIDE_MINUTES] = minutes
            }
        }

        private companion object {
            val OVERRIDE_MINUTES = longPreferencesKey("debug_send_interval_minutes")
        }
    }
