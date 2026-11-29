package pl.thelpy.wear.outbox

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema changes of [OutboxDatabase]. The SQL is what Room generates for each version (the exported schema JSON
 * under `wear/schemas`), so Room's schema check passes after a migration.
 */
internal object OutboxMigrations {
    /** Version 2 (arousal test): the raw file queue. Existing batches and marks are kept. */
    val MIGRATION_1_2: Migration =
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pending_raw_file` (`file_id` TEXT NOT NULL, " +
                        "`window_start` INTEGER NOT NULL, `path` TEXT NOT NULL, `bytes` INTEGER NOT NULL, " +
                        "`created_at` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, `last_attempt_at` INTEGER, " +
                        "PRIMARY KEY(`file_id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pending_raw_file_window_start` " +
                        "ON `pending_raw_file` (`window_start`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pending_raw_file_created_at` " +
                        "ON `pending_raw_file` (`created_at`)",
                )
            }
        }
}
