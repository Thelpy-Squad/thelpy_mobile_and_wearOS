package pl.thelpy.wear.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import pl.thelpy.core.common.ArousalTestEnabled
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.batch.UuidGenerator
import pl.thelpy.wear.outbox.OutboxDao
import pl.thelpy.wear.outbox.OutboxDatabase
import pl.thelpy.wear.outbox.RawDirectory
import java.io.File
import java.time.Clock
import java.util.UUID
import javax.inject.Singleton

/**
 * [WearModule] for Hilt tests: a test clock, an in-memory outbox and a settings DataStore in its own file per
 * component (DataStore allows one active instance per file in a process, and every test builds a new component).
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [WearModule::class])
internal object TestWearModule {
    @Provides
    @Singleton
    fun clock(): Clock = TestClock()

    @Provides
    fun uuidGenerator(): UuidGenerator = UuidGenerator(UUID::randomUUID)

    /** The arousal test's Android sensors need real hardware: off in the Hilt tests (WearModule binds it per build). */
    @Provides
    @ArousalTestEnabled
    fun arousalTest(): Boolean = false

    @Provides
    @Singleton
    fun settings(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { File(context.filesDir, "test_settings_${UUID.randomUUID()}.preferences_pb") },
        )

    @Provides
    @Singleton
    fun outboxDatabase(
        @ApplicationContext context: Context,
    ): OutboxDatabase = Room.inMemoryDatabaseBuilder(context, OutboxDatabase::class.java).build()

    @Provides
    fun outboxDao(database: OutboxDatabase): OutboxDao = database.outboxDao()

    /** Arousal test: the raw folder of the Hilt tests (the flag is off there, so nothing is written). */
    @Provides
    @Singleton
    fun rawDirectory(
        @ApplicationContext context: Context,
    ): RawDirectory = RawDirectory(File(context.noBackupFilesDir, "raw-outbox-test"))
}
