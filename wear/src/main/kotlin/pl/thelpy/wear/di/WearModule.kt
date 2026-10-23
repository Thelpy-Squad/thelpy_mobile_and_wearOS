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
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.wear.batch.DataStoreDeviceIdStore
import pl.thelpy.wear.batch.DeviceIdStore
import pl.thelpy.wear.batch.UuidGenerator
import pl.thelpy.wear.outbox.OutboxDao
import pl.thelpy.wear.outbox.OutboxDatabase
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
    ): OutboxDatabase = Room.databaseBuilder(context, OutboxDatabase::class.java, OutboxDatabase.NAME).build()

    @Provides
    fun outboxDao(database: OutboxDatabase): OutboxDao = database.outboxDao()

    private const val SETTINGS_FILE = "wear_settings"
}

@Module
@InstallIn(SingletonComponent::class)
internal interface WearBindings {
    @Binds
    fun deviceIdStore(store: DataStoreDeviceIdStore): DeviceIdStore
}
