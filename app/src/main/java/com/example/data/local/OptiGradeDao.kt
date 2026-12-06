package com.example.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OptiGradeDao {
    @Query("SELECT * FROM custom_question_types ORDER BY createdAt ASC")
    fun observeCustomQuestionTypes(): Flow<List<CustomQuestionTypeEntity>>

    @Query("SELECT * FROM custom_question_types ORDER BY createdAt ASC")
    suspend fun getAllCustomQuestionTypesOnce(): List<CustomQuestionTypeEntity>

    @Upsert
    suspend fun upsertCustomQuestionType(entity: CustomQuestionTypeEntity)

    @Query("DELETE FROM custom_question_types WHERE id = :typeId")
    suspend fun deleteCustomQuestionTypeById(typeId: String)

    @Query("SELECT * FROM quizzes ORDER BY updatedAt DESC")
    fun observeQuizzes(): Flow<List<QuizEntity>>

    @Query("SELECT * FROM scan_results ORDER BY scannedAt DESC")
    fun observeResults(): Flow<List<ScanResultEntity>>

    @Query("SELECT * FROM quizzes ORDER BY updatedAt DESC")
    suspend fun getAllQuizzesOnce(): List<QuizEntity>

    @Query("SELECT * FROM quizzes WHERE id = :quizId LIMIT 1")
    suspend fun getQuizById(quizId: String): QuizEntity?

    @Query("SELECT * FROM scan_results ORDER BY scannedAt DESC")
    suspend fun getAllResultsOnce(): List<ScanResultEntity>

    @Query("SELECT * FROM scan_results WHERE quizId = :quizId ORDER BY scannedAt DESC")
    suspend fun getResultsForQuizOnce(quizId: String): List<ScanResultEntity>

    @Query("SELECT * FROM scan_results WHERE id = :resultId LIMIT 1")
    suspend fun getResultById(resultId: String): ScanResultEntity?

    @Upsert
    suspend fun upsertQuiz(quiz: QuizEntity)

    @Query("DELETE FROM quizzes WHERE id = :quizId")
    suspend fun deleteQuizById(quizId: String)

    @Upsert
    suspend fun upsertResult(result: ScanResultEntity)

    @Query("DELETE FROM scan_results WHERE id = :resultId")
    suspend fun deleteResultById(resultId: String)

    @Query("UPDATE quizzes SET studentCount = (SELECT COUNT(*) FROM scan_results WHERE quizId = :quizId), updatedAt = :now WHERE id = :quizId")
    suspend fun refreshStudentCount(quizId: String, now: Long)

    @Transaction
    suspend fun saveResultAndRefreshCount(result: ScanResultEntity, now: Long) {
        upsertResult(result)
        refreshStudentCount(result.quizId, now)
    }

    @Transaction
    suspend fun deleteResultAndRefreshCount(resultId: String, quizId: String, now: Long) {
        deleteResultById(resultId)
        refreshStudentCount(quizId, now)
    }

    // Classes & Roster Students
    @Query("SELECT * FROM school_classes ORDER BY name COLLATE NOCASE ASC")
    fun observeClasses(): Flow<List<SchoolClassEntity>>

    @Query("SELECT * FROM school_classes ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllClassesOnce(): List<SchoolClassEntity>

    @Query("SELECT * FROM school_classes WHERE id = :classId LIMIT 1")
    suspend fun getClassById(classId: String): SchoolClassEntity?

    @Upsert
    suspend fun upsertClass(entity: SchoolClassEntity)

    @Upsert
    suspend fun upsertClasses(entities: List<SchoolClassEntity>)

    @Query("DELETE FROM school_classes WHERE id = :classId")
    suspend fun deleteClassById(classId: String)

    @Query("SELECT * FROM roster_students ORDER BY className COLLATE NOCASE ASC, fullName COLLATE NOCASE ASC")
    fun observeStudents(): Flow<List<RosterStudentEntity>>

    @Query("SELECT * FROM roster_students ORDER BY className COLLATE NOCASE ASC, fullName COLLATE NOCASE ASC")
    suspend fun getAllStudentsOnce(): List<RosterStudentEntity>

    @Query("SELECT * FROM roster_students WHERE classId = :classId ORDER BY fullName COLLATE NOCASE ASC")
    suspend fun getStudentsForClassOnce(classId: String): List<RosterStudentEntity>

    @Upsert
    suspend fun upsertStudent(entity: RosterStudentEntity)

    @Upsert
    suspend fun upsertStudents(entities: List<RosterStudentEntity>)

    @Query("DELETE FROM roster_students WHERE id = :studentId")
    suspend fun deleteStudentById(studentId: String)

    @Query("UPDATE roster_students SET className = :newClassName, updatedAt = :now WHERE classId = :classId")
    suspend fun updateStudentClassNames(classId: String, newClassName: String, now: Long)

    @Query("UPDATE school_classes SET studentCount = (SELECT COUNT(*) FROM roster_students WHERE classId = :classId), updatedAt = :now WHERE id = :classId")
    suspend fun refreshClassStudentCount(classId: String, now: Long)

    @Transaction
    suspend fun saveStudentAndRefreshCount(entity: RosterStudentEntity, now: Long) {
        upsertStudent(entity)
        refreshClassStudentCount(entity.classId, now)
    }

    @Transaction
    suspend fun deleteStudentAndRefreshCount(studentId: String, classId: String, now: Long) {
        deleteStudentById(studentId)
        refreshClassStudentCount(classId, now)
    }

    @Transaction
    suspend fun saveClassAndSyncStudents(entity: SchoolClassEntity, now: Long) {
        upsertClass(entity)
        updateStudentClassNames(entity.id, entity.name, now)
        refreshClassStudentCount(entity.id, now)
    }

    @Transaction
    suspend fun importRosterBatch(
        classes: List<SchoolClassEntity>,
        students: List<RosterStudentEntity>,
        now: Long
    ) {
        if (classes.isNotEmpty()) upsertClasses(classes)
        if (students.isNotEmpty()) upsertStudents(students)
        val affectedClassIds = (classes.map { it.id } + students.map { it.classId }).distinct()
        for (cid in affectedClassIds) {
            refreshClassStudentCount(cid, now)
        }
    }

    // Exam History
    @Query("SELECT * FROM exam_history ORDER BY createdAt DESC LIMIT 300")
    fun observeExamHistory(): Flow<List<ExamHistoryEntity>>

    @Query("SELECT * FROM exam_history ORDER BY createdAt DESC LIMIT 300")
    suspend fun getAllExamHistoryOnce(): List<ExamHistoryEntity>

    @Upsert
    suspend fun upsertExamHistory(entry: ExamHistoryEntity)

    @Upsert
    suspend fun upsertCustomQuestionTypes(entities: List<CustomQuestionTypeEntity>)

    @Upsert
    suspend fun upsertQuizzes(entities: List<QuizEntity>)

    @Upsert
    suspend fun upsertResults(entities: List<ScanResultEntity>)

    @Upsert
    suspend fun upsertExamHistoryList(entities: List<ExamHistoryEntity>)

    @Query("UPDATE quizzes SET studentCount = (SELECT COUNT(*) FROM scan_results WHERE quizId = quizzes.id)")
    suspend fun refreshAllQuizStudentCounts()

    @Query("UPDATE school_classes SET studentCount = (SELECT COUNT(*) FROM roster_students WHERE classId = school_classes.id)")
    suspend fun refreshAllClassStudentCounts()

    @Transaction
    suspend fun restoreBackupBundle(
        customTypes: List<CustomQuestionTypeEntity>,
        classes: List<SchoolClassEntity>,
        students: List<RosterStudentEntity>,
        quizzes: List<QuizEntity>,
        results: List<ScanResultEntity>,
        history: List<ExamHistoryEntity>
    ) {
        if (customTypes.isNotEmpty()) upsertCustomQuestionTypes(customTypes)
        if (classes.isNotEmpty()) upsertClasses(classes)
        if (students.isNotEmpty()) upsertStudents(students)
        if (quizzes.isNotEmpty()) upsertQuizzes(quizzes)
        if (results.isNotEmpty()) upsertResults(results)
        if (history.isNotEmpty()) upsertExamHistoryList(history)
        refreshAllClassStudentCounts()
        refreshAllQuizStudentCounts()
    }

    @Query("DELETE FROM exam_history WHERE id = :entryId")
    suspend fun deleteExamHistoryById(entryId: String)

    @Query("DELETE FROM exam_history")
    suspend fun clearAllExamHistory()
}
