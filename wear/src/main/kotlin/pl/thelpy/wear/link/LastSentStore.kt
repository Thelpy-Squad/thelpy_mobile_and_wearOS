package pl.thelpy.wear.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Ostatnia wysyłka" (W-011, W-012): when a flush last handed something to the Data Layer. Kept in the watch's settings
 * DataStore, so the status screen still shows it after a process restart; "Usuń dane z zegarka" clears it. A time,
 * never a sensor value.
 */
@Singleton
internal class LastSentStore
    @Inject
    constructor(
        private val settings: DataStore<Preferences>,
    ) {
        /** `null` until the first send (or after the watch data was deleted). */
        val lastSentAt: Flow<Instant?> =
            settings.data.map { prefs -> prefs[LAST_SENT_AT]?.let(Instant::ofEpochMilli) }.distinctUntilChanged()

        suspend fun record(at: Instant) {
            settings.edit { it[LAST_SENT_AT] = at.toEpochMilli() }
        }

        suspend fun clear() {
            settings.edit { it.remove(LAST_SENT_AT) }
        }

        private companion object {
            val LAST_SENT_AT = longPreferencesKey("last_sent_at")
        }
    }
