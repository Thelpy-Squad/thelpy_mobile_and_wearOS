package pl.thelpy.wear.batch

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Source of new random ids (batch ids, mark ids, the device id); replaced by a sequence in tests. */
internal fun interface UuidGenerator {
    fun next(): UUID
}

/** The `deviceId` of every [pl.thelpy.core.model.SensorBatch]: a random UUID, created once and then kept. */
internal interface DeviceIdStore {
    suspend fun deviceId(): String

    /** "Usuń dane z zegarka" (W-012): drops the id; the next [deviceId] is a new random one. */
    suspend fun forget()
}

/**
 * [DeviceIdStore] in the watch's settings DataStore. A random id, not a hardware identifier: it only tells the phone
 * which watch a batch came from.
 */
@Singleton
internal class DataStoreDeviceIdStore
    @Inject
    constructor(
        private val settings: DataStore<Preferences>,
        private val ids: UuidGenerator,
    ) : DeviceIdStore {
        @Volatile private var cached: String? = null

        override suspend fun deviceId(): String =
            cached ?: settings
                .edit { prefs -> if (prefs[DEVICE_ID] == null) prefs[DEVICE_ID] = ids.next().toString() }
                .let { prefs -> checkNotNull(prefs[DEVICE_ID]) }
                .also { cached = it }

        override suspend fun forget() {
            cached = null
            settings.edit { it.remove(DEVICE_ID) }
        }

        private companion object {
            val DEVICE_ID = stringPreferencesKey("device_id")
        }
    }
