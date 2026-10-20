package pl.thelpy.core.datastore

import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.model.AppSettings

public interface SettingsStore {
    public val settings: Flow<AppSettings>

    /** Atomic read-modify-write. */
    public suspend fun update(transform: (AppSettings) -> AppSettings)

    /** Back to defaults (delete-all, unlink). */
    public suspend fun clear()
}
