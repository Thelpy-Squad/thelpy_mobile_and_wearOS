package pl.thelpy.wear.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import pl.thelpy.wear.link.PhonePresence
import pl.thelpy.wear.sensing.SensorReading
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.sensing.TrackerHealth
import pl.thelpy.wear.sensing.TrackerKind
import pl.thelpy.wear.sensing.allTrackers
import pl.thelpy.wear.service.SensingPermissions
import pl.thelpy.wear.service.SensingServiceStarter

/** Preferences in memory: the settings DataStore without files or its own threads. */
internal class InMemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        transform(state.value).also { state.value = it }
}

/** Records starts and stops instead of starting the sensing service. */
internal class FakeServiceStarter : SensingServiceStarter {
    var running: Boolean = false
        private set
    var starts: Int = 0
        private set

    override fun start() {
        running = true
        starts++
    }

    override fun stop() {
        running = false
    }
}

/** Permissions whose grant state the test sets ([missing]). */
internal class FakeSensingPermissions(
    override val requested: List<String> = listOf("android.permission.ACTIVITY_RECOGNITION"),
    var missing: List<String> = emptyList(),
) : SensingPermissions {
    override fun missingRequired(): List<String> = missing
}

/** Trackers whose health the test sets; no readings. */
internal class HealthOnlyTrackers : SensorTrackers {
    override val health: MutableStateFlow<Map<TrackerKind, TrackerHealth>> =
        MutableStateFlow(allTrackers(TrackerHealth.Off))

    override fun readings(): Flow<SensorReading> = emptyFlow()
}

/** A phone that is nearby when [nearby] says so; counts the lookups. */
internal class FakePhonePresence(
    var nearby: Boolean = true,
) : PhonePresence {
    var checks: Int = 0
        private set

    override suspend fun isPhoneNearby(): Boolean {
        checks++
        return nearby
    }
}
