package com.example

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.analytics.AnalyticsCalculator
import com.example.backup.GoogleDriveBackupClient
import com.example.backup.OptiGradeBackupCodec
import com.example.backup.OptiGradeBackupPreferencesSnapshot
import com.example.backup.OptiGradeBackupSnapshot
import com.example.data.local.JsonMapCodec
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.local.OptiGradeDao
import com.example.data.local.OptiGradeDatabase
import com.example.data.local.QuizEntity
import com.example.data.model.AppThemeMode
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamHistoryEntry
import com.example.data.model.ExamHistoryEventType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.data.model.ScoringMode
import com.example.data.model.defaultExamLabelPlacements
import com.example.i18n.ArStrings
import com.example.i18n.buildArabicStrings
import com.example.i18n.formatArabicNumerals
import android.graphics.Bitmap
import android.graphics.Color
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.ExamVersionGenerator
import com.example.omr.OmrGrader
import com.example.omr.OmrScannerEngine
import com.example.omr.OmrSheetGeometry
import com.example.omr.OmrStabilityTracker
import com.example.omr.Point2f
import com.example.omr.QuestionGradeStatus
import com.example.omr.RosterSpreadsheetCodec
import com.example.omr.ScanStatus
import com.example.omr.SheetCorners
import com.example.omr.SheetSpec
import com.example.omr.TemplateExporter
import com.example.omr.WordDocxExporter
import kotlin.random.Random
import com.example.server.MobileHostServer
import com.example.share.ExamImportChoice
import com.example.share.ExamQrPayload
import com.example.ui.BatchImageStore
import com.example.ui.BatchItemStatus
import com.example.ui.OptiGradeViewModel
import com.example.ui.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OmrEngineAndGraderTest {

    @Test
    fun `scanner accurately reads multi-answer tilted shaded sheet`() {
        val answerKey = (1..20).associate { q ->
            q.toString() to when {
                q % 5 == 0 -> listOf("A", "C")
                q % 4 == 0 -> listOf("B", "D")
                q % 3 == 0 -> listOf("C")
                else -> listOf("A")
            }
        }
        val quiz = QuizTemplate(
            id = "quiz_test_1",
            title = "Physics QCM",
            subject = "PHY-101",
            questionCount = 20L,
            choicesPerQuestion = 4L,
            columnsCount = 2L,
            scoringMode = ScoringMode.PARTIAL_CREDIT.name,
            pointsPerQuestion = 2.0,
            templateCode = "QG-9012",
            answerKey = answerKey
        )

        val studentMarks = (1..20).associateWith { q ->
            when (q) {
                2 -> listOf("B")
                5 -> listOf("A", "C")
                10 -> listOf("A")
                20 -> emptyList()
                else -> answerKey[q.toString()].orEmpty()
            }
        }

        val rendered = TemplateExporter.renderSimulatedFilledSheetBitmap(
            quiz = quiz,
            studentAnswers = studentMarks,
            tiltDegrees = 4.5f,
            addLightingGradient = true
        )

        val scanOutput = OmrScannerEngine.scanBitmap(rendered, SheetSpec.fromQuiz(quiz))
        assertEquals(ScanStatus.LOCKED_AND_GRADED, scanOutput.status)
        assertTrue("Confidence should be high, was ${scanOutput.confidence}", scanOutput.confidence >= 0.70f)

        for (q in 1..20) {
            assertEquals(
                "Question $q mismatch",
                studentMarks[q].orEmpty().sorted(),
                scanOutput.detectedAnswers[q].orEmpty().sorted()
            )
        }

        val eval = OmrGrader.grade(quiz, scanOutput.detectedAnswers)
        assertEquals(17, eval.correctCount)
        assertEquals(1, eval.partialCount)
        assertEquals(1, eval.wrongCount)
        assertEquals(1, eval.blankCount)
        assertEquals(35.0, eval.score, 0.01)
    }

    @Test
    fun `scanner reads an upside-down sheet with the same answers`() {
        val quiz = QuizTemplate(
            id = "quiz_upside_down",
            title = "Orientation",
            questionCount = 20L,
            choicesPerQuestion = 4L,
            columnsCount = 2L,
            templateCode = "QG-7001",
            answerKey = (1..20).associate { it.toString() to listOf("A") }
        )
        val letters = listOf("A", "B", "C", "D")
        val studentMarks = (1..20).associateWith { q -> listOf(letters[(q * 7 + q / 3) % 4]) }

        // A half turn plus a small tilt: the sheet lies upside down on the desk.
        val rendered = TemplateExporter.renderSimulatedFilledSheetBitmap(
            quiz = quiz,
            studentAnswers = studentMarks,
            tiltDegrees = 182.5f,
            addLightingGradient = true
        )
        val scanOutput = OmrScannerEngine.scanBitmap(rendered, SheetSpec.fromQuiz(quiz))
        assertEquals(ScanStatus.LOCKED_AND_GRADED, scanOutput.status)
        for (q in 1..20) {
            assertEquals("Question $q mismatch", studentMarks[q], scanOutput.detectedAnswers[q])
        }
        // The printed top-left marker is now at the bottom right of the photo.
        val corners = scanOutput.corners!!
        assertTrue(corners.topLeft.x > corners.bottomRight.x && corners.topLeft.y > corners.bottomRight.y)
    }

    @Test
    fun `mixed question types scan crop text snapshots and grade arabic text answers`() {
        val types = mapOf(
            "1" to QuestionType.SINGLE_CHOICE.name,
            "2" to QuestionType.YES_NO.name,
            "3" to QuestionType.MULTI_CHOICE.name,
            "4" to QuestionType.TEXT_ANSWER.name,
            "5" to QuestionType.YES_NO.name
        )
        val quiz = QuizTemplate(
            id = "quiz_mixed_1",
            title = "Mixed Exam",
            subject = "GEO-101",
            questionCount = 5L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            scoringMode = ScoringMode.PARTIAL_CREDIT.name,
            pointsPerQuestion = 2.0,
            templateCode = "QG-5511",
            questionTypes = types,
            answerKey = mapOf(
                "1" to listOf("C"),
                "2" to listOf("Y"),
                "3" to listOf("A", "D"),
                "4" to emptyList(),
                "5" to listOf("N")
            ),
            textAnswerKeys = mapOf("4" to "Cairo | القاهرة")
        )

        val studentMarks = mapOf(
            1 to listOf("C"),
            2 to listOf("Y"),
            3 to listOf("A", "D"),
            5 to listOf("N")
        )
        val rendered = TemplateExporter.renderSimulatedFilledSheetBitmap(
            quiz = quiz,
            studentAnswers = studentMarks,
            studentTextAnswers = mapOf(4 to "القاهره"),
            tiltDegrees = 2.0f,
            addLightingGradient = false
        )

        val spec = SheetSpec.fromQuiz(quiz)
        val scanOut = OmrScannerEngine.scanBitmap(rendered, spec)
        assertEquals(ScanStatus.LOCKED_AND_GRADED, scanOut.status)
        assertEquals(listOf("C"), scanOut.detectedAnswers[1])
        assertEquals(listOf("Y"), scanOut.detectedAnswers[2])
        assertEquals(listOf("A", "D"), scanOut.detectedAnswers[3])
        assertEquals(listOf("N"), scanOut.detectedAnswers[5])

        val crops = OmrScannerEngine.cropTextBoxSnapshots(rendered, scanOut, spec)
        assertTrue("Expected crop for text question 4", crops.containsKey(4))
        assertEquals(340, crops[4]!!.width)
        assertEquals(74, crops[4]!!.height)

        val annotated = TemplateExporter.renderAnnotatedSheetBitmap(rendered, scanOut, quiz, scanOut.detectedAnswers)
        assertEquals(rendered.width, annotated.width)
        assertEquals(rendered.height, annotated.height)

        val eval = OmrGrader.grade(
            quiz = quiz,
            detectedAnswers = scanOut.detectedAnswers,
            textAnswers = mapOf(4 to "القاهره")
        )
        assertEquals(5, eval.correctCount)
        assertEquals(10.0, eval.score, 0.01)
        assertEquals(QuestionGradeStatus.CORRECT, eval.breakdowns.first { it.questionNumber == 4 }.status)
    }

    @Test
    fun `analytics calculator computes mean median pass rate and item distractors`() {
        val quiz = QuizTemplate(
            id = "q_ana",
            title = "Chemistry",
            questionCount = 5L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            scoringMode = ScoringMode.ALL_OR_NOTHING.name,
            pointsPerQuestion = 1.0,
            answerKey = mapOf(
                "1" to listOf("A"),
                "2" to listOf("B", "D"),
                "3" to listOf("C"),
                "4" to listOf("D"),
                "5" to listOf("A")
            )
        )

        val r1 = OmrGrader.toScanResult(
            quiz, "Alice", "1",
            mapOf(1 to listOf("A"), 2 to listOf("B", "D"), 3 to listOf("C"), 4 to listOf("D"), 5 to listOf("A")),
            0.95
        )
        val r2 = OmrGrader.toScanResult(
            quiz, "Bob", "2",
            mapOf(1 to listOf("B"), 2 to listOf("B"), 3 to listOf("C"), 4 to listOf("A"), 5 to listOf("B")),
            0.90
        )

        val analytics = AnalyticsCalculator.compute(quiz, listOf(r1, r2))
        assertEquals(2, analytics.totalStudents)
        assertEquals(60.0, analytics.meanPercentage, 0.1)
        assertEquals(50.0, analytics.passRate, 0.1)
        assertEquals(100.0, analytics.highestPercentage, 0.1)
        assertEquals(20.0, analytics.lowestPercentage, 0.1)
        val q1 = analytics.questionStats.first { it.questionNumber == 1 }
        assertEquals("B", q1.topDistractor)
    }

    @Test
    fun `local room repository and mobile host server serve templates results sheet photos and pin auth`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo)

        try {
            val quiz = QuizTemplate(
                title = "Calculus Midterm",
                subject = "MATH-202",
                questionCount = 10L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                scoringMode = ScoringMode.PARTIAL_CREDIT.name,
                pointsPerQuestion = 2.0,
                templateCode = "QG-4400",
                questionTypes = mapOf("1" to QuestionType.MULTI_CHOICE.name, "2" to QuestionType.YES_NO.name),
                answerKey = mapOf("1" to listOf("A", "C"), "2" to listOf("Y"))
            )
            val quizId = repo.saveQuiz(quiz).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!
            assertEquals("Calculus Midterm", savedQuiz.title)

            val sheetBmp = TemplateExporter.renderSheetPngBitmap(savedQuiz, widthPx = 600)
            val savedPhotoPath = TemplateExporter.saveCapturedSheetBitmap(context, "res_photo_1", sheetBmp)

            val res1 = OmrGrader.toScanResult(
                quiz = savedQuiz,
                studentName = "Clara Lin",
                studentCode = "2026-08",
                answers = mapOf(1 to listOf("A", "C"), 2 to listOf("Y")),
                confidence = 0.96,
                sheetImagePath = savedPhotoPath,
                existingId = "res_photo_1"
            )
            val resId = repo.saveScanResult(res1).getOrThrow()
            assertEquals(1L, repo.getQuizById(quizId)!!.studentCount)
            assertEquals(1, repo.getResultsForQuizOnce(quizId).size)

            val port = server.start(port = 0, pinEnabled = true, pinCode = "4321").getOrThrow()
            val baseUrl = "http://127.0.0.1:$port"

            // Unauthenticated API call should return 401 when PIN is enabled
            val unauthConn = (URL("$baseUrl/api/quizzes").openConnection() as HttpURLConnection)
            assertEquals(401, unauthConn.responseCode)
            unauthConn.disconnect()

            // Authenticated portal HTML
            val htmlConn = (URL("$baseUrl/?pin=4321").openConnection() as HttpURLConnection)
            assertEquals(200, htmlConn.responseCode)
            val html = htmlConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("OptiGrade"))
            htmlConn.disconnect()

            // Authenticated captured sheet JPEG image
            val imgConn = (URL("$baseUrl/api/results/$resId/image?pin=4321").openConnection() as HttpURLConnection)
            assertEquals(200, imgConn.responseCode)
            assertEquals("image/jpeg", imgConn.contentType)
            val jpgBytes = imgConn.inputStream.readBytes()
            assertTrue("JPEG SOI header check", jpgBytes.size > 500 && jpgBytes[0] == 0xFF.toByte() && jpgBytes[1] == 0xD8.toByte())
            imgConn.disconnect()

            // Authenticated PNG template download
            val pngConn = (URL("$baseUrl/api/quizzes/$quizId/template.png?pin=4321").openConnection() as HttpURLConnection)
            assertEquals(200, pngConn.responseCode)
            assertEquals("image/png", pngConn.contentType)
            val pngBytes = pngConn.inputStream.readBytes()
            assertTrue("PNG signature check", pngBytes.size > 1000 && pngBytes[0] == 0x89.toByte() && pngBytes[1] == 'P'.code.toByte())
            pngConn.disconnect()

            // Authenticated PDF template download
            val pdfConn = (URL("$baseUrl/api/quizzes/$quizId/template.pdf?pin=4321").openConnection() as HttpURLConnection)
            assertEquals(200, pdfConn.responseCode)
            assertEquals("application/pdf", pdfConn.contentType)
            val pdfBytes = pdfConn.inputStream.readBytes()
            assertTrue("PDF header check", String(pdfBytes.take(5).toByteArray()) == "%PDF-")
            pdfConn.disconnect()

            // Authenticated CSV download
            val csvConn = (URL("$baseUrl/api/quizzes/$quizId/results.csv?pin=4321").openConnection() as HttpURLConnection)
            assertEquals(200, csvConn.responseCode)
            val csv = csvConn.inputStream.bufferedReader().readText()
            assertTrue(csv.contains("Clara Lin"))
            csvConn.disconnect()

            // Create quiz from computer browser via POST /api/quizzes
            val postConn = (URL("$baseUrl/api/quizzes").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-OptiGrade-Pin", "4321")
                doOutput = true
            }
            val payload = JSONObject().apply {
                put("title", "History Quiz")
                put("subject", "HIS-101")
                put("questionCount", 10)
                put("choicesPerQuestion", 4)
                put("scoringMode", "ALL_OR_NOTHING")
                put("answerKey", JSONObject().put("1", JSONArray(listOf("B", "D"))))
            }.toString()
            postConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            assertEquals(201, postConn.responseCode)
            postConn.disconnect()

            assertEquals(2, repo.getAllQuizzesOnce().size)

            // Verify result deletion updates studentCount and quiz cascade deletion
            repo.deleteScanResult(resId, quizId).getOrThrow()
            assertEquals(0L, repo.getQuizById(quizId)!!.studentCount)
            repo.deleteQuiz(quizId).getOrThrow()
            assertEquals(1, repo.getAllQuizzesOnce().size)
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun `multi choice 3 options and custom 6-option question types persist scan and grade accurately`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())

        try {
            val custom6 = CustomQuestionType(
                name = "Multi (6)",
                optionLabels = listOf("A", "B", "C", "D", "E", "F"),
                allowMultiple = true
            )
            val customId = repo.saveCustomQuestionType(custom6).getOrThrow()
            val savedCustom = repo.getAllCustomQuestionTypesOnce().first { it.id == customId }
            assertEquals(6, savedCustom.optionLabels.size)

            val quiz = QuizTemplate(
                title = "Flexible Options Exam",
                questionCount = 6L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                scoringMode = ScoringMode.PARTIAL_CREDIT.name,
                pointsPerQuestion = 2.0,
                templateCode = "QG-6340",
                questionTypes = mapOf(
                    "1" to QuestionType.MULTI_CHOICE_3.name,
                    "2" to QuestionType.MULTI_CHOICE_3.name,
                    "3" to QuestionType.MULTI_CHOICE.name,
                    "4" to "$CUSTOM_QUESTION_TYPE_PREFIX$customId",
                    "5" to "$CUSTOM_QUESTION_TYPE_PREFIX$customId",
                    "6" to QuestionType.YES_NO.name
                ),
                answerKey = mapOf(
                    "1" to listOf("A", "C"),
                    "2" to listOf("B"),
                    "3" to listOf("A", "D"),
                    "4" to listOf("B", "F"),
                    "5" to listOf("E"),
                    "6" to listOf("Y")
                ),
                customTypeDefs = mapOf(customId to savedCustom)
            )

            val quizId = repo.saveQuiz(quiz).getOrThrow()
            val loaded = repo.getQuizById(quizId)!!
            assertEquals(listOf("A", "B", "C"), loaded.validOptionsFor(1))
            assertEquals(listOf("A", "B", "C", "D"), loaded.validOptionsFor(3))
            assertEquals(listOf("A", "B", "C", "D", "E", "F"), loaded.validOptionsFor(4))
            assertEquals(6, loaded.maxBubbleColumns())

            val studentMarks = mapOf(
                1 to listOf("A", "C"),
                2 to listOf("B"),
                3 to listOf("A", "D"),
                4 to listOf("B", "F"),
                5 to listOf("E"),
                6 to listOf("Y")
            )
            val rendered = TemplateExporter.renderSimulatedFilledSheetBitmap(
                quiz = loaded,
                studentAnswers = studentMarks,
                tiltDegrees = 2.5f,
                addLightingGradient = false
            )
            val scanOut = OmrScannerEngine.scanBitmap(rendered, SheetSpec.fromQuiz(loaded))
            assertEquals(ScanStatus.LOCKED_AND_GRADED, scanOut.status)
            for (q in 1..6) {
                assertEquals(
                    "Q$q mismatch",
                    studentMarks[q].orEmpty().sorted(),
                    scanOut.detectedAnswers[q].orEmpty().sorted()
                )
            }

            val eval = OmrGrader.grade(loaded, scanOut.detectedAnswers)
            assertEquals(6, eval.correctCount)
            assertEquals(12.0, eval.score, 0.01)
            assertEquals("Multi (6)", eval.breakdowns.first { it.questionNumber == 4 }.customTypeName)

            val res = OmrGrader.toScanResult(loaded, "Tariq", "T-01", scanOut.detectedAnswers, scanOut.confidence.toDouble())
            val analytics = AnalyticsCalculator.compute(loaded, listOf(res))
            assertEquals("Multi (6)", analytics.questionStats.first { it.questionNumber == 4 }.customTypeName)
            assertEquals(6, analytics.questionStats.first { it.questionNumber == 4 }.optionCounts.size)
            assertEquals(3, analytics.questionStats.first { it.questionNumber == 1 }.optionCounts.size)

            repo.deleteCustomQuestionType(customId).getOrThrow()
            assertEquals(0, repo.getAllCustomQuestionTypesOnce().size)
            // Quiz remains self-contained because customTypeDefs is embedded on QuizTemplate
            val stillValid = repo.getQuizById(quizId)!!
            assertEquals(listOf("A", "B", "C", "D", "E", "F"), stillValid.validOptionsFor(4))
        } finally {
            db.close()
        }
    }

    @Test
    fun `written exam questions school header defaults generate multi-page A4 exam pdf and host endpoint`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo)

        try {
            val contents = (1..12).associate { q ->
                q.toString() to ExamQuestionContent(
                    prompt = if (q % 2 == 0) {
                        "ما هي عاصمة الدولة في السؤال رقم $q مع شرح موجز للاختيار الصحيح؟"
                    } else {
                        "Explain and select the correct answer(s) for Cell Biology item #$q in detail."
                    },
                    optionTexts = mapOf(
                        "A" to "First detailed option for Q$q",
                        "B" to "Second detailed option for Q$q",
                        "C" to "Third detailed option for Q$q",
                        "D" to "Fourth detailed option for Q$q"
                    )
                )
            }
            val types = (1..12).associate { q ->
                q.toString() to when {
                    q == 11 -> QuestionType.YES_NO.name
                    q == 12 -> QuestionType.TEXT_ANSWER.name
                    else -> QuestionType.MULTI_CHOICE.name
                }
            }
            val key = (1..12).associate { q ->
                q.toString() to when {
                    q == 11 -> listOf("Y")
                    q == 12 -> emptyList()
                    else -> listOf("A", "C")
                }
            }

            val quiz = QuizTemplate(
                title = "Final Cell Biology Exam",
                schoolName = "Al-Noor Science Academy",
                subject = "BIO-301",
                examTime = "90 min",
                questionCount = 12L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                scoringMode = ScoringMode.PARTIAL_CREDIT.name,
                pointsPerQuestion = 2.0,
                templateCode = "QG-8844",
                questionTypes = types,
                answerKey = key,
                textAnswerKeys = mapOf("12" to "Mitochondria"),
                questionContents = contents
            )

            val quizId = repo.saveQuiz(quiz).getOrThrow()
            val loaded = repo.getQuizById(quizId)!!
            assertEquals("Al-Noor Science Academy", loaded.schoolName)
            assertEquals("BIO-301", loaded.subject)
            assertEquals("90 min", loaded.examTime)
            assertEquals(12, loaded.writtenQuestionsCount())
            assertEquals("First detailed option for Q1", loaded.questionContents["1"]?.optionTexts?.get("A"))

            val pages = TemplateExporter.renderExamDocumentPages(
                quiz = loaded,
                includeOmrSheetPage = true,
                includeAnswerKeyPage = true,
                pageWidth = 700
            )
            assertTrue("Expected multi-page A4 exam booklet (>= 3 pages with inline Page-1 OMR), got ${pages.size}", pages.size >= 3)
            pages.forEach { bmp ->
                assertEquals(700, bmp.width)
                assertTrue(bmp.height > bmp.width)
            }

            val pdfBytes = TemplateExporter.renderExamDocumentPdfBytes(
                quiz = loaded,
                includeOmrSheetPage = true,
                includeAnswerKeyPage = true
            )
            assertTrue("PDF header check", String(pdfBytes.take(5).toByteArray()) == "%PDF-")

            val port = server.start(port = 0, pinEnabled = false).getOrThrow()
            val conn = (URL("http://127.0.0.1:$port/api/quizzes/$quizId/exam.pdf").openConnection() as HttpURLConnection)
            assertEquals(200, conn.responseCode)
            assertEquals("application/pdf", conn.contentType)
            val hostedPdf = conn.inputStream.readBytes()
            assertTrue("Hosted A4 exam PDF check", String(hostedPdf.take(5).toByteArray()) == "%PDF-")
            conn.disconnect()
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun `custom exam page count column count and label placements persist and render A4 pages`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())

        try {
            val contents = (1..10).associate { q ->
                q.toString() to ExamQuestionContent(
                    prompt = "Column layout question #$q testing multi-column A4 document pagination.",
                    optionTexts = mapOf(
                        "A" to "Option A for Q$q",
                        "B" to "Option B for Q$q",
                        "C" to "Option C for Q$q",
                        "D" to "Option D for Q$q"
                    )
                )
            }
            val customPlacements = mapOf(
                ExamLabelId.SCHOOL_NAME to ExamLabelZone.HEADER_TOP_CENTER,
                ExamLabelId.EXAM_TITLE to ExamLabelZone.HEADER_MID_CENTER,
                ExamLabelId.SUBJECT to ExamLabelZone.HEADER_TOP_LEFT,
                ExamLabelId.EXAM_TIME to ExamLabelZone.HEADER_TOP_RIGHT,
                ExamLabelId.TEMPLATE_CODE to ExamLabelZone.HIDDEN,
                ExamLabelId.STUDENT_NAME to ExamLabelZone.HEADER_BOT_RIGHT,
                ExamLabelId.STUDENT_ID to ExamLabelZone.HEADER_BOT_LEFT,
                ExamLabelId.SCORE_BOX to ExamLabelZone.FOOTER_LEFT,
                ExamLabelId.PAGE_NUMBER to ExamLabelZone.FOOTER_CENTER
            )
            val quiz = QuizTemplate(
                title = "Two-Column Template Exam",
                schoolName = "Horizon High",
                subject = "CS-204",
                examTime = "60 min",
                questionCount = 10L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                scoringMode = ScoringMode.ALL_OR_NOTHING.name,
                pointsPerQuestion = 1.0,
                templateCode = "QG-7721",
                questionTypes = (1..10).associate { it.toString() to QuestionType.SINGLE_CHOICE.name },
                answerKey = (1..10).associate { it.toString() to listOf("A") },
                questionContents = contents,
                examPageCount = 2,
                examColumnCount = 2,
                labelPlacements = customPlacements
            )

            val quizId = repo.saveQuiz(quiz).getOrThrow()
            val loaded = repo.getQuizById(quizId)!!
            assertEquals(2, loaded.examPageCount)
            assertEquals(2, loaded.examColumnCount)
            assertEquals(ExamLabelZone.HEADER_TOP_CENTER, loaded.labelPlacements[ExamLabelId.SCHOOL_NAME])
            assertEquals(ExamLabelZone.FOOTER_LEFT, loaded.labelPlacements[ExamLabelId.SCORE_BOX])
            assertEquals(ExamLabelZone.HIDDEN, loaded.labelPlacements[ExamLabelId.TEMPLATE_CODE])

            val questionOnlyPages = TemplateExporter.renderExamDocumentPages(
                quiz = loaded,
                includeOmrSheetPage = false,
                includeAnswerKeyPage = false,
                pageWidth = 700
            )
            assertEquals(2, questionOnlyPages.size)
            questionOnlyPages.forEach { bmp ->
                assertEquals(700, bmp.width)
                assertTrue(bmp.height > bmp.width)
            }

            val fullPdfBytes = TemplateExporter.renderExamDocumentPdfBytes(
                quiz = loaded,
                includeOmrSheetPage = true,
                includeAnswerKeyPage = true
            )
            assertTrue("PDF header check", String(fullPdfBytes.take(5).toByteArray()) == "%PDF-")
        } finally {
            db.close()
        }
    }

    @Test
    fun `compact 8 to 9 cm omr strip scales height dynamically embeds inline on page 1 and persists`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo)

        try {
            // Dynamic strip dimensions scale with question count while locking width in 8-9 cm
            val smallDims = OmrSheetGeometry.computeStripDimensionsCm(
                questionCount = 5,
                columnsCount = 1,
                omrWidthCm = 8.5f
            )
            val largeDims = OmrSheetGeometry.computeStripDimensionsCm(
                questionCount = 30,
                columnsCount = 2,
                omrWidthCm = 8.5f
            )
            assertEquals(8.5f, smallDims.totalWidthCm, 0.01f)
            assertTrue("5-Q strip height (${smallDims.totalHeightCm}cm) should be compact (< 7.5cm)", smallDims.totalHeightCm < 7.5f)
            assertTrue(
                "30-Q 2-col strip (${largeDims.totalHeightCm}cm) should be taller than 5-Q strip (${smallDims.totalHeightCm}cm)",
                largeDims.totalHeightCm > smallDims.totalHeightCm
            )

            // Quiz with 5 short questions + inline 8.5 cm OMR fits on 1 single A4 page (NOT a separate OMR page)
            val contents = (1..5).associate { q ->
                q.toString() to ExamQuestionContent(
                    prompt = "Short question #$q?",
                    optionTexts = mapOf("A" to "Opt A", "B" to "Opt B", "C" to "Opt C", "D" to "Opt D")
                )
            }
            val quiz = QuizTemplate(
                title = "Compact Inline OMR Quiz",
                schoolName = "Unity School",
                subject = "MATH-101",
                examTime = "30 min",
                questionCount = 5L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                scoringMode = ScoringMode.ALL_OR_NOTHING.name,
                pointsPerQuestion = 2.0,
                templateCode = "QG-8501",
                questionTypes = (1..5).associate { it.toString() to QuestionType.SINGLE_CHOICE.name },
                answerKey = (1..5).associate { it.toString() to listOf("B") },
                questionContents = contents,
                omrWidthCm = 9.0f,
                omrPlacement = OmrBoxPlacement.BOTTOM_LEFT.name
            )

            val quizId = repo.saveQuiz(quiz).getOrThrow()
            val loaded = repo.getQuizById(quizId)!!
            assertEquals(9.0f, loaded.omrWidthCm, 0.01f)
            assertEquals(OmrBoxPlacement.BOTTOM_LEFT, loaded.omrPlacementEnum())

            // Inline OMR on Page 1 must NOT create an extra standalone OMR page
            val examPagesWithInlineOmr = TemplateExporter.renderExamDocumentPages(
                quiz = loaded,
                includeOmrSheetPage = true,
                includeAnswerKeyPage = false,
                pageWidth = 700
            )
            assertEquals(1, examPagesWithInlineOmr.size)

            // Standalone PNG keeps compact strip aspect ratio
            val stripPng = TemplateExporter.renderSheetPngBitmap(loaded, widthPx = 1004)
            assertEquals(1004, stripPng.width)
            assertTrue("Compact 5-Q PNG height (${stripPng.height}) should be <= width (${stripPng.width})", stripPng.height <= stripPng.width)

            // Standalone 2-up tiled OMR cut-out PDF
            val tiledPdf = TemplateExporter.renderSheetPdfBytes(loaded)
            assertTrue("Tiled OMR PDF header check", String(tiledPdf.take(5).toByteArray()) == "%PDF-")

            // Simulated 9.0 cm compact strip scans and grades cleanly
            val marks = (1..5).associateWith { listOf("B") }
            val simulated = TemplateExporter.renderSimulatedFilledSheetBitmap(
                quiz = loaded,
                studentAnswers = marks,
                tiltDegrees = 3.0f,
                addLightingGradient = true
            )
            val scanOut = OmrScannerEngine.scanBitmap(simulated, SheetSpec.fromQuiz(loaded))
            assertEquals(ScanStatus.LOCKED_AND_GRADED, scanOut.status)
            for (q in 1..5) {
                assertEquals(listOf("B"), scanOut.detectedAnswers[q])
            }

            // Host endpoint exposes omrWidthCm and omrPlacement
            val port = server.start(port = 0, pinEnabled = false).getOrThrow()
            val conn = (URL("http://127.0.0.1:$port/api/quizzes").openConnection() as HttpURLConnection)
            assertEquals(200, conn.responseCode)
            val json = JSONArray(conn.inputStream.bufferedReader().readText())
            assertEquals(1, json.length())
            val qJson = json.getJSONObject(0)
            assertEquals(9.0, qJson.getDouble("omrWidthCm"), 0.01)
            assertEquals("BOTTOM_LEFT", qJson.getString("omrPlacement"))
            conn.disconnect()
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun `excel xlsx and csv templates export for ai agent and import back to update exam`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo)

        try {
            val baseQuiz = QuizTemplate(
                title = "AI Science Exam",
                schoolName = "Al-Noor Academy",
                subject = "SCI-101",
                examTime = "45 min",
                questionCount = 4L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                scoringMode = ScoringMode.PARTIAL_CREDIT.name,
                pointsPerQuestion = 2.0,
                templateCode = "QG-9910",
                questionTypes = mapOf(
                    "1" to QuestionType.SINGLE_CHOICE.name,
                    "2" to QuestionType.MULTI_CHOICE.name,
                    "3" to QuestionType.YES_NO.name,
                    "4" to QuestionType.TEXT_ANSWER.name
                ),
                answerKey = mapOf(
                    "1" to listOf("B"),
                    "2" to listOf("A", "C"),
                    "3" to listOf("Y"),
                    "4" to emptyList()
                ),
                textAnswerKeys = mapOf("4" to "H2O"),
                questionContents = mapOf(
                    "1" to ExamQuestionContent(
                        prompt = "Which organelle produces ATP?",
                        optionTexts = mapOf("A" to "Nucleus", "B" to "Mitochondria", "C" to "Golgi", "D" to "Ribosome")
                    )
                )
            )
            val quizId = repo.saveQuiz(baseQuiz).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!

            // 1. Export .xlsx template & verify ZIP magic + AI prompt copy text
            val xlsxTemplateBytes = ExamSpreadsheetCodec.renderTemplateXlsxBytes(savedQuiz)
            assertTrue("XLSX ZIP magic check", xlsxTemplateBytes.size > 400 && xlsxTemplateBytes[0] == 'P'.code.toByte() && xlsxTemplateBytes[1] == 'K'.code.toByte())
            val promptTxt = ExamSpreadsheetCodec.buildAiPromptTemplate(savedQuiz, isArabic = false)
            assertTrue(promptTxt.contains("Which organelle produces ATP?"))
            assertTrue(promptTxt.contains("Correct Answer"))

            // 2. Round-trip exported .xlsx back through parser
            val roundTrip = ExamSpreadsheetCodec.parseSpreadsheetBytes(xlsxTemplateBytes, savedQuiz).getOrThrow()
            assertEquals(4, roundTrip.importedCount)
            assertEquals(listOf("B"), roundTrip.updatedQuiz.answerKey["1"])
            assertEquals(listOf("A", "C"), roundTrip.updatedQuiz.answerKey["2"])
            assertEquals(listOf("Y"), roundTrip.updatedQuiz.answerKey["3"])
            assertEquals("H2O", roundTrip.updatedQuiz.textAnswerKeys["4"])
            assertEquals("Mitochondria", roundTrip.updatedQuiz.questionContents["1"]?.optionTexts?.get("B"))

            // 3. Import AI-generated CSV (with Arabic prompt, 5 options, multi-answer, Yes/No, Text, option-text fallback)
            val aiFilledCsv = """
                Q#,Type,Question,Option A,Option B,Option C,Option D,Option E,Option F,Correct Answer
                1,SINGLE_CHOICE,"What is the powerhouse, of the cell?",Nucleus,Mitochondria,Golgi,Vacuole,,,"Mitochondria"
                2,MULTI_CHOICE_3,"ما هي الأعداد الأولية؟",2,4,5,,,,أ|ج
                3,YES_NO,"الماء يغلي عند ١٠٠ درجة مئوية.",,,,,,,لا
                4,TEXT_ANSWER,"Write the chemical formula for water.",,,,,,,H2O
                5,SINGLE_CHOICE,"Select the noble gas:",Oxygen,Nitrogen,Carbon,Neon,Hydrogen,,D
            """.trimIndent().toByteArray(Charsets.UTF_8)

            val parsedCsv = ExamSpreadsheetCodec.parseSpreadsheetBytes(aiFilledCsv, savedQuiz).getOrThrow()
            assertEquals(5, parsedCsv.importedCount)
            assertEquals(5, parsedCsv.writtenPromptCount)
            assertEquals(5L, parsedCsv.updatedQuiz.questionCount)
            assertEquals(5L, parsedCsv.updatedQuiz.choicesPerQuestion)
            assertEquals(listOf("B"), parsedCsv.updatedQuiz.answerKey["1"])
            assertEquals(QuestionType.MULTI_CHOICE_3.name, parsedCsv.updatedQuiz.questionTypes["2"])
            assertEquals(listOf("A", "C"), parsedCsv.updatedQuiz.answerKey["2"])
            assertEquals(QuestionType.YES_NO.name, parsedCsv.updatedQuiz.questionTypes["3"])
            assertEquals(listOf("N"), parsedCsv.updatedQuiz.answerKey["3"])
            assertEquals(QuestionType.TEXT_ANSWER.name, parsedCsv.updatedQuiz.questionTypes["4"])
            assertEquals("H2O", parsedCsv.updatedQuiz.textAnswerKeys["4"])
            assertEquals("Hydrogen", parsedCsv.updatedQuiz.questionContents["5"]?.optionTexts?.get("E"))
            assertEquals(listOf("D"), parsedCsv.updatedQuiz.answerKey["5"])

            // 4. Test LAN HostServer .xlsx download and POST spreadsheet import to update the exam
            val aiFilledQuiz = parsedCsv.updatedQuiz
            val aiFilledXlsx = ExamSpreadsheetCodec.renderTemplateXlsxBytes(aiFilledQuiz)
            val port = server.start(port = 0, pinEnabled = false).getOrThrow()

            val getXlsxConn = (URL("http://127.0.0.1:$port/api/quizzes/$quizId/template.xlsx").openConnection() as HttpURLConnection)
            assertEquals(200, getXlsxConn.responseCode)
            val downloadedXlsx = getXlsxConn.inputStream.readBytes()
            assertTrue(downloadedXlsx.size > 400 && downloadedXlsx[0] == 'P'.code.toByte())
            getXlsxConn.disconnect()

            val postImportConn = (URL("http://127.0.0.1:$port/api/quizzes/$quizId/import-spreadsheet").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                doOutput = true
            }
            postImportConn.outputStream.use { it.write(aiFilledXlsx) }
            assertEquals(200, postImportConn.responseCode)
            val respObj = JSONObject(postImportConn.inputStream.bufferedReader().readText())
            assertEquals(5, respObj.getInt("importedCount"))
            postImportConn.disconnect()

            val updatedInDb = repo.getQuizById(quizId)!!
            assertEquals(5L, updatedInDb.questionCount)
            assertEquals("What is the powerhouse, of the cell?", updatedInDb.questionContents["1"]?.prompt)
            assertEquals("Neon", updatedInDb.questionContents["5"]?.optionTexts?.get("D"))
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun arabicUiUsesLatinAppNameAndCustomizableWesternOrEasternNumerals() {
        // Default Arabic strings keep Latin app name and Western digits (0-9)
        assertEquals("OptiGrade", ArStrings.appTitle)
        assertTrue(ArStrings.hostSubtitle.contains("OptiGrade"))
        assertEquals(ArabicNumeralStyle.WESTERN, ArStrings.numeralStyle)
        assertEquals("محلي 100%", ArStrings.localBadge)
        assertEquals("متعدد (3)", ArStrings.typeMultiChoice3)

        val western = buildArabicStrings(ArabicNumeralStyle.WESTERN)
        assertEquals("صفحة 1 من 4", western.formatText(western.pageOfFormat, 1, 4))
        assertEquals("سؤال 3 من 12", western.formatText(western.questionOfFormat, 3, 12))
        assertEquals("8.5 × 11.2 سم", western.formatText(western.omrStripSizePreviewFormat, 8.5f, 11.2f))
        assertEquals("تم استيراد 5 سؤال (4 بنص سؤال)", western.formatText(western.importedSummaryFormat, 5, 4))

        // Customizing to Eastern converts display digits while keeping Latin codes like A4 and %.1f intact
        val eastern = buildArabicStrings(ArabicNumeralStyle.EASTERN)
        assertEquals("OptiGrade", eastern.appTitle)
        assertEquals("محلي ١٠٠%", eastern.localBadge)
        assertEquals("متعدد (٣)", eastern.typeMultiChoice3)
        assertTrue(eastern.examDocHelperText.contains("A4"))
        assertTrue(eastern.examDocHelperText.contains("٨-٩"))
        assertEquals("صفحة ١ من ٤", eastern.formatText(eastern.pageOfFormat, 1, 4))
        assertEquals("سؤال ٣ من ١٢", eastern.formatText(eastern.questionOfFormat, 3, 12))
        assertEquals("٨.٥ × ١١.٢ سم", eastern.formatText(eastern.omrStripSizePreviewFormat, 8.5f, 11.2f))
        assertEquals("تم استيراد ٥ سؤال (٤ بنص سؤال)", eastern.formatText(eastern.importedSummaryFormat, 5, 4))
        assertEquals("A4 • صفحة ٢", formatArabicNumerals("A4 • صفحة 2", ArabicNumeralStyle.EASTERN))
    }

    @Test
    fun mobileHostServerSupportsFullWebExamBuildingAndSettings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        try {
            val port = server.start(port = 0, pinEnabled = true, pinCode = "2026").getOrThrow()
            val baseUrl = "http://127.0.0.1:$port"

            // 1. Portal HTML exposes full computer exam studio
            val htmlConn = (URL("$baseUrl/?pin=2026").openConnection() as HttpURLConnection)
            assertEquals(200, htmlConn.responseCode)
            val html = htmlConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("Computer Exam Studio"))
            assertTrue(html.contains("Exam & Questions Builder"))
            assertTrue(html.contains("Paper scanning stays on mobile"))
            htmlConn.disconnect()

            // 2. Update & read Settings defaults via /api/settings
            val setConn = (URL("$baseUrl/api/settings").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-OptiGrade-Pin", "2026")
                doOutput = true
            }
            setConn.outputStream.use {
                it.write(
                    JSONObject()
                        .put("schoolName", "Horizon High")
                        .put("defaultSubject", "Physics")
                        .put("examTime", "75 min")
                        .put("defaultScoringMode", "ALL_OR_NOTHING")
                        .put("defaultPointsPerQuestion", 2.5)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                )
            }
            assertEquals(200, setConn.responseCode)
            setConn.disconnect()

            val getSetConn = (URL("$baseUrl/api/settings?pin=2026").openConnection() as HttpURLConnection)
            assertEquals(200, getSetConn.responseCode)
            val setObj = JSONObject(getSetConn.inputStream.bufferedReader().readText())
            assertEquals("Horizon High", setObj.getString("schoolName"))
            assertEquals("Physics", setObj.getString("defaultSubject"))
            assertEquals("75 min", setObj.getString("examTime"))
            assertEquals("ALL_OR_NOTHING", setObj.getString("defaultScoringMode"))
            assertEquals(2.5, setObj.getDouble("defaultPointsPerQuestion"), 0.01)
            getSetConn.disconnect()

            // 3. Create & list Custom Question Type via /api/custom-types
            val typeConn = (URL("$baseUrl/api/custom-types").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-OptiGrade-Pin", "2026")
                doOutput = true
            }
            typeConn.outputStream.use {
                it.write(
                    JSONObject()
                        .put("name", "Likert 6")
                        .put("optionLabels", JSONArray(listOf("A", "B", "C", "D", "E", "F")))
                        .put("allowMultiple", true)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                )
            }
            assertEquals(201, typeConn.responseCode)
            val createdTypeObj = JSONObject(typeConn.inputStream.bufferedReader().readText())
            val customTypeId = createdTypeObj.getString("id")
            val customTypeKey = "$CUSTOM_QUESTION_TYPE_PREFIX$customTypeId"
            typeConn.disconnect()

            val listTypesConn = (URL("$baseUrl/api/custom-types?pin=2026").openConnection() as HttpURLConnection)
            assertEquals(200, listTypesConn.responseCode)
            val typesArr = JSONArray(listTypesConn.inputStream.bufferedReader().readText())
            assertEquals(1, typesArr.length())
            assertEquals("Likert 6", typesArr.getJSONObject(0).getString("name"))
            listTypesConn.disconnect()

            // 4. Create quiz inheriting saved settings defaults
            val createQuizConn = (URL("$baseUrl/api/quizzes").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-OptiGrade-Pin", "2026")
                doOutput = true
            }
            createQuizConn.outputStream.use {
                it.write(
                    JSONObject()
                        .put("title", "Mechanics Exam")
                        .put("questionCount", 4)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                )
            }
            assertEquals(201, createQuizConn.responseCode)
            val createdQuizObj = JSONObject(createQuizConn.inputStream.bufferedReader().readText())
            val quizId = createdQuizObj.getString("id")
            assertEquals("Horizon High", createdQuizObj.getString("schoolName"))
            assertEquals("Physics", createdQuizObj.getString("subject"))
            assertEquals("75 min", createdQuizObj.getString("examTime"))
            createQuizConn.disconnect()

            // 5. Full PUT update from PC Studio: questions, option texts, types, keys, A4 layout & label placement
            val putConn = (URL("$baseUrl/api/quizzes/$quizId").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-OptiGrade-Pin", "2026")
                doOutput = true
            }
            val putPayload = JSONObject().apply {
                put("title", "Mechanics Midterm v2")
                put("schoolName", "Horizon High")
                put("subject", "Applied Physics")
                put("examTime", "90 min")
                put("questionCount", 4)
                put("choicesPerQuestion", 4)
                put("columnsCount", 2)
                put("scoringMode", "PARTIAL_CREDIT")
                put("pointsPerQuestion", 3.0)
                put("examPageCount", 2)
                put("examColumnCount", 2)
                put("omrWidthCm", 8.8)
                put("omrPlacement", OmrBoxPlacement.BOTTOM_LEFT.name)
                put(
                    "labelPlacements",
                    JSONObject()
                        .put(ExamLabelId.SCHOOL_NAME.name, ExamLabelZone.HEADER_TOP_RIGHT.name)
                        .put(ExamLabelId.SUBJECT.name, ExamLabelZone.HEADER_TOP_LEFT.name)
                        .put(ExamLabelId.EXAM_TIME.name, ExamLabelZone.FOOTER_CENTER.name)
                )
                put(
                    "questionTypes",
                    JSONObject()
                        .put("1", QuestionType.MULTI_CHOICE_3.name)
                        .put("2", QuestionType.YES_NO.name)
                        .put("3", QuestionType.TEXT_ANSWER.name)
                        .put("4", customTypeKey)
                )
                put(
                    "answerKey",
                    JSONObject()
                        .put("1", JSONArray(listOf("A", "C")))
                        .put("2", JSONArray(listOf("N")))
                        .put("4", JSONArray(listOf("E", "F")))
                )
                put("textAnswerKeys", JSONObject().put("3", "9.81 m/s^2"))
                put(
                    "questionContents",
                    JSONObject()
                        .put(
                            "1",
                            JSONObject()
                                .put("prompt", "Which units measure force?")
                                .put("optionTexts", JSONObject().put("A", "Newton").put("B", "Watt").put("C", "kg*m/s^2"))
                        )
                        .put("3", JSONObject().put("prompt", "State gravitational acceleration on Earth."))
                )
            }.toString()
            putConn.outputStream.use { it.write(putPayload.toByteArray(Charsets.UTF_8)) }
            assertEquals(200, putConn.responseCode)
            putConn.disconnect()

            val updatedQuiz = repo.getQuizById(quizId)!!
            assertEquals("Mechanics Midterm v2", updatedQuiz.title)
            assertEquals("Applied Physics", updatedQuiz.subject)
            assertEquals(2, updatedQuiz.examPageCount)
            assertEquals(2, updatedQuiz.examColumnCount)
            assertEquals(8.8f, updatedQuiz.omrWidthCm, 0.01f)
            assertEquals(OmrBoxPlacement.BOTTOM_LEFT.name, updatedQuiz.omrPlacement)
            assertEquals(ExamLabelZone.HEADER_TOP_RIGHT, updatedQuiz.labelPlacements[ExamLabelId.SCHOOL_NAME])
            assertEquals(QuestionType.MULTI_CHOICE_3.name, updatedQuiz.questionTypes["1"])
            assertEquals(QuestionType.TEXT_ANSWER.name, updatedQuiz.questionTypes["3"])
            assertEquals(customTypeKey, updatedQuiz.questionTypes["4"])
            assertEquals("9.81 m/s^2", updatedQuiz.textAnswerKeys["3"])
            assertEquals("Which units measure force?", updatedQuiz.questionContents["1"]?.prompt)
            assertEquals("Newton", updatedQuiz.questionContents["1"]?.optionTexts?.get("A"))
            assertTrue(updatedQuiz.customTypeDefs.containsKey(customTypeId))

            // 6. AI prompt & A4 exam PDF export with query toggles
            val aiPromptConn = (URL("$baseUrl/api/quizzes/$quizId/ai-prompt?pin=2026&lang=ar").openConnection() as HttpURLConnection)
            assertEquals(200, aiPromptConn.responseCode)
            val promptObj = JSONObject(aiPromptConn.inputStream.bufferedReader().readText())
            assertTrue(promptObj.getString("prompt").contains("Question"))
            aiPromptConn.disconnect()

            val examPdfConn = (URL("$baseUrl/api/quizzes/$quizId/exam.pdf?pin=2026&includeOmr=0&includeKey=1").openConnection() as HttpURLConnection)
            assertEquals(200, examPdfConn.responseCode)
            assertEquals("application/pdf", examPdfConn.contentType)
            val pdfBytes = examPdfConn.inputStream.readBytes()
            assertTrue(pdfBytes.size > 1000 && String(pdfBytes.take(5).toByteArray()) == "%PDF-")
            examPdfConn.disconnect()

            // 7. Delete custom type & delete quiz
            val delTypeConn = (URL("$baseUrl/api/custom-types/$customTypeId?pin=2026").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
            }
            assertEquals(200, delTypeConn.responseCode)
            delTypeConn.disconnect()
            assertEquals(0, repo.getAllCustomQuestionTypesOnce().size)

            val delQuizConn = (URL("$baseUrl/api/quizzes/$quizId?pin=2026").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
            }
            assertEquals(200, delQuizConn.responseCode)
            delQuizConn.disconnect()
            assertEquals(0, repo.getAllQuizzesOnce().size)
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun arabicHourExamTimePresetsAndCleanPdfRendering() = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        assertEquals(listOf("ساعة واحدة", "ساعة ونصف", "ساعتين", "3 ساعات"), ArStrings.examTimeDefaultPresets)
        assertEquals("ساعة واحدة", ArStrings.localizedExamTime("60 min"))
        assertEquals("ساعة ونصف", ArStrings.localizedExamTime("ساعة ونصف"))

        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            vm.setLanguage(true)
            assertEquals("ساعة واحدة", vm.defaultExamTime.value)
            assertEquals(listOf("ساعة واحدة", "ساعة ونصف", "ساعتين", "3 ساعات"), vm.examTimePresets.value)

            vm.addExamTimePreset("ساعتان وربع")
            assertTrue(vm.examTimePresets.value.contains("ساعتان وربع"))
            assertEquals("ساعتان وربع", vm.defaultExamTime.value)

            vm.removeExamTimePreset("3 ساعات")
            assertTrue(!vm.examTimePresets.value.contains("3 ساعات"))

            val quiz = QuizTemplate(
                title = "اختبار الفيزياء",
                schoolName = "ثانوية النور",
                subject = "الفيزياء",
                examTime = "ساعة ونصف",
                questionCount = 3L,
                choicesPerQuestion = 3L,
                columnsCount = 1L,
                scoringMode = ScoringMode.PARTIAL_CREDIT.name,
                pointsPerQuestion = 1.0,
                templateCode = "QG-9011",
                questionTypes = mapOf(
                    "1" to QuestionType.MULTI_CHOICE_3.name,
                    "2" to QuestionType.YES_NO.name,
                    "3" to QuestionType.TEXT_ANSWER.name
                ),
                answerKey = mapOf("1" to listOf("A", "C"), "2" to listOf("Y")),
                textAnswerKeys = mapOf("3" to "النيوتن"),
                questionContents = mapOf(
                    "1" to ExamQuestionContent(
                        prompt = "ما هي وحدات قياس القوة؟",
                        optionTexts = mapOf("A" to "نيوتن", "B" to "واط", "C" to "كجم.م/ث2")
                    ),
                    "2" to ExamQuestionContent(prompt = "هل الضوء موجة كهرومغناطيسية؟"),
                    "3" to ExamQuestionContent(prompt = "اكتب قانون نيوتن الثاني.")
                )
            )
            val pdfBytes = TemplateExporter.renderExamDocumentPdfBytes(
                quiz = quiz,
                includeOmrSheetPage = true,
                includeAnswerKeyPage = false
            )
            assertTrue(pdfBytes.size > 1000 && String(pdfBytes.take(5).toByteArray()) == "%PDF-")

            val port = server.start(port = 0, pinEnabled = false).getOrThrow()
            val settingsConn = (URL("http://127.0.0.1:$port/api/settings").openConnection() as HttpURLConnection)
            assertEquals(200, settingsConn.responseCode)
            val settingsJson = JSONObject(settingsConn.inputStream.bufferedReader().readText())
            assertEquals("ساعتان وربع", settingsJson.getString("examTime"))
            assertTrue(settingsJson.getJSONArray("examTimePresets").toString().contains("ساعتان وربع"))
            settingsConn.disconnect()
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun twoColumnExamWithBottomLeftOmrFlowsContinuouslyWithoutHorizontalGap() {
        val contents = (1..10).associate { q ->
            q.toString() to ExamQuestionContent(
                prompt = "سؤال تجريبي رقم $q في مادة المعلوماتية حول مكونات الحاسوب الأساسية؟",
                optionTexts = mapOf(
                    "A" to "الخيار الأول للسؤال $q",
                    "B" to "الخيار الثاني للسؤال $q",
                    "C" to "الخيار الثالث للسؤال $q"
                )
            )
        }
        val quiz = QuizTemplate(
            title = "الفرض الأول",
            schoolName = "ثانوية الشهداء",
            subject = "معلوماتية",
            examTime = "60 min",
            questionCount = 10L,
            choicesPerQuestion = 3L,
            columnsCount = 1L,
            scoringMode = ScoringMode.PARTIAL_CREDIT.name,
            pointsPerQuestion = 1.0,
            templateCode = "QG-5537",
            questionTypes = (1..10).associate { it.toString() to QuestionType.MULTI_CHOICE_3.name },
            answerKey = (1..10).associate { it.toString() to listOf("A") },
            questionContents = contents,
            examPageCount = 1,
            examColumnCount = 2,
            omrWidthCm = 8.5f,
            omrPlacement = OmrBoxPlacement.BOTTOM_LEFT.name
        )

        val pages = TemplateExporter.renderExamDocumentPages(
            quiz = quiz,
            includeOmrSheetPage = true,
            includeAnswerKeyPage = false,
            pageWidth = 700
        )
        assertEquals(1, pages.size)
        val bmp = pages.first()

        // Inspect right column (x in 380..650): ink rows should appear consecutively from top without
        // leaving a >12% page-height blank void followed by disconnected bottom questions.
        val bodyStartY = (bmp.height * 0.14f).toInt()
        val bodyEndY = (bmp.height * 0.90f).toInt()
        val rowHasInk = (bodyStartY until bodyEndY).map { y ->
            var dark = 0
            for (x in 380 until 650 step 3) {
                val c = bmp.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r < 220 || g < 220 || b < 220) dark++
            }
            dark > 0
        }
        val firstInkIdx = rowHasInk.indexOfFirst { it }
        val lastInkIdx = rowHasInk.indexOfLast { it }
        assertTrue("Expected questions rendered in right column", firstInkIdx >= 0 && lastInkIdx > firstInkIdx)

        var maxBlankRun = 0
        var curBlankRun = 0
        for (i in firstInkIdx..lastInkIdx) {
            if (!rowHasInk[i]) {
                curBlankRun++
                if (curBlankRun > maxBlankRun) maxBlankRun = curBlankRun
            } else {
                curBlankRun = 0
            }
        }
        val maxAllowedBlankRows = (bmp.height * 0.08f).toInt()
        assertTrue(
            "Right column should flow continuously without a huge void (maxBlankRun=$maxBlankRun, limit=$maxAllowedBlankRows)",
            maxBlankRun <= maxAllowedBlankRows
        )
    }

    @Test
    fun `black and noisy low contrast frames return no sheet found`() {
        val quiz = QuizTemplate(
            id = "quiz_black_check",
            title = "Black Screen Rejection",
            questionCount = 10L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            answerKey = (1..10).associate { it.toString() to listOf("A") }
        )
        val spec = SheetSpec.fromQuiz(quiz)

        // 1. Pure black bitmap
        val blackBmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val blackOut = OmrScannerEngine.scanBitmap(blackBmp, spec)
        assertEquals(ScanStatus.NO_SHEET_FOUND, blackOut.status)
        assertEquals(null, blackOut.corners)

        // 2. Dark dim noisy camera sensor frame (Y in 4..18)
        val w = 640
        val h = 480
        val noisyDarkY = ByteArray(w * h) { idx ->
            val v = 6 + ((idx * 37 + (idx / w) * 19) % 12)
            v.toByte()
        }
        val noisyDarkOut = OmrScannerEngine.scanYPlane(noisyDarkY, w, h, w, 0, spec)
        assertEquals(ScanStatus.NO_SHEET_FOUND, noisyDarkOut.status)
        assertEquals(null, noisyDarkOut.corners)

        // 3. Uniform mid-gray frame (no markers / no paper contrast)
        val grayBmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(120, 120, 120))
        }
        val grayOut = OmrScannerEngine.scanBitmap(grayBmp, spec)
        assertEquals(ScanStatus.NO_SHEET_FOUND, grayOut.status)
        assertEquals(null, grayOut.corners)
    }

    @Test
    fun `extract aligned four corner zone bitmap crops tilted sheet and grades accurately`() {
        val answerKey = (1..10).associate { q ->
            q.toString() to when (q % 4) {
                0 -> listOf("D")
                1 -> listOf("A")
                2 -> listOf("B", "C")
                else -> listOf("C")
            }
        }
        val quiz = QuizTemplate(
            id = "quiz_zone_crop",
            title = "Zone Crop Test",
            questionCount = 10L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            scoringMode = ScoringMode.PARTIAL_CREDIT.name,
            pointsPerQuestion = 1.0,
            questionTypes = (1..10).associate { q ->
                q.toString() to if (q % 4 == 2) QuestionType.MULTI_CHOICE.name else QuestionType.SINGLE_CHOICE.name
            },
            answerKey = answerKey
        )
        val studentMarks = (1..10).associateWith { q ->
            when (q) {
                3 -> listOf("A")
                7 -> emptyList()
                else -> answerKey[q.toString()].orEmpty()
            }
        }
        val tiltedSheet = TemplateExporter.renderSimulatedFilledSheetBitmap(
            quiz = quiz,
            studentAnswers = studentMarks,
            tiltDegrees = 5.0f,
            addLightingGradient = true
        )
        val spec = SheetSpec.fromQuiz(quiz)
        val initialOut = OmrScannerEngine.scanBitmap(tiltedSheet, spec)
        assertEquals(ScanStatus.LOCKED_AND_GRADED, initialOut.status)
        assertNotNull(initialOut.corners)

        val zoneBmp = OmrScannerEngine.extractAlignedSheetBitmap(tiltedSheet, initialOut, spec)
        assertNotNull("Aligned 4-corner OMR zone bitmap should be extracted", zoneBmp)

        val zoneOut = OmrScannerEngine.scanBitmap(zoneBmp!!, spec)
        assertEquals(ScanStatus.LOCKED_AND_GRADED, zoneOut.status)
        assertTrue("Re-scanned aligned zone confidence was ${zoneOut.confidence}", zoneOut.confidence >= 0.70f)
        for (q in 1..10) {
            assertEquals(
                "Zone Q$q mismatch",
                studentMarks[q].orEmpty().sorted(),
                zoneOut.detectedAnswers[q].orEmpty().sorted()
            )
        }
    }

    @Test
    fun `stability tracker requires three steady corner-locked frames and resets on shift or miss`() {
        val tracker = OmrStabilityTracker(requiredFrames = 3)
        val baseCorners = SheetCorners(
            topLeft = Point2f(100f, 100f),
            topRight = Point2f(700f, 100f),
            bottomLeft = Point2f(100f, 900f),
            bottomRight = Point2f(700f, 900f)
        )
        val lockedFrame = com.example.omr.OmrScanOutput(
            status = ScanStatus.LOCKED_AND_GRADED,
            imageWidth = 800,
            imageHeight = 1000,
            corners = baseCorners,
            candidateMarkers = emptyList(),
            bubbleEvaluations = emptyList(),
            detectedAnswers = mapOf(1 to listOf("A")),
            ambiguousQuestions = emptySet(),
            confidence = 0.85f
        )

        val u1 = tracker.update(lockedFrame)
        assertTrue(u1.hasFourCorners && !u1.readyToCapture && u1.stableFrames == 1)

        // Minor jitter within 2.5% of minDim (<= 20 px) keeps incrementing
        val slightlyShifted = lockedFrame.copy(
            corners = baseCorners.copy(topLeft = Point2f(105f, 104f))
        )
        val u2 = tracker.update(slightlyShifted)
        assertTrue(!u2.readyToCapture && u2.stableFrames == 2)

        // Large corner jump resets streak back to 1
        val jumpedFrame = lockedFrame.copy(
            corners = baseCorners.copy(topLeft = Point2f(200f, 200f))
        )
        val uReset = tracker.update(jumpedFrame)
        assertTrue(!uReset.readyToCapture && uReset.stableFrames == 1)

        // Lost corners resets to 0
        val noSheet = lockedFrame.copy(status = ScanStatus.NO_SHEET_FOUND, corners = null)
        val uMiss = tracker.update(noSheet)
        assertTrue(!uMiss.hasFourCorners && !uMiss.readyToCapture && uMiss.stableFrames == 0)

        // Three steady frames trigger capture
        assertTrue(!tracker.update(lockedFrame).readyToCapture)
        assertTrue(!tracker.update(slightlyShifted).readyToCapture)
        val uReady = tracker.update(slightlyShifted)
        assertTrue(uReady.readyToCapture && uReady.stableFrames == 3)
    }

    @Test
    fun `roster spreadsheet codec parses xlsx template and multilingual csv and persists classes and students`() = runBlocking {
        // 1. Export .xlsx roster template & round-trip parse it
        val xlsxBytes = RosterSpreadsheetCodec.renderTemplateXlsxBytes()
        assertTrue(xlsxBytes.size > 400 && xlsxBytes[0] == 'P'.code.toByte() && xlsxBytes[1] == 'K'.code.toByte())
        val parsedXlsx = RosterSpreadsheetCodec.parseSpreadsheetBytes(xlsxBytes).getOrThrow()
        assertEquals(4, parsedXlsx.entries.size)
        assertEquals(listOf("Grade 10-A", "Grade 10-B"), parsedXlsx.detectedClassNames)
        assertEquals("Amina Benali", parsedXlsx.entries.first().fullName)

        // 2. Multilingual Arabic/French CSV with split first/last name and no Class column
        val csvBytes = """
            الرقم,اللقب,الاسم,ملاحظات
            201,بن علي,سارة,ممتازة
            202,منصوري,كريم,
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val parsedCsv = RosterSpreadsheetCodec.parseSpreadsheetBytes(csvBytes, fallbackClassName = "1AS-1").getOrThrow()
        assertEquals(2, parsedCsv.entries.size)
        assertEquals("1AS-1", parsedCsv.entries.first().className)
        assertEquals("سارة بن علي", parsedCsv.entries.first().fullName)
        assertEquals("201", parsedCsv.entries.first().studentCode)

        // 3. Import into Room repository, check deduplication, and link ScanResult to class & student
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        try {
            val summary1 = repo.importRosterEntries(parsedXlsx.entries).getOrThrow()
            assertEquals(2, summary1.classesCreated)
            assertEquals(4, summary1.studentsImported)

            // Re-importing same students updates rather than duplicates
            val summary2 = repo.importRosterEntries(parsedXlsx.entries).getOrThrow()
            assertEquals(0, summary2.classesCreated)
            assertEquals(2, summary2.classesMatched)
            assertEquals(4, summary2.studentsImported)

            val classes = repo.getAllClassesOnce()
            assertEquals(2, classes.size)
            val classA = classes.first { it.name == "Grade 10-A" }
            assertEquals(2L, classA.studentCount)

            val studentsA = repo.getStudentsForClassOnce(classA.id)
            assertEquals(2, studentsA.size)
            val amina = studentsA.first { it.studentCode == "1001" }

            val quiz = QuizTemplate(
                title = "Roster Linked Quiz",
                questionCount = 2L,
                choicesPerQuestion = 4L,
                answerKey = mapOf("1" to listOf("A"), "2" to listOf("B"))
            )
            val quizId = repo.saveQuiz(quiz).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!
            val scanResult = OmrGrader.toScanResult(
                quiz = savedQuiz,
                studentName = amina.fullName,
                studentCode = amina.studentCode,
                answers = mapOf(1 to listOf("A"), 2 to listOf("B")),
                confidence = 0.95,
                classId = classA.id,
                className = classA.name,
                studentId = amina.id
            )
            repo.saveScanResult(scanResult).getOrThrow()
            val results = repo.getResultsForQuizOnce(quizId)
            assertEquals(1, results.size)
            assertEquals(classA.id, results.first().classId)
            assertEquals("Grade 10-A", results.first().className)
            assertEquals(amina.id, results.first().studentId)
        } finally {
            db.close()
        }
    }

    @Test
    fun `exam version generator creates N shuffled versions with remapped keys and combined pdf`() {
        val customType = CustomQuestionType(
            id = "five_opt",
            name = "5-Opt",
            optionLabels = listOf("A", "B", "C", "D", "E"),
            allowMultiple = false
        )
        val baseQuiz = QuizTemplate(
            id = "base_shuffle",
            title = "Physics Midterm",
            subject = "Physics",
            templateCode = "PHY-100",
            questionCount = 6L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            questionTypes = mapOf(
                "1" to QuestionType.SINGLE_CHOICE.name,
                "2" to "$CUSTOM_QUESTION_TYPE_PREFIX${customType.id}",
                "3" to QuestionType.MULTI_CHOICE.name,
                "4" to QuestionType.YES_NO.name,
                "5" to QuestionType.TEXT_ANSWER.name,
                "6" to QuestionType.SINGLE_CHOICE.name
            ),
            customTypeDefs = mapOf(customType.id to customType),
            answerKey = mapOf(
                "1" to listOf("B"),
                "2" to listOf("E"),
                "3" to listOf("A", "C"),
                "4" to listOf("Y"),
                "5" to emptyList(),
                "6" to listOf("D")
            ),
            textAnswerKeys = mapOf("5" to "9.8 m/s2"),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "Unit of force?",
                    optionTexts = mapOf("A" to "Joule", "B" to "Newton", "C" to "Watt", "D" to "Volt")
                ),
                "2" to ExamQuestionContent(
                    prompt = "Speed of light letter?",
                    optionTexts = mapOf("A" to "g", "B" to "h", "C" to "k", "D" to "G", "E" to "c")
                ),
                "3" to ExamQuestionContent(
                    prompt = "Select scalar quantities",
                    optionTexts = mapOf("A" to "Mass", "B" to "Velocity", "C" to "Speed", "D" to "Force")
                ),
                "4" to ExamQuestionContent(prompt = "Is gravity conservative?"),
                "5" to ExamQuestionContent(prompt = "Standard Earth g?"),
                "6" to ExamQuestionContent(
                    prompt = "SI unit of charge?",
                    optionTexts = mapOf("A" to "Ohm", "B" to "Tesla", "C" to "Farad", "D" to "Coulomb")
                )
            )
        )

        val versions = ExamVersionGenerator.generateVersions(
            baseQuiz = baseQuiz,
            versionCount = 8,
            keepVersionAOriginal = true,
            shuffleOptions = true,
            isArabic = false,
            random = Random(42)
        )
        assertEquals(8, versions.size)
        assertEquals("PHY-100-A", versions[0].templateCode)
        assertEquals("PHY-100-H", versions[7].templateCode)
        assertTrue(versions[0].title.endsWith("(Version A)"))
        assertTrue(versions[7].title.endsWith("(Version H)"))

        // Every version must keep prompt -> correct option text invariant after shuffling
        val expectedPromptToAnswerText = mapOf(
            "Unit of force?" to setOf("Newton"),
            "Speed of light letter?" to setOf("c"),
            "Select scalar quantities" to setOf("Mass", "Speed"),
            "SI unit of charge?" to setOf("Coulomb")
        )
        versions.forEach { ver ->
            val foundPrompts = mutableSetOf<String>()
            for (q in 1..6) {
                val content = ver.questionContents[q.toString()]
                val prompt = content?.prompt.orEmpty()
                foundPrompts.add(prompt)
                expectedPromptToAnswerText[prompt]?.let { expectedTexts ->
                    val keyLetters = ver.answerKey[q.toString()].orEmpty()
                    val keyTexts = keyLetters.mapNotNull { content?.optionTexts?.get(it) }.toSet()
                    assertEquals("Mismatch in ${ver.templateCode} for '$prompt'", expectedTexts, keyTexts)
                }
                if (prompt == "Is gravity conservative?") {
                    assertEquals(listOf("Y"), ver.answerKey[q.toString()])
                }
                if (prompt == "Standard Earth g?") {
                    assertEquals("9.8 m/s2", ver.textAnswerKeys[q.toString()])
                }
            }
            assertEquals(6, foundPrompts.size)
        }

        val pdfBytes = TemplateExporter.renderMultiVersionExamPdfBytes(
            quizzes = versions.take(3),
            fallbackSchoolName = "OptiGrade Academy",
            fallbackSubject = "Physics",
            fallbackExamTime = "1 hour",
            includeOmrSheetPage = true,
            includeAnswerKeyPage = true
        )
        assertTrue("Multi-version PDF should start with %PDF", pdfBytes.decodeToString().startsWith("%PDF"))
    }

    @Test
    fun `updating quiz or class via upsert preserves scanned papers and roster students without cascade wipe`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)

        try {
            val quizId = repo.saveQuiz(
                QuizTemplate(
                    title = "Biology Exam",
                    subject = "BIO-101",
                    questionCount = 3L,
                    choicesPerQuestion = 4L,
                    answerKey = mapOf("1" to listOf("A"), "2" to listOf("B"), "3" to listOf("C"))
                )
            ).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!

            val r1 = OmrGrader.toScanResult(
                quiz = savedQuiz,
                studentName = "Lina Haddad",
                studentCode = "S-101",
                answers = mapOf(1 to listOf("A"), 2 to listOf("B"), 3 to listOf("C")),
                confidence = 0.94
            )
            val r2 = OmrGrader.toScanResult(
                quiz = savedQuiz,
                studentName = "Omar Ziani",
                studentCode = "S-102",
                answers = mapOf(1 to listOf("B"), 2 to listOf("B"), 3 to listOf("C")),
                confidence = 0.91
            )
            repo.saveScanResult(r1).getOrThrow()
            repo.saveScanResult(r2).getOrThrow()
            assertEquals(2, repo.getResultsForQuizOnce(quizId).size)
            assertEquals(2L, repo.getQuizById(quizId)!!.studentCount)

            // 1. Editing the quiz via updateQuiz must NOT cascade-delete scan_results
            repo.updateQuiz(savedQuiz.copy(title = "Biology Exam Edited")).getOrThrow()
            assertEquals(2, repo.getResultsForQuizOnce(quizId).size)
            assertEquals(2L, repo.getQuizById(quizId)!!.studentCount)

            // 2. Re-saving with existing quiz ID (e.g., Version A shuffle or LAN spreadsheet import) must NOT cascade-delete scan_results
            repo.saveQuiz(
                repo.getQuizById(quizId)!!.copy(
                    title = "Biology Exam (Version A)",
                    studentCount = 0L // even if caller passes stale 0L, repository preserves existing count
                )
            ).getOrThrow()
            assertEquals(2, repo.getResultsForQuizOnce(quizId).size)
            assertEquals(2L, repo.getQuizById(quizId)!!.studentCount)

            // Verify MobileHostServer still serves all 2 scanned papers
            val port = server.start(port = 0, pinEnabled = false).getOrThrow()
            val conn = (URL("http://127.0.0.1:$port/api/results?quizId=$quizId").openConnection() as HttpURLConnection)
            assertEquals(200, conn.responseCode)
            val jsonArr = JSONArray(conn.inputStream.bufferedReader().readText())
            assertEquals(2, jsonArr.length())
            conn.disconnect()

            // 3. Updating an existing SchoolClass must NOT cascade-delete its students
            val classId = repo.saveClass(
                com.example.data.model.SchoolClass(name = "2AS-Sci", subject = "Science")
            ).getOrThrow()
            repo.saveStudent(
                com.example.data.model.RosterStudent(
                    classId = classId,
                    className = "2AS-Sci",
                    fullName = "Lina Haddad",
                    studentCode = "S-101"
                )
            ).getOrThrow()
            assertEquals(1, repo.getStudentsForClassOnce(classId).size)

            repo.saveClass(
                com.example.data.model.SchoolClass(
                    id = classId,
                    name = "2AS-Sci Updated",
                    subject = "Updated Science",
                    studentCount = 1L
                )
            ).getOrThrow()
            assertEquals(1, repo.getStudentsForClassOnce(classId).size)
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun `loadSheetBitmap and decodeSampledBitmapFromUri downsample oversized images`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = java.io.File(context.cacheDir, "oversized_sheet_test.jpg")
        try {
            val big = Bitmap.createBitmap(3200, 2400, Bitmap.Config.ARGB_8888)
            big.eraseColor(Color.WHITE)
            java.io.FileOutputStream(tempFile).use { out ->
                big.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }
            big.recycle()

            val loaded = TemplateExporter.loadSheetBitmap(tempFile.absolutePath, maxDimensionPx = 1600)
            assertNotNull(loaded)
            assertTrue(maxOf(loaded!!.width, loaded.height) <= 1600)

            val uriLoaded = TemplateExporter.decodeSampledBitmapFromUri(
                context = context,
                uri = android.net.Uri.fromFile(tempFile),
                maxDimensionPx = 1800
            )
            assertNotNull(uriLoaded)
            assertTrue(maxOf(uriLoaded!!.width, uriLoaded.height) <= 1800)
        } finally {
            tempFile.delete()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun runWithMainDispatcher(block: suspend CoroutineScope.() -> Unit) {
        val mainDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            runBlocking(block = block)
        } finally {
            Dispatchers.resetMain()
            mainDispatcher.close()
        }
    }

    private fun createTestViewModel(
        context: Context,
        repo: LocalOptiGradeRepository,
        server: MobileHostServer
    ): Pair<ViewModelStore, OptiGradeViewModel> {
        val store = ViewModelStore()
        val vm = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    OptiGradeViewModel(context, repo, server) as T
            }
        )[OptiGradeViewModel::class.java]
        return store to vm
    }

    @Test
    fun `repository reactive flows and viewModel async review updates stay responsive`() = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)

        // Collect ViewModel flows so SharingStarted.WhileSubscribed stays active during test
        val collectors = listOf(
            launch(Dispatchers.Main) { vm.quizzesState.collect {} },
            launch(Dispatchers.Main) { vm.resultsState.collect {} },
            launch(Dispatchers.Main) { vm.selectedQuiz.collect {} },
            launch(Dispatchers.Main) { vm.selectedAnalytics.collect {} }
        )

        try {
            val quizId = repo.saveQuiz(
                QuizTemplate(
                    title = "Physics Midterm",
                    questionCount = 5L,
                    choicesPerQuestion = 4L,
                    answerKey = (1..5).associate { it.toString() to listOf("A") }
                )
            ).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!

            val classId = repo.saveClass(
                com.example.data.model.SchoolClass(name = "10-B", subject = "Physics")
            ).getOrThrow()
            repo.saveStudent(
                com.example.data.model.RosterStudent(
                    classId = classId,
                    className = "10-B",
                    fullName = "Karim Mansour",
                    studentCode = "P-01"
                )
            ).getOrThrow()

            repo.saveScanResult(
                OmrGrader.toScanResult(
                    quiz = savedQuiz,
                    studentName = "Karim Mansour",
                    studentCode = "P-01",
                    answers = (1..5).associateWith { listOf("A") },
                    confidence = 0.96
                )
            ).getOrThrow()

            // Verify flowOn(Dispatchers.Default) reactive streams emit properly
            assertEquals(1, repo.observeQuizzes().first { it.isNotEmpty() }.size)
            assertEquals(1, repo.observeClasses().first { it.isNotEmpty() }.size)
            assertEquals(1, repo.observeStudents().first { it.isNotEmpty() }.size)
            assertEquals(1, repo.observeResults().first { it.isNotEmpty() }.size)

            vm.selectQuiz(quizId)
            val analytics = withTimeout(5000L) {
                vm.selectedAnalytics.first { it != null && it.totalStudents == 1 }
            }
            assertEquals(100.0, analytics!!.meanPercentage, 0.01)

            // Verify runSampleScanSimulation + togglePendingAnswer updates immediately and renders async
            vm.runSampleScanSimulation(savedQuiz)
            val review = withTimeout(5000L) {
                vm.pendingReview.first { it != null }
            }!!
            val beforeAnnotated = review.annotatedBitmap
            vm.togglePendingAnswer(1, "C")
            val immediate = vm.pendingReview.value!!
            assertTrue("C" in immediate.editableAnswers[1].orEmpty())

            val reannotated = withTimeout(5000L) {
                vm.pendingReview.first { it != null && it.annotatedBitmap !== beforeAnnotated }
            }!!
            assertNotNull(reannotated.annotatedBitmap)
        } finally {
            collectors.forEach { it.cancel() }
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `word docx exporter creates valid docx zip with embedded omr image curriculum and custom labels`() {
        val customOmr = OmrFieldConfig(
            showTitle = true,
            showSchoolName = true,
            showCode = true,
            showSubject = true,
            showExamTime = true,
            showQuestionSummary = false,
            showStudentName = true,
            showStudentId = false,
            showScoreBox = true,
            showCurriculum = true,
            showColumnHeaders = true,
            showQuestionNumbers = true,
            showBubbleLetters = true,
            customTitleLabel = "Official Biology Sheet",
            customNameLabel = "Candidate",
            customScoreLabel = "Total Marks"
        )
        val quiz = QuizTemplate(
            id = "docx_quiz_1",
            title = "Cell Biology Midterm",
            schoolName = "Horizon High School",
            subject = "Biology",
            curriculum = "Cambridge IGCSE",
            examTime = "90 min",
            questionCount = 4L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            templateCode = "BIO-401",
            answerKey = mapOf(
                "1" to listOf("B"),
                "2" to listOf("A", "C"),
                "3" to listOf("Y"),
                "4" to emptyList()
            ),
            questionTypes = mapOf(
                "1" to QuestionType.SINGLE_CHOICE.name,
                "2" to QuestionType.MULTI_CHOICE.name,
                "3" to QuestionType.YES_NO.name,
                "4" to QuestionType.TEXT_ANSWER.name
            ),
            textAnswerKeys = mapOf("4" to "Mitochondria"),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "Which organelle houses DNA?",
                    optionTexts = mapOf("A" to "Ribosome", "B" to "Nucleus", "C" to "Golgi", "D" to "Vacuole")
                ),
                "2" to ExamQuestionContent(
                    prompt = "Select eukaryotic kingdoms",
                    optionTexts = mapOf("A" to "Fungi", "B" to "Bacteria", "C" to "Plantae", "D" to "Archaea")
                ),
                "3" to ExamQuestionContent(prompt = "Do plant cells have cell walls?"),
                "4" to ExamQuestionContent(prompt = "Name the powerhouse of the cell.")
            )
        ).withOmrFieldConfig(customOmr)

        val docxBytes = WordDocxExporter.renderExamDocxBytes(
            quiz = quiz,
            includeOmrSheetImage = true,
            includeAnswerKeyPage = true
        )
        assertTrue(docxBytes.size > 2000)
        assertEquals('P'.code.toByte(), docxBytes[0])
        assertEquals('K'.code.toByte(), docxBytes[1])

        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(docxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes()
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("word/styles.xml"))
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))
        assertTrue(entries.containsKey("word/document.xml"))
        val omrPng = entries["word/media/omr_sheet.png"]
        assertNotNull("Expected embedded OMR PNG inside DOCX", omrPng)
        assertTrue("Embedded OMR PNG too small", omrPng!!.size > 1000)
        assertEquals(0x89.toByte(), omrPng[0])
        assertEquals('P'.code.toByte(), omrPng[1])
        assertEquals('N'.code.toByte(), omrPng[2])
        assertEquals('G'.code.toByte(), omrPng[3])

        val docXml = entries["word/document.xml"]!!.toString(Charsets.UTF_8)
        assertTrue(docXml.contains("""r:embed="rIdOmr""""))
        assertTrue(docXml.contains("Curriculum: Cambridge IGCSE"))
        assertTrue(docXml.contains("Subject: Biology"))
        assertTrue(docXml.contains("Official Biology Sheet"))
        assertTrue(docXml.contains("Candidate:"))
        assertTrue(docXml.contains("Total Marks:"))
        assertTrue(!docXml.contains("ID: ______________"))
        assertTrue(docXml.contains("Which organelle houses DNA?"))
        assertTrue(docXml.contains("Mitochondria"))

        val relsXml = entries["word/_rels/document.xml.rels"]!!.toString(Charsets.UTF_8)
        assertTrue(relsXml.contains("media/omr_sheet.png"))

        // Arabic RTL DOCX test
        val arQuiz = quiz.copy(
            title = "اختبار العلوم الطبيعية",
            subject = "العلوم الطبيعية",
            curriculum = "المنهج الجزائري",
            schoolName = "ثانوية النور"
        )
        val arDocxBytes = WordDocxExporter.renderExamDocxBytes(
            quiz = arQuiz,
            includeOmrSheetImage = true,
            includeAnswerKeyPage = false,
            arabicNumeralStyle = ArabicNumeralStyle.EASTERN
        )
        var arDocXml = ""
        ZipInputStream(ByteArrayInputStream(arDocxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    arDocXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        assertTrue(arDocXml.contains("<w:bidi/>"))
        assertTrue(arDocXml.contains("المنهج: المنهج الجزائري"))
    }

    @Test
    fun `ai prompt template dynamically injects subject and curriculum in english and arabic`() {
        val quizWithCurriculum = QuizTemplate(
            title = "Organic Chemistry",
            subject = "Chemistry",
            curriculum = "IB Diploma HL",
            schoolName = "Academy One",
            examTime = "2 hours",
            questionCount = 5L,
            choicesPerQuestion = 4L,
            templateCode = "CHM-202",
            questionTypes = mapOf(
                "1" to QuestionType.SINGLE_CHOICE.name,
                "2" to QuestionType.MULTI_CHOICE.name,
                "3" to QuestionType.YES_NO.name,
                "4" to QuestionType.TEXT_ANSWER.name,
                "5" to QuestionType.MULTI_CHOICE_3.name
            )
        )

        val enPrompt = ExamSpreadsheetCodec.buildAiPromptTemplate(
            quiz = quizWithCurriculum,
            isArabic = false
        )
        assertTrue(enPrompt.contains("Subject: Chemistry"))
        assertTrue(enPrompt.contains("Educational Curriculum: IB Diploma HL"))
        assertTrue(enPrompt.contains("5 questions (1 to 5)"))
        assertTrue(enPrompt.contains("School / Institution: Academy One"))
        assertTrue(enPrompt.contains("Q#,Type,Question,Option A,Option B,Option C,Option D,Option E,Option F,Correct Answer"))

        val fallbackQuiz = quizWithCurriculum.copy(subject = "", curriculum = "")
        val arFallbackPrompt = ExamSpreadsheetCodec.buildAiPromptTemplate(
            quiz = fallbackQuiz,
            isArabic = true,
            fallbackSubject = "الفيزياء",
            fallbackCurriculum = "المنهج السعودي"
        )
        assertTrue(arFallbackPrompt.contains("المادة الدراسية: الفيزياء"))
        assertTrue(arFallbackPrompt.contains("المنهج الدراسي المعتمد: المنهج السعودي"))
    }

    @Test
    fun `customizable omr fields persist in room shrink geometry and still scan accurately in minimal mode`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())

        try {
            val fullCfg = OmrFieldConfig()
            val minimalCfg = OmrFieldConfig(
                showTitle = false,
                showSchoolName = false,
                showCode = false,
                showSubject = false,
                showExamTime = false,
                showQuestionSummary = false,
                showStudentName = false,
                showStudentId = false,
                showScoreBox = false,
                showColumnHeaders = false,
                showQuestionNumbers = false,
                showBubbleLetters = false
            )
            val customCfg = OmrFieldConfig(
                showTitle = true,
                showSchoolName = false,
                showCode = true,
                showSubject = false,
                showExamTime = true,
                showQuestionSummary = false,
                showStudentName = true,
                showStudentId = false,
                showScoreBox = true,
                showColumnHeaders = true,
                showQuestionNumbers = true,
                showBubbleLetters = false,
                customTitleLabel = "Custom Sheet",
                customNameLabel = "Learner",
                customIdLabel = "Roll #",
                customScoreLabel = "Grade"
            )

            val answerKey = (1..12).associate { q ->
                q.toString() to when {
                    q % 4 == 0 -> listOf("A", "D")
                    q % 3 == 0 -> listOf("C")
                    else -> listOf("B")
                }
            }
            val savedId = repo.saveQuiz(
                QuizTemplate(
                    title = "Customizable Sheet",
                    subject = "Math",
                    curriculum = "Common Core (US)",
                    questionCount = 12L,
                    choicesPerQuestion = 4L,
                    columnsCount = 2L,
                    templateCode = "MTH-12",
                    answerKey = answerKey
                ).withOmrFieldConfig(customCfg)
            ).getOrThrow()

            val loaded = repo.getQuizById(savedId)!!
            assertEquals("Common Core (US)", loaded.curriculum)
            assertEquals(customCfg, loaded.effectiveOmrFieldConfig())

            val fullSpec = SheetSpec.fromQuiz(loaded.withOmrFieldConfig(fullCfg))
            val minimalQuiz = loaded.withOmrFieldConfig(minimalCfg)
            val minimalSpec = SheetSpec.fromQuiz(minimalQuiz)
            assertTrue(
                "Minimal layout should reduce header height",
                minimalSpec.stripDimensionsCm.totalHeightCm < fullSpec.stripDimensionsCm.totalHeightCm
            )
            assertTrue(
                "Minimal layout should shift gridTopV upward",
                minimalSpec.gridTopV < fullSpec.gridTopV
            )

            val studentMarks = (1..12).associateWith { q -> answerKey[q.toString()].orEmpty() }
            val bmp = TemplateExporter.renderSimulatedFilledSheetBitmap(
                quiz = minimalQuiz,
                studentAnswers = studentMarks,
                tiltDegrees = 2.0f
            )
            val scanOutput = OmrScannerEngine.scanBitmap(bmp, minimalSpec)
            assertEquals(ScanStatus.LOCKED_AND_GRADED, scanOutput.status)
            for (q in 1..12) {
                assertEquals(
                    "Minimal OMR Q$q mismatch",
                    studentMarks[q].orEmpty().sorted(),
                    scanOutput.detectedAnswers[q].orEmpty().sorted()
                )
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `viewModel persists curriculum default clears pending review on delete and server serves exam docx`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        val collectors = listOf(launch(Dispatchers.Main) { vm.quizzesState.collect {} })

        try {
            vm.updateExamHeaderDefaults(
                schoolName = "Sunrise High",
                subject = "History",
                curriculum = "AP World History",
                examTime = "1.5 hours"
            )
            assertEquals("AP World History", vm.defaultCurriculum.value)

            val quizId = repo.saveQuiz(
                QuizTemplate(
                    title = "World History Quiz",
                    subject = "History",
                    curriculum = "AP World History",
                    questionCount = 4L,
                    choicesPerQuestion = 4L,
                    answerKey = (1..4).associate { it.toString() to listOf("A") }
                )
            ).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!

            vm.runSampleScanSimulation(savedQuiz)
            val pending = withTimeout(5000L) { vm.pendingReview.first { it != null } }!!
            assertEquals(quizId, pending.quiz.id)

            val port = server.start(port = 0, pinEnabled = false).getOrThrow()
            val conn = (URL("http://127.0.0.1:$port/api/quizzes/$quizId/exam.docx?includeOmr=1&includeKey=1").openConnection() as HttpURLConnection)
            assertEquals(200, conn.responseCode)
            assertTrue(conn.contentType.contains("wordprocessingml.document"))
            val docxBytes = conn.inputStream.readBytes()
            conn.disconnect()
            assertEquals('P'.code.toByte(), docxBytes[0])
            assertEquals('K'.code.toByte(), docxBytes[1])

            vm.deleteQuiz(quizId)
            withTimeout(5000L) {
                vm.pendingReview.first { it == null }
            }
        } finally {
            collectors.forEach { it.cancel() }
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `batch processing mode sequentially queues scans auto assigns roster allows inspection and syncs analytics`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)

        val collectors = listOf(
            launch(Dispatchers.Main) { vm.quizzesState.collect {} },
            launch(Dispatchers.Main) { vm.resultsState.collect {} },
            launch(Dispatchers.Main) { vm.classesState.collect {} },
            launch(Dispatchers.Main) { vm.studentsState.collect {} },
            launch(Dispatchers.Main) { vm.selectedQuiz.collect {} },
            launch(Dispatchers.Main) { vm.selectedClass.collect {} },
            launch(Dispatchers.Main) { vm.selectedAnalytics.collect {} }
        )

        try {
            val quizId = repo.saveQuiz(
                QuizTemplate(
                    title = "Batch OMR Midterm",
                    subject = "Mathematics",
                    questionCount = 5L,
                    choicesPerQuestion = 4L,
                    columnsCount = 1L,
                    pointsPerQuestion = 2.0,
                    answerKey = (1..5).associate { it.toString() to listOf("B") }
                )
            ).getOrThrow()
            val savedQuiz = repo.getQuizById(quizId)!!

            val classId = repo.saveClass(
                com.example.data.model.SchoolClass(name = "3AS-Math", subject = "Math")
            ).getOrThrow()
            listOf("Nadia Benali" to "ST-01", "Yacine Khelifi" to "ST-02", "Sara Mansouri" to "ST-03").forEach { (name, code) ->
                repo.saveStudent(
                    com.example.data.model.RosterStudent(
                        classId = classId,
                        className = "3AS-Math",
                        fullName = name,
                        studentCode = code
                    )
                ).getOrThrow()
            }

            vm.selectQuiz(quizId)
            vm.selectClass(classId)
            vm.setBatchMode(true)
            assertTrue(vm.isBatchMode.value)

            // Queue 2 simulated sheets + 1 live-frame bitmap sequentially
            vm.enqueueSampleScanInBatch(savedQuiz)
            vm.enqueueSampleScanInBatch(savedQuiz)

            val liveBmp = TemplateExporter.renderSimulatedFilledSheetBitmap(
                quiz = savedQuiz,
                studentAnswers = (1..5).associateWith { listOf("B") },
                tiltDegrees = 1.5f,
                addLightingGradient = false
            )
            val liveOut = OmrScannerEngine.scanBitmap(liveBmp, SheetSpec.fromQuiz(savedQuiz))
            assertEquals(ScanStatus.LOCKED_AND_GRADED, liveOut.status)
            vm.enqueueLiveFrameInBatch(savedQuiz, liveOut, liveBmp)

            val finishedQueue = withTimeout(15000L) {
                vm.batchQueue.first { queue ->
                    queue.size == 3 && queue.all {
                        it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK
                    }
                }
            }
            assertEquals(listOf(1, 2, 3), finishedQueue.map { it.sequenceNumber })
            assertEquals(
                listOf("Nadia Benali", "Sara Mansouri", "Yacine Khelifi"),
                finishedQueue.map { it.studentName }
            )
            assertEquals(0, repo.getResultsForQuizOnce(quizId).size)

            // Inspect sheet #3 in review dialog, adjust answer & name, save back to queue
            val targetItem = finishedQueue[2]
            vm.inspectBatchItem(targetItem.id)
            val review = withTimeout(5000L) { vm.pendingReview.first { it != null } }!!
            assertEquals(targetItem.id, review.batchItemId)
            vm.updatePendingStudentInfo("Yacine K. (Verified)", "ST-02")
            vm.commitPendingScanResult()
            assertEquals(null, vm.pendingReview.value)
            assertEquals("Yacine K. (Verified)", vm.batchQueue.value.first { it.id == targetItem.id }.studentName)
            assertEquals(0, repo.getResultsForQuizOnce(quizId).size)

            // Commit entire batch to Results & Analytics
            val committedDeferred = CompletableDeferred<Int>()
            vm.commitBatchQueueToAnalytics(quizId) { committedDeferred.complete(it) }

            val committedCount = withTimeout(5000L) { committedDeferred.await() }
            assertEquals(3, committedCount)
            assertTrue(vm.batchQueue.value.isEmpty())

            val persistedResults = repo.getResultsForQuizOnce(quizId)
            assertEquals(3, persistedResults.size)
            assertEquals(3L, repo.getQuizById(quizId)!!.studentCount)
            assertTrue(persistedResults.any { it.studentName == "Yacine K. (Verified)" })

            val analytics = withTimeout(5000L) {
                vm.selectedAnalytics.first { it != null && it.totalStudents == 3 }
            }!!
            assertEquals(3, analytics.totalStudents)
            assertTrue(analytics.highestPercentage >= 99.0)
        } finally {
            collectors.forEach { it.cancel() }
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `grading is blocked until every question has a correct answer`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            // Questions 2 and 4 have no answer set.
            val quiz = QuizTemplate(
                id = "quiz_unkeyed",
                title = "Half Keyed",
                questionCount = 4L,
                choicesPerQuestion = 4L,
                columnsCount = 1L,
                answerKey = mapOf("1" to listOf("A"), "3" to listOf("C"))
            )
            val blocked = "Set the correct answer for question(s) 2, 4 before grading"
            vm.setLanguage(false)
            vm.setBatchMode(true)
            vm.enqueueSampleScanInBatch(quiz)
            assertTrue(vm.batchQueue.value.isEmpty())
            assertEquals(blocked, vm.statusMessage.value)

            // The single-sheet path is stopped the same way, before any scan starts.
            vm.clearStatusMessage()
            vm.runSampleScanSimulation(quiz)
            assertEquals(blocked, vm.statusMessage.value)
            assertFalse(vm.isBusy.value)
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    // ---- Exam sharing: receiving a file or code ----

    @Test
    fun `opening an exam code asks before saving`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            val sample = SharedExamSamples.mixed
            vm.setLanguage(false)
            assertTrue(vm.openSharedExamCode(ExamQrPayload.encode(sample)!!))
            val pending = withTimeout(5000L) { vm.pendingExamImport.first { it != null } }!!
            assertTrue(pending.alreadyHere.isEmpty())
            assertEquals(sample.id, pending.exams.single().id)
            // Nothing is saved until the teacher confirms.
            assertTrue(repo.getAllQuizzesOnce().isEmpty())

            vm.confirmExamImport(ExamImportChoice.REPLACE)
            withTimeout(5000L) { vm.statusMessage.first { it == "Imported 1 exam(s)" } }
            assertNull(vm.pendingExamImport.value)
            val saved = repo.getAllQuizzesOnce()
            assertEquals(1, saved.size)
            assertEquals(sample.id, saved.single().id)
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `replacing an exam keeps its graded results`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            val sample = SharedExamSamples.mixed
            vm.setLanguage(false)
            repo.saveQuiz(sample).getOrThrow()
            val resultId = repo.saveScanResult(
                ScanResult(quizId = sample.id, quizTitle = sample.title, studentName = "Amina", score = 15.0)
            ).getOrThrow()
            assertEquals(1L, repo.getQuizById(sample.id)!!.studentCount)

            // The colleague fixed the title and sent the same exam again.
            val code = ExamQrPayload.encode(sample.copy(title = "Mixed exam (fixed)"))!!
            assertTrue(vm.openSharedExamCode(code))
            val pending = withTimeout(5000L) { vm.pendingExamImport.first { it != null } }!!
            assertEquals(1, pending.alreadyHere.size)

            vm.confirmExamImport(ExamImportChoice.REPLACE)
            withTimeout(5000L) { vm.statusMessage.first { it == "Imported 1 exam(s)" } }
            val replaced = repo.getQuizById(sample.id)!!
            assertEquals("Mixed exam (fixed)", replaced.title)
            assertEquals(1L, replaced.studentCount)
            assertEquals(sample.id, repo.getResultById(resultId)!!.quizId)
            assertEquals(1, repo.getAllQuizzesOnce().size)
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `replacing from a code keeps the question texts already on the phone`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            val sample = SharedExamSamples.mixed
            vm.setLanguage(false)
            repo.saveQuiz(sample).getOrThrow()
            val original = repo.getQuizById(sample.id)!!
            assertTrue(original.questionContents.isNotEmpty())

            // The colleague changed one answer. A code can't carry question texts or the page layout.
            val code = ExamQrPayload.encode(sample.copy(answerKey = sample.answerKey + ("1" to listOf("B"))))!!
            assertTrue(vm.openSharedExamCode(code))
            val pending = withTimeout(5000L) { vm.pendingExamImport.first { it != null } }!!
            assertTrue(pending.fromCode)
            val received = pending.exams.single()
            assertTrue(received.questionContents.isEmpty())

            vm.confirmExamImport(ExamImportChoice.REPLACE)
            withTimeout(5000L) { vm.statusMessage.first { it == "Imported 1 exam(s)" } }
            val replaced = repo.getQuizById(sample.id)!!
            assertEquals(original.questionContents, replaced.questionContents)
            assertEquals(original.curriculum, replaced.curriculum)
            assertEquals(original.labelPlacements, replaced.labelPlacements)
            assertEquals(original.examPageCount, replaced.examPageCount)
            assertEquals(original.examColumnCount, replaced.examColumnCount)
            assertEquals(original.omrPlacement, replaced.omrPlacement)
            assertEquals(received.answerKey, replaced.answerKey)
            assertEquals(listOf("B"), replaced.answerKey["1"])
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `a second code while one is waiting is ignored`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            val firstExam = SharedExamSamples.mixed
            val secondCode = ExamQrPayload.encode(SharedExamSamples.noHeaders)!!
            assertTrue(vm.openSharedExamCode(ExamQrPayload.encode(firstExam)!!))
            // The camera reads again before the first code has finished opening...
            assertTrue(vm.openSharedExamCode(secondCode))
            withTimeout(5000L) { vm.pendingExamImport.first { it != null } }
            // ...and again while the first exam waits for the teacher.
            assertTrue(vm.openSharedExamCode(secondCode))
            delay(500L)
            assertEquals(firstExam.id, vm.pendingExamImport.value!!.exams.single().id)
            assertTrue(repo.getAllQuizzesOnce().isEmpty())
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `the already-here check works before the exam list loads`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            val sample = SharedExamSamples.arabic
            repo.saveQuiz(sample).getOrThrow()
            // Nothing collects quizzesState, as on a cold start through "Open with".
            assertTrue(vm.quizzesState.value is UiState.Loading)
            assertTrue(vm.openSharedExamCode(ExamQrPayload.encode(sample)!!))
            val pending = withTimeout(5000L) { vm.pendingExamImport.first { it != null } }!!
            assertEquals(1, pending.alreadyHere.size)
            assertEquals(sample.id, pending.alreadyHere.single().id)
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `a non-OptiGrade code is passed back to the scanner`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            assertFalse(vm.openSharedExamCode("https://example.com"))
            assertNull(vm.pendingExamImport.value)
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `a saved import hands its exams to onSaved just before its message`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            val sample = SharedExamSamples.mixed
            vm.setLanguage(false)
            assertTrue(vm.openSharedExamCode(ExamQrPayload.encode(sample)!!))
            withTimeout(5000L) { vm.pendingExamImport.first { it != null } }

            val calls = mutableListOf<List<QuizTemplate>>()
            var messageAtCall: String? = null
            vm.confirmExamImport(ExamImportChoice.REPLACE) { saved ->
                calls += saved
                messageAtCall = vm.statusMessage.value
            }
            withTimeout(5000L) { vm.statusMessage.first { it == "Imported 1 exam(s)" } }
            assertEquals(1, calls.size)
            assertEquals(listOf(sample.id), calls.single().map { it.id })
            // Before the message, so the screen can attach "Scan the next version" to it.
            assertFalse(messageAtCall == "Imported 1 exam(s)")
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `a failed import save never calls onSaved`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val realDao = db.optiGradeDao()
        // Reads work; writing an exam fails, as on a full disk.
        val failingDao = object : OptiGradeDao by realDao {
            override suspend fun upsertQuiz(quiz: QuizEntity) {
                throw IllegalStateException("disk full")
            }
        }
        val repo = LocalOptiGradeRepository(failingDao)
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        try {
            vm.setLanguage(false)
            assertTrue(vm.openSharedExamCode(ExamQrPayload.encode(SharedExamSamples.mixed)!!))
            withTimeout(5000L) { vm.pendingExamImport.first { it != null } }

            var calls = 0
            vm.confirmExamImport(ExamImportChoice.REPLACE) { calls++ }
            withTimeout(5000L) { vm.statusMessage.first { it == "Couldn't save the received exam" } }
            assertEquals(0, calls)
            assertTrue(repo.getAllQuizzesOnce().isEmpty())
        } finally {
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `batch queue keeps only thumbnails in memory and full sheet images on disk`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        val collectors = listOf(
            launch(Dispatchers.Main) { vm.quizzesState.collect {} },
            launch(Dispatchers.Main) { vm.resultsState.collect {} }
        )

        try {
            val quizId = repo.saveQuiz(
                QuizTemplate(
                    title = "Batch Memory Check",
                    questionCount = 5L,
                    choicesPerQuestion = 4L,
                    columnsCount = 1L,
                    answerKey = (1..5).associate { it.toString() to listOf("C") }
                )
            ).getOrThrow()
            val quiz = repo.getQuizById(quizId)!!
            vm.selectQuiz(quizId)
            vm.setBatchMode(true)
            vm.setBatchAutoAssignRoster(false)

            vm.enqueueSampleScanInBatch(quiz)
            vm.enqueueSampleScanInBatch(quiz)
            val queue = withTimeout(15000L) {
                vm.batchQueue.first { q ->
                    q.size == 2 && q.all {
                        it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK
                    }
                }
            }

            // Each queued sheet holds a small thumbnail; the full image lives in a file.
            for (item in queue) {
                val thumb = assertNotNullAndGet(item.thumbnail)
                assertTrue(maxOf(thumb.width, thumb.height) <= BatchImageStore.THUMBNAIL_MAX_PX)
                assertTrue(java.io.File(item.imagePath).isFile)
            }

            // Inspecting loads the full-size sheet back from disk for review.
            val first = queue[0]
            vm.inspectBatchItem(first.id)
            val review = withTimeout(5000L) { vm.pendingReview.first { it != null } }!!
            assertEquals(first.id, review.batchItemId)
            val preview = assertNotNullAndGet(review.previewBitmap)
            assertTrue(preview.width > BatchImageStore.THUMBNAIL_MAX_PX)
            assertNotNull(review.annotatedBitmap)
            vm.dismissPendingReview()

            // Removing a sheet deletes its image file.
            val second = queue[1]
            vm.removeBatchItem(second.id)
            assertTrue(vm.batchQueue.value.none { it.id == second.id })
            // The file is deleted on a background thread.
            withTimeout(5000L) {
                while (java.io.File(second.imagePath).exists()) kotlinx.coroutines.delay(20)
            }

            // Syncing saves the sheet photo with the result and deletes the queue file.
            val done = CompletableDeferred<Int>()
            vm.commitBatchQueueToAnalytics(quizId) { done.complete(it) }
            assertEquals(1, withTimeout(5000L) { done.await() })
            val saved = repo.getResultsForQuizOnce(quizId).single()
            assertTrue(java.io.File(saved.sheetImagePath).isFile)
            assertFalse(java.io.File(first.imagePath).exists())
        } finally {
            collectors.forEach { it.cancel() }
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    /** Sends a raw HTTP request (so tests can forge Host/Origin headers) and returns the whole response. */
    private fun rawHttp(port: Int, request: String): String =
        java.net.Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 10_000
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.UTF_8))
                flush()
            }
            socket.getInputStream().readBytes().toString(Charsets.UTF_8)
        }

    @Test
    fun `mobile host server is locked down by default and survives bad requests`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        try {
            // PIN on by default, with a random 6-digit PIN instead of a fixed one.
            val initial = server.state.value
            assertTrue(initial.pinEnabled)
            assertTrue(initial.pinCode.matches(Regex("\\d{6}")))
            val pin = initial.pinCode

            val port = server.start(port = 0).getOrThrow()
            fun get(target: String, host: String = "127.0.0.1:$port") =
                rawHttp(port, "GET $target HTTP/1.1\r\nHost: $host\r\n\r\n")

            assertTrue(get("/api/quizzes").startsWith("HTTP/1.1 401"))

            // The right PIN opens the portal and sets a cookie page scripts can't read.
            val portal = get("/?pin=$pin")
            assertTrue(portal.startsWith("HTTP/1.1 200"))
            assertTrue(portal.contains("Set-Cookie: optigrade_pin=$pin; Path=/; HttpOnly; SameSite=Lax"))

            // A DNS-rebinding host name is refused even with the right PIN.
            assertTrue(get("/api/quizzes?pin=$pin", host = "rebind.attacker.example:$port").startsWith("HTTP/1.1 403"))

            // A write sent from another website is refused even with the PIN cookie.
            val crossSite = rawHttp(
                port,
                "POST /api/settings HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n" +
                    "Origin: http://attacker.example\r\nCookie: optigrade_pin=$pin\r\n" +
                    "Content-Type: application/json\r\nContent-Length: 2\r\n\r\n{}"
            )
            assertTrue(crossSite.startsWith("HTTP/1.1 403"))

            // A malformed query string and an empty connection don't take the server down.
            assertTrue(get("/api/health?x=%zz").startsWith("HTTP/1.1 200"))
            java.net.Socket("127.0.0.1", port).close()

            // Five distinct wrong PINs lock this device out, even for the right PIN.
            repeat(4) { i -> assertTrue(get("/api/quizzes?pin=99999$i").startsWith("HTTP/1.1 401")) }
            val locked = get("/api/quizzes?pin=999999")
            assertTrue(locked.startsWith("HTTP/1.1 429"))
            assertTrue(locked.contains("Retry-After: 30"))
            assertTrue(get("/api/quizzes?pin=$pin").startsWith("HTTP/1.1 429"))
            val lockedPage = get("/?pin=$pin")
            assertTrue(lockedPage.startsWith("HTTP/1.1 429"))
            assertTrue(lockedPage.contains("Too many wrong PINs"))

            // PINs under 4 digits are ignored; 4-8 digits replace the PIN.
            server.updatePinConfig(pinEnabled = true, pinCode = "12")
            assertEquals(pin, server.state.value.pinCode)
            server.updatePinConfig(pinEnabled = true, pinCode = "7531")
            assertEquals("7531", server.state.value.pinCode)

            assertTrue(get("/api/health").startsWith("HTTP/1.1 200"))
        } finally {
            server.stop()
            db.close()
        }
    }

    @Test
    fun `host pin survives an app restart`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        try {
            val firstServer = MobileHostServer(repo, context)
            val (firstStore, firstVm) = createTestViewModel(context, repo, firstServer)
            firstVm.updateHostPin(pinEnabled = true, pinCode = "8642")
            firstStore.clear()

            // A new process starts with a fresh random PIN until the saved one is restored.
            val secondServer = MobileHostServer(repo, context)
            assertTrue(secondServer.state.value.pinCode != "8642")
            val (secondStore, _) = createTestViewModel(context, repo, secondServer)
            assertEquals("8642", secondServer.state.value.pinCode)
            assertTrue(secondServer.state.value.pinEnabled)
            secondStore.clear()
        } finally {
            db.close()
        }
    }

    private fun <T : Any> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    @Test
    fun `arabic exam places option keys on the right of option text in pdf bitmap and docx`() {
        fun countDarkPixelsInVerticalBand(bmp: Bitmap, xStartFrac: Float, xEndFrac: Float, yStartFrac: Float, yEndFrac: Float): Int {
            val x0 = (bmp.width * xStartFrac).toInt().coerceIn(0, bmp.width - 1)
            val x1 = (bmp.width * xEndFrac).toInt().coerceIn(x0 + 1, bmp.width)
            val y0 = (bmp.height * yStartFrac).toInt().coerceIn(0, bmp.height - 1)
            val y1 = (bmp.height * yEndFrac).toInt().coerceIn(y0 + 1, bmp.height)
            var dark = 0
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val px = bmp.getPixel(x, y)
                    val lum = (Color.red(px) + Color.green(px) + Color.blue(px)) / 3
                    if (lum < 140) dark++
                }
            }
            return dark
        }

        val arQuiz = QuizTemplate(
            id = "ar_rtl_opts_1",
            title = "الفرض الأول",
            schoolName = "ثانوية النور",
            subject = "معلوماتية",
            examTime = "ساعة واحدة",
            questionCount = 2L,
            choicesPerQuestion = 3L,
            columnsCount = 1L,
            examColumnCount = 1,
            templateCode = "QG-1122",
            questionTypes = mapOf(
                "1" to QuestionType.MULTI_CHOICE_3.name,
                "2" to QuestionType.YES_NO.name
            ),
            answerKey = mapOf(
                "1" to listOf("A"),
                "2" to listOf("Y")
            ),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "ما هو مفهوم Data و Data Science في الحاسوب؟",
                    optionTexts = mapOf(
                        "A" to "الذاكرة الحية (RAM)",
                        "B" to "تخزين Data Storage السحابي",
                        "C" to "Windows 11"
                    )
                ),
                "2" to ExamQuestionContent(
                    prompt = "الشاشة اللمسية وحدة إدخال وإخراج."
                )
            )
        )

        val arPages = TemplateExporter.renderExamDocumentPages(
            quiz = arQuiz,
            includeOmrSheetPage = false,
            includeAnswerKeyPage = false,
            pageWidth = 700
        )
        assertEquals(1, arPages.size)
        val arBmp = arPages.first()
        // In Arabic RTL layout, bubbles sit in the right margin [0.910..0.940] while left bubble zone [0.065..0.088] is blank
        val arRightDark = countDarkPixelsInVerticalBand(arBmp, 0.910f, 0.940f, 0.22f, 0.45f)
        val arLeftDark = countDarkPixelsInVerticalBand(arBmp, 0.065f, 0.088f, 0.22f, 0.45f)
        assertTrue("Arabic exam must draw option key circles on the right side (right=$arRightDark, left=$arLeftDark)", arRightDark > 30)
        assertEquals("Arabic exam must not draw option key circles on the far left", 0, arLeftDark)

        // Contrast with English LTR exam: circles must stay on the left side [0.065..0.088]
        val enQuiz = QuizTemplate(
            id = "en_ltr_opts_1",
            title = "First Exam",
            schoolName = "Horizon High",
            subject = "Computer Science",
            examTime = "1 hour",
            questionCount = 1L,
            choicesPerQuestion = 3L,
            columnsCount = 1L,
            examColumnCount = 1,
            templateCode = "QG-1123",
            questionTypes = mapOf("1" to QuestionType.MULTI_CHOICE_3.name),
            answerKey = mapOf("1" to listOf("A")),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "Which one is an operating system?",
                    optionTexts = mapOf("A" to "Ubuntu", "B" to "Word", "C" to "Excel")
                )
            )
        )
        val enPages = TemplateExporter.renderExamDocumentPages(
            quiz = enQuiz,
            includeOmrSheetPage = false,
            includeAnswerKeyPage = false,
            pageWidth = 700
        )
        val enBmp = enPages.first()
        val enLeftDark = countDarkPixelsInVerticalBand(enBmp, 0.065f, 0.088f, 0.22f, 0.45f)
        val enRightDark = countDarkPixelsInVerticalBand(enBmp, 0.910f, 0.940f, 0.22f, 0.45f)
        assertTrue("English exam must draw option key circles on the left side (left=$enLeftDark)", enLeftDark > 15)
        assertEquals("English exam must not draw option key circles on the far right", 0, enRightDark)

        // Verify splitBidiRuns keeps English terms as LTR runs (isRtl = false) inside Arabic text
        val mixedRuns = WordDocxExporter.splitBidiRuns("ما هو مفهوم Data و Data Science في C++؟")
        assertEquals(
            listOf(
                "ما هو مفهوم " to true,
                "Data" to false,
                " و " to true,
                "Data Science" to false,
                " في " to true,
                "C++" to false,
                "؟" to true
            ),
            mixedRuns
        )

        // Verify Arabic Word DOCX places option key run before option text run inside <w:bidi/> right-aligned paragraph
        // and never places <w:rtl/> on English runs like "Data", "Data Storage", "RAM", or "QG-1122"
        val arDocxBytes = WordDocxExporter.renderExamDocxBytes(
            quiz = arQuiz,
            includeOmrSheetImage = false,
            includeAnswerKeyPage = false
        )
        var docXml = ""
        var numberingXml = ""
        ZipInputStream(ByteArrayInputStream(arDocxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when (entry.name) {
                    "word/document.xml" -> docXml = zis.readBytes().toString(Charsets.UTF_8)
                    "word/numbering.xml" -> numberingXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        assertTrue("Expected ordered alphabetical list numbering.xml in DOCX", numberingXml.contains("""w:val="upperLetter""""))
        assertTrue("Expected alphabetical prefix format '%1.' in numbering.xml", numberingXml.contains("""w:val="%1.""""))
        assertTrue("Expected OptionItem ordered list paragraphs in document.xml", docXml.contains("""<w:pStyle w:val="OptionItem"/>"""))
        assertTrue("Expected <w:numPr> ordered list binding in document.xml", docXml.contains("<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr>"))
        assertTrue(docXml.contains("&#x200E;(Y)&#x200E;&#x200F;"))
        assertTrue(docXml.contains("Windows 11"))
        val rtlRunRegex = Regex("""<w:r><w:rPr><w:rtl/>.*?</w:rPr><w:t[^>]*>(.*?)</w:t></w:r>""")
        val rtlRunTexts = rtlRunRegex.findAll(docXml).map { it.groupValues[1] }.toList()
        assertTrue("Expected Arabic RTL runs", rtlRunTexts.any { it.contains("مفهوم") })
        assertTrue("English 'Data' must NOT be inside a <w:rtl/> run", rtlRunTexts.none { it.contains("Data") })
        assertTrue("English 'RAM' must NOT be inside a <w:rtl/> run", rtlRunTexts.none { it.contains("RAM") })
        assertTrue("Template code 'QG-1122' must NOT be inside a <w:rtl/> run", rtlRunTexts.none { it.contains("QG-1122") })
        assertTrue(docXml.contains(""">Data</w:t>"""))
        assertTrue(docXml.contains(""">Data Science</w:t>"""))
        assertTrue(docXml.contains(""">Data Storage</w:t>"""))
        assertTrue(docXml.contains(""">RAM</w:t>"""))
    }

    @Test
    fun `arabic omr header places name and id on right side while preserving scan accuracy`() {
        fun countVeryDarkTextPixelsInFrameBand(
            bmp: Bitmap,
            spec: SheetSpec,
            uStart: Float,
            uEnd: Float,
            vStart: Float,
            vEnd: Float
        ): Int {
            val dims = spec.stripDimensionsCm
            val marginX = bmp.width * (dims.marginCm / dims.totalWidthCm)
            val marginY = bmp.height * (dims.marginCm / dims.totalHeightCm)
            val fw = bmp.width - 2f * marginX
            val fh = bmp.height - 2f * marginY
            val x0 = (marginX + uStart * fw).toInt().coerceIn(0, bmp.width - 1)
            val x1 = (marginX + uEnd * fw).toInt().coerceIn(x0 + 1, bmp.width)
            val y0 = (marginY + vStart * fh).toInt().coerceIn(0, bmp.height - 1)
            val y1 = (marginY + vEnd * fh).toInt().coerceIn(y0 + 1, bmp.height)
            var dark = 0
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val px = bmp.getPixel(x, y)
                    val lum = (Color.red(px) + Color.green(px) + Color.blue(px)) / 3
                    if (lum < 85) dark++
                }
            }
            return dark
        }

        val onlyNameIdCfg = OmrFieldConfig(
            showTitle = false,
            showSchoolName = false,
            showCode = false,
            showSubject = false,
            showExamTime = false,
            showQuestionSummary = false,
            showStudentName = true,
            showStudentId = true,
            showScoreBox = false,
            showColumnHeaders = false
        )

        val arNameIdQuiz = QuizTemplate(
            id = "ar_omr_hdr_1",
            title = "الفرض الأول",
            schoolName = "ثانوية النور",
            subject = "معلوماتية",
            questionCount = 5L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            templateCode = "QG-3344",
            omrFieldConfig = onlyNameIdCfg,
            answerKey = mapOf("1" to listOf("A"), "2" to listOf("B"))
        )
        val arSpec = SheetSpec.fromQuiz(arNameIdQuiz)
        assertTrue(arSpec.hasArabicContent)
        val arBmp = TemplateExporter.renderSheetPngBitmap(arNameIdQuiz, widthPx = 1004)
        val arLeftInk = countVeryDarkTextPixelsInFrameBand(
            arBmp, arSpec, 0.065f, 0.28f, 0.015f, arSpec.headerBottomV - 0.015f
        )
        val arRightInk = countVeryDarkTextPixelsInFrameBand(
            arBmp, arSpec, 0.72f, 0.935f, 0.015f, arSpec.headerBottomV - 0.015f
        )
        assertTrue("Arabic OMR header must draw Name/ID labels on the right (right=$arRightInk, left=$arLeftInk)", arRightInk > 25)
        assertEquals("Arabic OMR header must not draw Name/ID labels on the left", 0, arLeftInk)

        val enNameIdQuiz = QuizTemplate(
            id = "en_omr_hdr_1",
            title = "First Exam",
            schoolName = "Horizon High",
            subject = "CS",
            questionCount = 5L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            templateCode = "QG-3345",
            omrFieldConfig = onlyNameIdCfg,
            answerKey = mapOf("1" to listOf("A"), "2" to listOf("B"))
        )
        val enSpec = SheetSpec.fromQuiz(enNameIdQuiz)
        val enBmp = TemplateExporter.renderSheetPngBitmap(enNameIdQuiz, widthPx = 1004)
        val enLeftInk = countVeryDarkTextPixelsInFrameBand(
            enBmp, enSpec, 0.065f, 0.28f, 0.015f, enSpec.headerBottomV - 0.015f
        )
        val enRightInk = countVeryDarkTextPixelsInFrameBand(
            enBmp, enSpec, 0.72f, 0.935f, 0.015f, enSpec.headerBottomV - 0.015f
        )
        assertTrue("English OMR header must draw Name/ID labels on the left (left=$enLeftInk, right=$enRightInk)", enLeftInk > 25)
        assertEquals("English OMR header must not draw Name/ID labels on the right", 0, enRightInk)

        // End-to-end scan verification on a full Arabic RTL OMR sheet
        val fullArQuiz = QuizTemplate(
            id = "ar_omr_scan_1",
            title = "الفرض الأول",
            schoolName = "ثانوية النور",
            subject = "معلوماتية",
            examTime = "ساعة واحدة",
            questionCount = 10L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            templateCode = "QG-5577",
            omrFieldConfig = OmrFieldConfig(showScoreBox = true),
            answerKey = (1..10).associate { q ->
                q.toString() to listOf(listOf("A", "B", "C", "D")[(q - 1) % 4])
            }
        )
        val studentMarks = (1..10).associateWith { q ->
            listOf(listOf("A", "B", "C", "D")[(q - 1) % 4])
        }
        val simulatedPhoto = TemplateExporter.renderSimulatedFilledSheetBitmap(
            quiz = fullArQuiz,
            studentAnswers = studentMarks,
            tiltDegrees = 3.0f,
            addLightingGradient = true
        )
        val scanResult = OmrScannerEngine.scanBitmap(simulatedPhoto, SheetSpec.fromQuiz(fullArQuiz))
        assertEquals(ScanStatus.LOCKED_AND_GRADED, scanResult.status)
        val graded = OmrGrader.grade(fullArQuiz, scanResult.detectedAnswers)
        assertEquals(10, graded.correctCount)
    }

    @Test
    fun `omr field toggles hide disabled header sections and host portal exposes customization controls`() {
        val hiddenCfg = OmrFieldConfig(
            showTitle = false,
            showSchoolName = false,
            showCode = false,
            showSubject = false,
            showExamTime = false,
            showQuestionSummary = false,
            showStudentName = false,
            showStudentId = false,
            showScoreBox = false,
            showColumnHeaders = false
        )
        val quiz = QuizTemplate(
            id = "omr_hidden_hdr_1",
            title = "Hidden Header Test",
            schoolName = "Hidden School",
            subject = "Math",
            examTime = "60 min",
            questionCount = 5L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            templateCode = "QG-9900",
            omrFieldConfig = hiddenCfg,
            questionContents = mapOf(
                "1" to ExamQuestionContent(prompt = "سؤال تجريبي باللغة العربية")
            ),
            answerKey = mapOf("1" to listOf("A"))
        )
        val spec = SheetSpec.fromQuiz(
            quiz = quiz,
            fallbackSchoolName = "Fallback School",
            fallbackSubject = "Fallback Sub",
            fallbackExamTime = "1 hour",
            arabicNumeralStyle = ArabicNumeralStyle.WESTERN
        )
        assertTrue("Arabic question content should enable RTL spec detection", spec.hasArabicContent)

        val bmp = TemplateExporter.renderSheetPngBitmap(quiz, widthPx = 900)
        val dims = spec.stripDimensionsCm
        val marginX = bmp.width * (dims.marginCm / dims.totalWidthCm)
        val marginY = bmp.height * (dims.marginCm / dims.totalHeightCm)
        val fw = bmp.width - 2f * marginX
        val fh = bmp.height - 2f * marginY
        val x0 = (marginX + 0.062f * fw).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (marginX + 0.938f * fw).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (marginY + 0.012f * fh).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (marginY + (spec.headerBottomV - 0.008f) * fh).toInt().coerceIn(y0 + 1, bmp.height)
        var darkPixels = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val px = bmp.getPixel(x, y)
                val lum = (Color.red(px) + Color.green(px) + Color.blue(px)) / 3
                if (lum < 140) darkPixels++
            }
        }
        assertEquals("Disabled OMR header fields must leave interior header area blank", 0, darkPixels)

        val html = com.example.server.HostPortalHtml.PORTAL_HTML
        assertTrue(html.contains("id=\"omrShowSchool\""))
        assertTrue(html.contains("id=\"omrShowSubject\""))
        assertTrue(html.contains("id=\"omrShowTime\""))
        assertTrue(html.contains("id=\"omrShowStudentName\""))
        assertTrue(html.contains("id=\"omrShowStudentId\""))
        assertTrue(html.contains("id=\"omrShowScoreBox\""))
        assertTrue(html.contains("id=\"omrShowCurriculum\""))
        assertTrue(html.contains("id=\"chkSaveLayoutDefault\""))
        assertTrue(html.contains("applyOmrPreset("))
        assertTrue(html.contains("onOmrFieldChanged()"))
        assertTrue(html.contains("9.5"))
    }

    @Test
    fun `word docx omits curriculum by default and renders customized header grid labels`() {
        val customPlacements = linkedMapOf(
            ExamLabelId.SCHOOL_NAME to ExamLabelZone.HEADER_TOP_RIGHT,
            ExamLabelId.EXAM_TITLE to ExamLabelZone.HEADER_TOP_CENTER,
            ExamLabelId.TEMPLATE_CODE to ExamLabelZone.HEADER_TOP_LEFT,
            ExamLabelId.SUBJECT to ExamLabelZone.HEADER_MID_RIGHT,
            ExamLabelId.EXAM_TIME to ExamLabelZone.HEADER_MID_LEFT,
            ExamLabelId.SCORE_BOX to ExamLabelZone.HEADER_MID_CENTER,
            ExamLabelId.STUDENT_NAME to ExamLabelZone.HEADER_BOT_RIGHT,
            ExamLabelId.STUDENT_ID to ExamLabelZone.HEADER_BOT_LEFT,
            ExamLabelId.PAGE_NUMBER to ExamLabelZone.FOOTER_LEFT
        )
        val arQuiz = QuizTemplate(
            id = "docx_default_curr_off",
            title = "الفرض الثاني",
            schoolName = "ثانوية الشهداء",
            subject = "الرياضيات",
            curriculum = "المنهاج الجزائري",
            examTime = "1.5 hours",
            questionCount = 2L,
            choicesPerQuestion = 3L,
            templateCode = "QG-7788",
            labelPlacements = customPlacements,
            omrFieldConfig = OmrFieldConfig(
                showScoreBox = true,
                showCurriculum = false,
                customNameLabel = "المترشح"
            ),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "احسب قيمة X",
                    optionTexts = mapOf("A" to "1", "B" to "2", "C" to "3")
                )
            ),
            answerKey = mapOf("1" to listOf("B"), "2" to listOf("A"))
        )

        val bytes = WordDocxExporter.renderExamDocxBytes(
            quiz = arQuiz,
            includeOmrSheetImage = false,
            includeAnswerKeyPage = false
        )
        var docXml = ""
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    docXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        assertTrue("Word DOCX must omit 'المنهج:' by default when showCurriculum=false", !docXml.contains("المنهج:"))
        assertTrue("Word DOCX must omit 'المنهاج الجزائري' when showCurriculum=false", !docXml.contains("المنهاج الجزائري"))
        assertTrue(docXml.contains("ثانوية الشهداء"))
        assertTrue(docXml.contains("الرياضيات"))
        assertTrue(docXml.contains("ساعة ونصف"))
        assertTrue(docXml.contains("المترشح:"))
        assertTrue(docXml.contains("الفرض الثاني"))

        // Also verify TemplateExporter PDF/bitmap exam document respects omrFieldConfig without error
        val hiddenTitleCfg = OmrFieldConfig(
            showTitle = false,
            showSchoolName = true,
            showSubject = true,
            showExamTime = false,
            showCurriculum = false,
            customNameLabel = "Candidate Name"
        )
        val enQuiz = QuizTemplate(
            id = "pdf_cfg_test",
            title = "Hidden Title Exam",
            schoolName = "Alpha High",
            subject = "Physics",
            curriculum = "Hidden Curriculum",
            examTime = "2 hours",
            questionCount = 2L,
            choicesPerQuestion = 4L,
            templateCode = "PHY-101",
            omrFieldConfig = hiddenTitleCfg,
            questionContents = mapOf("1" to ExamQuestionContent("What is F=ma?")),
            answerKey = mapOf("1" to listOf("A"), "2" to listOf("B"))
        )
        val pages = TemplateExporter.renderExamDocumentPages(
            quiz = enQuiz,
            includeOmrSheetPage = false,
            includeAnswerKeyPage = false,
            fallbackCurriculum = "Default Fallback Curriculum",
            pageWidth = 650
        )
        assertEquals(1, pages.size)
        assertTrue(pages[0].width == 650)
    }

    @Test
    fun `reusable layout templates and default upcoming layout persist across viewModel room and host server`(): Unit = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE).edit().clear().apply()

        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        val collectors = listOf(launch(Dispatchers.Main) { vm.quizzesState.collect {} })

        try {
            val customPlacements = defaultExamLabelPlacements(rtl = true).toMutableMap().apply {
                this[ExamLabelId.SCHOOL_NAME] = ExamLabelZone.HEADER_TOP_CENTER
            }
            val customCfg = OmrFieldConfig(
                showSchoolName = true,
                showSubject = true,
                showExamTime = false,
                showScoreBox = true,
                showCurriculum = false,
                customNameLabel = "Student Full Name"
            )
            val baseQuiz = QuizTemplate(
                title = "Exam One",
                questionCount = 5L,
                choicesPerQuestion = 4L,
                examPageCount = 2,
                examColumnCount = 2,
                omrWidthCm = 9.5f,
                omrPlacement = OmrBoxPlacement.BOTTOM_LEFT.name,
                labelPlacements = customPlacements,
                omrFieldConfig = customCfg,
                answerKey = (1..5).associate { it.toString() to listOf("A") }
            )

            // Codec round-trip verification
            val encoded = JsonMapCodec.encodeExamLayoutTemplate(baseQuiz.toLayoutTemplate("t1", "Two-Column RTL"))
            val decoded = JsonMapCodec.decodeExamLayoutTemplate(encoded)!!
            assertEquals("Two-Column RTL", decoded.name)
            assertEquals(9.5f, decoded.omrWidthCm, 0.01f)
            assertEquals(2, decoded.examColumnCount)
            assertEquals(OmrBoxPlacement.BOTTOM_LEFT.name, decoded.omrPlacement)
            assertEquals(ExamLabelZone.HEADER_TOP_CENTER, decoded.labelPlacements[ExamLabelId.SCHOOL_NAME])
            assertEquals(true, decoded.omrFieldConfig.showScoreBox)
            assertEquals(false, decoded.omrFieldConfig.showCurriculum)

            // Save layout for Exam One AND set as default for all upcoming exams
            val savedOneDeferred = CompletableDeferred<QuizTemplate>()
            vm.saveExamLayout(baseQuiz, setAsDefaultForUpcoming = true) { savedOneDeferred.complete(it) }
            val savedOne = withTimeout(5000L) { savedOneDeferred.await() }
            assertEquals(9.5f, savedOne.omrWidthCm, 0.01f)
            assertNotNull(vm.defaultExamLayout.value)
            assertEquals(2, vm.defaultExamLayout.value!!.examColumnCount)

            // Save a named reusable layout template
            vm.saveReusableLayoutTemplate("Compact Physics Layout", savedOne, alsoSetDefault = false)
            assertEquals(1, vm.savedLayoutTemplates.value.size)
            assertEquals("Compact Physics Layout", vm.savedLayoutTemplates.value.first().name)

            // Create a second quiz with default layout via server API without explicit layout fields
            val port = server.start(port = 0, pinEnabled = false).getOrThrow()
            val createConn = (URL("http://127.0.0.1:$port/api/quizzes").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = JSONObject().apply {
                put("title", "Upcoming Exam Two")
                put("questionCount", 4)
                put("choicesPerQuestion", 4)
            }.toString()
            createConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            assertEquals(201, createConn.responseCode)
            val createdResp = JSONObject(createConn.inputStream.bufferedReader().readText())
            createConn.disconnect()

            val quizTwoId = createdResp.getString("id")
            val quizTwo = repo.getQuizById(quizTwoId)!!
            assertEquals(2, quizTwo.examColumnCount)
            assertEquals(9.5f, quizTwo.omrWidthCm, 0.01f)
            assertEquals(OmrBoxPlacement.BOTTOM_LEFT.name, quizTwo.omrPlacement)
            assertEquals(true, quizTwo.effectiveOmrFieldConfig().showScoreBox)

            // Test applying a modified layout to all existing exams via ViewModel
            val newLayout = decoded.copy(examColumnCount = 1, omrWidthCm = 8.0f)
            val applyDone = CompletableDeferred<Int>()
            vm.applyLayoutToAllExams(newLayout) { applyDone.complete(it) }
            val updatedCount = withTimeout(5000L) { applyDone.await() }
            assertEquals(2, updatedCount)
            assertEquals(1, repo.getQuizById(quizTwoId)!!.examColumnCount)
            assertEquals(8.0f, repo.getQuizById(quizTwoId)!!.omrWidthCm, 0.01f)

            // Test /api/settings exposes defaultLayout and savedLayoutTemplates
            val settingsConn = (URL("http://127.0.0.1:$port/api/settings").openConnection() as HttpURLConnection)
            assertEquals(200, settingsConn.responseCode)
            val settingsJson = JSONObject(settingsConn.inputStream.bufferedReader().readText())
            settingsConn.disconnect()
            assertTrue(settingsJson.has("defaultLayout"))
            assertEquals(1, settingsJson.getJSONArray("savedLayoutTemplates").length())
        } finally {
            collectors.forEach { it.cancel() }
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `word docx renders header placeholders when blank, ordered alphabetical lists per question, and footer`() {
        val quiz = QuizTemplate(
            id = "docx_ordered_hdr_1",
            title = "Midterm Evaluation",
            schoolName = "",
            subject = "",
            examTime = "",
            questionCount = 2L,
            choicesPerQuestion = 3L,
            templateCode = "MTH-202",
            omrFieldConfig = OmrFieldConfig(
                showSchoolName = true,
                showSubject = true,
                showExamTime = true,
                showTitle = true,
                showStudentName = true,
                showScoreBox = true
            ),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "What is 2 + 2?",
                    optionTexts = mapOf("A" to "3", "B" to "4", "C" to "5")
                ),
                "2" to ExamQuestionContent(
                    prompt = "What is 3 x 3?",
                    optionTexts = mapOf("A" to "6", "B" to "9", "C" to "12")
                )
            ),
            answerKey = mapOf("1" to listOf("B"), "2" to listOf("B"))
        )

        val bytes = WordDocxExporter.renderExamDocxBytes(
            quiz = quiz,
            includeOmrSheetImage = false,
            includeAnswerKeyPage = false
        )
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.name.endsWith(".png")) {
                    entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }

        val docXml = entries["word/document.xml"].orEmpty()
        val numberingXml = entries["word/numbering.xml"].orEmpty()
        val footerXml = entries["word/footer1.xml"].orEmpty()
        val contentTypes = entries["[Content_Types].xml"].orEmpty()

        // Blank school/subject/examTime render clean underline header placeholders when enabled
        assertTrue("Header should include School placeholder", docXml.contains("School: ______________________"))
        assertTrue("Header should include Subject placeholder", docXml.contains("Subject: ________________"))
        assertTrue("Header should include Time placeholder", docXml.contains("Time: ____________"))
        assertTrue("Header should include fixed table layout", docXml.contains("""<w:tblLayout w:type="fixed"/>"""))

        // Ordered alphabetical lists restart per question (numId=1 and numId=2)
        assertTrue(numberingXml.contains("""w:val="upperLetter""""))
        assertTrue(numberingXml.contains("""<w:num w:numId="1">"""))
        assertTrue(numberingXml.contains("""<w:num w:numId="2">"""))
        assertTrue(numberingXml.contains("""<w:startOverride w:val="1"/>"""))
        assertTrue(docXml.contains("""<w:numId w:val="1"/>"""))
        assertTrue(docXml.contains("""<w:numId w:val="2"/>"""))

        // Footer and content types include page numbers
        assertTrue(footerXml.contains("MTH-202"))
        assertTrue(footerXml.contains("""w:instr=" PAGE """))
        assertTrue(footerXml.contains("""w:instr=" NUMPAGES """))
        assertTrue(contentTypes.contains("/word/numbering.xml"))
        assertTrue(contentTypes.contains("/word/footer1.xml"))

        // When header fields are disabled, placeholders are omitted
        val hiddenQuiz = quiz.copy(
            omrFieldConfig = OmrFieldConfig(
                showSchoolName = false,
                showSubject = false,
                showExamTime = false
            )
        )
        val hiddenBytes = WordDocxExporter.renderExamDocxBytes(
            quiz = hiddenQuiz,
            includeOmrSheetImage = false,
            includeAnswerKeyPage = false
        )
        var hiddenDocXml = ""
        ZipInputStream(ByteArrayInputStream(hiddenBytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (e.name == "word/document.xml") {
                    hiddenDocXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                e = zis.nextEntry
            }
        }
        assertTrue(!hiddenDocXml.contains("School: ______________________"))
        assertTrue(!hiddenDocXml.contains("Subject: ________________"))
        assertTrue(!hiddenDocXml.contains("Time: ____________"))
    }

    @Test
    fun `exam history records lifecycle events and enhanced batch controls work end to end`() = runWithMainDispatcher {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE).edit().clear().apply()

        val db = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalOptiGradeRepository(db.optiGradeDao())
        val server = MobileHostServer(repo, context)
        val (vmStore, vm) = createTestViewModel(context, repo, server)
        val collectors = listOf(
            launch(Dispatchers.Main) { vm.quizzesState.collect {} },
            launch(Dispatchers.Main) { vm.resultsState.collect {} },
            launch(Dispatchers.Main) { vm.examHistoryState.collect {} }
        )

        val badPhoto = java.io.File(context.cacheDir, "batch_bad_sheet_test.png")
        try {
            // 1. Create exam -> CREATED history logged
            val baseQuiz = QuizTemplate(
                title = "History Physics Exam",
                schoolName = "Science Academy",
                subject = "Physics",
                questionCount = 4L,
                choicesPerQuestion = 4L,
                templateCode = "HIST-101",
                answerKey = (1..4).associate { it.toString() to listOf("A") }
            )
            val savedDeferred = CompletableDeferred<QuizTemplate>()
            vm.saveOrUpdateQuiz(baseQuiz) { savedDeferred.complete(it) }
            val savedQuiz = withTimeout(5000L) { savedDeferred.await() }

            val afterCreate = withTimeout(5000L) {
                vm.examHistoryState.first {
                    it is UiState.Success && it.data.any { e -> e.eventType == ExamHistoryEventType.CREATED }
                }
            } as UiState.Success
            assertEquals("HIST-101", afterCreate.data.first { it.eventType == ExamHistoryEventType.CREATED }.templateCode)

            // 2. Update exam -> UPDATED history logged
            val updatedDeferred = CompletableDeferred<QuizTemplate>()
            vm.saveOrUpdateQuiz(savedQuiz.copy(title = "History Physics Exam v2")) { updatedDeferred.complete(it) }
            val updatedQuiz = withTimeout(5000L) { updatedDeferred.await() }
            withTimeout(5000L) {
                vm.examHistoryState.first {
                    it is UiState.Success && it.data.any { e -> e.eventType == ExamHistoryEventType.UPDATED }
                }
            }

            // 3. Single scan & commit -> SINGLE_SCAN history logged
            val sheetBmp = TemplateExporter.renderSimulatedFilledSheetBitmap(
                quiz = updatedQuiz,
                studentAnswers = (1..4).associateWith { listOf("A") },
                tiltDegrees = 0f,
                addLightingGradient = false
            )
            vm.processBitmapForGrading(sheetBmp, updatedQuiz)
            withTimeout(5000L) { vm.pendingReview.first { it != null } }
            vm.updatePendingStudentInfo("Nadia Benali", "NB-01")
            vm.commitPendingScanResult()
            withTimeout(5000L) {
                vm.examHistoryState.first {
                    it is UiState.Success && it.data.any { e -> e.eventType == ExamHistoryEventType.SINGLE_SCAN }
                }
            }

            // 4. Launch batch scan, test pause/resume, failed item clear, and batch commit analytics -> BATCH_SCAN history logged
            vm.launchBatchScanForQuiz(updatedQuiz.id)
            assertTrue(vm.isBatchMode.value)
            assertTrue(!vm.isBatchPaused.value)
            vm.setBatchPaused(true)
            assertTrue(vm.isBatchPaused.value)
            vm.setBatchPaused(false)
            assertTrue(!vm.isBatchPaused.value)

            // Enqueue one blank/unreadable photo URI to verify FAILED + retry + removeFailedBatchItems
            val blankBmp = Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888)
            blankBmp.eraseColor(Color.WHITE)
            java.io.FileOutputStream(badPhoto).use { blankBmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
            blankBmp.recycle()

            vm.enqueuePhotoUrisForBatch(context, listOf(android.net.Uri.fromFile(badPhoto)), updatedQuiz)
            val withFailed = withTimeout(10000L) {
                vm.batchQueue.first { q -> q.any { it.status == BatchItemStatus.FAILED } }
            }
            val failedItem = withFailed.first { it.status == BatchItemStatus.FAILED }
            assertTrue(java.io.File(failedItem.imagePath).isFile)
            assertNotNull(failedItem.thumbnail)
            vm.retryFailedBatchItem(failedItem.id)
            withTimeout(10000L) {
                vm.batchQueue.first { q -> q.any { it.id == failedItem.id && it.status == BatchItemStatus.FAILED } }
            }
            vm.removeFailedBatchItems()
            assertTrue(vm.batchQueue.value.none { it.status == BatchItemStatus.FAILED })

            // Enqueue 2 valid simulated sheets and commit batch
            vm.enqueueSampleScanInBatch(updatedQuiz)
            vm.enqueueSampleScanInBatch(updatedQuiz)
            withTimeout(15000L) {
                vm.batchQueue.first { q ->
                    q.size == 2 && q.all { it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK }
                }
            }
            val batchCommitDeferred = CompletableDeferred<Int>()
            vm.commitBatchQueueToAnalytics(updatedQuiz.id) { batchCommitDeferred.complete(it) }
            val committed = withTimeout(5000L) { batchCommitDeferred.await() }
            assertEquals(2, committed)

            val withBatchHistory = withTimeout(5000L) {
                vm.examHistoryState.first {
                    it is UiState.Success && it.data.any { e -> e.eventType == ExamHistoryEventType.BATCH_SCAN }
                }
            } as UiState.Success
            val batchEntry = withBatchHistory.data.first { it.eventType == ExamHistoryEventType.BATCH_SCAN }
            assertEquals(2, batchEntry.sheetsProcessed)
            assertNotNull(batchEntry.meanPercentage)
            assertNotNull(batchEntry.passRate)

            // 5. Delete one entry and clear history
            vm.deleteExamHistoryEntry(batchEntry.id)
            withTimeout(5000L) {
                vm.examHistoryState.first {
                    it is UiState.Success && it.data.none { e -> e.id == batchEntry.id }
                }
            }
            vm.clearExamHistory()
            val clearedState = withTimeout(5000L) {
                vm.examHistoryState.first { it is UiState.Success && it.data.isEmpty() }
            } as UiState.Success
            assertTrue(clearedState.data.isEmpty())
        } finally {
            badPhoto.delete()
            collectors.forEach { it.cancel() }
            vmStore.clear()
            server.stop()
            db.close()
        }
    }

    @Test
    fun `backup codec roundtrips full optigrade snapshot and rejects malformed or oversized payloads`() {
        val customType = CustomQuestionType(
            id = "ct_backup_1",
            name = "Multi (5)",
            optionLabels = listOf("A", "B", "C", "D", "E"),
            allowMultiple = true
        )
        val cls = SchoolClass(
            id = "cls_backup_1",
            name = "2nd Year CS",
            subject = "Algorithms",
            academicYear = "2026",
            studentCount = 1L
        )
        val student = RosterStudent(
            id = "stu_backup_1",
            classId = cls.id,
            className = cls.name,
            fullName = "Amina Mansouri",
            studentCode = "2026-42",
            notes = "Group B"
        )
        val orphanStudent = RosterStudent(
            id = "stu_orphan",
            classId = "nonexistent_class",
            className = "Ghost",
            fullName = "Orphan"
        )
        val quiz = QuizTemplate(
            id = "quiz_backup_1",
            title = "Data Structures Midterm",
            subject = "CS-204",
            schoolName = "Al-Noor Institute",
            curriculum = "University CS",
            examTime = "90 min",
            questionCount = 2L,
            choicesPerQuestion = 4L,
            columnsCount = 1L,
            scoringMode = ScoringMode.PARTIAL_CREDIT.name,
            pointsPerQuestion = 2.0,
            templateCode = "QG-8181",
            questionTypes = mapOf("1" to QuestionType.SINGLE_CHOICE.name, "2" to CUSTOM_QUESTION_TYPE_PREFIX + customType.id),
            answerKey = mapOf("1" to listOf("B"), "2" to listOf("A", "E")),
            questionContents = mapOf(
                "1" to ExamQuestionContent(
                    prompt = "Time complexity of binary search?",
                    optionTexts = mapOf("A" to "O(n)", "B" to "O(log n)", "C" to "O(n^2)", "D" to "O(1)")
                )
            ),
            examPageCount = 2,
            examColumnCount = 1,
            omrPlacement = OmrBoxPlacement.TOP_RIGHT.name,
            omrWidthCm = 8.5f,
            omrFieldConfig = OmrFieldConfig(showSchoolName = true, showCurriculum = true)
        )
        val result = OmrGrader.toScanResult(
            quiz = quiz,
            studentName = student.fullName,
            studentCode = student.studentCode,
            answers = mapOf(1 to listOf("B"), 2 to listOf("A", "E")),
            confidence = 0.94,
            classId = cls.id,
            className = cls.name,
            studentId = student.id,
            existingId = "res_backup_1"
        )
        val orphanResult = OmrGrader.toScanResult(
            quiz = quiz.copy(id = "nonexistent_quiz"),
            studentName = "Orphan",
            studentCode = "999",
            answers = emptyMap(),
            confidence = 0.5,
            existingId = "res_orphan"
        )
        val history = ExamHistoryEntry(
            id = "hist_backup_1",
            quizId = quiz.id,
            quizTitle = quiz.title,
            templateCode = quiz.templateCode,
            subject = quiz.subject,
            schoolName = quiz.schoolName,
            eventType = ExamHistoryEventType.BATCH_SCAN,
            className = cls.name,
            sheetsProcessed = 1,
            meanPercentage = 100.0,
            passRate = 100.0,
            details = "Batch synced"
        )
        val prefsSnapshot = OptiGradeBackupPreferencesSnapshot(
            isArabic = true,
            arabicNumeralStyle = ArabicNumeralStyle.EASTERN.name,
            themeMode = AppThemeMode.DARK.name,
            defaultScoringMode = ScoringMode.ALL_OR_NOTHING.name,
            defaultPointsPerQuestion = 1.5,
            defaultSchoolName = "Al-Noor Institute",
            defaultSubject = "Algorithms",
            defaultCurriculum = "Algerian",
            defaultExamTime = "2 hours",
            examTimePresets = listOf("1 hour", "2 hours"),
            defaultExamLayout = ExamLayoutTemplate(name = "Default", examPageCount = 2, examColumnCount = 2),
            savedLayoutTemplates = listOf(ExamLayoutTemplate(id = "tpl_1", name = "2-Col RTL"))
        )

        val snapshot = OptiGradeBackupSnapshot(
            customTypes = listOf(customType),
            quizzes = listOf(quiz),
            schoolClasses = listOf(cls),
            rosterStudents = listOf(student, orphanStudent),
            scanResults = listOf(result, orphanResult),
            examHistory = listOf(history),
            preferences = prefsSnapshot
        )

        val encoded = OptiGradeBackupCodec.encodeSnapshot(snapshot)
        val decoded = OptiGradeBackupCodec.decodeSnapshot(encoded).getOrThrow()

        assertEquals(1, decoded.customTypes.size)
        assertEquals(customType.name, decoded.customTypes.first().name)
        assertEquals(1, decoded.schoolClasses.size)
        assertEquals(1, decoded.rosterStudents.size)
        assertEquals(student.fullName, decoded.rosterStudents.first().fullName)
        assertEquals(1, decoded.quizzes.size)
        assertEquals(quiz.questionContents["1"]?.prompt, decoded.quizzes.first().questionContents["1"]?.prompt)
        assertEquals(1, decoded.scanResults.size)
        assertEquals(result.score, decoded.scanResults.first().score, 0.001)
        assertEquals(1, decoded.examHistory.size)
        assertEquals(ExamHistoryEventType.BATCH_SCAN, decoded.examHistory.first().eventType)
        assertEquals(true, decoded.preferences?.isArabic)
        assertEquals(ArabicNumeralStyle.EASTERN.name, decoded.preferences?.arabicNumeralStyle)
        assertEquals(AppThemeMode.DARK.name, decoded.preferences?.themeMode)
        assertEquals("Al-Noor Institute", decoded.preferences?.defaultSchoolName)
        assertEquals(1, decoded.preferences?.savedLayoutTemplates?.size)

        // Malformed / invalid backups must fail gracefully
        assertTrue(OptiGradeBackupCodec.decodeSnapshot("{not-valid").isFailure)
        assertTrue(OptiGradeBackupCodec.decodeSnapshot("""{"app":"OtherApp","schemaVersion":1}""").isFailure)
        assertTrue(OptiGradeBackupCodec.decodeSnapshot("""{"app":"OptiGrade","schemaVersion":99}""").isFailure)
        assertTrue(OptiGradeBackupCodec.decodeSnapshot("x".repeat(OptiGradeBackupCodec.MAX_BACKUP_BYTES + 1)).isFailure)
    }

    @Test
    fun `local room repository atomically restores backup snapshot and refreshes student counts`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbSource = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dbTarget = Room.inMemoryDatabaseBuilder(context, OptiGradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repoSource = LocalOptiGradeRepository(dbSource.optiGradeDao())
        val repoTarget = LocalOptiGradeRepository(dbTarget.optiGradeDao())

        try {
            val ctId = repoSource.saveCustomQuestionType(
                CustomQuestionType(name = "Custom-5", optionLabels = listOf("A", "B", "C", "D", "E"))
            ).getOrThrow()
            val clsId = repoSource.saveClass(SchoolClass(name = "Grade 11-B", subject = "Physics")).getOrThrow()
            repoSource.saveStudent(
                RosterStudent(classId = clsId, fullName = "Youssef Ali", studentCode = "S101")
            ).getOrThrow()
            repoSource.saveStudent(
                RosterStudent(classId = clsId, fullName = "Salma Karim", studentCode = "S102")
            ).getOrThrow()

            val quizId = repoSource.saveQuiz(
                QuizTemplate(
                    title = "Mechanics Exam",
                    subject = "PHY-11",
                    questionCount = 2L,
                    choicesPerQuestion = 4L,
                    columnsCount = 1L,
                    scoringMode = ScoringMode.ALL_OR_NOTHING.name,
                    pointsPerQuestion = 5.0,
                    templateCode = "QG-7733",
                    answerKey = mapOf("1" to listOf("A"), "2" to listOf("C"))
                )
            ).getOrThrow()
            val savedQuiz = repoSource.getQuizById(quizId)!!

            repoSource.saveScanResult(
                OmrGrader.toScanResult(
                    quiz = savedQuiz,
                    studentName = "Youssef Ali",
                    studentCode = "S101",
                    answers = mapOf(1 to listOf("A"), 2 to listOf("C")),
                    confidence = 0.97,
                    classId = clsId,
                    className = "Grade 11-B"
                )
            ).getOrThrow()
            repoSource.saveScanResult(
                OmrGrader.toScanResult(
                    quiz = savedQuiz,
                    studentName = "Salma Karim",
                    studentCode = "S102",
                    answers = mapOf(1 to listOf("B"), 2 to listOf("C")),
                    confidence = 0.92,
                    classId = clsId,
                    className = "Grade 11-B"
                )
            ).getOrThrow()
            repoSource.recordExamHistory(
                ExamHistoryEntry(
                    quizId = quizId,
                    quizTitle = savedQuiz.title,
                    templateCode = savedQuiz.templateCode,
                    eventType = ExamHistoryEventType.BATCH_SCAN,
                    sheetsProcessed = 2,
                    meanPercentage = 75.0,
                    passRate = 100.0
                )
            ).getOrThrow()

            val exported = repoSource.exportDatabaseBackupSnapshot()
            val json = OptiGradeBackupCodec.encodeSnapshot(exported)
            val decoded = OptiGradeBackupCodec.decodeSnapshot(json).getOrThrow()

            val counts = repoTarget.restoreBackupSnapshot(decoded).getOrThrow()
            assertEquals(1, counts.customTypesCount)
            assertEquals(1, counts.classesCount)
            assertEquals(2, counts.studentsCount)
            assertEquals(1, counts.quizzesCount)
            assertEquals(2, counts.resultsCount)
            assertEquals(1, counts.historyCount)

            assertEquals(ctId, repoTarget.getAllCustomQuestionTypesOnce().first().id)
            assertEquals(2L, repoTarget.getAllClassesOnce().first().studentCount)
            assertEquals(2L, repoTarget.getQuizById(quizId)!!.studentCount)
            assertEquals(2, repoTarget.getResultsForQuizOnce(quizId).size)
            assertEquals(1, repoTarget.getAllExamHistoryOnce().size)
        } finally {
            dbSource.close()
            dbTarget.close()
        }
    }

    @Test
    fun `google drive backup client handles userinfo lookup search create patch and download over http`() = runBlocking {
        var storedFileContent: String? = null
        var lastUploadMethod: String? = null
        var sawBearerToken = false

        val serverSocket = ServerSocket(0)
        val baseUrl = "http://127.0.0.1:${serverSocket.localPort}"
        val running = AtomicBoolean(true)

        val serverThread = Thread {
            while (running.get()) {
                val sock = runCatching { serverSocket.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { client ->
                        val input = client.getInputStream()
                        val headerBuf = StringBuilder()
                        var contentLength = 0
                        while (true) {
                            val line = buildString {
                                while (true) {
                                    val b = input.read()
                                    if (b == -1 || b == '\n'.code) break
                                    if (b != '\r'.code) append(b.toChar())
                                }
                            }
                            if (line.isEmpty()) break
                            headerBuf.appendLine(line)
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                            }
                        }
                        val headerText = headerBuf.toString()
                        val requestLine = headerText.lineSequence().firstOrNull().orEmpty()
                        val parts = requestLine.split(" ")
                        val method = parts.getOrNull(0).orEmpty()
                        val path = parts.getOrNull(1).orEmpty()
                        if (headerText.contains("Authorization: Bearer test-token-123", ignoreCase = true)) {
                            sawBearerToken = true
                        }
                        val bodyBytes = if (contentLength > 0) {
                            val buf = ByteArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = input.read(buf, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                            buf
                        } else {
                            ByteArray(0)
                        }
                        val bodyStr = String(bodyBytes, StandardCharsets.UTF_8)

                        val (status, respContentType, respBody) = when {
                            method == "GET" && path.startsWith("/userinfo") -> {
                                Triple("200 OK", "application/json", """{"email":"teacher@school.edu"}""")
                            }
                            method == "GET" && path.startsWith("/drive/v3/files?") -> {
                                val filesJson = if (storedFileContent == null) {
                                    """{"files":[]}"""
                                } else {
                                    """{"files":[{"id":"drv_file_1","name":"optigrade_cloud_backup_v1.json","modifiedTime":"2026-11-29T10:00:00Z","size":"${storedFileContent!!.length}"}]}"""
                                }
                                Triple("200 OK", "application/json", filesJson)
                            }
                            (method == "POST" || method == "PATCH") && path.startsWith("/upload/drive/v3/files") -> {
                                lastUploadMethod = method
                                val jsonStart = bodyStr.indexOf("""{"app":"OptiGrade"""")
                                val jsonEnd = bodyStr.lastIndexOf('}')
                                if (jsonStart >= 0 && jsonEnd > jsonStart) {
                                    storedFileContent = bodyStr.substring(jsonStart, jsonEnd + 1)
                                }
                                val sz = storedFileContent?.length ?: 0
                                Triple(
                                    "200 OK",
                                    "application/json",
                                    """{"id":"drv_file_1","name":"optigrade_cloud_backup_v1.json","modifiedTime":"2026-11-29T10:01:00Z","size":"$sz"}"""
                                )
                            }
                            method == "GET" && path.startsWith("/drive/v3/files/drv_file_1") -> {
                                val content = storedFileContent.orEmpty()
                                Triple("200 OK", "application/json", content)
                            }
                            else -> Triple("404 Not Found", "text/plain", "Not Found")
                        }

                        val out = client.getOutputStream()
                        val respBytes = respBody.toByteArray(StandardCharsets.UTF_8)
                        val headers = "HTTP/1.1 $status\r\nContent-Type: $respContentType\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                        out.write(respBytes)
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val client = GoogleDriveBackupClient(
                driveApiBaseUrl = "$baseUrl/drive/v3",
                driveUploadBaseUrl = "$baseUrl/upload/drive/v3",
                userInfoUrl = "$baseUrl/userinfo"
            )

            assertEquals("teacher@school.edu", client.fetchAccountEmail("test-token-123"))
            assertTrue(sawBearerToken)

            assertNull(client.findLatestBackupFile("test-token-123").getOrThrow())

            val sampleSnapshot = OptiGradeBackupSnapshot(
                quizzes = listOf(QuizTemplate(id = "q_drv_1", title = "Biology Quiz", questionCount = 5L))
            )
            val payloadBytes = OptiGradeBackupCodec.encodeSnapshot(sampleSnapshot)
                .toByteArray(StandardCharsets.UTF_8)

            val createdMeta = client.uploadBackup("test-token-123", payloadBytes, existingFileId = null).getOrThrow()
            assertEquals("drv_file_1", createdMeta.fileId)
            assertEquals("POST", lastUploadMethod)

            val foundMeta = client.findLatestBackupFile("test-token-123").getOrThrow()
            assertNotNull(foundMeta)
            assertEquals("drv_file_1", foundMeta!!.fileId)

            val updatedBytes = OptiGradeBackupCodec.encodeSnapshot(
                sampleSnapshot.copy(
                    quizzes = listOf(QuizTemplate(id = "q_drv_1", title = "Biology Quiz v2", questionCount = 10L))
                )
            ).toByteArray(StandardCharsets.UTF_8)
            client.uploadBackup("test-token-123", updatedBytes, existingFileId = createdMeta.fileId).getOrThrow()
            assertEquals("PATCH", lastUploadMethod)

            val downloadedRaw = client.downloadBackup("test-token-123", createdMeta.fileId).getOrThrow()
            val decoded = OptiGradeBackupCodec.decodeSnapshot(downloadedRaw).getOrThrow()
            assertEquals("Biology Quiz v2", decoded.quizzes.first().title)
            assertFalse(OptiGradeBackupCodec.decodeSnapshot("corrupt").isSuccess)
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            serverThread.join(1000L)
        }
    }
}
