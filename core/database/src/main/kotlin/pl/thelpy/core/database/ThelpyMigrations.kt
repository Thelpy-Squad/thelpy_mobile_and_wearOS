package pl.thelpy.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Migrations of [ThelpyDatabase]; each version bump adds one to [ALL] (tested by `MigrationTest`). */
public object ThelpyMigrations {
    /**
     * 1 → 2 (W-005): `ibi_sample` is keyed by `(ts, seq)` instead of `ts`, so the 0–4 IBIs of one watch heart-rate
     * data point (same timestamp) are all kept. Existing rows had unique timestamps and become `seq = 0`.
     */
    internal val MIGRATION_1_2: Migration =
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ibi_sample_new` (`ts` INTEGER NOT NULL, `ibi_ms` INTEGER NOT NULL, " +
                        "`status` INTEGER NOT NULL, `seq` INTEGER NOT NULL, PRIMARY KEY(`ts`, `seq`))",
                )
                db.execSQL(
                    "INSERT INTO `ibi_sample_new` (`ts`, `ibi_ms`, `status`, `seq`) " +
                        "SELECT `ts`, `ibi_ms`, `status`, 0 FROM `ibi_sample`",
                )
                db.execSQL("DROP TABLE `ibi_sample`")
                db.execSQL("ALTER TABLE `ibi_sample_new` RENAME TO `ibi_sample`")
            }
        }

    /**
     * 2 → 3: the arousal field test tables (debug builds only, but the schema is the same in every build). Empty on
     * upgrade; the rows are written only when the test is on.
     */
    internal val MIGRATION_2_3: Migration =
        object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `survey_response` (`id` TEXT NOT NULL, `trigger` TEXT NOT NULL, " +
                        "`moment_id` TEXT, `scheduled_at` INTEGER, `prompted_at` INTEGER, `answered_at` INTEGER, " +
                        "`updated_at` INTEGER, `arousal` INTEGER, `valence` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_survey_response_moment_id` ON `survey_response` (`moment_id`)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `phone_battery_sample` (`ts` INTEGER NOT NULL, " +
                        "`level` INTEGER NOT NULL, `charging` INTEGER NOT NULL, PRIMARY KEY(`ts`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `raw_watch_file` (`file_id` TEXT NOT NULL, " +
                        "`window_start` INTEGER NOT NULL, `received_at` INTEGER NOT NULL, " +
                        "`source_node` TEXT NOT NULL, `bytes` INTEGER NOT NULL, `path` TEXT NOT NULL, " +
                        "PRIMARY KEY(`file_id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_raw_watch_file_window_start` " +
                        "ON `raw_watch_file` (`window_start`)",
                )
            }
        }

    /**
     * 3 → 4: the watch model verdicts of the arousal field test (debug builds only). Empty on upgrade; the rows are
     * written only when the test is on. The table is exactly the one Room generates (`schemas/…/4.json`).
     */
    internal val MIGRATION_3_4: Migration =
        object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `model_verdict` (`t` INTEGER NOT NULL, `probability` REAL, " +
                        "`fired` INTEGER NOT NULL, `worn` INTEGER NOT NULL, `on_wrist` INTEGER NOT NULL, " +
                        "`imputed` INTEGER NOT NULL, `motion` REAL, `model_id` TEXT NOT NULL, " +
                        "`model_version` TEXT NOT NULL, " +
                        "`compute_ms` INTEGER, `received_at` INTEGER NOT NULL, PRIMARY KEY(`t`))",
                )
            }
        }

    /**
     * 4 → 5: the heart rate of each model verdict, nullable with no default. Existing rows get null: verdicts before
     * this build carry no heart rate.
     */
    internal val MIGRATION_4_5: Migration =
        object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `model_verdict` ADD COLUMN `hr_bpm` REAL")
            }
        }

    /** Every migration, oldest first. */
    public val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}
