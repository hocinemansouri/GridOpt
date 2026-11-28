package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.analytics.AnalyticsCalculator
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.local.OptiGradeDatabase
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import com.example.i18n.ArStrings
import com.example.i18n.buildArabicStrings
import com.example.i18n.formatArabicNumerals
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.OmrGrader
import com.example.omr.OmrScannerEngine
import com.example.omr.OmrSheetGeometry
import com.example.omr.QuestionGradeStatus
import com.example.omr.ScanStatus
import com.example.omr.SheetSpec
import com.example.omr.TemplateExporter
import com.example.server.MobileHostServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.HttpURLConnection
import java.net.URL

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
    fun arabicHourExamTimePresetsAndCleanPdfRendering() = runBlocking {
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
        val vm = com.example.ui.OptiGradeViewModel(context, repo, server)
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
}
