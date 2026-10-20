package pl.thelpy.core.testing.fakes

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import pl.thelpy.core.datastore.AuthTokens
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.datastore.SettingsStore
import pl.thelpy.core.datastore.StoredSession
import pl.thelpy.core.model.AppSettings

/** In-memory [SessionStore] (no DataStore, no crypto). */
public class FakeSessionStore(
    initial: StoredSession? = null,
) : SessionStore {
    public val sessionFlow: MutableStateFlow<StoredSession?> = MutableStateFlow(initial)
    override val session: Flow<StoredSession?> = sessionFlow

    override suspend fun save(session: StoredSession) {
        sessionFlow.value = session
    }

    override suspend fun updateTokens(tokens: AuthTokens) {
        sessionFlow.update { it?.copy(tokens = tokens) }
    }

    override suspend fun clear() {
        sessionFlow.value = null
    }
}

/** In-memory [SettingsStore]. */
public class FakeSettingsStore(
    initial: AppSettings = AppSettings(),
) : SettingsStore {
    public val settingsFlow: MutableStateFlow<AppSettings> = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = settingsFlow

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settingsFlow.update(transform)
    }

    override suspend fun clear() {
        settingsFlow.value = AppSettings()
    }
}
