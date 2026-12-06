package com.example.data.local

import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamHistoryEntry
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

class LocalOptiGradeRepository(
    private val dao: OptiGradeDao
) {
    fun observeCustomQuestionTypes(): Flow<List<CustomQuestionType>> =
        dao.observeCustomQuestionTypes()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    suspend fun getAllCustomQuestionTypesOnce(): List<CustomQuestionType> {
        val raw = dao.getAllCustomQuestionTypesOnce()
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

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
        dao.observeQuizzes()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    fun observeResults(): Flow<List<ScanResult>> =
        dao.observeResults()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    suspend fun getAllQuizzesOnce(): List<QuizTemplate> {
        val raw = dao.getAllQuizzesOnce()
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun getQuizById(quizId: String): QuizTemplate? {
        val raw = dao.getQuizById(quizId) ?: return null
        return withContext(Dispatchers.Default) { raw.toDomain() }
    }

    suspend fun getAllResultsOnce(): List<ScanResult> {
        val raw = dao.getAllResultsOnce()
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun getResultsForQuizOnce(quizId: String): List<ScanResult> {
        val raw = dao.getResultsForQuizOnce(quizId)
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun getResultById(resultId: String): ScanResult? {
        val raw = dao.getResultById(resultId) ?: return null
        return withContext(Dispatchers.Default) { raw.toDomain() }
    }

    suspend fun saveQuiz(quiz: QuizTemplate): Result<String> {
        return try {
            require(quiz.title.trim().isNotEmpty()) { "Quiz title is required." }
            require(quiz.questionCount in 1L..60L) { "Question count must be between 1 and 60." }
            val now = System.currentTimeMillis()
            val id = quiz.id.ifBlank { UUID.randomUUID().toString() }
            val existing = if (quiz.id.isNotBlank()) dao.getQuizById(id) else null
            val entity = QuizEntity.fromDomain(
                quiz = if (existing != null) {
                    quiz.copy(
                        studentCount = existing.studentCount.toLong(),
                        createdAtMillis = existing.createdAt
                    )
                } else {
                    quiz
                },
                resolvedId = id,
                now = now
            )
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

    // -------------------------------------------------------------------------
    // Classes & Roster Students
    // -------------------------------------------------------------------------

    fun observeClasses(): Flow<List<SchoolClass>> =
        dao.observeClasses()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    fun observeStudents(): Flow<List<RosterStudent>> =
        dao.observeStudents()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    suspend fun getAllClassesOnce(): List<SchoolClass> {
        val raw = dao.getAllClassesOnce()
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun getAllStudentsOnce(): List<RosterStudent> {
        val raw = dao.getAllStudentsOnce()
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun getStudentsForClassOnce(classId: String): List<RosterStudent> {
        val raw = dao.getStudentsForClassOnce(classId)
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun saveClass(schoolClass: SchoolClass): Result<String> {
        return try {
            val cleanName = schoolClass.name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Class name is required." }
            val now = System.currentTimeMillis()
            val id = schoolClass.id.ifBlank { UUID.randomUUID().toString() }
            val existing = if (schoolClass.id.isNotBlank()) dao.getClassById(id) else null
            val entity = SchoolClassEntity.fromDomain(
                model = schoolClass.copy(
                    name = cleanName,
                    studentCount = existing?.studentCount?.toLong() ?: schoolClass.studentCount,
                    createdAtMillis = existing?.createdAt ?: schoolClass.createdAtMillis
                ),
                resolvedId = id,
                now = now
            )
            dao.saveClassAndSyncStudents(entity, now)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteClass(classId: String): Result<Unit> {
        return try {
            require(classId.isNotBlank()) { "Class ID is required." }
            dao.deleteClassById(classId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveStudent(student: RosterStudent): Result<String> {
        return try {
            require(student.classId.isNotBlank()) { "Class is required." }
            val cleanName = student.fullName.trim().take(80)
            require(cleanName.isNotEmpty()) { "Student name is required." }
            val parentClass = dao.getClassById(student.classId)
                ?: error("Selected class no longer exists.")
            val now = System.currentTimeMillis()
            val id = student.id.ifBlank { UUID.randomUUID().toString() }
            val entity = RosterStudentEntity.fromDomain(
                model = student.copy(
                    className = parentClass.name,
                    fullName = cleanName
                ),
                resolvedId = id,
                now = now
            )
            dao.saveStudentAndRefreshCount(entity, now)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteStudent(studentId: String, classId: String): Result<Unit> {
        return try {
            require(studentId.isNotBlank()) { "Student ID is required." }
            dao.deleteStudentAndRefreshCount(studentId, classId, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class RosterImportSummary(
        val classesCreated: Int,
        val classesMatched: Int,
        val studentsImported: Int
    )

    suspend fun importRosterEntries(
        entries: List<RosterStudent>,
        fallbackClassName: String = "Class A"
    ): Result<RosterImportSummary> {
        return try {
            require(entries.isNotEmpty()) { "No student rows found to import." }
            val now = System.currentTimeMillis()
            val existingClasses = dao.getAllClassesOnce()
            val classByKey = linkedMapOf<String, SchoolClassEntity>()
            existingClasses.forEach { cls ->
                classByKey[cls.name.trim().lowercase(Locale.ROOT)] = cls
            }

            val existingStudents = dao.getAllStudentsOnce()
            val studentsByCode = linkedMapOf<Pair<String, String>, RosterStudentEntity>()
            val studentsByName = linkedMapOf<Pair<String, String>, RosterStudentEntity>()
            existingStudents.forEach { st ->
                val normCode = st.studentCode.trim().lowercase(Locale.ROOT)
                if (normCode.isNotEmpty()) {
                    studentsByCode[st.classId to normCode] = st
                }
                studentsByName[st.classId to st.fullName.trim().lowercase(Locale.ROOT)] = st
            }

            val classesToUpsert = linkedMapOf<String, SchoolClassEntity>()
            val studentsToUpsert = linkedMapOf<String, RosterStudentEntity>()
            var createdClasses = 0
            var matchedClasses = 0
            val seenMatchedClassIds = mutableSetOf<String>()

            for (raw in entries) {
                val cleanName = raw.fullName.trim().take(80)
                if (cleanName.isEmpty()) continue
                val resolvedClassName = raw.className.trim().take(80)
                    .ifBlank { fallbackClassName.trim().take(80).ifBlank { "Class A" } }
                val classKey = resolvedClassName.lowercase(Locale.ROOT)

                val clsEntity = classByKey[classKey] ?: run {
                    val newId = UUID.randomUUID().toString()
                    val created = SchoolClassEntity(
                        id = newId,
                        name = resolvedClassName,
                        createdAt = now,
                        updatedAt = now
                    )
                    classByKey[classKey] = created
                    classesToUpsert[newId] = created
                    createdClasses++
                    created
                }
                if (clsEntity.id !in classesToUpsert && seenMatchedClassIds.add(clsEntity.id)) {
                    matchedClasses++
                }

                val cleanCode = raw.studentCode.trim().take(24)
                val codeKey = clsEntity.id to cleanCode.lowercase(Locale.ROOT)
                val nameKey = clsEntity.id to cleanName.lowercase(Locale.ROOT)
                val existingStudent = (if (cleanCode.isNotEmpty()) studentsByCode[codeKey] else null)
                    ?: studentsByName[nameKey]

                val studentId = existingStudent?.id ?: UUID.randomUUID().toString()
                val entity = RosterStudentEntity(
                    id = studentId,
                    classId = clsEntity.id,
                    className = clsEntity.name,
                    fullName = cleanName,
                    studentCode = cleanCode.ifBlank { existingStudent?.studentCode.orEmpty() },
                    notes = raw.notes.trim().take(120).ifBlank { existingStudent?.notes.orEmpty() },
                    createdAt = existingStudent?.createdAt ?: now,
                    updatedAt = now
                )
                studentsToUpsert[studentId] = entity
                if (entity.studentCode.isNotBlank()) {
                    studentsByCode[clsEntity.id to entity.studentCode.lowercase(Locale.ROOT)] = entity
                }
                studentsByName[clsEntity.id to entity.fullName.lowercase(Locale.ROOT)] = entity
            }

            require(studentsToUpsert.isNotEmpty()) { "No valid student records found." }
            dao.importRosterBatch(
                classes = classesToUpsert.values.toList(),
                students = studentsToUpsert.values.toList(),
                now = now
            )
            Result.success(
                RosterImportSummary(
                    classesCreated = createdClasses,
                    classesMatched = matchedClasses,
                    studentsImported = studentsToUpsert.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Exam History Log
    // -------------------------------------------------------------------------

    fun observeExamHistory(): Flow<List<ExamHistoryEntry>> =
        dao.observeExamHistory()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    suspend fun getAllExamHistoryOnce(): List<ExamHistoryEntry> {
        val raw = dao.getAllExamHistoryOnce()
        return withContext(Dispatchers.Default) { raw.map { it.toDomain() } }
    }

    suspend fun recordExamHistory(entry: ExamHistoryEntry): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = entry.id.ifBlank { UUID.randomUUID().toString() }
            val entity = ExamHistoryEntity.fromDomain(entry, id, now)
            dao.upsertExamHistory(entity)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteExamHistory(entryId: String): Result<Unit> {
        return try {
            require(entryId.isNotBlank()) { "History entry ID is required." }
            dao.deleteExamHistoryById(entryId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearExamHistory(): Result<Unit> {
        return try {
            dao.clearAllExamHistory()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Full Backup & Restore (Google Drive / Local JSON Archive)
    // -------------------------------------------------------------------------

    suspend fun exportDatabaseBackupSnapshot(): com.example.backup.OptiGradeBackupSnapshot {
        val customTypes = getAllCustomQuestionTypesOnce()
        val quizzes = getAllQuizzesOnce()
        val classes = getAllClassesOnce()
        val students = getAllStudentsOnce()
        val results = getAllResultsOnce()
        val history = getAllExamHistoryOnce()
        return com.example.backup.OptiGradeBackupSnapshot(
            exportedAtMillis = System.currentTimeMillis(),
            customTypes = customTypes,
            quizzes = quizzes,
            schoolClasses = classes,
            rosterStudents = students,
            scanResults = results,
            examHistory = history
        )
    }

    suspend fun restoreBackupSnapshot(
        snapshot: com.example.backup.OptiGradeBackupSnapshot
    ): Result<com.example.backup.BackupRestoreCounts> {
        return try {
            val now = System.currentTimeMillis()
            val mapped = withContext(Dispatchers.Default) {
                val customTypeEntities = snapshot.customTypes
                    .filter { it.id.isNotBlank() }
                    .map { CustomQuestionTypeEntity.fromDomain(it, it.id, now) }

                val classEntities = snapshot.schoolClasses
                    .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                    .map { SchoolClassEntity.fromDomain(it, it.id, now) }
                val classIds = classEntities.map { it.id }.toSet()

                val studentEntities = snapshot.rosterStudents
                    .filter { it.id.isNotBlank() && it.classId in classIds && it.fullName.isNotBlank() }
                    .map { RosterStudentEntity.fromDomain(it, it.id, now) }

                val quizEntities = snapshot.quizzes
                    .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                    .map { QuizEntity.fromDomain(it, it.id, now) }
                val quizIds = quizEntities.map { it.id }.toSet()

                val resultEntities = snapshot.scanResults
                    .filter { it.id.isNotBlank() && it.quizId in quizIds }
                    .map { ScanResultEntity.fromDomain(it, it.id, now) }

                val historyEntities = snapshot.examHistory
                    .filter { it.id.isNotBlank() }
                    .map { ExamHistoryEntity.fromDomain(it, it.id, now) }

                BackupEntityBundle(
                    customTypes = customTypeEntities,
                    classes = classEntities,
                    students = studentEntities,
                    quizzes = quizEntities,
                    results = resultEntities,
                    history = historyEntities
                )
            }
            dao.restoreBackupBundle(
                customTypes = mapped.customTypes,
                classes = mapped.classes,
                students = mapped.students,
                quizzes = mapped.quizzes,
                results = mapped.results,
                history = mapped.history
            )
            Result.success(
                com.example.backup.BackupRestoreCounts(
                    quizzesCount = mapped.quizzes.size,
                    resultsCount = mapped.results.size,
                    classesCount = mapped.classes.size,
                    studentsCount = mapped.students.size,
                    customTypesCount = mapped.customTypes.size,
                    historyCount = mapped.history.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class BackupEntityBundle(
        val customTypes: List<CustomQuestionTypeEntity>,
        val classes: List<SchoolClassEntity>,
        val students: List<RosterStudentEntity>,
        val quizzes: List<QuizEntity>,
        val results: List<ScanResultEntity>,
        val history: List<ExamHistoryEntity>
    )
}
