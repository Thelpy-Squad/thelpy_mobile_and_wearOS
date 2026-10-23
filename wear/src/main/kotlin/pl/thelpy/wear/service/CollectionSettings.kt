package pl.thelpy.wear.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The "Zbieraj dane" toggle (W-009) in the watch's settings DataStore. Off until the user turns it on (the status
 * screen, W-011): the watch collects nothing before an explicit choice. [CollectionController] acts on changes.
 */
@Singleton
internal class CollectionSettings
    @Inject
    constructor(
        private val settings: DataStore<Preferences>,
    ) {
        val enabled: Flow<Boolean> = settings.data.map { it[ENABLED] ?: false }.distinctUntilChanged()

        suspend fun setEnabled(enabled: Boolean) {
            settings.edit { it[ENABLED] = enabled }
        }

        private companion object {
            val ENABLED = booleanPreferencesKey("collection_enabled")
        }
    }
