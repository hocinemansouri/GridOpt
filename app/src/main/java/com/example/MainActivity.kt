package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.local.OptiGradeDatabase
import com.example.data.model.AppThemeMode
import com.example.i18n.AppStrings
import com.example.i18n.EnStrings
import com.example.i18n.LocalAppStrings
import com.example.i18n.buildArabicStrings
import com.example.server.MobileHostServer
import com.example.ui.BatchItemStatus
import com.example.ui.OptiGradeViewModel
import com.example.ui.UiState
import com.example.ui.config.UiConfig
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.ClassesScreen
import com.example.ui.screens.ExamTemplateEditScreen
import com.example.ui.screens.HostScreen
import com.example.ui.screens.QuizEditorScreen
import com.example.ui.screens.QuizzesScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.screens.ScanScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.OptiGradeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OptiGradeApp()
        }
    }
}

private enum class AppDestination(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    QUIZZES("quizzes", Icons.Rounded.Quiz, Icons.Outlined.Quiz, "nav_quizzes"),
    CLASSES("classes", Icons.Rounded.Groups, Icons.Outlined.Groups, "nav_classes"),
    SCAN("scan", Icons.Rounded.CenterFocusStrong, Icons.Outlined.CenterFocusStrong, "nav_scan"),
    RESULTS("results", Icons.AutoMirrored.Rounded.FactCheck, Icons.AutoMirrored.Outlined.FactCheck, "nav_results"),
    REPORTS("reports", Icons.Rounded.Analytics, Icons.Outlined.Analytics, "nav_reports")
}

private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_HOST = "host"
private const val ROUTE_TEMPLATE_EDITOR = "template_editor/{quizId}"
private const val ROUTE_QUIZ_EDITOR = "quiz_editor?quizId={quizId}"

private fun AppDestination.label(s: AppStrings): String = when (this) {
    AppDestination.QUIZZES -> s.navQuizzes
    AppDestination.CLASSES -> s.navClasses
    AppDestination.SCAN -> s.navScan
    AppDestination.RESULTS -> s.navResults
    AppDestination.REPORTS -> s.navReports
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptiGradeApp() {
    val context = LocalContext.current

    val viewModel: OptiGradeViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = OptiGradeDatabase.getInstance(app)
                val repository = LocalOptiGradeRepository(db.optiGradeDao())
                val hostServer = MobileHostServer(repository, app.applicationContext)
                OptiGradeViewModel(app.applicationContext, repository, hostServer)
            }
        }
    )

    val isArabic by viewModel.isArabic.collectAsStateWithLifecycle()
    val arabicNumeralStyle by viewModel.arabicNumeralStyle.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> systemDark
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val targetAndroidDir = if (isArabic) {
                android.util.LayoutDirection.RTL
            } else {
                android.util.LayoutDirection.LTR
            }
            if (view.layoutDirection != targetAndroidDir) {
                view.layoutDirection = targetAndroidDir
            }
            val window = (view.context as? Activity)?.window
            if (window != null) {
                if (window.decorView.layoutDirection != targetAndroidDir) {
                    window.decorView.layoutDirection = targetAndroidDir
                }
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDarkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    val customTypes by viewModel.customTypesState.collectAsStateWithLifecycle()
    val defaultScoringMode by viewModel.defaultScoringMode.collectAsStateWithLifecycle()
    val defaultPointsPerQuestion by viewModel.defaultPointsPerQuestion.collectAsStateWithLifecycle()
    val defaultSchoolName by viewModel.defaultSchoolName.collectAsStateWithLifecycle()
    val defaultSubject by viewModel.defaultSubject.collectAsStateWithLifecycle()
    val defaultCurriculum by viewModel.defaultCurriculum.collectAsStateWithLifecycle()
    val defaultExamTime by viewModel.defaultExamTime.collectAsStateWithLifecycle()
    val examTimePresets by viewModel.examTimePresets.collectAsStateWithLifecycle()
    val defaultExamLayout by viewModel.defaultExamLayout.collectAsStateWithLifecycle()
    val savedLayoutTemplates by viewModel.savedLayoutTemplates.collectAsStateWithLifecycle()
    val quizzesState by viewModel.quizzesState.collectAsStateWithLifecycle()
    val resultsState by viewModel.resultsState.collectAsStateWithLifecycle()
    val classesState by viewModel.classesState.collectAsStateWithLifecycle()
    val studentsState by viewModel.studentsState.collectAsStateWithLifecycle()
    val selectedQuiz by viewModel.selectedQuiz.collectAsStateWithLifecycle()
    val selectedClass by viewModel.selectedClass.collectAsStateWithLifecycle()
    val selectedRosterStudent by viewModel.selectedRosterStudent.collectAsStateWithLifecycle()
    val selectedAnalytics by viewModel.selectedAnalytics.collectAsStateWithLifecycle()
    val pendingReview by viewModel.pendingReview.collectAsStateWithLifecycle()
    val isBatchMode by viewModel.isBatchMode.collectAsStateWithLifecycle()
    val batchAutoAssignRoster by viewModel.batchAutoAssignRoster.collectAsStateWithLifecycle()
    val batchQueue by viewModel.batchQueue.collectAsStateWithLifecycle()
    val lastBatchCapturedSeq by viewModel.lastBatchCapturedSeq.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val hostState by viewModel.hostState.collectAsStateWithLifecycle()

    val readyBatchCount = remember(batchQueue) {
        batchQueue.count { it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK }
    }

    var pendingPreviewQuizId by rememberSaveable { mutableStateOf<String?>(null) }

    val appStrings = remember(isArabic, arabicNumeralStyle) {
        if (isArabic) buildArabicStrings(arabicNumeralStyle) else EnStrings
    }
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    val quizzes = (quizzesState as? UiState.Success)?.data.orEmpty()
    val results = (resultsState as? UiState.Success)?.data.orEmpty()
    val classes = (classesState as? UiState.Success)?.data.orEmpty()
    val students = (studentsState as? UiState.Success)?.data.orEmpty()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.QUIZZES.route

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    OptiGradeTheme(darkTheme = useDarkTheme) {
        CompositionLocalProvider(
            LocalAppStrings provides appStrings,
            LocalLayoutDirection provides layoutDirection
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= UiConfig.Layout.CompactRailBreakpoint

            val isEditorRoute = currentRoute.startsWith("quiz_editor") || currentRoute.startsWith("template_editor")

            Scaffold(
                contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    if (!isEditorRoute) {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
                            ) {
                                Text(
                                    text = appStrings.appTitle,
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(UiConfig.Layout.TopAppBarBadgeCorner)
                                ) {
                                    Text(
                                        text = appStrings.localBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    if (currentRoute == ROUTE_SETTINGS) {
                                        navController.popBackStack()
                                    } else {
                                        navigateTab(ROUTE_SETTINGS)
                                    }
                                },
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("topbar_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = appStrings.navSettings,
                                    tint = if (currentRoute == ROUTE_SETTINGS || currentRoute == ROUTE_HOST) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                    }
                },
                bottomBar = {
                    if (!useRail && !isEditorRoute) {
                        NavigationBar {
                            AppDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val lbl = dest.label(appStrings)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(dest.route) },
                                    icon = {
                                        if (dest == AppDestination.REPORTS && readyBatchCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge {
                                                        Text(appStrings.localizedNumber(readyBatchCount))
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = lbl
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = lbl
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = lbl,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                    if (useRail && !isEditorRoute) {
                        NavigationRail {
                            AppDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val lbl = dest.label(appStrings)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTab(dest.route) },
                                    icon = {
                                        if (dest == AppDestination.REPORTS && readyBatchCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge {
                                                        Text(appStrings.localizedNumber(readyBatchCount))
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = lbl
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = lbl
                                            )
                                        }
                                    },
                                    label = { Text(lbl) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = AppDestination.QUIZZES.route,
                        enterTransition = { fadeIn(animationSpec = tween(UiConfig.Layout.NavTransitionDurationMs)) },
                        exitTransition = { fadeOut(animationSpec = tween(UiConfig.Layout.NavTransitionDurationMs)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(UiConfig.Layout.NavTransitionDurationMs)) },
                        popExitTransition = { fadeOut(animationSpec = tween(UiConfig.Layout.NavTransitionDurationMs)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(AppDestination.QUIZZES.route) {
                            QuizzesScreen(
                                quizzesState = quizzesState,
                                selectedQuiz = selectedQuiz,
                                defaultSchoolName = defaultSchoolName,
                                defaultSubject = defaultSubject,
                                defaultCurriculum = defaultCurriculum,
                                defaultExamTime = defaultExamTime,
                                pendingPreviewQuizId = pendingPreviewQuizId,
                                onConsumePendingPreview = { pendingPreviewQuizId = null },
                                onSelectQuiz = viewModel::selectQuiz,
                                onNavigateToScan = { navigateTab(AppDestination.SCAN.route) },
                                onCreateQuiz = {
                                    navController.navigate("quiz_editor")
                                },
                                onEditQuiz = { quiz ->
                                    navController.navigate("quiz_editor?quizId=${quiz.id}")
                                },
                                onEditTemplateLayout = { quiz ->
                                    navController.navigate("template_editor/${quiz.id}")
                                },
                                onUpdateOmrFieldConfig = { quiz, cfg ->
                                    viewModel.saveOrUpdateQuiz(quiz.withOmrFieldConfig(cfg))
                                },
                                onDeleteQuiz = viewModel::deleteQuiz,
                                onExportPng = { quiz, share -> viewModel.exportQuizPng(context, quiz, share) },
                                onExportPdf = { quiz, share -> viewModel.exportQuizPdf(context, quiz, share) },
                                onExportExamDocPdf = { quiz, includeOmr, includeKey, share ->
                                    viewModel.exportExamDocumentPdf(context, quiz, includeOmr, includeKey, share)
                                },
                                onExportExamDocx = { quiz, includeOmr, includeKey, share ->
                                    viewModel.exportExamDocx(context, quiz, includeOmr, includeKey, share)
                                },
                                onExportExcelTemplate = { quiz, asXlsx, share ->
                                    viewModel.exportExamExcelTemplate(context, quiz, asXlsx, share)
                                },
                                onCopyAiPrompt = { quiz, subOverride, currOverride ->
                                    viewModel.copyAiTemplatePrompt(context, quiz, subOverride, currOverride)
                                },
                                onImportExcelIntoQuiz = { uri, quiz ->
                                    viewModel.importExamSpreadsheetIntoQuiz(context, uri, quiz)
                                },
                                onGenerateShuffledVersions = { baseQuiz, versionCount, keepOriginal, shuffleOpts, exportPdf, includeOmr, includeKey, share, onDone ->
                                    viewModel.generateShuffledVersions(
                                        context = context,
                                        baseQuiz = baseQuiz,
                                        versionCount = versionCount,
                                        keepVersionAOriginal = keepOriginal,
                                        shuffleOptions = shuffleOpts,
                                        exportMultiPdf = exportPdf,
                                        includeOmrPage = includeOmr,
                                        includeAnswerKeyPage = includeKey,
                                        shareImmediately = share
                                    ) {
                                        onDone()
                                    }
                                }
                            )
                        }
                        composable(
                            route = ROUTE_QUIZ_EDITOR,
                            arguments = listOf(
                                navArgument("quizId") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            val quizId = entry.arguments?.getString("quizId").orEmpty()
                            val targetQuiz = if (quizId.isNotBlank()) {
                                quizzes.firstOrNull { it.id == quizId }
                            } else {
                                null
                            }
                            QuizEditorScreen(
                                initial = targetQuiz,
                                customTypes = customTypes,
                                defaultScoringMode = defaultScoringMode,
                                defaultPointsPerQuestion = defaultPointsPerQuestion,
                                defaultSchoolName = defaultSchoolName,
                                defaultSubject = defaultSubject,
                                defaultCurriculum = defaultCurriculum,
                                defaultExamTime = defaultExamTime,
                                defaultLayout = defaultExamLayout,
                                savedTemplates = savedLayoutTemplates,
                                onOpenSettings = {
                                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                                },
                                onBack = { navController.popBackStack() },
                                onSave = { quiz, openExamDocAfter ->
                                    viewModel.saveOrUpdateQuiz(quiz) { saved ->
                                        if (openExamDocAfter) {
                                            pendingPreviewQuizId = saved.id
                                        }
                                        navController.popBackStack()
                                    }
                                },
                                onExportExcelTemplate = { quiz, asXlsx, share ->
                                    viewModel.exportExamExcelTemplate(context, quiz, asXlsx, share)
                                },
                                onCopyAiPrompt = { quiz ->
                                    viewModel.copyAiTemplatePrompt(context, quiz)
                                },
                                onParseExcelIntoDraft = { uri, draft, onParsed ->
                                    viewModel.parseExamSpreadsheetDraft(context, uri, draft, onParsed)
                                }
                            )
                        }
                        composable(AppDestination.CLASSES.route) {
                            ClassesScreen(
                                classesState = classesState,
                                studentsState = studentsState,
                                selectedClass = selectedClass,
                                isBusy = isBusy,
                                onSelectClass = viewModel::selectClass,
                                onScanClass = { cls ->
                                    viewModel.selectClass(cls.id)
                                    navigateTab(AppDestination.SCAN.route)
                                },
                                onSaveClass = viewModel::saveClass,
                                onDeleteClass = viewModel::deleteClass,
                                onSaveStudent = viewModel::saveStudent,
                                onDeleteStudent = viewModel::deleteStudent,
                                onExportRosterTemplate = { asXlsx, share ->
                                    viewModel.exportRosterTemplate(context, asXlsx, share)
                                },
                                onParseRosterFile = { uri, fallback, onParsed ->
                                    viewModel.parseRosterSpreadsheet(context, uri, fallback, onParsed)
                                },
                                onConfirmRosterImport = viewModel::importRosterPreview
                            )
                        }
                        composable(ROUTE_TEMPLATE_EDITOR) { entry ->
                            val quizId = entry.arguments?.getString("quizId").orEmpty()
                            val targetQuiz = quizzes.firstOrNull { it.id == quizId } ?: selectedQuiz
                            ExamTemplateEditScreen(
                                quiz = targetQuiz,
                                defaultSchoolName = defaultSchoolName,
                                defaultSubject = defaultSubject,
                                defaultCurriculum = defaultCurriculum,
                                defaultExamTime = defaultExamTime,
                                defaultLayout = defaultExamLayout,
                                savedTemplates = savedLayoutTemplates,
                                onBack = { navController.popBackStack() },
                                onSaveLayout = { updatedQuiz, previewAfter, saveAsDefault ->
                                    viewModel.saveExamLayout(updatedQuiz, saveAsDefault) { saved ->
                                        if (previewAfter) {
                                            pendingPreviewQuizId = saved.id
                                        }
                                        navController.popBackStack()
                                    }
                                },
                                onSaveAsTemplate = { name, updatedQuiz ->
                                    viewModel.saveReusableLayoutTemplate(name, updatedQuiz)
                                },
                                onDeleteTemplate = viewModel::deleteReusableLayoutTemplate,
                                onApplyLayoutToAll = { updatedQuiz ->
                                    viewModel.applyLayoutToAllExams(updatedQuiz.toLayoutTemplate())
                                }
                            )
                        }
                        composable(AppDestination.SCAN.route) {
                            BackHandler(enabled = pendingReview == null) {
                                navigateTab(AppDestination.QUIZZES.route)
                            }
                            ScanScreen(
                                quizzes = quizzes,
                                selectedQuiz = selectedQuiz,
                                classes = classes,
                                students = students,
                                selectedClass = selectedClass,
                                selectedRosterStudent = selectedRosterStudent,
                                existingResults = results,
                                pendingReview = pendingReview,
                                isBusy = isBusy,
                                isBatchMode = isBatchMode,
                                batchAutoAssignRoster = batchAutoAssignRoster,
                                batchQueue = batchQueue,
                                lastBatchCapturedSeq = lastBatchCapturedSeq,
                                onSelectQuiz = viewModel::selectQuiz,
                                onSelectClass = viewModel::selectClass,
                                onSelectRosterStudent = viewModel::selectRosterStudent,
                                onNavigateToQuizzes = { navigateTab(AppDestination.QUIZZES.route) },
                                onProcessBitmap = viewModel::processBitmapForGrading,
                                onProcessPhotoUri = { uri, quiz ->
                                    viewModel.processPhotoUriForGrading(context, uri, quiz)
                                },
                                onProcessBatchPhotoUris = { uris, quiz ->
                                    viewModel.enqueuePhotoUrisForBatch(context, uris, quiz)
                                },
                                onLiveFrameLocked = viewModel::setPendingScanFromLiveFrame,
                                onBatchLiveFrameLocked = viewModel::enqueueLiveFrameInBatch,
                                onRunSampleScan = viewModel::runSampleScanSimulation,
                                onRunBatchSampleScan = viewModel::enqueueSampleScanInBatch,
                                onSetBatchMode = viewModel::setBatchMode,
                                onToggleBatchAutoAssignRoster = viewModel::setBatchAutoAssignRoster,
                                onInspectBatchItem = viewModel::inspectBatchItem,
                                onRemoveBatchItem = viewModel::removeBatchItem,
                                onClearBatchQueue = { viewModel.clearBatchQueue() },
                                onCommitBatchToAnalytics = {
                                    viewModel.commitBatchQueueToAnalytics { count ->
                                        if (count > 0) {
                                            navigateTab(AppDestination.REPORTS.route)
                                        }
                                    }
                                },
                                onTogglePendingAnswer = viewModel::togglePendingAnswer,
                                onUpdateTextAnswer = viewModel::updatePendingTextAnswer,
                                onUpdateStudentInfo = viewModel::updatePendingStudentInfo,
                                onSelectPendingClass = viewModel::selectPendingClass,
                                onSelectPendingRosterStudent = viewModel::selectPendingRosterStudent,
                                onCommitResult = viewModel::commitPendingScanResult,
                                onDismissReview = viewModel::dismissPendingReview
                            )
                        }
                        composable(AppDestination.RESULTS.route) {
                            ResultsScreen(
                                quizzes = quizzes,
                                selectedQuiz = selectedQuiz,
                                classes = classes,
                                selectedClass = selectedClass,
                                resultsState = resultsState,
                                onSelectQuiz = viewModel::selectQuiz,
                                onNavigateToScan = { navigateTab(AppDestination.SCAN.route) },
                                onUpdateResult = viewModel::updateExistingResult,
                                onDeleteResult = viewModel::deleteResult
                            )
                        }
                        composable(AppDestination.REPORTS.route) {
                            val pendingBatchForQuiz = remember(batchQueue, selectedQuiz?.id) {
                                val targetId = selectedQuiz?.id
                                batchQueue.count {
                                    (targetId == null || it.quiz.id == targetId) &&
                                        (it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK)
                                }
                            }
                            AnalyticsScreen(
                                quizzes = quizzes,
                                selectedQuiz = selectedQuiz,
                                analytics = selectedAnalytics,
                                results = results,
                                pendingBatchCount = pendingBatchForQuiz,
                                isBusy = isBusy,
                                onSelectQuiz = viewModel::selectQuiz,
                                onNavigateToScan = { navigateTab(AppDestination.SCAN.route) },
                                onSyncBatchToAnalytics = {
                                    viewModel.commitBatchQueueToAnalytics(selectedQuiz?.id)
                                },
                                onExportPdfReport = { quiz, analytics, resList ->
                                    viewModel.exportAnalyticsPdf(context, quiz, analytics, resList)
                                },
                                onExportCsvReport = { quiz, resList ->
                                    viewModel.exportAnalyticsCsv(context, quiz, resList)
                                }
                            )
                        }
                        composable(ROUTE_HOST) {
                            HostScreen(
                                hostState = hostState,
                                quizCount = quizzes.size,
                                resultCount = results.size,
                                onStartHost = viewModel::startHostServer,
                                onStopHost = viewModel::stopHostServer,
                                onUpdatePin = viewModel::updateHostPin,
                                onRefreshInterfaces = viewModel::refreshHostInterfaces,
                                onShowMessage = { msg ->
                                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(ROUTE_SETTINGS) {
                            BackHandler {
                                navController.popBackStack()
                            }
                            SettingsScreen(
                                isArabic = isArabic,
                                arabicNumeralStyle = arabicNumeralStyle,
                                themeMode = themeMode,
                                defaultScoringMode = defaultScoringMode,
                                defaultPointsPerQuestion = defaultPointsPerQuestion,
                                defaultSchoolName = defaultSchoolName,
                                defaultSubject = defaultSubject,
                                defaultCurriculum = defaultCurriculum,
                                defaultExamTime = defaultExamTime,
                                examTimePresets = examTimePresets,
                                customTypes = customTypes,
                                hostState = hostState,
                                quizCount = quizzes.size,
                                resultCount = results.size,
                                onSetLanguage = viewModel::setLanguage,
                                onSetArabicNumeralStyle = viewModel::setArabicNumeralStyle,
                                onSetThemeMode = viewModel::setThemeMode,
                                onUpdateDefaults = viewModel::updateDefaultQuizSettings,
                                onUpdateExamDefaults = viewModel::updateExamHeaderDefaults,
                                onAddExamTimePreset = viewModel::addExamTimePreset,
                                onRemoveExamTimePreset = viewModel::removeExamTimePreset,
                                onResetExamTimePresets = viewModel::resetExamTimePresets,
                                defaultLayout = defaultExamLayout,
                                savedLayoutTemplates = savedLayoutTemplates,
                                onResetDefaultLayout = viewModel::clearDefaultExamLayout,
                                onSetDefaultLayoutTemplate = { tpl -> viewModel.saveDefaultExamLayout(tpl) },
                                onDeleteLayoutTemplate = viewModel::deleteReusableLayoutTemplate,
                                onApplyLayoutToAllExams = { tpl -> viewModel.applyLayoutToAllExams(tpl) },
                                onSaveCustomType = viewModel::saveCustomQuestionType,
                                onDeleteCustomType = viewModel::deleteCustomQuestionType,
                                onStartHost = viewModel::startHostServer,
                                onStopHost = viewModel::stopHostServer,
                                onUpdatePin = viewModel::updateHostPin,
                                onShowMessage = { msg ->
                                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onOpenHostConsole = {
                                    navController.navigate(ROUTE_HOST) { launchSingleTop = true }
                                }
                            )
                        }
                    }
                }
            }
        }
        }
    }
}
