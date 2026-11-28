package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface OptiGradeDao {
    @Query("SELECT * FROM custom_question_types ORDER BY createdAt ASC")
    fun observeCustomQuestionTypes(): Flow<List<CustomQuestionTypeEntity>>

    @Query("SELECT * FROM custom_question_types ORDER BY createdAt ASC")
    suspend fun getAllCustomQuestionTypesOnce(): List<CustomQuestionTypeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuiz(quiz: QuizEntity)

    @Query("DELETE FROM quizzes WHERE id = :quizId")
    suspend fun deleteQuizById(quizId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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
}
