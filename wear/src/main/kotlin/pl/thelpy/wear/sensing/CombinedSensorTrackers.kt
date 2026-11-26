package pl.thelpy.wear.sensing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn

/**
 * Several [SensorTrackers] side by side (arousal test): the Samsung trackers and the Android sensors. [readings] merges
 * the readings of all parts. Each kind's [health] comes from the part that owns it, so a part's state for a kind it
 * does not own (its own "Failed" after a lost connection, say) never shows; a kind owned by no part is
 * [TrackerHealth.Unsupported]. [scope] keeps [health] up to date.
 *
 * A part that cannot connect (the Samsung SDK refuses without developer mode) does not stop the others: each part runs
 * on its own.
 */
internal class CombinedSensorTrackers(
    private val parts: List<Pair<SensorTrackers, Set<TrackerKind>>>,
    scope: CoroutineScope,
) : SensorTrackers {
    override val health: StateFlow<Map<TrackerKind, TrackerHealth>> =
        combine(parts.map { it.first.health }) { maps -> ownedHealth(maps.asList()) }
            .stateIn(scope, SharingStarted.Eagerly, ownedHealth(parts.map { it.first.health.value }))

    override fun readings(): Flow<SensorReading> = parts.map { it.first.readings() }.merge()

    /** Each kind's health from its owner ([maps] in the order of [parts]); [TrackerHealth.Unsupported] when none. */
    private fun ownedHealth(maps: List<Map<TrackerKind, TrackerHealth>>): Map<TrackerKind, TrackerHealth> =
        TrackerKind.entries.associateWith { kind ->
            val owner = parts.indexOfFirst { kind in it.second }
            if (owner < 0) TrackerHealth.Unsupported else maps[owner][kind] ?: TrackerHealth.Off
        }
}
