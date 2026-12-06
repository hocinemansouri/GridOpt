package com.example.share

import com.example.data.model.QuizTemplate
import com.example.omr.ExamVersions

enum class ExamImportChoice { REPLACE, KEEP_BOTH }

/** Pure decisions for sharing: which versions travel together and how an import resolves ids. */
object ExamSharePlanner {
    /** [quiz] plus its sibling versions, ordered by version letter. */
    fun versionsFor(quiz: QuizTemplate, all: List<QuizTemplate>): List<QuizTemplate> =
        (listOf(quiz) + ExamVersions.siblings(quiz, all))
            .sortedBy { ExamVersions.versionLetter(it) ?: "" }

    /** The incoming exams whose id is already on the phone, in incoming order. */
    fun alreadyHere(incoming: List<QuizTemplate>, existing: List<QuizTemplate>): List<QuizTemplate> {
        val ids = existing.map { it.id }.toSet()
        return incoming.filter { it.id in ids }
    }

    fun resolve(
        incoming: List<QuizTemplate>,
        existingIds: Set<String>,
        choice: ExamImportChoice,
        newId: () -> String,
    ): List<QuizTemplate> = when (choice) {
        ExamImportChoice.REPLACE -> incoming
        ExamImportChoice.KEEP_BOTH ->
            incoming.map { if (it.id in existingIds) it.copy(id = newId()) else it }
    }

    /**
     * [incoming] with the exam-paper fields of [existing]. An exam code doesn't carry them, so
     * their absence means "unknown", and replacing from a code must not wipe the copy on the phone.
     */
    fun keepPaperLayout(incoming: QuizTemplate, existing: QuizTemplate): QuizTemplate = incoming.copy(
        questionContents = existing.questionContents,
        curriculum = existing.curriculum,
        labelPlacements = existing.labelPlacements,
        examPageCount = existing.examPageCount,
        examColumnCount = existing.examColumnCount,
        omrPlacement = existing.omrPlacement
    )
}
