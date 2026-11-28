package com.example.data.local

import com.example.data.model.CustomQuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class LocalOptiGradeRepository(
    private val dao: OptiGradeDao
) {
    fun observeCustomQuestionTypes(): Flow<List<CustomQuestionType>> =
        dao.observeCustomQuestionTypes().map { list -> list.map { it.toDomain() } }

    suspend fun getAllCustomQuestionTypesOnce(): List<CustomQuestionType> =
        dao.getAllCustomQuestionTypesOnce().map { it.toDomain() }

    suspend fun saveCustomQuestionType(type: CustomQuestionType): Result<String> {
        return try {
            require(type.name.trim().isNotEmpty()) { "Question type name is required." }
            val cleanOpts = type.sanitizedOptions()
            require(cleanOpts.size in 2..6) { "Option count must be between 2 and 6." }
            val now = System.currentTimeMillis()
            val id = type.id.ifBlank { UUID.randomUUID().toString() }
            val entity = CustomQuestionTypeEntity.fromDomain(
                model = type.copy(optionLabels = cleanOpts),
                resolvedId = id,
                now = now
            )
            dao.upsertCustomQuestionType(entity)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteCustomQuestionType(typeId: String): Result<Unit> {
        return try {
            require(typeId.isNotBlank()) { "Type ID is required." }
            dao.deleteCustomQuestionTypeById(typeId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeQuizzes(): Flow<List<QuizTemplate>> =
        dao.observeQuizzes().map { list -> list.map { it.toDomain() } }

    fun observeResults(): Flow<List<ScanResult>> =
        dao.observeResults().map { list -> list.map { it.toDomain() } }

    suspend fun getAllQuizzesOnce(): List<QuizTemplate> =
        dao.getAllQuizzesOnce().map { it.toDomain() }

    suspend fun getQuizById(quizId: String): QuizTemplate? =
        dao.getQuizById(quizId)?.toDomain()

    suspend fun getAllResultsOnce(): List<ScanResult> =
        dao.getAllResultsOnce().map { it.toDomain() }

    suspend fun getResultsForQuizOnce(quizId: String): List<ScanResult> =
        dao.getResultsForQuizOnce(quizId).map { it.toDomain() }

    suspend fun getResultById(resultId: String): ScanResult? =
        dao.getResultById(resultId)?.toDomain()

    suspend fun saveQuiz(quiz: QuizTemplate): Result<String> {
        return try {
            require(quiz.title.trim().isNotEmpty()) { "Quiz title is required." }
            require(quiz.questionCount in 1L..60L) { "Question count must be between 1 and 60." }
            val now = System.currentTimeMillis()
            val id = quiz.id.ifBlank { UUID.randomUUID().toString() }
            val entity = QuizEntity.fromDomain(quiz, id, now)
            dao.upsertQuiz(entity)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateQuiz(quiz: QuizTemplate): Result<Unit> {
        return try {
            require(quiz.id.isNotBlank()) { "Quiz ID is required for update." }
            require(quiz.title.trim().isNotEmpty()) { "Quiz title is required." }
            require(quiz.questionCount in 1L..60L) { "Question count must be between 1 and 60." }
            val existing = dao.getQuizById(quiz.id)
            val now = System.currentTimeMillis()
            val entity = QuizEntity.fromDomain(
                quiz = quiz.copy(
                    studentCount = existing?.studentCount?.toLong() ?: quiz.studentCount,
                    createdAtMillis = existing?.createdAt ?: quiz.createdAtMillis
                ),
                resolvedId = quiz.id,
                now = now
            )
            dao.upsertQuiz(entity)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteQuiz(quizId: String): Result<Unit> {
        return try {
            require(quizId.isNotBlank()) { "Quiz ID is required." }
            dao.deleteQuizById(quizId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveScanResult(result: ScanResult): Result<String> {
        return try {
            require(result.quizId.isNotBlank()) { "Quiz ID is required." }
            require(result.studentName.trim().isNotEmpty()) { "Student name is required." }
            val now = System.currentTimeMillis()
            val id = result.id.ifBlank { UUID.randomUUID().toString() }
            val entity = ScanResultEntity.fromDomain(result, id, now)
            dao.saveResultAndRefreshCount(entity, now)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateScanResult(result: ScanResult): Result<Unit> {
        return try {
            require(result.id.isNotBlank()) { "Result ID is required for update." }
            require(result.studentName.trim().isNotEmpty()) { "Student name is required." }
            val now = System.currentTimeMillis()
            val entity = ScanResultEntity.fromDomain(result, result.id, now)
            dao.upsertResult(entity)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteScanResult(resultId: String, quizId: String): Result<Unit> {
        return try {
            require(resultId.isNotBlank()) { "Result ID is required." }
            dao.deleteResultAndRefreshCount(resultId, quizId, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
