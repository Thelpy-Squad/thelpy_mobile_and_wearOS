package pl.thelpy.wear.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.common.ArousalTestEnabled
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.wear.BuildConfig
import pl.thelpy.wear.batch.DataStoreDeviceIdStore
import pl.thelpy.wear.batch.DeviceIdStore
import pl.thelpy.wear.batch.UuidGenerator
import pl.thelpy.wear.outbox.OutboxDao
import pl.thelpy.wear.outbox.OutboxDatabase
import pl.thelpy.wear.outbox.OutboxMigrations
import pl.thelpy.wear.outbox.RawDirectory
import pl.thelpy.wear.raw.BatteryLevelSource
import pl.thelpy.wear.raw.SystemBatteryLevelSource
import java.io.File
import java.time.Clock
import java.util.UUID
import javax.inject.Singleton

/** App-wide watch bindings: clock, ids, the settings DataStore and the outbox database. */
@Module
@InstallIn(SingletonComponent::class)
internal object WearModule {
    @Provides
    @Singleton
    fun clock(): Clock = Clock.system(WARSAW_ZONE)

    /** Arousal field test (`feat/arousal-test`): on only in debug builds (`BuildConfig.AROUSAL_TEST`). */
    @Provides
    @ArousalTestEnabled
    fun arousalTest(): Boolean = BuildConfig.AROUSAL_TEST

    @Provides
    fun uuidGenerator(): UuidGenerator = UuidGenerator(UUID::randomUUID)

    /** One preferences file for the watch's small settings (device id, debug send interval, W-009 toggle). */
    @Provides
    @Singleton
    fun settings(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile(SETTINGS_FILE) })

    @Provides
    @Singleton
    fun outboxDatabase(
        @ApplicationContext context: Context,
    ): OutboxDatabase =
        Room
            .databaseBuilder(context, OutboxDatabase::class.java, OutboxDatabase.NAME)
            .addMigrations(OutboxMigrations.MIGRATION_1_2)
            .build()

    @Provides
    fun outboxDao(database: OutboxDatabase): OutboxDao = database.outboxDao()

    /** Arousal test: the raw minute files, not backed up (`noBackupFilesDir`), like the outbox. */
    @Provides
    @Singleton
    fun rawDirectory(
        @ApplicationContext context: Context,
    ): RawDirectory = RawDirectory(File(context.noBackupFilesDir, RAW_DIRECTORY))

    private const val SETTINGS_FILE = "wear_settings"
    private const val RAW_DIRECTORY = "raw-outbox"
}

@Module
@InstallIn(SingletonComponent::class)
internal interface WearBindings {
    @Binds
    fun deviceIdStore(store: DataStoreDeviceIdStore): DeviceIdStore

    @Binds
    fun batteryLevelSource(source: SystemBatteryLevelSource): BatteryLevelSource
}
