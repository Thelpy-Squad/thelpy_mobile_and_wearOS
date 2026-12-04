package pl.thelpy.app.debug.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

// The debug menu's "Model" switches (arousal field test). They live in a debug-only DataStore file, not in the app's
// settings: they decide only whether a model verdict notifies, and nothing here leaves the phone.

private const val FILE_NAME = "thelpy_debug_model"
private val NOTIFICATIONS = booleanPreferencesKey("notifications")
private val MUTE = booleanPreferencesKey("mute")
private val PERSISTENCE = booleanPreferencesKey("persistence")
private val COOLDOWN = booleanPreferencesKey("cooldown")
private val DAILY_LIMIT = booleanPreferencesKey("daily_limit")
private val SURVEY_GAP = booleanPreferencesKey("survey_gap")

/**
 * The debug menu's "Model" switches. Notifications, the daily limit and the survey gap default OFF; the three filters
 * default ON.
 */
internal data class ModelSwitches(
    val notifications: Boolean = false,
    val mute: Boolean = true,
    val persistence: Boolean = true,
    val cooldown: Boolean = true,
    val dailyLimit: Boolean = false,
    val surveyGap: Boolean = false,
) {
    fun filters(): FilterSwitches = FilterSwitches(mute, persistence, cooldown)
}

/** The model switches, read and written as one value. */
internal interface ModelSettingsStore {
    val switches: Flow<ModelSwitches>

    /** Atomic read-modify-write, like `SettingsRepository.update`. */
    suspend fun update(transform: (ModelSwitches) -> ModelSwitches)
}

/**
 * Preferences DataStore of the model switches, created on first use so that a debug build which never opens the Model
 * section creates no file. A missing key reads as its default; a failed read emits the defaults, as the DataStore docs
 * suggest for `catch`.
 */
@Singleton
internal class DataStoreModelSettingsStore private constructor(
    private val store: Lazy<DataStore<Preferences>>,
) : ModelSettingsStore {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(lazy { PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile(FILE_NAME) }) })

    /** For tests: the store over a DataStore the test made, so the test picks its file and scope. */
    internal constructor(store: DataStore<Preferences>) : this(lazyOf(store))

    override val switches: Flow<ModelSwitches>
        get() =
            store.value.data
                .catch { failure -> if (failure is IOException) emit(emptyPreferences()) else throw failure }
                .map { it.toSwitches() }

    override suspend fun update(transform: (ModelSwitches) -> ModelSwitches) {
        store.value.edit { preferences -> preferences.write(transform(preferences.toSwitches())) }
    }
}

private fun Preferences.toSwitches(): ModelSwitches {
    val defaults = ModelSwitches()
    return ModelSwitches(
        notifications = this[NOTIFICATIONS] ?: defaults.notifications,
        mute = this[MUTE] ?: defaults.mute,
        persistence = this[PERSISTENCE] ?: defaults.persistence,
        cooldown = this[COOLDOWN] ?: defaults.cooldown,
        dailyLimit = this[DAILY_LIMIT] ?: defaults.dailyLimit,
        surveyGap = this[SURVEY_GAP] ?: defaults.surveyGap,
    )
}

private fun MutablePreferences.write(switches: ModelSwitches) {
    this[NOTIFICATIONS] = switches.notifications
    this[MUTE] = switches.mute
    this[PERSISTENCE] = switches.persistence
    this[COOLDOWN] = switches.cooldown
    this[DAILY_LIMIT] = switches.dailyLimit
    this[SURVEY_GAP] = switches.surveyGap
}
