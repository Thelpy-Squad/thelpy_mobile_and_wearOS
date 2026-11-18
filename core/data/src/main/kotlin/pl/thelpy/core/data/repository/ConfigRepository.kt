package pl.thelpy.core.data.repository

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.mapper.ConfigBundle
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.database.dao.ConfigCacheDao
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.error.bodyOrThrow
import pl.thelpy.core.network.generated.api.ConfigApi
import pl.thelpy.core.network.generated.api.HelplinesApi
import pl.thelpy.core.network.generated.api.SessionsApi
import pl.thelpy.core.network.generated.model.GeneralConfig
import pl.thelpy.core.network.generated.model.Helpline
import pl.thelpy.core.network.generated.model.NoteSection
import pl.thelpy.core.network.generated.model.PatientEmotion
import pl.thelpy.core.network.generated.model.UpcomingSession
import java.time.Clock
import java.time.Duration
import javax.inject.Inject

/** Outcome of [ConfigRepository.refresh]. */
public data class ConfigRefresh(
    val version: Int,
    /** `true` when the cached config was missing or differs (new version or content): reminders etc. re-plan. */
    val changed: Boolean,
)

/**
 * The therapist's configuration, offline-first: screens observe the Room cache. Since backend API 1.1.0 it is
 * assembled from `GET /patient/config`, `/patient/config/notes`, `/patient/config/emotions`,
 * `/patient/sessions/upcoming` and `/helplines` (D-096).
 */
public interface ConfigRepository {
    /** The cached config, `null` before the first successful refresh (or after delete-all). */
    public val config: Flow<PatientConfig?>

    /** Enabled, known widgets; empty without a config. Unknown types are never emitted. */
    public val widgets: Flow<Set<WidgetType>>

    /** Fetches the config and replaces the cache. Any failure leaves the cache untouched. */
    public suspend fun refresh(): Result<ConfigRefresh>
}

internal class OfflineFirstConfigRepository
    @Inject
    constructor(
        private val configApi: ConfigApi,
        private val sessionsApi: SessionsApi,
        private val helplinesApi: HelplinesApi,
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
                    val cached = configCacheDao.get()
                    val fresh = fetch()
                    // The endpoint lists upcoming sessions only; past ones stay in the cache for the calendar.
                    val bundle = fresh.copy(sessions = fresh.sessions + pastSessions(cached?.json, fresh.sessions))
                    val json = encode(bundle)
                    val version = bundle.general.version
                    val changed = cached == null || cached.version != version || cached.json != json
                    configCacheDao.upsert(ConfigCacheEntity(version = version, json = json, fetchedAt = now()))
                    ConfigRefresh(version = version, changed = changed)
                }
            }

        private suspend fun fetch(): ConfigBundle =
            coroutineScope {
                val general = async { configApi.getPatientConfig().bodyOrThrow() }
                val notes = async { configApi.getPatientNoteSections().bodyOrThrow() }
                val emotions = async { configApi.getPatientEmotions().bodyOrThrow() }
                val sessions = async { sessionsApi.getUpcomingSessions(limit = UPCOMING_SESSIONS).bodyOrThrow() }
                val helplines = async { helplinesApi.getHelplines().bodyOrThrow() }
                ConfigBundle(general.await(), notes.await(), emotions.await(), sessions.await(), helplines.await())
            }

        /** Cached sessions that already started (within [PAST_SESSIONS_KEPT]) and are not in the fresh list. */
        private fun pastSessions(
            cachedJson: String?,
            fresh: List<UpcomingSession>,
        ): List<UpcomingSession> {
            val previous = cachedJson?.let(::decodeOrNull)?.sessions.orEmpty()
            val now = now()
            val since = now.minus(PAST_SESSIONS_KEPT)
            val freshIds = fresh.mapTo(HashSet()) { it.id }
            return previous.filter {
                val start = it.scheduledAt.toInstant()
                it.id !in freshIds && start.isBefore(now) && !start.isBefore(since)
            }
        }

        private fun now() = clock.instant()

        private fun encode(bundle: ConfigBundle): String {
            val json = NetworkJson.production
            return buildJsonObject {
                put(GENERAL, json.encodeToJsonElement(GeneralConfig.serializer(), bundle.general))
                put(NOTES, json.encodeToJsonElement(ListSerializer(NoteSection.serializer()), bundle.noteSections))
                put(EMOTIONS, json.encodeToJsonElement(ListSerializer(PatientEmotion.serializer()), bundle.emotions))
                put(SESSIONS, json.encodeToJsonElement(ListSerializer(UpcomingSession.serializer()), bundle.sessions))
                put(HELPLINES, json.encodeToJsonElement(ListSerializer(Helpline.serializer()), bundle.helplines))
            }.toString()
        }

        /** An unreadable row (older app version with the 0.1 contract, corruption) counts as no cache. */
        private fun decodeOrNull(text: String): ConfigBundle? =
            try {
                val json = NetworkJson.production
                val root: JsonObject = json.parseToJsonElement(text).jsonObject

                fun <T> read(
                    key: String,
                    serializer: kotlinx.serialization.KSerializer<T>,
                ): T = json.decodeFromJsonElement(serializer, requireNotNull(root[key]) { key })
                ConfigBundle(
                    general = read(GENERAL, GeneralConfig.serializer()),
                    noteSections = read(NOTES, ListSerializer(NoteSection.serializer())),
                    emotions = read(EMOTIONS, ListSerializer(PatientEmotion.serializer())),
                    sessions = read(SESSIONS, ListSerializer(UpcomingSession.serializer())),
                    helplines = read(HELPLINES, ListSerializer(Helpline.serializer())),
                )
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }

        private companion object {
            /** Enough for a few months of weekly sessions (the calendar shows the coming weeks too). */
            const val UPCOMING_SESSIONS = 20
            val PAST_SESSIONS_KEPT: Duration = Duration.ofDays(366)

            const val GENERAL = "general"
            const val NOTES = "noteSections"
            const val EMOTIONS = "emotions"
            const val SESSIONS = "sessions"
            const val HELPLINES = "helplines"
        }
    }
