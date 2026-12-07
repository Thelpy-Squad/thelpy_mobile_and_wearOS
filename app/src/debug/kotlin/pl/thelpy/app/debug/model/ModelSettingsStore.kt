package pl.thelpy.app.debug.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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
private val PERSONAL = booleanPreferencesKey("personal")
private val PERSONAL_OFFSET = doublePreferencesKey("personal_offset")
private val PERSONAL_FIT_TIME = longPreferencesKey("personal_fit_time")
private val PERSONAL_USED = intPreferencesKey("personal_used")

/**
 * The debug menu's "Model" switches. Notifications, the daily limit, the survey gap and the personal offset default
 * OFF; the three filters default ON.
 */
internal data class ModelSwitches(
    val notifications: Boolean = false,
    val mute: Boolean = true,
    val persistence: Boolean = true,
    val cooldown: Boolean = true,
    val dailyLimit: Boolean = false,
    val surveyGap: Boolean = false,
    val personal: Boolean = false,
) {
    fun filters(): FilterSwitches = FilterSwitches(mute, persistence, cooldown)
}

/** The per-person offset once fitted (see [PersonalOffsetSource]): frozen, so it is stored and not refitted. */
internal data class StoredPersonalFit(
    val offset: Double,
    val fitTimeMs: Long,
    val used: Int,
)

/** The model switches and the stored personal fit, read and written here. */
internal interface ModelSettingsStore {
    val switches: Flow<ModelSwitches>

    /** The stored fit, `null` until one is saved (or after [savePersonalFit] with `null`). */
    val personalFit: Flow<StoredPersonalFit?>

    /** Atomic read-modify-write, like `SettingsRepository.update`. */
    suspend fun update(transform: (ModelSwitches) -> ModelSwitches)

    /** Stores [fit]; `null` removes it. */
    suspend fun savePersonalFit(fit: StoredPersonalFit?)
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

    override val personalFit: Flow<StoredPersonalFit?>
        get() =
            store.value.data
                .catch { failure -> if (failure is IOException) emit(emptyPreferences()) else throw failure }
                .map { it.toPersonalFit() }

    override suspend fun update(transform: (ModelSwitches) -> ModelSwitches) {
        store.value.edit { preferences -> preferences.write(transform(preferences.toSwitches())) }
    }

    override suspend fun savePersonalFit(fit: StoredPersonalFit?) {
        store.value.edit { preferences -> preferences.writePersonalFit(fit) }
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
        personal = this[PERSONAL] ?: defaults.personal,
    )
}

/** The fit is read only when all three keys are there: a partial write reads as no fit. */
private fun Preferences.toPersonalFit(): StoredPersonalFit? {
    val offset = this[PERSONAL_OFFSET]
    val fitTimeMs = this[PERSONAL_FIT_TIME]
    val used = this[PERSONAL_USED]
    if (offset == null || fitTimeMs == null || used == null) return null
    return StoredPersonalFit(offset = offset, fitTimeMs = fitTimeMs, used = used)
}

private fun MutablePreferences.write(switches: ModelSwitches) {
    this[NOTIFICATIONS] = switches.notifications
    this[MUTE] = switches.mute
    this[PERSISTENCE] = switches.persistence
    this[COOLDOWN] = switches.cooldown
    this[DAILY_LIMIT] = switches.dailyLimit
    this[SURVEY_GAP] = switches.surveyGap
    this[PERSONAL] = switches.personal
}

private fun MutablePreferences.writePersonalFit(fit: StoredPersonalFit?) {
    if (fit == null) {
        remove(PERSONAL_OFFSET)
        remove(PERSONAL_FIT_TIME)
        remove(PERSONAL_USED)
    } else {
        this[PERSONAL_OFFSET] = fit.offset
        this[PERSONAL_FIT_TIME] = fit.fitTimeMs
        this[PERSONAL_USED] = fit.used
    }
}
