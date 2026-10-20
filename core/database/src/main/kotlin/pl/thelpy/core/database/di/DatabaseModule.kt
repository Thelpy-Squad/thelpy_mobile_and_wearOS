package pl.thelpy.core.database.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.database.DatabaseCleaner
import pl.thelpy.core.database.DatabaseFactory
import pl.thelpy.core.database.RoomDatabaseCleaner
import pl.thelpy.core.database.SqlCipherDatabaseFactory
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.ConfigCacheDao
import pl.thelpy.core.database.dao.MomentBucketDao
import pl.thelpy.core.database.dao.MomentDao
import pl.thelpy.core.database.dao.NoteContentDao
import pl.thelpy.core.database.dao.NoteCycleDao
import pl.thelpy.core.database.dao.RatingDao
import pl.thelpy.core.database.dao.SensorBatchDao
import pl.thelpy.core.database.dao.SensorSampleDao
import pl.thelpy.core.database.dao.SensorWindowDao
import pl.thelpy.core.database.dao.TaskCompletionDao
import pl.thelpy.core.database.dao.TaskDao
import javax.inject.Singleton

/**
 * Binds the production (SQLCipher) [DatabaseFactory]; it needs a `DatabaseKeyProvider` (bound in `:core:data`).
 * Its own module (public) so tests replace exactly this binding:
 * `TestDatabaseModule` in `:core:testing` is `@TestInstallIn(replaces = [DatabaseFactoryModule::class])`.
 */
@Module
@InstallIn(SingletonComponent::class)
public interface DatabaseFactoryModule {
    @Binds
    public fun databaseFactory(impl: SqlCipherDatabaseFactory): DatabaseFactory
}

@Module
@InstallIn(SingletonComponent::class)
internal interface DatabaseBindingsModule {
    /** Needs `@IoDispatcher CoroutineDispatcher` (bound in `:app`). */
    @Binds
    fun databaseCleaner(impl: RoomDatabaseCleaner): DatabaseCleaner
}

@Module
@InstallIn(SingletonComponent::class)
// One provider per DAO.
@Suppress("TooManyFunctions")
internal object DatabaseModule {
    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
        factory: DatabaseFactory,
    ): ThelpyDatabase = factory.create(context)

    @Provides
    fun configCacheDao(db: ThelpyDatabase): ConfigCacheDao = db.configCacheDao()

    @Provides
    fun taskDao(db: ThelpyDatabase): TaskDao = db.taskDao()

    @Provides
    fun taskCompletionDao(db: ThelpyDatabase): TaskCompletionDao = db.taskCompletionDao()

    @Provides
    fun ratingDao(db: ThelpyDatabase): RatingDao = db.ratingDao()

    @Provides
    fun noteCycleDao(db: ThelpyDatabase): NoteCycleDao = db.noteCycleDao()

    @Provides
    fun noteContentDao(db: ThelpyDatabase): NoteContentDao = db.noteContentDao()

    @Provides
    fun momentDao(db: ThelpyDatabase): MomentDao = db.momentDao()

    @Provides
    fun momentBucketDao(db: ThelpyDatabase): MomentBucketDao = db.momentBucketDao()

    @Provides
    fun sensorBatchDao(db: ThelpyDatabase): SensorBatchDao = db.sensorBatchDao()

    @Provides
    fun sensorSampleDao(db: ThelpyDatabase): SensorSampleDao = db.sensorSampleDao()

    @Provides
    fun sensorWindowDao(db: ThelpyDatabase): SensorWindowDao = db.sensorWindowDao()
}
