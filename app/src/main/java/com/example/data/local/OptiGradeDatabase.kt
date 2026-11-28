package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [QuizEntity::class, ScanResultEntity::class, CustomQuestionTypeEntity::class],
    version = 7,
    exportSchema = false
)
abstract class OptiGradeDatabase : RoomDatabase() {
    abstract fun optiGradeDao(): OptiGradeDao

    companion object {
        @Volatile
        private var INSTANCE: OptiGradeDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN questionTypesJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN textAnswerKeysJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE scan_results ADD COLUMN textAnswersJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE scan_results ADD COLUMN sheetImagePath TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN customTypeDefsJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `custom_question_types` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `optionLabelsJson` TEXT NOT NULL, `allowMultiple` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN schoolName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN examTime TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN questionContentsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN examPageCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN examColumnCount INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN labelPlacementsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrWidthCm REAL NOT NULL DEFAULT 8.5")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrPlacement TEXT NOT NULL DEFAULT 'TOP_RIGHT'")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrShowTitle INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrShowSubject INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrShowStudentInfo INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrShowCode INTEGER NOT NULL DEFAULT 1")
            }
        }

        fun getInstance(context: Context): OptiGradeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OptiGradeDatabase::class.java,
                    "optigrade_local.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
