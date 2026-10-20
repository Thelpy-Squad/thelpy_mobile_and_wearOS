package pl.thelpy.core.data.repository

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.database.dao.ConfigCacheDao
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.error.bodyOrThrow
import pl.thelpy.core.network.generated.api.ConfigApi
import java.time.Clock
import javax.inject.Inject
import pl.thelpy.core.network.generated.model.PatientConfig as PatientConfigDto

/** Outcome of [ConfigRepository.refresh]. */
public data class ConfigRefresh(
    val version: Int,
    /** `true` when the cached config was missing or differs (new version or content): reminders etc. re-plan. */
    val changed: Boolean,
)

/** The therapist's configuration (`GET /patient/config`), offline-first: screens observe the Room cache. */
public interface ConfigRepository {
    /** The cached config, `null` before the first successful refresh (or after delete-all). */
    public val config: Flow<PatientConfig?>

    /** Enabled, known widgets in server order; empty without a config. Unknown types are never emitted. */
    public val widgets: Flow<Set<WidgetType>>

    /** Fetches the config and replaces the cache. Failures leave the cache untouched. */
    public suspend fun refresh(): Result<ConfigRefresh>
}

internal class OfflineFirstConfigRepository
    @Inject
    constructor(
        private val configApi: ConfigApi,
        private val configCacheDao: ConfigCacheDao,
        private val clock: Clock,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ConfigRepository {
        override val config: Flow<PatientConfig?> =
            configCacheDao
                .observe()
                .map { it?.json?.let(::decodeOrNull)?.toModel() }
                .distinctUntilChanged()
                .flowOn(ioDispatcher)

        override val widgets: Flow<Set<WidgetType>> =
            config.map { it?.widgets.orEmpty() }.distinctUntilChanged()

        override suspend fun refresh(): Result<ConfigRefresh> =
            withContext(ioDispatcher) {
                appResultOf {
                    val dto = configApi.getPatientConfig().bodyOrThrow()
                    val json = NetworkJson.production.encodeToString(PatientConfigDto.serializer(), dto)
                    val cached = configCacheDao.get()
                    val changed = cached == null || cached.version != dto.version || cached.json != json
                    configCacheDao.upsert(ConfigCacheEntity(version = dto.version, json = json, fetchedAt = now()))
                    ConfigRefresh(version = dto.version, changed = changed)
                }
            }

        private fun now() = clock.instant()

        /** The cache stores the contract JSON; an unreadable row (older app version, corruption) counts as no cache. */
        private fun decodeOrNull(json: String): PatientConfigDto? =
            try {
                NetworkJson.production.decodeFromString(PatientConfigDto.serializer(), json)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
    }
