package com.example.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.model.ArabicNumeralStyle
import java.util.Locale

@Immutable
class AppStrings(
    val isArabic: Boolean,
    val numeralStyle: ArabicNumeralStyle,
    val appTitle: String,
    val localBadge: String,
    val languageToggleLabel: String,
    val navQuizzes: String,
    val navClasses: String,
    val navScan: String,
    val navResults: String,
    val navReports: String,
    val navHost: String,
    val navSettings: String,
    val hostLive: String,
    val hostOff: String,

    // Quizzes Screen
    val quizzesHeading: String,
    val quizzesSubtitle: String,
    val noQuizzesTitle: String,
    val noQuizzesSubtitle: String,
    val createQuizTemplate: String,
    val newQuizTemplate: String,
    val editQuizTemplate: String,
    val quizTitleLabel: String,
    val subjectLabel: String,
    val ptsPerQuestion: String,
    val questionsLabel: String,
    val choicesLabel: String,
    val columnsLabel: String,
    val scoringRuleLabel: String,
    val defaultTypeForAll: String,
    val customTypesInSettings: String,
    val answerKeyHeading: String,
    val answerKeyHint: String,
    val expectedTextKeyPlaceholder: String,
    val saveAndGenerateTemplate: String,
    val updateTemplate: String,
    val saveAndGenerateExam: String,
    val updateAndGenerateExam: String,
    val cancel: String,
    val close: String,
    val delete: String,
    val deleteQuizTitle: String,
    val scanSheets: String,
    val pngPdf: String,
    val a4ExamPdf: String,
    val sheetTemplateTitle: String,
    val examDocumentTitle: String,
    val exportHelperText: String,
    val examDocHelperText: String,
    val savePng: String,
    val sharePng: String,
    val savePdf: String,
    val sharePdf: String,
    val saveA4Pdf: String,
    val shareA4Pdf: String,
    val includeOmrPage: String,
    val includeAnswerKeyPage: String,
    val pageOfFormat: String,
    val multiAnswerBadge: String,
    val mixedTypesBadge: String,
    val gradedUnit: String,
    val questionsShort: String,
    val writtenQuestionsBadge: String,

    // One-by-one Question Composer
    val questionsModeStepper: String,
    val questionsModeQuickKey: String,
    val usingSettingsDefaultsHint: String,
    val editInSettings: String,
    val questionPromptLabel: String,
    val questionPromptPlaceholder: String,
    val optionTextPlaceholder: String,
    val markCorrectHint: String,
    val prevQuestion: String,
    val nextQuestion: String,
    val addQuestionBtn: String,
    val questionOfFormat: String,

    // Template Layout & Label Placement Editor
    val editTemplateLayout: String,
    val templateEditorHeading: String,
    val templateEditorSubtitle: String,
    val examPagesLabel: String,
    val examPagesAuto: String,
    val examPagesUnit: String,
    val examColumnsLabel: String,
    val examColumnUnit: String,
    val labelPlacementTitle: String,
    val labelPlacementHint: String,
    val tapZoneToPlaceHint: String,
    val headerSectionLabel: String,
    val questionsBodyPreviewLabel: String,
    val footerSectionLabel: String,
    val hideSelectedLabel: String,
    val resetLtrPreset: String,
    val rtlArabicPreset: String,
    val saveTemplateLayout: String,
    val saveAndPreviewA4: String,
    val lblSchoolName: String,
    val lblExamTitle: String,
    val lblSubject: String,
    val lblExamTime: String,
    val lblTemplateCode: String,
    val lblStudentName: String,
    val lblStudentId: String,
    val lblScoreBox: String,
    val lblPageNumber: String,
    val hiddenZoneTag: String,
    val omrSectionTitle: String,
    val omrWidthLabel: String,
    val omrPlacementLabel: String,
    val omrPosTopRight: String,
    val omrPosTopLeft: String,
    val omrPosBottomRight: String,
    val omrPosBottomLeft: String,
    val omrPosOff: String,
    val omrStripSizePreviewFormat: String,

    // Theme Mode (Light / Dark / System)
    val appearanceSectionTitle: String,
    val themeLight: String,
    val themeDark: String,
    val themeSystem: String,
    val toggleThemeDesc: String,

    // Question Types & Scoring
    val typeSingleChoice: String,
    val typeMultiChoice3: String,
    val typeMultiChoice4: String,
    val typeYesNo: String,
    val typeTextAnswer: String,
    val yesLabel: String,
    val noLabel: String,
    val scoreExactMatch: String,
    val scorePartialCredit: String,
    val scoreNegativePenalty: String,

    // Settings & Custom Question Types
    val settingsHeading: String,
    val settingsSubtitle: String,
    val languageSectionTitle: String,
    val arabicNumeralsLabel: String,
    val numeralWesternLabel: String,
    val numeralEasternLabel: String,
    val examDefaultsTitle: String,
    val examDefaultsSubtitle: String,
    val schoolNameLabel: String,
    val schoolNamePlaceholder: String,
    val defaultSubjectLabel: String,
    val defaultSubjectPlaceholder: String,
    val examTimeLabel: String,
    val examTimePlaceholder: String,
    val defaultQuizSettingsTitle: String,
    val defaultPointsLabel: String,
    val builtInTypesTitle: String,
    val customTypesSectionTitle: String,
    val customTypesSubtitle: String,
    val createCustomType: String,
    val editCustomType: String,
    val customTypeNameLabel: String,
    val optionCountLabel: String,
    val optionLabelsField: String,
    val selectionRuleLabel: String,
    val singleAnswerRule: String,
    val multiAnswerRule: String,
    val previewLabel: String,
    val saveCustomType: String,
    val noCustomTypesTitle: String,
    val noCustomTypesSubtitle: String,
    val deleteCustomTypeTitle: String,

    // Scan Screen
    val createQuizFirstTitle: String,
    val createQuizFirstSubtitle: String,
    val goToQuizzes: String,
    val fourCornersLocked: String,
    val alignFourCorners: String,
    val pointCameraPrompt: String,
    val autoLockOn: String,
    val manualMode: String,
    val gradeNow: String,
    val cameraPermissionTitle: String,
    val cameraPermissionRationale: String,
    val enableCamera: String,
    val importPhoto: String,
    val testSheetCv: String,
    val instantGradeReview: String,
    val discard: String,
    val verifyLightMarksPrefix: String,
    val studentNameRequired: String,
    val studentIdLabel: String,
    val capturedSheetPhoto: String,
    val tapToEnlargeSheet: String,
    val showGradingOverlay: String,
    val tapBubblesToAdjust: String,
    val typeStudentTextAnswer: String,
    val saveResultLocally: String,
    val writtenAnswerSnapshot: String,
    val expectedKeyPrefix: String,
    val correctWord: String,
    val partialWord: String,
    val wrongWord: String,
    val blankWord: String,

    // Results Screen
    val studentResultsHeading: String,
    val activeQuizFilter: String,
    val allQuizzesFilter: String,
    val searchResultsPlaceholder: String,
    val noResultsTitle: String,
    val noResultsSubtitle: String,
    val openScanner: String,
    val deleteResultTitle: String,
    val sheetBreakdown: String,
    val viewSheetPicture: String,
    val noPhotoAttached: String,
    val saveCorrections: String,

    // Analytics Screen
    val noAnalyticsTitle: String,
    val noAnalyticsSubtitle: String,
    val analyticsHeading: String,
    val noGradedPapersTitle: String,
    val scanFirstSheet: String,
    val pdfReport: String,
    val exportCsv: String,
    val classMean: String,
    val passRateLabel: String,
    val medianStdDev: String,
    val scoreRangeLabel: String,
    val scoreDistribution: String,
    val scoreDistributionSub: String,
    val needsReviewTitle: String,
    val itemBreakdownHeading: String,
    val correctRateSuffix: String,

    // Host Screen
    val hostHeading: String,
    val hostSubtitle: String,
    val hostingActivePrefix: String,
    val hostOfflineTitle: String,
    val browserUrlLabel: String,
    val startHostBtn: String,
    val stopHostBtn: String,
    val portSecurityTitle: String,
    val customPortLabel: String,
    val requirePinTitle: String,
    val requirePinSubtitle: String,
    val browserPinLabel: String,
    val pinTooShortHint: String,
    val duplicateStudentWarning: String,
    val batchDuplicateWarning: String,
    val batchScanOrderWarning: String,
    val deviceAddressesTitle: String,
    val refreshBtn: String,
    val hostNetworkTip: String,
    val liveActivityTitle: String,
    val noRequestsYet: String,
    val selectQuizLabel: String,
    val lockSuffix: String,
    val openHostConsoleBtn: String
) {
    fun formatText(pattern: String, vararg args: Any?): String {
        val raw = String.format(Locale.US, pattern, *args)
        return if (isArabic && numeralStyle == ArabicNumeralStyle.EASTERN) {
            formatArabicNumerals(raw, numeralStyle)
        } else {
            raw
        }
    }

    fun localizedNumber(value: Number): String = localizedDigits(value.toString())

    fun localizedDigits(text: String): String =
        if (isArabic && numeralStyle == ArabicNumeralStyle.EASTERN) {
            formatArabicNumerals(text, numeralStyle)
        } else {
            text
        }

    val examTimeDefaultPresets: List<String>
        get() = if (isArabic) {
            listOf("ساعة واحدة", "ساعة ونصف", "ساعتين", localizedDigits("3 ساعات"))
        } else {
            listOf("1 hour", "1.5 hours", "2 hours", "3 hours")
        }

    val examTimePresetsHint: String
        get() = if (isArabic) {
            "خيارات المدة المحفوظة (اضغط للاختيار أو أضف مدة مخصصة):"
        } else {
            "Saved duration options (tap to select or add your own):"
        }

    val addPresetLabel: String
        get() = if (isArabic) "إضافة" else "Add"

    val resetPresetsLabel: String
        get() = if (isArabic) "استعادة الافتراضي" else "Reset"

    val removePresetDesc: String
        get() = if (isArabic) "إزالة الخيار" else "Remove option"

    fun localizedExamTime(raw: String): String {
        val trimmed = raw.trim()
        val mapped = if (isArabic && (trimmed.equals("60 min", true) || trimmed == "60 دقيقة")) {
            "ساعة واحدة"
        } else {
            trimmed
        }
        return localizedDigits(mapped)
    }

    // Excel / CSV AI Template & Import
    val excelAiBtn: String get() = if (isArabic) "إكسل / AI" else "Excel / AI"
    val excelAiDialogTitle: String get() = if (isArabic) "قالب إكسل و CSV للذكاء الاصطناعي" else "AI Excel & CSV Questions"
    val excelAiDialogSubtitle: String get() = if (isArabic) "صدّر قالب Excel أو CSV لنسخه أو رفعه لنموذج الذكاء الاصطناعي، ثم استورد الملف المعبأ لتحديث أسئلة الاختبار وخياراته وإجاباته." else "Export an Excel or CSV template to give your AI model, then import the AI-filled file to update all exam questions, options, and answers."
    val exportExcelTemplateTitle: String get() = if (isArabic) localizedDigits("1. تصدير القالب لنموذج الذكاء الاصطناعي") else "1. Export Template for AI Agent"
    val saveXlsxBtn: String get() = if (isArabic) "حفظ Excel (.xlsx)" else "Save Excel (.xlsx)"
    val shareXlsxBtn: String get() = if (isArabic) "مشاركة .xlsx" else "Share .xlsx"
    val saveCsvTemplateBtn: String get() = if (isArabic) "حفظ CSV (.csv)" else "Save CSV (.csv)"
    val shareCsvTemplateBtn: String get() = if (isArabic) "مشاركة .csv" else "Share .csv"
    val copyAiPromptBtn: String get() = if (isArabic) "نسخ أمر AI والجدول" else "Copy AI Prompt + Table"
    val importExcelCsvTitle: String get() = if (isArabic) localizedDigits("2. استيراد الملف المعبأ لتحديث الاختبار") else "2. Import Filled File to Update Exam"
    val importExcelCsvSubtitle: String get() = if (isArabic) localizedDigits("اختر ملف .xlsx أو .csv الذي أنشأه الذكاء الاصطناعي. يدعم اختيار واحد ومتعدد (3/4) ونعم/لا ونصي.") else "Select the .xlsx or .csv file generated by your AI model. Supports Single, Multi (3/4), Yes/No, Text, and custom options."
    val importExcelCsvBtn: String get() = if (isArabic) "استيراد Excel / CSV" else "Import Excel / CSV"
    val excelColumnsSummary: String get() = if (isArabic) "الأعمدة: Q# • Type • Question • Option A–F • Correct Answer" else "Columns: Q# • Type • Question • Option A–F • Correct Answer"
    val importedSummaryFormat: String get() = if (isArabic) "تم استيراد %d سؤال (%d بنص سؤال)" else "Imported %d questions (%d with text prompts)"

    // Classes & Students Roster
    val classesHeading: String get() = if (isArabic) "الأقسام والطلبة" else "Classes & Students"
    val classesSubtitle: String get() = if (isArabic) "استورد أقسامك وقوائم الطلبة من ملف Excel أو CSV، واختر الطالب مباشرة عند مسح ورقته." else "Import classes and student rosters from Excel or CSV, then pick students directly when scanning sheets."
    val noClassesTitle: String get() = if (isArabic) "لا توجد أقسام بعد" else "No Classes Yet"
    val noClassesSubtitle: String get() = if (isArabic) "استورد ملف Excel (.xlsx / .csv) يضم أقسامك وطلبتك، أو أضف قسماً يدوياً." else "Import an Excel (.xlsx / .csv) file of your classes and students, or create a class manually."
    val addClassBtn: String get() = if (isArabic) "إضافة قسم" else "Add Class"
    val editClassTitle: String get() = if (isArabic) "تعديل القسم" else "Edit Class"
    val deleteClassTitle: String get() = if (isArabic) "حذف القسم؟" else "Delete Class?"
    val classNameLabel: String get() = if (isArabic) "اسم القسم / الفوج *" else "Class / Section Name *"
    val classSubjectLabel: String get() = if (isArabic) "المادة / الشعبة" else "Subject / Track"
    val academicYearLabel: String get() = if (isArabic) "السنة الدراسية" else "Academic Year"
    val addStudentBtn: String get() = if (isArabic) "إضافة طالب" else "Add Student"
    val editStudentTitle: String get() = if (isArabic) "تعديل بيانات الطالب" else "Edit Student"
    val deleteStudentTitle: String get() = if (isArabic) "حذف الطالب؟" else "Remove Student?"
    val studentFullNameLabel: String get() = if (isArabic) "الاسم واللقب *" else "Full Name *"
    val studentNotesLabel: String get() = if (isArabic) "ملاحظات (اختياري)" else "Notes (optional)"
    val importRosterBtn: String get() = if (isArabic) "استيراد Excel / CSV" else "Import Excel / CSV"
    val exportRosterTemplateBtn: String get() = if (isArabic) "قالب Excel" else "Excel Template"
    val rosterTemplateDialogTitle: String get() = if (isArabic) "قالب إكسل لقائمة الطلبة" else "Student Roster Excel Template"
    val rosterTemplateHelper: String get() = if (isArabic) "نزّل ملف .xlsx أو .csv جاهزاً بأعمدة القسم، رقم الطالب، الاسم واللقب والملاحظات (كما يدعم تبويبات متعددة لكل قسم)." else "Download a ready-to-fill .xlsx or .csv roster with Class, Student ID, Full Name, and Notes columns (supports multiple Excel sheet tabs per class too)."
    val rosterImportPreviewTitle: String get() = if (isArabic) "تأكيد استيراد القائمة" else "Confirm Roster Import"
    val rosterPreviewSummaryFormat: String get() = if (isArabic) "%d طالب في %d قسم" else "%d students across %d class(es)"
    val fallbackClassPrompt: String get() = if (isArabic) "القسم الافتراضي (عند غياب عمود القسم)" else "Default Class (if Class column missing)"
    val confirmImportBtn: String get() = if (isArabic) "استيراد القائمة" else "Import Roster"
    val scanClassBtn: String get() = if (isArabic) "مسح القسم" else "Scan Class"
    val studentsCountFormat: String get() = if (isArabic) "%d طالب" else "%d students"
    val searchClassesPlaceholder: String get() = if (isArabic) "ابحث باسم القسم أو الطالب أو رقمه..." else "Search class, student name or ID..."
    val noStudentsInClass: String get() = if (isArabic) "لا يوجد طلبة في هذا القسم بعد." else "No students in this class yet."
    val allClassesFilter: String get() = if (isArabic) "كل الأقسام" else "All Classes"
    val activeClassLabel: String get() = if (isArabic) "قائمة القسم" else "Class Roster"
    val noClassSelected: String get() = if (isArabic) "بدون قسم / إدخال يدوي" else "Unassigned / Manual entry"
    val pickSavedStudent: String get() = if (isArabic) "اختر طالباً من القائمة" else "Pick Student from Class"
    val searchStudentPickerHint: String get() = if (isArabic) "ابحث في قائمة الطلبة..." else "Filter students..."
    val alreadyGradedTag: String get() = if (isArabic) "مُصحّح" else "Graded"
    val nextStudentLabel: String get() = if (isArabic) "تحديد الطالب التالي" else "Pre-select Student"
    val clearStudentSelection: String get() = if (isArabic) "مسح" else "Clear"

    // Exam Question Shuffling (Anti-Cheating)
    val shuffleVersionsBtn: String get() = if (isArabic) "خلط النماذج" else "Shuffle Versions"
    val shuffleVersionsTitle: String get() = if (isArabic) "خلط أسئلة الاختبار (منع الغش)" else "Shuffle Exam Questions"
    val shuffleVersionsSubtitle: String get() = if (isArabic) "أنشئ نماذج متعددة (A، B، C...) بترتيب أسئلة مختلف ومفاتيح إجابة محدثة تلقائياً مع ملف PDF موحد للطباعة." else "Generate anti-cheating exam versions (A, B, C...) with reordered questions, auto-remapped answer keys, and a combined A4 PDF."
    val versionCountLabel: String get() = if (isArabic) "عدد النماذج" else "Number of Versions"
    val keepVersionAOriginalLabel: String get() = if (isArabic) "إبقاء النموذج A بالترتيب الأصلي" else "Keep Version A in original question order"
    val shuffleOptionsLabel: String get() = if (isArabic) "خلط ترتيب الخيارات أيضاً (عند كتابة نص الخيارات)" else "Also shuffle choice options (when option text is filled)"
    val shuffleOptionsHint: String get() = if (isArabic) "يحصل كل نموذج على رمز فريد (-A، -B...) ومفتاح تصحيح خاص به عند المسح." else "Each version gets a unique code (-A, -B...) and its own answer key for scanning."
    val saveVersionsBtn: String get() = if (isArabic) "حفظ النماذج" else "Save Versions"
    val saveAndExportMultiPdfBtn: String get() = if (isArabic) "حفظ وتصدير PDF موحد" else "Save & Export A4 PDF"

    // Word (.docx) Exam Export
    val saveWordDocx: String get() = if (isArabic) "حفظ Word (.docx)" else "Save Word (.docx)"
    val shareWordDocx: String get() = if (isArabic) "مشاركة Word (.docx)" else "Share Word (.docx)"
    val examDocWordNote: String get() = if (isArabic) "يدرج ملف Word (.docx) ورقة الإجابة OMR كصورة واضحة داخل المستند مع الأسئلة." else "Word (.docx) embeds the OMR answer sheet as a crisp image inside the document."

    // Curriculum & Dynamic AI Prompt Context
    val curriculumLabel: String get() = if (isArabic) "المنهج الدراسي" else "Educational Curriculum"
    val curriculumPlaceholder: String get() = if (isArabic) "مثال: المنهج الجزائري / السعودي / المصري / Cambridge" else "e.g. Cambridge IGCSE / Common Core / National Curriculum"
    val curriculumPresetsHint: String get() = if (isArabic) "مناهج شائعة (اضغط للاختيار أو اكتب منهجك):" else "Curriculum presets (tap to select or type your own):"
    val curriculumDefaultPresets: List<String>
        get() = if (isArabic) {
            listOf("المنهج الجزائري", "المنهج السعودي", "المنهج المصري", "المنهج المغربي", "منهج كامبريدج")
        } else {
            listOf("Common Core (US)", "Cambridge IGCSE", "IB Diploma", "UK National", "AP Syllabus")
        }
    val aiContextHint: String get() = if (isArabic) "يُدرج التخصص والمنهج الدراسي مباشرة في أمر الذكاء الاصطناعي:" else "Subject & curriculum sent dynamically in the AI prompt:"

    // Customizable OMR Sheet Fields & Labels
    val omrCustomizeFieldsTitle: String get() = if (isArabic) "تخصيص حقول وتسميات ورقة OMR" else "Customize OMR Fields & Labels"
    val omrCustomizeFieldsSubtitle: String get() = if (isArabic) "أظهر أو أخفِ حقول وتسميات مربع OMR وعدّل نصوص التسميات مع معاينة حية." else "Show or hide fields and labels inside the OMR box and customize label text with live preview."
    val omrFieldSchoolName: String get() = if (isArabic) "اسم المدرسة" else "School Name"
    val omrFieldExamTitle: String get() = if (isArabic) "عنوان الاختبار" else "Exam Title"
    val omrFieldTemplateCode: String get() = if (isArabic) "رمز النموذج" else "Template Code"
    val omrFieldSubject: String get() = if (isArabic) "المادة" else "Subject"
    val omrFieldExamTime: String get() = if (isArabic) "المدة" else "Duration"
    val omrFieldQuestionSummary: String get() = if (isArabic) "ملخص الأسئلة والخيارات" else "Q Count & Options"
    val omrFieldStudentName: String get() = if (isArabic) "سطر اسم الطالب" else "Student Name Line"
    val omrFieldStudentId: String get() = if (isArabic) "سطر رقم الطالب" else "Student ID Line"
    val omrFieldScoreBox: String get() = if (isArabic) "خانة الدرجة" else "Score Box"
    val omrFieldColHeaders: String get() = if (isArabic) "رؤوس الأعمدة (Q#, A..)" else "Column Headers"
    val omrFieldQuestionNums: String get() = if (isArabic) "أرقام الأسئلة (01..)" else "Question Numbers"
    val omrFieldBubbleLetters: String get() = if (isArabic) "الحروف داخل الدوائر" else "Bubble Letters"
    val omrCustomLabelsTitle: String get() = if (isArabic) "تعديل نصوص تسميات OMR (اختياري)" else "Custom OMR Label Text (Optional)"
    val omrCustomTitlePlaceholder: String get() = if (isArabic) "عنوان بديل لمربع OMR" else "Custom OMR title override"
    val omrCustomNameLabel: String get() = if (isArabic) "تسمية الاسم" else "Name Label"
    val omrCustomIdLabel: String get() = if (isArabic) "تسمية الرقم" else "ID Label"
    val omrCustomScoreLabel: String get() = if (isArabic) "تسمية الدرجة" else "Score Label"
    val omrPresetShowAll: String get() = if (isArabic) "إظهار الكل" else "Show All"
    val omrPresetMinimal: String get() = if (isArabic) "مضغوط (دوائر فقط)" else "Minimal (Grid Only)"
    val omrLivePreviewTitle: String get() = if (isArabic) "معاينة ورقة OMR المباشرة" else "Live OMR Sheet Preview"
    val omrFieldCurriculum: String get() = if (isArabic) "المنهج الدراسي" else "Curriculum"

    // Reusable Exam Layout Templates & Default Layout Persistence
    val layoutTemplatesTitle: String get() = if (isArabic) "قوالب التخطيط القابلة لإعادة الاستخدام" else "Reusable Layout Templates"
    val layoutTemplatesSubtitle: String get() = if (isArabic) "احفظ هذا التخطيط كإعداد افتراضي لجميع الاختبارات القادمة أو كقالب جاهز." else "Save this formatting as default for all upcoming exams or as a reusable template."
    val saveAsReusableTemplateBtn: String get() = if (isArabic) "+ حفظ كقالب" else "+ Save as Template"
    val saveLayoutTemplateDialogTitle: String get() = if (isArabic) "حفظ قالب التخطيط" else "Save Layout Template"
    val templateNameLabel: String get() = if (isArabic) "اسم القالب *" else "Template Name *"
    val templateNamePlaceholder: String get() = if (isArabic) "مثال: فرض عمودين مع OMR يمين" else "e.g. 2-Col Exam + Top Right OMR"
    val applyDefaultForUpcomingLabel: String get() = if (isArabic) "حفظ كافتراضي لجميع الاختبارات القادمة" else "Save as default for all upcoming exams"
    val applyDefaultForUpcomingHint: String get() = if (isArabic) "تُطبق هذه الأبعاد والحقول تلقائياً على أي اختبار جديد." else "New exams automatically inherit this page layout & header fields."
    val applyToAllExistingBtn: String get() = if (isArabic) "تطبيق على كل الاختبارات الحالية" else "Apply to All Existing Exams"
    val loadDefaultLayoutBtn: String get() = if (isArabic) "تحميل التخطيط الافتراضي" else "Load Default"
    val defaultLayoutActiveBadge: String get() = if (isArabic) "افتراضي نشط" else "Active Default"
    val defaultLayoutNoneHint: String get() = if (isArabic) "لا يوجد تخطيط افتراضي محفوظ بعد." else "No default upcoming layout saved yet."
    val resetDefaultLayoutBtn: String get() = if (isArabic) "إعادة ضبط الافتراضي" else "Reset Default"
    val noSavedTemplatesHint: String get() = if (isArabic) "لا توجد قوالب تخطيط محفوظة بعد." else "No reusable layout templates saved yet."
    val settingsSavedLayoutsTitle: String get() = if (isArabic) "قوالب وتخطيطات الصفحة المحفوظة" else "Saved Exam Layouts & Templates"
    val settingsSavedLayoutsSubtitle: String get() = if (isArabic) "يُطبَّق التخطيط الافتراضي تلقائياً على الاختبارات القادمة، ويمكنك إعادة استخدام أي قالب بضغطة واحدة." else "The default layout applies automatically to upcoming exams; reuse any saved template in one tap."
    val setAsDefaultBtn: String get() = if (isArabic) "تعيين كافتراضي" else "Set Default"
    val applyLayoutBtn: String get() = if (isArabic) "تطبيق" else "Apply"
    val deleteTemplateDesc: String get() = if (isArabic) "حذف القالب" else "Delete template"
    val saveActionBtn: String get() = if (isArabic) "حفظ" else "Save"

    // Batch Processing Mode (Sequential Camera & Photo Queue -> Analytics)
    val singleReviewModeLabel: String get() = if (isArabic) "ورقة واحدة" else "Single Sheet"
    val batchModeLabel: String get() = if (isArabic) "مسح متتابع (دفعة)" else "Batch Mode"
    val batchModeSubtitle: String get() = if (isArabic) "التقط أوراقاً متعددة بالتتابع وأرسلها للتحليلات دفعة واحدة" else "Scan sheets in sequence & queue for analytics"
    val batchQueueTitle: String get() = if (isArabic) "قائمة انتظار الدفعة" else "Batch Processing Queue"
    val batchQueuedStatus: String get() = if (isArabic) "بالانتظار" else "Queued"
    val batchProcessingStatus: String get() = if (isArabic) "جاري التحليل..." else "Processing..."
    val batchReadyStatus: String get() = if (isArabic) "جاهز" else "Ready"
    val batchNeedsCheckStatus: String get() = if (isArabic) "يحتاج مراجعة" else "Verify"
    val batchFailedStatus: String get() = if (isArabic) "تعذّر القفل" else "Failed"
    val sendBatchToAnalyticsFormat: String get() = if (isArabic) "إرسال إلى النتائج والتحليلات (%d)" else "Queue to Analytics (%d)"
    val clearBatchQueueBtn: String get() = if (isArabic) "مسح الدفعة" else "Clear"
    val batchQueuedCaptureFormat: String get() = if (isArabic) "تمت إضافة الورقة #%d للدفعة" else "Queued sheet #%d"
    val swapSheetPrompt: String get() = if (isArabic) "بدّل الورقة للمسح التالي" else "Swap to next sheet"
    val batchCapturedFlashFormat: String get() = if (isArabic) "تم الالتقاط #%d • بدّل الورقة" else "Captured #%d • Swap sheet"
    val importBatchPhotosLabel: String get() = if (isArabic) "استيراد صور" else "Import Batch"
    val autoAssignRosterLabel: String get() = if (isArabic) "تعيين الطلبة تلقائياً" else "Auto-assign roster"
    val updateQueuedSheetBtn: String get() = if (isArabic) "تحديث في قائمة الانتظار" else "Update Queued Sheet"
    val inspectSheetAction: String get() = if (isArabic) "مراجعة الورقة" else "Review sheet"
    val removeFromQueueDesc: String get() = if (isArabic) "إزالة من الدفعة" else "Remove from queue"
    val batchEmptyHint: String get() = if (isArabic) "وجّه الكاميرا نحو الورقة الأولى أو استورد عدة صور لبدء طابور الدفعة." else "Point camera at Sheet #1 or import multiple photos to start queuing."
    val pendingBatchBannerFormat: String get() = if (isArabic) localizedDigits("توجد %d ورقة مصححة في طابور المسح المتتابع بانتظار المزامنة مع التحليلات.") else "%d scanned sheet(s) queued in Batch Mode ready to sync into Analytics."
    val syncBatchNowBtn: String get() = if (isArabic) "مزامنة (%d)" else "Sync Batch (%d)"
    val batchScanBtn: String get() = if (isArabic) "مسح متتابع" else "Batch Scan"
    val pauseBatchBtn: String get() = if (isArabic) "إيقاف مؤقت" else "Pause"
    val resumeBatchBtn: String get() = if (isArabic) "استئناف" else "Resume"
    val batchPausedPill: String get() = if (isArabic) "المسح المتتابع متوقف مؤقتاً" else "Batch Paused • Tap Resume"
    val retrySheetBtn: String get() = if (isArabic) "إعادة" else "Retry"
    val clearFailedBtn: String get() = if (isArabic) "إزالة الفاشلة" else "Clear Failed"

    // Exam History
    val navExamHistory: String get() = if (isArabic) "السجل" else "History"
    val examHistoryHeading: String get() = if (isArabic) "سجل الاختبارات والدفعات" else "Exam & Scan History"
    val examHistorySubtitle: String get() = if (isArabic) "تتبع إنشاء الاختبارات، تصدير Word/PDF، المسح الفردي، وجلسات المسح المتتابع مع الإحصائيات." else "Timeline of exam templates, Word/PDF exports, single scans, and batch grading sessions."
    val noExamHistoryTitle: String get() = if (isArabic) "لا يوجد سجل اختبارات بعد" else "No Exam History Yet"
    val noExamHistorySubtitle: String get() = if (isArabic) "أنشئ اختباراً أو صدّر ملف Word/PDF أو امسح أوراق الطلبة لبناء السجل تلقائياً." else "Create an exam, export a Word/PDF paper, or grade sheets to build your timeline."
    val historyFilterAll: String get() = if (isArabic) "الكل" else "All"
    val historyFilterScans: String get() = if (isArabic) "المسح والدفعات" else "Scans & Batches"
    val historyFilterExports: String get() = if (isArabic) "Word و PDF" else "Exports"
    val historyFilterExams: String get() = if (isArabic) "الاختبارات" else "Exams"
    val searchHistoryPlaceholder: String get() = if (isArabic) "ابحث بعنوان الاختبار أو الرمز أو القسم..." else "Search title, code, class, or subject..."
    val clearHistoryBtn: String get() = if (isArabic) "مسح السجل" else "Clear History"
    val clearHistoryConfirmTitle: String get() = if (isArabic) "مسح سجل الاختبارات؟" else "Clear Exam History?"
    val clearHistoryConfirmBody: String get() = if (isArabic) "سيتم حذف سجل الأحداث فقط ولن تتأثر الاختبارات أو درجات الطلبة." else "This removes timeline entries only. Your exams and student results stay safe."
    val historyEventCreated: String get() = if (isArabic) "إنشاء اختبار" else "Exam Created"
    val historyEventUpdated: String get() = if (isArabic) "تحديث اختبار" else "Exam Updated"
    val historyEventSingleScan: String get() = if (isArabic) "تصحيح ورقة" else "Sheet Graded"
    val historyEventBatchScan: String get() = if (isArabic) "جلسة مسح متتابع" else "Batch Session"
    val historyEventExportDocx: String get() = if (isArabic) "تصدير Word (.docx)" else "Exported Word (.docx)"
    val historyEventExportPdf: String get() = if (isArabic) "تصدير A4 PDF" else "Exported A4 PDF"
    val historyEventExportOmr: String get() = if (isArabic) "تصدير قالب OMR" else "Exported OMR Sheet"
    val historyEventVersions: String get() = if (isArabic) "توليد نماذج مخلوطة" else "Shuffled Versions"
    val historyTotalEventsLabel: String get() = if (isArabic) "إجمالي الأحداث" else "Events"
    val historyBatchSessionsLabel: String get() = if (isArabic) "جلسات الدفعات" else "Batches"
    val historySheetsGradedLabel: String get() = if (isArabic) "الأوراق المصححة" else "Sheets"
    val historyOpenAnalytics: String get() = if (isArabic) "التحليلات" else "Analytics"
    val historyOpenResults: String get() = if (isArabic) "النتائج" else "Results"
    val historyDeletedExamTag: String get() = if (isArabic) "مؤرشف" else "Archived"
    val sheetsUnitShort: String get() = if (isArabic) "ورقة" else "sheets"
    val meanShortLabel: String get() = if (isArabic) "المتوسط" else "Mean"
    val passShortLabel: String get() = if (isArabic) "النجاح" else "Pass"

    // Google Drive & Reinstall-Safe Backup
    val driveBackupSectionTitle: String get() = if (isArabic) "النسخ الاحتياطي السحابي (Google Drive)" else "Google Drive Cloud Backup"
    val driveBackupSectionSubtitle: String get() = if (isArabic) "احفظ الاختبارات والأقسام ونتائج الطلبة على Google Drive حتى لا تفقد بياناتك عند إعادة تثبيت التطبيق." else "Save your exams, rosters, and student grades to Google Drive so data survives app reinstalls."
    val driveConnectedLabel: String get() = if (isArabic) "الحساب المتصل" else "Connected Account"
    val driveNotConnectedLabel: String get() = if (isArabic) "غير متصل بحساب Google بعد" else "Not connected to Google Drive yet"
    val driveConnectBtn: String get() = if (isArabic) "ربط Google Drive" else "Connect Google Drive"
    val driveDisconnectBtn: String get() = if (isArabic) "فصل" else "Disconnect"
    val driveBackupNowBtn: String get() = if (isArabic) "نسخ احتياطي الآن" else "Back Up Now"
    val driveRestoreNowBtn: String get() = if (isArabic) "استعادة من Drive" else "Restore from Drive"
    val driveAutoBackupTitle: String get() = if (isArabic) "نسخ احتياطي تلقائي" else "Auto Back Up on Changes"
    val driveAutoBackupSubtitle: String get() = if (isArabic) "مزامنة التغييرات تلقائياً مع Google Drive بعد كل تعديل أو تصحيح" else "Automatically update your Drive backup after grading or editing exams"
    val driveLastBackupPrefix: String get() = if (isArabic) "آخر نسخة احتياطية" else "Last backup"
    val driveNeverBackedUp: String get() = if (isArabic) "لم يتم إنشاء نسخة سحابية بعد" else "No cloud backup recorded yet"
    val driveSyncingLabel: String get() = if (isArabic) "جاري المزامنة مع Google Drive..." else "Syncing with Google Drive..."
    val driveExportJsonBtn: String get() = if (isArabic) "حفظ ملف نسخة (.json)" else "Save Backup File"
    val driveImportJsonBtn: String get() = if (isArabic) "استعادة من ملف" else "Restore from File"
    val driveFileFallbackHint: String get() = if (isArabic) "يمكنك أيضاً حفظ أو استعادة ملف .json مباشرة عبر مجلد Google Drive أو ذاكرة الجهاز." else "You can also save or restore a .json archive directly into your Google Drive folder or storage."
    val driveConfirmRestoreTitle: String get() = if (isArabic) "استعادة البيانات من النسخة الاحتياطية؟" else "Restore Backup Data?"
    val driveConfirmRestoreBody: String get() = if (isArabic) "سيتم دمج واستعادة جميع الاختبارات والأقسام والطلبة والنتائج وسجل الاختبارات من نسختك الاحتياطية." else "This will restore and merge all exams, rosters, graded results, custom question types, and exam history."

    // Exam sharing (sender). Body getters: the constructor is near the JVM/DEX 255-argument limit.
    val shareExamTitle: String get() = if (isArabic) "مشاركة الاختبار" else "Share exam"
    val shareVersionsLabel: String get() = if (isArabic) "النماذج المراد إرسالها" else "Versions to send"
    val sendAsFileBtn: String get() = if (isArabic) "إرسال كملف" else "Send as a file"
    val showQrCodeBtn: String get() = if (isArabic) "عرض رمز QR" else "Show QR code"
    val shareAnswersWarning: String get() = if (isArabic) "يمكن لأي شخص لديه هذا الملف أو الرمز رؤية الإجابات." else "Anyone with this file or code can see the answers."
    val includesVersionsFormat: String get() = if (isArabic) "يشمل النماذج %s" else "Includes versions %s"
    val versionOfFormat: String get() = if (isArabic) "النموذج %s (%d من %d)" else "Version %s (%d of %d)"
    val versionLabelFormat: String get() = if (isArabic) "النموذج %s" else "Version %s"
    val unkeyedQuestionFormat: String get() = if (isArabic) "لم تُحدَّد إجابة للسؤال: %s" else "Question %s has no answer yet"
    val unkeyedQuestionsFormat: String get() = if (isArabic) "لم تُحدَّد إجابة للأسئلة: %s" else "Questions %s have no answer yet"
    val qrTooBigMessage: String get() = if (isArabic) "هذا الاختبار أكبر من أن يتّسع له رمز. أرسله كملف بدلاً من ذلك." else "This exam is too big for a code. Send it as a file instead."
    val qrCodeImageDesc: String get() = if (isArabic) "رمز QR للاختبار" else "Exam QR code"
    val listSeparator: String get() = if (isArabic) "، " else ", "

    // Exam sharing (receiver). Body getters too, for the same reason.
    val importExamTitle: String get() = if (isArabic) "استيراد اختبار" else "Import exam"
    val importFromFileBtn: String get() = if (isArabic) "من ملف" else "From a file"
    val scanExamCodeBtn: String get() = if (isArabic) "مسح رمز اختبار" else "Scan an exam code"
    val scanExamCodeHint: String get() = if (isArabic) "وجّه الكاميرا نحو رمز الاختبار على الهاتف الآخر" else "Point the camera at the exam code on the other phone"
    val scanExamCodeCameraRationale: String get() = if (isArabic) "يستخدم OptiGrade الكاميرا لقراءة رمز الاختبار." else "OptiGrade uses the camera to read the exam code."
    val notAnExamCodeMessage: String get() = if (isArabic) "هذا ليس رمز اختبار OptiGrade" else "This isn't an OptiGrade exam code"
    val scanNextVersionBtn: String get() = if (isArabic) "مسح النموذج التالي" else "Scan the next version"
    val answerKeyIncluded: String get() = if (isArabic) "يتضمن مفتاح الإجابة" else "Answer key included"
    val examAlreadyHereMessage: String get() = if (isArabic) "هذا الاختبار موجود لديك مسبقًا" else "You already have this exam"
    // The Arabic is a label plus numbers, so it reads right for any count.
    fun versionsAlreadyHereMessage(here: Int, total: Int): String =
        if (isArabic) {
            formatText("النماذج الموجودة مسبقًا على هذا الهاتف: %d من %d", here, total)
        } else {
            formatText("%d of these %d versions are already on this phone", here, total)
        }
    val gradedSheetsKeepScoresWarning: String get() = if (isArabic) "الأوراق التي صحّحتها سابقًا تحتفظ بدرجاتها القديمة" else "Sheets you already graded keep their old scores"
    val importBtn: String get() = if (isArabic) "استيراد" else "Import"
    val replaceMyCopyBtn: String get() = if (isArabic) "استبدال نسختي" else "Replace my copy"
    val keepBothBtn: String get() = if (isArabic) "الاحتفاظ بالنسختين" else "Keep both"
}

val EnStrings = AppStrings(
    isArabic = false,
    numeralStyle = ArabicNumeralStyle.WESTERN,
    appTitle = "OptiGrade",
    localBadge = "100% Local",
    languageToggleLabel = "عربي",
    navQuizzes = "Quizzes",
    navClasses = "Classes",
    navScan = "Scan",
    navResults = "Results",
    navReports = "Reports",
    navHost = "Host",
    navSettings = "Settings",
    hostLive = "Host",
    hostOff = "Host Off",

    quizzesHeading = "Quiz & Template Library",
    quizzesSubtitle = "Mix Single, Multi (3), Multi (4), Yes/No, Text, or custom question types; export PNG or A4 PDF sheets.",
    noQuizzesTitle = "No Quizzes Yet",
    noQuizzesSubtitle = "Create your first template with Multi (3), Multi (4), Yes/No, Text, or custom types from Settings.",
    createQuizTemplate = "Create Quiz Template",
    newQuizTemplate = "New Quiz Template",
    editQuizTemplate = "Edit Quiz Template",
    quizTitleLabel = "Quiz Title *",
    subjectLabel = "Subject",
    ptsPerQuestion = "Pts / Q",
    questionsLabel = "Questions",
    choicesLabel = "Single-Choice Options",
    columnsLabel = "Columns",
    scoringRuleLabel = "Multi-Answer Grading Rule",
    defaultTypeForAll = "Set All Questions Type",
    customTypesInSettings = "+ Custom (Settings)",
    answerKeyHeading = "Exam Questions & Answer Key",
    answerKeyHint = "Write each question, type options, and tap bubbles to set correct answers",
    expectedTextKeyPlaceholder = "Accepted text (e.g. Paris | باريس)",
    saveAndGenerateTemplate = "Save Exam",
    updateTemplate = "Update Exam",
    saveAndGenerateExam = "Save & Generate A4 Exam",
    updateAndGenerateExam = "Update & Generate A4 Exam",
    cancel = "Cancel",
    close = "Close",
    delete = "Delete",
    deleteQuizTitle = "Delete Exam?",
    scanSheets = "Scan",
    pngPdf = "OMR Sheet",
    a4ExamPdf = "A4 Exam PDF",
    sheetTemplateTitle = "Answer Sheet Template",
    examDocumentTitle = "A4 Exam Document",
    exportHelperText = "Export PNG (8.5 cm strip) to paste into documents, or A4 PDF with cut-out strips.",
    examDocHelperText = "A4 exam document with the compact 8–9 cm OMR box embedded directly on Page 1 (no separate page).",
    savePng = "Save PNG",
    sharePng = "Share PNG",
    savePdf = "Save PDF",
    sharePdf = "Share PDF",
    saveA4Pdf = "Save A4 Exam PDF",
    shareA4Pdf = "Share A4 Exam PDF",
    includeOmrPage = "Include OMR Box (Page 1)",
    includeAnswerKeyPage = "Include Teacher Key",
    pageOfFormat = "Page %d / %d",
    multiAnswerBadge = "Multi-Answer",
    mixedTypesBadge = "Mixed Types",
    gradedUnit = "Graded",
    questionsShort = "Qs",
    writtenQuestionsBadge = "Written Qs",

    questionsModeStepper = "Write 1-by-1",
    questionsModeQuickKey = "Quick Key Grid",
    usingSettingsDefaultsHint = "Header from Settings",
    editInSettings = "Settings",
    questionPromptLabel = "Question Text",
    questionPromptPlaceholder = "Type the question here...",
    optionTextPlaceholder = "Option text",
    markCorrectHint = "Tap bubble(s) to mark correct answer",
    prevQuestion = "Previous",
    nextQuestion = "Next",
    addQuestionBtn = "+ Question",
    questionOfFormat = "Question %d of %d",

    editTemplateLayout = "Edit Template",
    templateEditorHeading = "Exam Template Layout",
    templateEditorSubtitle = "Set page count, column layout, and place header/footer labels on your A4 sheet.",
    examPagesLabel = "Exam Pages",
    examPagesAuto = "Auto",
    examPagesUnit = "Pages",
    examColumnsLabel = "Exam Columns",
    examColumnUnit = "Col",
    labelPlacementTitle = "Place Header & Footer Labels",
    labelPlacementHint = "1) Tap a label below or on the page  •  2) Tap any box on the A4 layout to move it there",
    tapZoneToPlaceHint = "Tap any dashed zone to place:",
    headerSectionLabel = "Header Area",
    questionsBodyPreviewLabel = "Questions Area",
    footerSectionLabel = "Footer Area",
    hideSelectedLabel = "Hide",
    resetLtrPreset = "LTR Default",
    rtlArabicPreset = "RTL Arabic",
    saveTemplateLayout = "Save Layout",
    saveAndPreviewA4 = "Save & Preview A4",
    lblSchoolName = "School",
    lblExamTitle = "Title",
    lblSubject = "Subject",
    lblExamTime = "Time",
    lblTemplateCode = "Code",
    lblStudentName = "Student",
    lblStudentId = "ID",
    lblScoreBox = "Score",
    lblPageNumber = "Page #",
    hiddenZoneTag = "Hidden",
    omrSectionTitle = "Compact OMR Box (Page 1)",
    omrWidthLabel = "OMR Width",
    omrPlacementLabel = "Position on Page 1",
    omrPosTopRight = "Top Right",
    omrPosTopLeft = "Top Left",
    omrPosBottomRight = "Bottom Right",
    omrPosBottomLeft = "Bottom Left",
    omrPosOff = "Off",
    omrStripSizePreviewFormat = "%.1f × %.1f cm",

    appearanceSectionTitle = "Appearance & Theme",
    themeLight = "Light Mode",
    themeDark = "Dark Mode",
    themeSystem = "System",
    toggleThemeDesc = "Switch Light / Dark theme",

    typeSingleChoice = "Single",
    typeMultiChoice3 = "Multi (3)",
    typeMultiChoice4 = "Multi (4)",
    typeYesNo = "Yes / No",
    typeTextAnswer = "Text",
    yesLabel = "Yes",
    noLabel = "No",
    scoreExactMatch = "Exact Match",
    scorePartialCredit = "Partial Credit",
    scoreNegativePenalty = "Negative Penalty",

    settingsHeading = "Settings & Exam Defaults",
    settingsSubtitle = "Set school, subject, exam time, language, and custom bubble question types.",
    languageSectionTitle = "Interface Language",
    arabicNumeralsLabel = "Arabic Numerals",
    numeralWesternLabel = "Western (0-9)",
    numeralEasternLabel = "Eastern (٠-٩)",
    examDefaultsTitle = "School, Subject & Exam Time",
    examDefaultsSubtitle = "Defined once here and automatically applied to every generated A4 exam header.",
    schoolNameLabel = "School / Institution Name",
    schoolNamePlaceholder = "e.g. Al-Noor Academy",
    defaultSubjectLabel = "Subject",
    defaultSubjectPlaceholder = "e.g. Mathematics / Biology",
    examTimeLabel = "Exam Duration / Time",
    examTimePlaceholder = "e.g. 1 hour / 1.5 hours",
    defaultQuizSettingsTitle = "Default Quiz Preferences",
    defaultPointsLabel = "Default Pts / Question",
    builtInTypesTitle = "Built-In Question Types",
    customTypesSectionTitle = "Custom Question Types",
    customTypesSubtitle = "Need 5 options, 6 options, or custom bubble labels? Create reusable question types here.",
    createCustomType = "Create Question Type",
    editCustomType = "Edit Question Type",
    customTypeNameLabel = "Question Type Name *",
    optionCountLabel = "Number of Options",
    optionLabelsField = "Bubble Labels (comma-separated, 2-6)",
    selectionRuleLabel = "Answer Selection",
    singleAnswerRule = "Single Answer",
    multiAnswerRule = "Multi-Selection",
    previewLabel = "Bubble Preview",
    saveCustomType = "Save Question Type",
    noCustomTypesTitle = "No Custom Types Yet",
    noCustomTypesSubtitle = "Multi (3) and Multi (4) are built in. Create custom 2-6 option types here whenever needed.",
    deleteCustomTypeTitle = "Delete Custom Type?",

    createQuizFirstTitle = "Create a Quiz First",
    createQuizFirstSubtitle = "Define a quiz template and answer key before scanning student sheets.",
    goToQuizzes = "Go to Quizzes",
    fourCornersLocked = "4 Corners Locked • Ready",
    alignFourCorners = "Align all 4 corner targets",
    pointCameraPrompt = "Point camera at answer sheet",
    autoLockOn = "Auto-Lock ON",
    manualMode = "Manual",
    gradeNow = "Grade",
    cameraPermissionTitle = "Camera Access Required",
    cameraPermissionRationale = "OptiGrade uses your camera to detect corner markers, grade bubbles, and capture student answer sheet photos.",
    enableCamera = "Enable Camera",
    importPhoto = "Import Photo",
    testSheetCv = "Test Sheet CV",
    instantGradeReview = "Instant Grade Review",
    discard = "Discard",
    verifyLightMarksPrefix = "Verify light marks on",
    studentNameRequired = "Student Name *",
    studentIdLabel = "ID",
    capturedSheetPhoto = "Captured Sheet Picture",
    tapToEnlargeSheet = "Tap to inspect full sheet photo",
    showGradingOverlay = "Grading Overlay",
    tapBubblesToAdjust = "Review or adjust detected & written answers",
    typeStudentTextAnswer = "Student written answer",
    saveResultLocally = "Save Graded Sheet",
    writtenAnswerSnapshot = "Written box crop",
    expectedKeyPrefix = "Key:",
    correctWord = "Correct",
    partialWord = "Partial",
    wrongWord = "Wrong",
    blankWord = "Blank",

    studentResultsHeading = "Student Results",
    activeQuizFilter = "Active Quiz",
    allQuizzesFilter = "All Quizzes",
    searchResultsPlaceholder = "Search student name or ID...",
    noResultsTitle = "No Graded Sheets Found",
    noResultsSubtitle = "Scan a student answer sheet or run a test scan to view scores and captured sheet pictures here.",
    openScanner = "Open Scanner",
    deleteResultTitle = "Delete Student Result?",
    sheetBreakdown = "Sheet Breakdown",
    viewSheetPicture = "View Sheet Photo",
    noPhotoAttached = "No sheet photo captured",
    saveCorrections = "Save Corrections",

    noAnalyticsTitle = "No Analytics Available",
    noAnalyticsSubtitle = "Create a quiz and grade student sheets to generate score histograms and item analysis.",
    analyticsHeading = "Performance Analytics",
    noGradedPapersTitle = "No Graded Sheets Yet",
    scanFirstSheet = "Scan First Sheet",
    pdfReport = "PDF Report",
    exportCsv = "Export CSV",
    classMean = "Class Mean",
    passRateLabel = "Pass Rate (>=60%)",
    medianStdDev = "Median / StdDev",
    scoreRangeLabel = "Range",
    scoreDistribution = "Score Distribution",
    scoreDistributionSub = "Student count across 20% score bands",
    needsReviewTitle = "Needs Review (Lowest Accuracy)",
    itemBreakdownHeading = "Item-by-Item Breakdown",
    correctRateSuffix = "correct",

    hostHeading = "PC & LAN Sharing",
    hostSubtitle = "Host your local OptiGrade portal over Wi-Fi or Hotspot so a computer browser can download PNG/PDF templates, inspect sheet pictures, and export grades.",
    hostingActivePrefix = "Hosting Active on",
    hostOfflineTitle = "Mobile Host Offline",
    browserUrlLabel = "Computer Browser URL",
    startHostBtn = "Start Mobile Host Server",
    stopHostBtn = "Stop Mobile Host Server",
    portSecurityTitle = "Port & Access Security",
    customPortLabel = "Custom TCP Port (1024 - 65535)",
    requirePinTitle = "Require Access PIN",
    requirePinSubtitle = "Prompt computer browsers for a PIN before viewing student grades",
    browserPinLabel = "Browser PIN (digits)",
    pinTooShortHint = "Use 4-8 digits. A shorter PIN is not saved; the current one stays active.",
    duplicateStudentWarning = "This student already has a result for this exam. Saving keeps both.",
    batchDuplicateWarning = "Already has a result",
    batchScanOrderWarning = "Name set by scan order: check it",
    deviceAddressesTitle = "Available Device Addresses",
    refreshBtn = "Refresh",
    hostNetworkTip = "Tip: Connect your computer and phone to the same Wi-Fi or Hotspot, then open the URL above in Chrome, Edge, or Safari.",
    liveActivityTitle = "Live Computer Activity",
    noRequestsYet = "No computer requests yet. Start the host server and open the URL in a desktop browser.",
    selectQuizLabel = "Active Quiz",
    lockSuffix = "lock",
    openHostConsoleBtn = "Device IPs & Live Activity Logs"
)

private fun createArabicStrings(numeralStyle: ArabicNumeralStyle): AppStrings {
    fun cv(text: String): String = formatArabicNumerals(text, numeralStyle)
    return AppStrings(
    isArabic = true,
    numeralStyle = numeralStyle,
    appTitle = "OptiGrade",
    localBadge = cv("محلي 100%"),
    languageToggleLabel = "EN",
    navQuizzes = "الاختبارات",
    navClasses = "الأقسام",
    navScan = "المسح",
    navResults = "النتائج",
    navReports = "التقارير",
    navHost = "الاستضافة",
    navSettings = "الإعدادات",
    hostLive = "نشط",
    hostOff = "متوقف",

    quizzesHeading = "مكتبة الاختبارات والنماذج",
    quizzesSubtitle = cv("ادمج اختيار واحد ومتعدد (3) ومتعدد (4) ونعم/لا ونصي أو أنواع مخصصة، وصدّر قوالب PNG أو PDF."),
    noQuizzesTitle = "لا توجد اختبارات بعد",
    noQuizzesSubtitle = cv("أنشئ أول نموذج اختبار باختيار متعدد (3 أو 4) أو نعم/لا أو نصي أو أنواع مخصصة من الإعدادات."),
    createQuizTemplate = "إنشاء نموذج اختبار",
    newQuizTemplate = "نموذج اختبار جديد",
    editQuizTemplate = "تعديل نموذج الاختبار",
    quizTitleLabel = "عنوان الاختبار *",
    subjectLabel = "المادة",
    ptsPerQuestion = "درجة/س",
    questionsLabel = "عدد الأسئلة",
    choicesLabel = "خيارات الاختيار الواحد",
    columnsLabel = "الأعمدة",
    scoringRuleLabel = "قاعدة تصحيح الإجابات المتعددة",
    defaultTypeForAll = "تعيين نوع لجميع الأسئلة",
    customTypesInSettings = "+ نوع مخصص (الإعدادات)",
    answerKeyHeading = "أسئلة الاختبار ونموذج الإجابة",
    answerKeyHint = "اكتب كل سؤال وخياراته واضغط على الدائرة لتحديد الإجابة الصحيحة",
    expectedTextKeyPlaceholder = "الإجابة المقبولة (مثال: الرياض | Riyadh)",
    saveAndGenerateTemplate = "حفظ الاختبار",
    updateTemplate = "تحديث الاختبار",
    saveAndGenerateExam = "حفظ وإنشاء مستند A4",
    updateAndGenerateExam = "تحديث وإنشاء مستند A4",
    cancel = "إلغاء",
    close = "إغلاق",
    delete = "حذف",
    deleteQuizTitle = "حذف الاختبار؟",
    scanSheets = "مسح",
    pngPdf = "ورقة OMR",
    a4ExamPdf = "مستند A4",
    sheetTemplateTitle = "قالب ورقة الإجابة",
    examDocumentTitle = "مستند الاختبار (A4)",
    exportHelperText = cv("صدّر صورة PNG (بعرض 8.5 سم) لإدراجها في مستنداتك، أو PDF A4 بشرائط جاهزة للقص."),
    examDocHelperText = cv("مستند اختبار A4 يتضمن مربع الإجابة OMR المدمج (8-9 سم) مباشرة في الصفحة الأولى دون صفحة منفصلة."),
    savePng = "حفظ PNG",
    sharePng = "مشاركة PNG",
    savePdf = "حفظ PDF",
    sharePdf = "مشاركة PDF",
    saveA4Pdf = "حفظ مستند A4",
    shareA4Pdf = "مشاركة مستند A4",
    includeOmrPage = cv("تضمين مربع OMR (صفحة 1)"),
    includeAnswerKeyPage = "إرفاق مفتاح المعلم",
    pageOfFormat = "صفحة %d من %d",
    multiAnswerBadge = "إجابات متعددة",
    mixedTypesBadge = "أنواع مختلطة",
    gradedUnit = "مُصحّح",
    questionsShort = "سؤال",
    writtenQuestionsBadge = "أسئلة مكتوبة",

    questionsModeStepper = "سؤال بسؤال",
    questionsModeQuickKey = "شبكة المفاتيح",
    usingSettingsDefaultsHint = "ترويسة من الإعدادات",
    editInSettings = "الإعدادات",
    questionPromptLabel = "نص السؤال",
    questionPromptPlaceholder = "اكتب نص السؤال هنا...",
    optionTextPlaceholder = "نص الخيار",
    markCorrectHint = "اضغط على الدائرة لتحديد الإجابة الصحيحة",
    prevQuestion = "السابق",
    nextQuestion = "التالي",
    addQuestionBtn = "+ سؤال",
    questionOfFormat = "سؤال %d من %d",

    editTemplateLayout = "تعديل القالب",
    templateEditorHeading = "محرر قالب الاختبار",
    templateEditorSubtitle = "حدد عدد صفحات الاختبار والأعمدة، وضع التسميات في أماكنها الصحيحة على صفحة A4.",
    examPagesLabel = "عدد صفحات الاختبار",
    examPagesAuto = "تلقائي",
    examPagesUnit = "صفحات",
    examColumnsLabel = "عدد الأعمدة في الاختبار",
    examColumnUnit = "عمود",
    labelPlacementTitle = "ترتيب تسميات الترويسة والتذييل",
    labelPlacementHint = cv("1) اختر تسمية بالأسفل أو على الورقة  •  2) اضغط على أي مربع في صفحة A4 لنقلها إليه"),
    tapZoneToPlaceHint = "اضغط على أي مربع لوضع:",
    headerSectionLabel = "منطقة الترويسة",
    questionsBodyPreviewLabel = "منطقة الأسئلة",
    footerSectionLabel = "التذييل",
    hideSelectedLabel = "إخفاء",
    resetLtrPreset = "افتراضي (يسار-يمين)",
    rtlArabicPreset = "تخطيط عربي (يمين-يسار)",
    saveTemplateLayout = "حفظ القالب",
    saveAndPreviewA4 = "حفظ ومعاينة A4",
    lblSchoolName = "المدرسة",
    lblExamTitle = "العنوان",
    lblSubject = "المادة",
    lblExamTime = "الوقت",
    lblTemplateCode = "الرمز",
    lblStudentName = "اسم الطالب",
    lblStudentId = "الرقم",
    lblScoreBox = "الدرجة",
    lblPageNumber = "الصفحة",
    hiddenZoneTag = "مخفي",
    omrSectionTitle = "مربع OMR المدمج (الصفحة الأولى)",
    omrWidthLabel = "عرض مربع OMR",
    omrPlacementLabel = "موضعه في الصفحة الأولى",
    omrPosTopRight = "أعلى اليمين",
    omrPosTopLeft = "أعلى اليسار",
    omrPosBottomRight = "أسفل اليمين",
    omrPosBottomLeft = "أسفل اليسار",
    omrPosOff = "إخفاء",
    omrStripSizePreviewFormat = "%.1f × %.1f سم",

    appearanceSectionTitle = "المظهر والسمة",
    themeLight = "الوضع الفاتح",
    themeDark = "الوضع الداكن",
    themeSystem = "تلقائي",
    toggleThemeDesc = "تبديل الوضع الفاتح / الداكن",

    typeSingleChoice = "اختيار",
    typeMultiChoice3 = cv("متعدد (3)"),
    typeMultiChoice4 = cv("متعدد (4)"),
    typeYesNo = "نعم/لا",
    typeTextAnswer = "نصي",
    yesLabel = "نعم",
    noLabel = "لا",
    scoreExactMatch = "تطابق تام",
    scorePartialCredit = "درجة جزئية",
    scoreNegativePenalty = "خصم للخطأ",

    settingsHeading = "الإعدادات وترويسة الاختبار",
    settingsSubtitle = "تعيين المدرسة والمادة ومدة الاختبار واللغة وأنواع الأسئلة المخصصة.",
    languageSectionTitle = "لغة الواجهة",
    arabicNumeralsLabel = "الأرقام في العربية",
    numeralWesternLabel = "غربية (0-9)",
    numeralEasternLabel = "شرقية (٠-٩)",
    examDefaultsTitle = "المدرسة والمادة ومدة الاختبار",
    examDefaultsSubtitle = "تُضبط مرة واحدة هنا وتُدرج تلقائياً في ترويسة كل مستند اختبار A4.",
    schoolNameLabel = "اسم المدرسة / المؤسسة",
    schoolNamePlaceholder = "مثال: ثانوية النور",
    defaultSubjectLabel = "المادة الدراسية",
    defaultSubjectPlaceholder = "مثال: الرياضيات / الأحياء",
    examTimeLabel = "مدة / وقت الاختبار",
    examTimePlaceholder = "مثال: ساعة واحدة / ساعة ونصف",
    defaultQuizSettingsTitle = "الإعدادات الافتراضية للاختبار",
    defaultPointsLabel = "النقاط الافتراضية لكل سؤال",
    builtInTypesTitle = "أنواع الأسئلة المدمجة",
    customTypesSectionTitle = "أنواع الأسئلة المخصصة",
    customTypesSubtitle = cv("هل تحتاج 5 أو 6 خيارات أو تسميات خاصة؟ أنشئ أنواع أسئلة جديدة هنا لاستخدامها في اختباراتك."),
    createCustomType = "إنشاء نوع سؤال جديد",
    editCustomType = "تعديل نوع السؤال",
    customTypeNameLabel = "اسم نوع السؤال *",
    optionCountLabel = "عدد الخيارات",
    optionLabelsField = cv("تسميات الدوائر (مفصولة بفاصلة، 2-6)"),
    selectionRuleLabel = "نمط الاختيار",
    singleAnswerRule = "إجابة واحدة",
    multiAnswerRule = "اختيار متعدد",
    previewLabel = "معاينة الدوائر",
    saveCustomType = "حفظ نوع السؤال",
    noCustomTypesTitle = "لا توجد أنواع مخصصة بعد",
    noCustomTypesSubtitle = cv("يتوفر متعدد (3) ومتعدد (4) افتراضياً. أنشئ أنواعاً مخصصة من 2 إلى 6 خيارات هنا متى شئت."),
    deleteCustomTypeTitle = "حذف النوع المخصص؟",

    createQuizFirstTitle = "أنشئ اختباراً أولاً",
    createQuizFirstSubtitle = "حدد نموذج الاختبار ومفتاح الإجابة قبل البدء بمسح أوراق الطلاب.",
    goToQuizzes = "الانتقال للاختبارات",
    fourCornersLocked = "تم قفل الزوايا الأربع • جاهز",
    alignFourCorners = "قم بمحاذاة علامات الزوايا الأربع",
    pointCameraPrompt = "وجّه الكاميرا نحو ورقة الإجابة",
    autoLockOn = "التقاط تلقائي",
    manualMode = "يدوي",
    gradeNow = "تصحيح",
    cameraPermissionTitle = "مطلوب إذن الكاميرا",
    cameraPermissionRationale = "يستخدم التطبيق الكاميرا لاكتشاف علامات الزوايا وتصحيح التظليل وحفظ صورة ورقة الطالب.",
    enableCamera = "تفعيل الكاميرا",
    importPhoto = "استيراد صورة",
    testSheetCv = "تجربة المسح",
    instantGradeReview = "مراجعة التصحيح الفوري",
    discard = "تجاهل",
    verifyLightMarksPrefix = "يرجى التحقق من التظليل الخفيف في",
    studentNameRequired = "اسم الطالب *",
    studentIdLabel = "الرقم الجامعي",
    capturedSheetPhoto = "صورة ورقة الإجابة الملتقطة",
    tapToEnlargeSheet = "اضغط لتكبير صورة الورقة ومعاينة التصحيح",
    showGradingOverlay = "تظليل التصحيح",
    tapBubblesToAdjust = "راجع أو عدّل الإجابات المكتشفة والنصية",
    typeStudentTextAnswer = "إجابة الطالب النصية",
    saveResultLocally = "حفظ الورقة المصححة",
    writtenAnswerSnapshot = "مقتطف الإجابة المكتوبة",
    expectedKeyPrefix = "المفتاح:",
    correctWord = "صحيح",
    partialWord = "جزئي",
    wrongWord = "خطأ",
    blankWord = "فارغ",

    studentResultsHeading = "نتائج الطلاب",
    activeQuizFilter = "الاختبار الحالي",
    allQuizzesFilter = "كل الاختبارات",
    searchResultsPlaceholder = "ابحث باسم الطالب أو رقمه...",
    noResultsTitle = "لا توجد أوراق مصححة",
    noResultsSubtitle = "امسح ورقة إجابة أو شغّل المسح التجريبي لعرض الدرجات وصور الأوراق هنا.",
    openScanner = "فتح الماسح",
    deleteResultTitle = "حذف نتيجة الطالب؟",
    sheetBreakdown = "تفاصيل ورقة الطالب",
    viewSheetPicture = "عرض صورة الورقة",
    noPhotoAttached = "لا توجد صورة ورقة محفوظة",
    saveCorrections = "حفظ التعديلات",

    noAnalyticsTitle = "لا توجد تحليلات متاحة",
    noAnalyticsSubtitle = "أنشئ اختباراً وصحّح أوراق الطلاب لعرض توزيع الدرجات وتحليل الأسئلة.",
    analyticsHeading = "تحليل الأداء",
    noGradedPapersTitle = "لا توجد أوراق مصححة بعد",
    scanFirstSheet = "امسح أول ورقة",
    pdfReport = "تقرير PDF",
    exportCsv = "تصدير CSV",
    classMean = "المتوسط العام",
    passRateLabel = cv("نسبة النجاح (>=60%)"),
    medianStdDev = "الوسيط / الانحراف",
    scoreRangeLabel = "النطاق",
    scoreDistribution = "توزيع الدرجات",
    scoreDistributionSub = "عدد الطلاب عبر شرائح الدرجات",
    needsReviewTitle = "أسئلة تحتاج مراجعة",
    itemBreakdownHeading = "تحليل كل سؤال",
    correctRateSuffix = "إجابة صحيحة",

    hostHeading = "المشاركة مع الكمبيوتر عبر الشبكة",
    hostSubtitle = "استضف بوابة OptiGrade محلياً عبر Wi-Fi أو نقطة الاتصال ليتمكن الكمبيوتر من تحميل القوالب وعرض صور الأوراق والنتائج.",
    hostingActivePrefix = "الاستضافة نشطة على المنفذ",
    hostOfflineTitle = "الاستضافة المحلية متوقفة",
    browserUrlLabel = "رابط متصفح الكمبيوتر",
    startHostBtn = "تشغيل خادم الهاتف المحلي",
    stopHostBtn = "إيقاف خادم الهاتف",
    portSecurityTitle = "المنفذ وأمان الوصول",
    customPortLabel = "منفذ TCP مخصص (1024 - 65535)",
    requirePinTitle = "تفعيل رمز مرور PIN",
    requirePinSubtitle = "طلب رمز PIN من متصفح الكمبيوتر قبل عرض الدرجات",
    browserPinLabel = "رمز PIN (أرقام)",
    pinTooShortHint = "استخدم من 4 إلى 8 أرقام. الرمز الأقصر لا يُحفظ ويبقى الرمز الحالي فعّالاً.",
    duplicateStudentWarning = "لهذا الطالب نتيجة سابقة في هذا الاختبار. الحفظ يُبقي النتيجتين.",
    batchDuplicateWarning = "له نتيجة سابقة",
    batchScanOrderWarning = "الاسم حسب ترتيب المسح: تحقّق منه",
    deviceAddressesTitle = "عناوين الجهاز المتاحة",
    refreshBtn = "تحديث",
    hostNetworkTip = "تلميح: أوصل الكمبيوتر والهاتف بنفس شبكة Wi-Fi أو نقطة الاتصال، ثم افتح الرابط أعلاه في المتصفح.",
    liveActivityTitle = "سجل اتصالات الكمبيوتر",
    noRequestsYet = "لا توجد طلبات من الكمبيوتر بعد. شغّل الاستضافة وافتح الرابط في المتصفح.",
    selectQuizLabel = "الاختبار النشط",
    lockSuffix = "تطابق",
    openHostConsoleBtn = "عناوين الشبكة وسجل الاتصالات"
    )
}

val ArStrings: AppStrings = createArabicStrings(ArabicNumeralStyle.WESTERN)
private val ArEasternStrings: AppStrings by lazy { createArabicStrings(ArabicNumeralStyle.EASTERN) }

private val EASTERN_DIGITS = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

/**
 * Converts Western digits (0-9) into Eastern Arabic digits (٠-٩) when [style] is EASTERN,
 * while leaving alphanumeric model/paper codes (such as A4, UTF-8) and printf placeholders
 * (such as %.1f) intact.
 */
fun formatArabicNumerals(text: String, style: ArabicNumeralStyle): String {
    if (style != ArabicNumeralStyle.EASTERN || text.isEmpty()) return text
    val out = StringBuilder(text.length)
    for (i in text.indices) {
        val ch = text[i]
        if (ch in '0'..'9') {
            val prev = if (i > 0) text[i - 1] else '\u0000'
            val next = if (i + 1 < text.length) text[i + 1] else '\u0000'
            val attachedToLatin = prev in 'A'..'Z' || prev in 'a'..'z' || next in 'A'..'Z' || next in 'a'..'z'
            val insidePrintf = prev == '%' || (prev == '.' && i >= 2 && text[i - 2] == '%')
            if (!attachedToLatin && !insidePrintf) {
                out.append(EASTERN_DIGITS[ch - '0'])
                continue
            }
        }
        out.append(ch)
    }
    return out.toString()
}

fun buildArabicStrings(numeralStyle: ArabicNumeralStyle): AppStrings =
    if (numeralStyle == ArabicNumeralStyle.EASTERN) ArEasternStrings else ArStrings

val LocalAppStrings = staticCompositionLocalOf { EnStrings }
