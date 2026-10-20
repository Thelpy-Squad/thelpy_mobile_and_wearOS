package pl.thelpy.core.datastore

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.thelpy.core.model.AppSettings
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DataStoreSessionStore
    @Inject
    constructor(
        @SessionDataStore private val dataStore: DataStore<SessionDocument>,
    ) : SessionStore {
        override val session: Flow<StoredSession?> =
            dataStore.data.map { it.session?.toStoredSession() }.distinctUntilChanged()

        override suspend fun save(session: StoredSession) {
            dataStore.updateData { SessionDocument(session.toJson()) }
        }

        override suspend fun updateTokens(tokens: AuthTokens) {
            dataStore.updateData { current ->
                val stored = current.session ?: return@updateData current
                SessionDocument(stored.toStoredSession().copy(tokens = tokens).toJson())
            }
        }

        override suspend fun clear() {
            dataStore.updateData { SessionDocument() }
        }
    }

@Singleton
internal class DataStoreSettingsStore
    @Inject
    constructor(
        @SettingsDataStore private val dataStore: DataStore<SettingsDocument>,
    ) : SettingsStore {
        override val settings: Flow<AppSettings> = dataStore.data.map { it.toAppSettings() }.distinctUntilChanged()

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            dataStore.updateData { transform(it.toAppSettings()).toDocument() }
        }

        override suspend fun clear() {
            dataStore.updateData { SettingsDocument() }
        }
    }

/** Wipes every DataStore document of the app (part of "Usuń wszystkie moje dane", SPEC §7.3). */
public interface LocalStoreCleaner {
    public suspend fun clearAll()
}

internal class DataStoreLocalStoreCleaner
    @Inject
    constructor(
        private val sessionStore: SessionStore,
        private val settingsStore: SettingsStore,
    ) : LocalStoreCleaner {
        override suspend fun clearAll() {
            sessionStore.clear()
            settingsStore.clear()
        }
    }
