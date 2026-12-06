package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        QuizEntity::class,
        ScanResultEntity::class,
        CustomQuestionTypeEntity::class,
        SchoolClassEntity::class,
        RosterStudentEntity::class,
        ExamHistoryEntity::class
    ],
    version = 10,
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

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `school_classes` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `subject` TEXT NOT NULL DEFAULT '', `academicYear` TEXT NOT NULL DEFAULT '', `studentCount` INTEGER NOT NULL DEFAULT 0, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `roster_students` (`id` TEXT NOT NULL, `classId` TEXT NOT NULL, `className` TEXT NOT NULL, `fullName` TEXT NOT NULL, `studentCode` TEXT NOT NULL DEFAULT '', `notes` TEXT NOT NULL DEFAULT '', `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`classId`) REFERENCES `school_classes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_roster_students_classId` ON `roster_students` (`classId`)"
                )
                db.execSQL("ALTER TABLE scan_results ADD COLUMN classId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scan_results ADD COLUMN className TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scan_results ADD COLUMN studentId TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quizzes ADD COLUMN curriculum TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE quizzes ADD COLUMN omrFieldsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exam_history` (" +
                        "`id` TEXT NOT NULL, `quizId` TEXT NOT NULL, `quizTitle` TEXT NOT NULL, " +
                        "`templateCode` TEXT NOT NULL, `subject` TEXT NOT NULL DEFAULT '', " +
                        "`schoolName` TEXT NOT NULL DEFAULT '', `eventType` TEXT NOT NULL, " +
                        "`className` TEXT NOT NULL DEFAULT '', `sheetsProcessed` INTEGER NOT NULL DEFAULT 0, " +
                        "`meanPercentage` REAL, `passRate` REAL, `details` TEXT NOT NULL DEFAULT '', " +
                        "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_history_quizId` ON `exam_history` (`quizId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_history_createdAt` ON `exam_history` (`createdAt`)")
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
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
