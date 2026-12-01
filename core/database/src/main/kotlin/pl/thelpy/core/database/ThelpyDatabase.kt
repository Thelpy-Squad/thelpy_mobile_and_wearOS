package pl.thelpy.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteOpenHelper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.database.dao.ConfigCacheDao
import pl.thelpy.core.database.dao.ModelVerdictDao
import pl.thelpy.core.database.dao.MomentBucketDao
import pl.thelpy.core.database.dao.MomentDao
import pl.thelpy.core.database.dao.NoteContentDao
import pl.thelpy.core.database.dao.NoteCycleDao
import pl.thelpy.core.database.dao.PhoneBatterySampleDao
import pl.thelpy.core.database.dao.RatingDao
import pl.thelpy.core.database.dao.RawWatchFileDao
import pl.thelpy.core.database.dao.SensorBatchDao
import pl.thelpy.core.database.dao.SensorSampleDao
import pl.thelpy.core.database.dao.SensorWindowDao
import pl.thelpy.core.database.dao.SentHistoryDao
import pl.thelpy.core.database.dao.SurveyResponseDao
import pl.thelpy.core.database.dao.TaskCompletionDao
import pl.thelpy.core.database.dao.TaskDao
import pl.thelpy.core.database.model.BaselineEntity
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.database.model.EdaSampleEntity
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.ModelVerdictEntity
import pl.thelpy.core.database.model.MomentBucketEntity
import pl.thelpy.core.database.model.MomentEntity
import pl.thelpy.core.database.model.MomentFeelingEntity
import pl.thelpy.core.database.model.MotionSampleEntity
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.NoteItemEntity
import pl.thelpy.core.database.model.NoteSectionEntity
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.RatingEntity
import pl.thelpy.core.database.model.RatingFeelingEntity
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.database.model.SensorBatchReceiptEntity
import pl.thelpy.core.database.model.SensorWindowEntity
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.database.model.TaskEntity
import javax.inject.Inject

/**
 * SPEC §7.3. Schema JSON is exported to `core/database/schemas` and committed; every version bump needs a migration.
 */
@Database(
    entities = [
        ConfigCacheEntity::class,
        TaskEntity::class,
        TaskCompletionEntity::class,
        RatingEntity::class,
        RatingFeelingEntity::class,
        NoteCycleEntity::class,
        NoteSectionEntity::class,
        NoteItemEntity::class,
        MomentEntity::class,
        MomentFeelingEntity::class,
        MomentBucketEntity::class,
        IbiSampleEntity::class,
        EdaSampleEntity::class,
        MotionSampleEntity::class,
        SensorWindowEntity::class,
        BaselineEntity::class,
        SensorBatchReceiptEntity::class,
        SurveyResponseEntity::class,
        PhoneBatterySampleEntity::class,
        RawWatchFileEntity::class,
        ModelVerdictEntity::class,
    ],
    version = ThelpyDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(ThelpyConverters::class)
// One accessor per DAO is the Room pattern; splitting the database class would not make it simpler.
@Suppress("TooManyFunctions")
public abstract class ThelpyDatabase : RoomDatabase() {
    public abstract fun configCacheDao(): ConfigCacheDao

    public abstract fun taskDao(): TaskDao

    public abstract fun taskCompletionDao(): TaskCompletionDao

    public abstract fun ratingDao(): RatingDao

    public abstract fun noteCycleDao(): NoteCycleDao

    public abstract fun noteContentDao(): NoteContentDao

    public abstract fun momentDao(): MomentDao

    public abstract fun momentBucketDao(): MomentBucketDao

    public abstract fun sensorBatchDao(): SensorBatchDao

    public abstract fun sensorSampleDao(): SensorSampleDao

    public abstract fun sensorWindowDao(): SensorWindowDao

    /** Counts of what already left the phone (P30). */
    public abstract fun sentHistoryDao(): SentHistoryDao

    /** Arousal field test: survey rows (debug builds only; the table stays empty elsewhere). */
    public abstract fun surveyResponseDao(): SurveyResponseDao

    /** Arousal field test: phone battery readings. */
    public abstract fun phoneBatterySampleDao(): PhoneBatterySampleDao

    /** Arousal field test: index of the raw watch files kept on disk. */
    public abstract fun rawWatchFileDao(): RawWatchFileDao

    /** Arousal field test: verdicts of the watch model (debug builds only). */
    public abstract fun modelVerdictDao(): ModelVerdictDao

    public companion object {
        /**
         * 2: IBI samples keyed by `(ts, seq)` (W-005, [ThelpyMigrations.MIGRATION_1_2]). 3: arousal field test tables
         * (survey, battery, raw watch files, [ThelpyMigrations.MIGRATION_2_3]). 4: arousal model verdicts
         * ([ThelpyMigrations.MIGRATION_3_4]). 5: heart rate of each model verdict ([ThelpyMigrations.MIGRATION_4_5]).
         */
        public const val VERSION: Int = 5
        public const val NAME: String = "thelpy.db"
    }
}

/**
 * Creates the database. Production: [SqlCipherDatabaseFactory] (SQLCipher-encrypted file, T-070). Robolectric tests:
 * `InMemoryDatabaseFactory` from `:core:testing`, installed for Hilt tests by `TestDatabaseModule` (SQLCipher native
 * libraries do not exist on the JVM).
 */
public fun interface DatabaseFactory {
    public fun create(context: Context): ThelpyDatabase
}

/**
 * SQLCipher-encrypted file database (SPEC §12). The 32-byte key comes from [DatabaseKeyProvider] (random, wrapped by
 * an Android Keystore key and stored in DataStore) and is resolved on first access, see [KeyedOpenHelperFactory].
 * A database file written by a build before T-070 (plaintext) is deleted on the first start with the key.
 */
public class SqlCipherDatabaseFactory
    @Inject
    constructor(
        private val keyProvider: DatabaseKeyProvider,
    ) : DatabaseFactory {
        // Spread of a 1-element array, once per process.
        @Suppress("SpreadOperator")
        override fun create(context: Context): ThelpyDatabase =
            Room
                .databaseBuilder(context.applicationContext, ThelpyDatabase::class.java, ThelpyDatabase.NAME)
                .openHelperFactory(KeyedOpenHelperFactory(keyProvider, ::sqlCipherFactory))
                .addMigrations(*ThelpyMigrations.ALL)
                .build()

        private fun sqlCipherFactory(key: ByteArray): SupportSQLiteOpenHelper.Factory {
            SqlCipherLibrary.ensureLoaded()
            return SupportOpenHelperFactory(sqlCipherRawKey(key))
        }
    }

/** sqlcipher-android does not load its native library itself; loaded once (class init), on first database access. */
private object SqlCipherLibrary {
    init {
        System.loadLibrary("sqlcipher")
    }

    fun ensureLoaded() = Unit
}

/** Empties every table (part of "Usuń wszystkie moje dane", SPEC §7.3). */
public interface DatabaseCleaner {
    public suspend fun clearAll()
}

internal class RoomDatabaseCleaner
    @Inject
    constructor(
        private val database: ThelpyDatabase,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : DatabaseCleaner {
        override suspend fun clearAll() {
            withContext(ioDispatcher) { database.clearAllTables() }
        }
    }
