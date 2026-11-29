package pl.thelpy.wear.outbox

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Arousal test: version 1 → 2 of the outbox. A database written with the version 1 schema (what Room generated for
 * `wear/schemas/…/1.json`) keeps its batches and gains the raw file table; Room's schema check passes on open.
 */
@RunWith(AndroidJUnit4::class)
internal class OutboxMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "outbox-migration-${UUID.randomUUID()}.db"

    @After
    fun deleteTheDatabase() {
        context.deleteDatabase(name)
    }

    @Test
    fun version1BatchesSurviveAndTheRawFileTableIsUsable() =
        runTest {
            writeVersion1(context.getDatabasePath(name))

            val database =
                Room
                    .databaseBuilder(context, OutboxDatabase::class.java, name)
                    .addMigrations(OutboxMigrations.MIGRATION_1_2)
                    .allowMainThreadQueries()
                    .build()
            try {
                val dao = database.outboxDao()
                assertEquals(listOf(BATCH_ID), dao.batches().map { it.batchId })

                dao.insertRawFile(
                    PendingRawFile(
                        fileId = RAW_ID,
                        windowStart = Instant.ofEpochSecond(1_000),
                        path = "/raw/$RAW_ID.csv.gz",
                        bytes = 42,
                        createdAt = Instant.ofEpochSecond(1_001),
                    ),
                )
                val stored = dao.rawFiles().single()
                assertEquals(RAW_ID, stored.fileId)
                assertEquals(42L, stored.bytes)
                assertEquals(0, stored.attempts)
            } finally {
                database.close()
            }
        }

    /** The version 1 schema as Room generated it, with one batch in it. */
    private fun writeVersion1(file: File) {
        file.parentFile?.mkdirs()
        val database = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            VERSION_1_SQL.forEach { database.execSQL(it) }
            database.execSQL(
                "INSERT INTO pending_batch (batch_id, json, window_start, created_at, attempts, last_attempt_at) " +
                    "VALUES ('$BATCH_ID', '{}', 1000, 1000, 0, NULL)",
            )
            database.version = 1
        } finally {
            database.close()
        }
    }

    private companion object {
        const val BATCH_ID = "00000000-0000-0000-0000-000000000001"
        const val RAW_ID = "00000000-0000-0000-0000-000000000002"

        val VERSION_1_SQL =
            listOf(
                "CREATE TABLE IF NOT EXISTS `pending_batch` (`batch_id` TEXT NOT NULL, `json` TEXT NOT NULL, " +
                    "`window_start` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, " +
                    "`last_attempt_at` INTEGER, PRIMARY KEY(`batch_id`))",
                "CREATE INDEX IF NOT EXISTS `index_pending_batch_window_start` ON `pending_batch` (`window_start`)",
                "CREATE INDEX IF NOT EXISTS `index_pending_batch_created_at` ON `pending_batch` (`created_at`)",
                "CREATE TABLE IF NOT EXISTS `pending_mark` (`id` TEXT NOT NULL, `json` TEXT NOT NULL, " +
                    "`created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_pending_mark_created_at` ON `pending_mark` (`created_at`)",
                "CREATE TABLE IF NOT EXISTS `outbox_counter` (`name` TEXT NOT NULL, `value` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`name`))",
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, " +
                    "'8c8c36a250137b8779d30fbe880b2ca9')",
            )
    }
}
