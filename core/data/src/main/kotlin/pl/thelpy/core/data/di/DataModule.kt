package pl.thelpy.core.data.di

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.battery.PhoneBatteryMonitor
import pl.thelpy.core.data.notifications.InstallDateSource
import pl.thelpy.core.data.notifications.PackageInstallDateSource
import pl.thelpy.core.data.repository.ArousalTestFileEraser
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.DefaultHelplineRepository
import pl.thelpy.core.data.repository.DefaultSessionRepository
import pl.thelpy.core.data.repository.DefaultSettingsRepository
import pl.thelpy.core.data.repository.DefaultWatchRepository
import pl.thelpy.core.data.repository.HelplineRepository
import pl.thelpy.core.data.repository.LocalArousalTestRepository
import pl.thelpy.core.data.repository.LocalDataEraser
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.repository.LocalNotesRepository
import pl.thelpy.core.data.repository.LocalRatingRepository
import pl.thelpy.core.data.repository.LocalSensorRepository
import pl.thelpy.core.data.repository.ModelVerdictEraser
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.OfflineFirstConfigRepository
import pl.thelpy.core.data.repository.OfflineFirstTaskRepository
import pl.thelpy.core.data.repository.OutboxSentDataRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.RawWatchFileStore
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SentDataRepository
import pl.thelpy.core.data.repository.SessionAuthTokenStore
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.SharedNoteSender
import pl.thelpy.core.data.repository.StoredDatabaseKeyProvider
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.data.sync.LiveUpdates
import pl.thelpy.core.data.sync.PatientEventSource
import pl.thelpy.core.data.sync.SseLiveUpdates
import pl.thelpy.core.data.sync.UnavailableSharedNoteSender
import pl.thelpy.core.database.DatabaseKeyProvider
import pl.thelpy.core.network.auth.AuthTokenStore
import pl.thelpy.core.network.events.PatientEventStream
import pl.thelpy.core.sensing.NaiveStressDetector
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensing.StressDetector
import pl.thelpy.core.sensors.RawFileSink
import pl.thelpy.core.sensors.SensorBatchSink
import pl.thelpy.core.sensors.SensorDataSource
import java.time.Clock
import javax.inject.Singleton

/**
 * Repositories and the upward interfaces `:core:data` implements (`AuthTokenStore` for `:core:network`,
 * `SensorBatchSink` for `:core:sensors`, `DatabaseKeyProvider` for `:core:database`). Needs from `:app`: `Clock`,
 * `@IoDispatcher`/`@DefaultDispatcher` dispatchers, `@BaseUrl`; optionally a `SensorDataSource` and
 * [LocalDataEraser]s.
 */
@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions") // One binding per repository.
internal interface DataBindingsModule {
    @Binds
    fun sessionRepository(impl: DefaultSessionRepository): SessionRepository

    @Binds
    fun authTokenStore(impl: SessionAuthTokenStore): AuthTokenStore

    /** SQLCipher key for `:core:database` (T-070). */
    @Binds
    fun databaseKeyProvider(impl: StoredDatabaseKeyProvider): DatabaseKeyProvider

    @Binds
    fun settingsRepository(impl: DefaultSettingsRepository): SettingsRepository

    @Binds
    fun configRepository(impl: OfflineFirstConfigRepository): ConfigRepository

    @Binds
    fun helplineRepository(impl: DefaultHelplineRepository): HelplineRepository

    @Binds
    fun ratingRepository(impl: LocalRatingRepository): RatingRepository

    @Binds
    fun taskRepository(impl: OfflineFirstTaskRepository): TaskRepository

    @Binds
    fun notesRepository(impl: LocalNotesRepository): NotesRepository

    @Binds
    fun sharedNoteSender(impl: UnavailableSharedNoteSender): SharedNoteSender

    @Binds
    fun momentRepository(impl: LocalMomentRepository): MomentRepository

    @Binds
    fun sensorRepository(impl: LocalSensorRepository): SensorRepository

    /** The repository is the single sensor-data consent gate (T-072, D-045). */
    @Binds
    fun sensorBatchSink(impl: LocalSensorRepository): SensorBatchSink

    /** Arousal test: raw watch files received over a channel (debug builds only, see `RawWatchFileStore`). */
    @Binds
    fun rawFileSink(impl: RawWatchFileStore): RawFileSink

    @Binds
    fun sentDataRepository(impl: OutboxSentDataRepository): SentDataRepository

    /** Arousal field test: survey rows, prompts, battery log and raw-file retention (debug builds only). */
    @Binds
    fun arousalTestRepository(impl: LocalArousalTestRepository): ArousalTestRepository

    @Binds
    fun installDateSource(impl: PackageInstallDateSource): InstallDateSource

    @Binds
    fun phoneBatteryMonitor(impl: PhoneBatteryLog): PhoneBatteryMonitor

    /** Delete-all removes the arousal test's raw watch files from disk (rows go with the database). */
    @Binds
    @IntoSet
    fun arousalTestFileEraser(impl: ArousalTestFileEraser): LocalDataEraser

    /** Delete-all starts the quiet period of the model verdicts, so a verdict arriving meanwhile is refused. */
    @Binds
    @IntoSet
    fun modelVerdictEraser(impl: ModelVerdictEraser): LocalDataEraser

    @Binds
    fun watchRepository(impl: DefaultWatchRepository): WatchRepository

    @Binds
    fun liveUpdates(impl: SseLiveUpdates): LiveUpdates

    /** Bound per flavor in `:app` (T-035a, T-062); absent means "no watch". */
    @BindsOptionalOf
    fun sensorDataSource(): SensorDataSource

    /** Contributed by modules that keep their own state (WorkManager, notifications). */
    @Multibinds
    fun localDataErasers(): Set<LocalDataEraser>
}

@Module
@InstallIn(SingletonComponent::class)
internal object DataProvidesModule {
    @Provides
    fun sessionCalendar(clock: Clock): SessionCalendar = SessionCalendar(clock)

    @Provides
    fun patientEventSource(stream: PatientEventStream): PatientEventSource = PatientEventSource(stream::events)

    @Provides
    @Singleton
    fun signalPipeline(): SignalPipeline = SignalPipeline()

    /** Swap the implementation here (`:core:sensing` README "Swapping the detector"). */
    @Provides
    @Singleton
    fun stressDetector(): StressDetector = NaiveStressDetector()
}
