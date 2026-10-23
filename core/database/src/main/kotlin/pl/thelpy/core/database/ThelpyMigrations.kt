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

    /** Every migration, oldest first. */
    public val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
