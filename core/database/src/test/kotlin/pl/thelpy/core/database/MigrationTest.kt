package pl.thelpy.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.model.SurveyTrigger
import java.io.File
import java.time.Instant

/**
 * Migrations against the committed schema exports (`core/database/schemas`): a database is created exactly as
 * version N was (from N.json), filled, then opened by Room at the current version, which runs the migrations and
 * validates the resulting schema against the entities (a missing or wrong migration fails here).
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val t0: Instant = Instant.parse("2026-03-02T08:00:00Z")

    @Before
    @After
    fun deleteDatabase() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun theCurrentVersionHasAnExportedSchemaAndEveryStepHasAMigration() {
        assertEquals(3, ThelpyDatabase.VERSION)
        assertEquals(true, schemaFile(ThelpyDatabase.VERSION).isFile)
        assertEquals(
            (1 until ThelpyDatabase.VERSION).map { it to it + 1 },
            ThelpyMigrations.ALL.map { it.startVersion to it.endVersion },
        )
    }

    @Test
    fun version1To2_keepsTheIbiSamplesWithSeqZeroAndAcceptsEqualTimestamps() =
        runTest {
            createAtVersion(1) { db ->
                (0 until 3).forEach {
                    db.execSQL(
                        "INSERT INTO ibi_sample (ts, ibi_ms, status) VALUES (?, ?, 0)",
                        arrayOf<Any>(t0.plusSeconds(it.toLong()).toEpochMilli(), 800 + it),
                    )
                }
            }

            val migrated =
                Room
                    .databaseBuilder(context, ThelpyDatabase::class.java, NAME)
                    .addMigrations(*ThelpyMigrations.ALL)
                    .build()
            try {
                val samples = migrated.sensorSampleDao()
                assertEquals(
                    (0 until 3).map { IbiSampleEntity(t0.plusSeconds(it.toLong()), 800 + it, status = 0, seq = 0) },
                    samples.ibiBetween(t0, t0.plusSeconds(60)),
                )
                // The new key: more IBIs of the same data point (same timestamp) are kept, in order.
                migrated.sensorBatchDao().insertIbi(
                    listOf(IbiSampleEntity(t0, 810, 0, seq = 1), IbiSampleEntity(t0, 790, 0, seq = 2)),
                )
                assertEquals(
                    listOf(800, 810, 790),
                    samples.ibiBetween(t0, t0.plusMillis(1)).map { it.ibiMs },
                )
            } finally {
                migrated.close()
            }
        }

    @Test
    fun version2To3_keepsTheWatchDataAndAddsTheArousalTestTables() =
        runTest {
            createAtVersion(2) { db ->
                db.execSQL(
                    "INSERT INTO ibi_sample (ts, ibi_ms, status, seq) VALUES (?, 812, 0, 0)",
                    arrayOf<Any>(t0.toEpochMilli()),
                )
            }

            val migrated =
                Room
                    .databaseBuilder(context, ThelpyDatabase::class.java, NAME)
                    .addMigrations(*ThelpyMigrations.ALL)
                    .build()
            try {
                assertEquals(
                    listOf(812),
                    migrated.sensorSampleDao().ibiBetween(t0, t0.plusMillis(1)).map { it.ibiMs },
                )
                val survey =
                    SurveyResponseEntity(
                        id = "random-2026-03-02-0",
                        trigger = SurveyTrigger.RANDOM,
                        momentId = null,
                        scheduledAt = t0,
                        promptedAt = t0,
                        answeredAt = null,
                        updatedAt = null,
                        arousal = null,
                        valence = null,
                    )
                migrated.surveyResponseDao().insertIfAbsent(survey)
                assertEquals(survey, migrated.surveyResponseDao().get(survey.id))
                val battery = PhoneBatterySampleEntity(t0, 80, charging = true)
                migrated.phoneBatterySampleDao().insert(battery)
                assertEquals(battery, migrated.phoneBatterySampleDao().latest())
                val file = RawWatchFileEntity("file-1", t0, t0, "node-1", 42, "/data/raw/file-1.csv.gz")
                migrated.rawWatchFileDao().insert(file)
                assertEquals(listOf(file), migrated.rawWatchFileDao().all())
            } finally {
                migrated.close()
            }
        }

    /** Creates the database file with the tables, indices and identity hash of schema [version], then runs [fill]. */
    private fun createAtVersion(
        version: Int,
        fill: (SupportSQLiteDatabase) -> Unit,
    ) {
        val database = JSONObject(schemaFile(version).readText()).getJSONObject("database")
        val callback =
            object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = database.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = entity.optJSONArray("indices")
                        for (j in 0 until (indices?.length() ?: 0)) {
                            val index = checkNotNull(indices).getJSONObject(j)
                            db.execSQL(index.getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                    val setup = database.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            }
        val helper =
            FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration
                    .builder(context)
                    .name(NAME)
                    .callback(callback)
                    .build(),
            )
        try {
            fill(helper.writableDatabase)
        } finally {
            helper.close()
        }
    }

    /** Unit tests run in the module directory. */
    private fun schemaFile(version: Int): File = File("schemas/${ThelpyDatabase::class.java.name}/$version.json")

    private companion object {
        const val NAME = "migration-test.db"
    }
}
