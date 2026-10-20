package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.datastore.SettingsStore
import pl.thelpy.core.model.AppSettings
import javax.inject.Inject

/** Local settings and consents (P07, P08, P19, P29). Never leave the phone. */
public interface SettingsRepository {
    public val settings: Flow<AppSettings>

    /** Atomic read-modify-write, e.g. `update { it.copy(onlyRecordMode = true) }`. */
    public suspend fun update(transform: (AppSettings) -> AppSettings)
}

internal class DefaultSettingsRepository
    @Inject
    constructor(
        private val settingsStore: SettingsStore,
    ) : SettingsRepository {
        override val settings: Flow<AppSettings> = settingsStore.settings

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            settingsStore.update(transform)
        }
    }
