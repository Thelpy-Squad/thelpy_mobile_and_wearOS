package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.ConfigRefresh
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.HelplineRepository
import pl.thelpy.core.data.repository.LinkedPatient
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Helpline
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.fakes.CallRecorder
import java.time.Instant

/**
 * In-memory [SessionRepository]. [link] succeeds for [validCode] (persona P-27), fails with [AppError.ExpiredCode]
 * for [expiredCode], and with [AppError.InvalidCode] otherwise; set [linkFailure] to force another error.
 */
public class FakeSessionRepository(
    initial: SessionState = SessionState.SignedOut,
) : SessionRepository {
    public val stateFlow: MutableStateFlow<SessionState> = MutableStateFlow(initial)
    override val state: Flow<SessionState> = stateFlow

    public var validCode: String = "K7M4QX"
    public var expiredCode: String = "EXP123"
    public var linkFailure: AppError? = null
    public var deleteFailure: AppError? = null
    public val linkCalls: CallRecorder<String> = CallRecorder()
    public val deleteCalls: CallRecorder<String> = CallRecorder()

    override suspend fun link(code: String): Result<LinkedPatient> {
        linkCalls.record(code)
        val normalized = code.filter { it.isLetterOrDigit() }.uppercase()
        val error =
            linkFailure ?: when (normalized) {
                validCode -> null
                expiredCode -> AppError.ExpiredCode()
                else -> AppError.InvalidCode()
            }
        if (error != null) return Result.failure(error)
        val patient = LinkedPatient(patientId = "patient-27", alias = "P-27")
        stateFlow.value = SessionState.Linked(patient.patientId, patient.alias)
        return Result.success(patient)
    }

    override suspend fun signOut() {
        stateFlow.value = SessionState.SignedOut
    }

    /** Simulates a rejected refresh token. */
    public fun expire() {
        stateFlow.value = SessionState.Expired
    }

    override suspend fun deleteAllData(): Result<Unit> {
        deleteCalls.record("all")
        deleteFailure?.let { return Result.failure(it) }
        stateFlow.value = SessionState.SignedOut
        return Result.success(Unit)
    }

    override suspend fun deleteLocalData() {
        deleteCalls.record("local")
        stateFlow.value = SessionState.SignedOut
    }
}

public class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    public val settingsFlow: MutableStateFlow<AppSettings> = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = settingsFlow

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settingsFlow.update(transform)
    }
}

/** In-memory [ConfigRepository]; [refresh] publishes [remoteConfig] or fails with [refreshFailure]. */
public class FakeConfigRepository(
    initial: PatientConfig? = null,
) : ConfigRepository {
    public val configFlow: MutableStateFlow<PatientConfig?> = MutableStateFlow(initial)
    override val config: Flow<PatientConfig?> = configFlow
    override val widgets: Flow<Set<WidgetType>> = configFlow.map { it?.widgets.orEmpty() }

    /** What the "server" returns on [refresh]; `null` keeps the current value. */
    public var remoteConfig: PatientConfig? = null
    public var refreshFailure: AppError? = null
    public val refreshCalls: CallRecorder<Unit> = CallRecorder()

    override suspend fun refresh(): Result<ConfigRefresh> {
        refreshCalls.record(Unit)
        val previous = configFlow.value
        val next = remoteConfig ?: previous
        val failure = refreshFailure
        return when {
            failure != null -> {
                Result.failure(failure)
            }

            next == null -> {
                Result.failure(AppError.Network())
            }

            else -> {
                configFlow.value = next
                Result.success(ConfigRefresh(version = next.version, changed = previous != next))
            }
        }
    }
}

public class FakeHelplineRepository(
    initial: List<Helpline> = TestData.helplines,
) : HelplineRepository {
    public val helplinesFlow: MutableStateFlow<List<Helpline>> = MutableStateFlow(initial)
    override val helplines: Flow<List<Helpline>> = helplinesFlow
}

public class FakeWatchRepository(
    initial: WatchConnection = WatchConnection.Disconnected,
) : WatchRepository {
    public val connectionFlow: MutableStateFlow<WatchConnection> = MutableStateFlow(initial)
    override val connection: StateFlow<WatchConnection> = connectionFlow

    public val lastBatchAtFlow: MutableStateFlow<Instant?> = MutableStateFlow(null)
    override val lastBatchAt: Flow<Instant?> = lastBatchAtFlow

    /** Forces a status; `null` derives it from [connectionFlow] and [lastBatchAtFlow] (never stale). */
    public val statusOverride: MutableStateFlow<WatchStatus?> = MutableStateFlow(null)
    override val status: Flow<WatchStatus> =
        combine(connectionFlow, lastBatchAtFlow, statusOverride) { connection, last, override ->
            override
                ?: when (connection) {
                    WatchConnection.Disconnected -> WatchStatus.Disconnected
                    is WatchConnection.Connected -> WatchStatus.Connected(connection.modelName, last)
                }
        }
}
