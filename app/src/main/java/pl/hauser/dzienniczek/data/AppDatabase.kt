package pl.hauser.dzienniczek.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DiaryEntry::class, ExtraDose::class, PumpEvent::class, TestResult::class, TapResult::class, MotionResult::class, InfusionSite::class,
        Medication::class, MedicationIntake::class, SymptomSurvey::class, DiaryEvent::class],
    version = 7,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun diaryDao(): DiaryDao

    companion object {
        /** v2: wyniki testów z zegarka. Ręczna migracja – wpisy dzienniczka zostają. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `test_results` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `takenAt` INTEGER NOT NULL,
                        `testType` TEXT NOT NULL,
                        `durationS` REAL NOT NULL,
                        `sweeps` INTEGER NOT NULL,
                        `frequencyHz` REAL NOT NULL,
                        `amplitudeDeg` REAL NOT NULL,
                        `decrementPct` REAL NOT NULL,
                        `regularityPct` REAL NOT NULL,
                        `hesitations` INTEGER NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `raw` BLOB
                    )
                    """.trimIndent(),
                )
            }
        }

        /** v3: wyniki testu stukania palcem. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tap_results` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `takenAt` INTEGER NOT NULL,
                        `hand` TEXT NOT NULL,
                        `durationS` REAL NOT NULL,
                        `validTaps` INTEGER NOT NULL,
                        `rateHz` REAL NOT NULL,
                        `regularityPct` REAL NOT NULL,
                        `decrementPct` REAL NOT NULL,
                        `accuracyPct` REAL NOT NULL,
                        `hesitations` INTEGER NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `raw` BLOB
                    )
                    """.trimIndent(),
                )
            }
        }

        /** v4: testy ruchu z zegarka („Wstań i idź”, równowaga). */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `motion_results` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `takenAt` INTEGER NOT NULL,
                        `testType` TEXT NOT NULL,
                        `hand` TEXT NOT NULL,
                        `metrics` TEXT NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `raw` BLOB
                    )
                    """.trimIndent(),
                )
            }
        }

        /** v5: dziennik wkłuć pompy (data i miejsce). */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `infusion_sites` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `at` INTEGER NOT NULL,
                        `site` TEXT NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        /** v6: lista leków i przyjęcia leków. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medications` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `dose` TEXT NOT NULL,
                        `active` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medication_intakes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medicationId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `dose` TEXT NOT NULL,
                        `at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        /** v7: ankieta objawów i szybkie zdarzenia. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `symptom_surveys` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `at` INTEGER NOT NULL,
                        `scores` TEXT NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `diary_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `at` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "dzienniczek.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build()
    }
}
