package com.example.omr

import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import java.util.Locale

/** Decides whether two results belong to the same student, to catch a sheet scanned twice. */
object StudentMatching {
    // The names the app gives a sheet with no student picked: "Student #3", "طالب #3", "Student".
    private val placeholderRegex = Regex("""^(student|طالب)(\s*#\s*[0-9٠-٩۰-۹]+)?$""")
    private val whitespace = Regex("\\s+")

    fun isPlaceholderName(name: String): Boolean {
        val n = normalizeName(name)
        return n.isEmpty() || placeholderRegex.matches(n)
    }

    /**
     * Two roster IDs decide on their own (two different students can share a name).
     * Otherwise the names must match after trimming and ignoring case and extra spaces.
     * Placeholder names never match.
     */
    fun sameStudent(aId: String, aName: String, bId: String, bName: String): Boolean {
        val idA = aId.trim()
        val idB = bId.trim()
        if (idA.isNotEmpty() && idB.isNotEmpty()) return idA == idB
        if (isPlaceholderName(aName) || isPlaceholderName(bName)) return false
        return normalizeName(aName) == normalizeName(bName)
    }

    /** An existing result on the same exam for the same student, other than [ignoreResultId]. */
    fun findDuplicate(
        quizId: String,
        studentId: String,
        studentName: String,
        results: List<ScanResult>,
        ignoreResultId: String = ""
    ): ScanResult? = results.firstOrNull { r ->
        r.quizId == quizId &&
            (ignoreResultId.isEmpty() || r.id != ignoreResultId) &&
            sameStudent(studentId, studentName, r.studentId, r.studentName)
    }

    private fun normalizeName(name: String): String =
        name.trim().replace(whitespace, " ").lowercase(Locale.ROOT)
}

/** Exam versions made by [ExamVersionGenerator] share a code and differ only in a "-A", "-B"... suffix. */
object ExamVersions {
    private val versionCodeRegex = Regex("""^(.+)-([A-Z])$""")

    fun versionLetter(quiz: QuizTemplate): String? =
        versionCodeRegex.matchEntire(quiz.templateCode.trim())?.groupValues?.get(2)

    /** The other versions of [quiz] among [allQuizzes]; empty when it isn't a versioned exam. */
    fun siblings(quiz: QuizTemplate, allQuizzes: List<QuizTemplate>): List<QuizTemplate> {
        val base = versionCodeRegex.matchEntire(quiz.templateCode.trim())?.groupValues?.get(1)
            ?: return emptyList()
        return allQuizzes.filter { other ->
            other.id != quiz.id &&
                versionCodeRegex.matchEntire(other.templateCode.trim())?.groupValues?.get(1) == base
        }
    }
}
