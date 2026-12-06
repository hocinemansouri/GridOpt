package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Size
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.i18n.LocalAppStrings
import com.example.omr.OmrGrader
import com.example.omr.OmrScanOutput
import com.example.omr.OmrScannerEngine
import com.example.omr.OmrStabilityTracker
import com.example.omr.QuestionGradeStatus
import com.example.omr.ScanStatus
import com.example.omr.SheetCorners
import com.example.omr.SheetSpec
import com.example.omr.StudentMatching
import com.example.ui.BatchScanQueueItem
import com.example.ui.PendingScanReview
import com.example.ui.components.BatchQueueTrayCard
import com.example.ui.components.BubbleToggleChip
import com.example.ui.components.ConfidenceBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.QuestionTypePill
import com.example.ui.components.QuizSelectorDropdown
import com.example.ui.components.ScanModeToggleBar
import com.example.ui.components.ScoreBadge
import com.example.ui.components.SheetPhotoViewerDialog
import com.example.ui.components.SyncDialogWindowLayoutDirection
import com.example.ui.config.UiConfig
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.OpticalTeal
import com.example.ui.theme.OpticalTealBright
import com.example.ui.theme.RoseError
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

private data class LockedYFrameSnapshot(
    val yBytes: ByteArray,
    val width: Int,
    val height: Int,
    val rowStride: Int,
    val rotationDegrees: Int
)

@Composable
fun ScanScreen(
    quizzes: List<QuizTemplate>,
    selectedQuiz: QuizTemplate?,
    classes: List<SchoolClass> = emptyList(),
    students: List<RosterStudent> = emptyList(),
    selectedClass: SchoolClass? = null,
    selectedRosterStudent: RosterStudent? = null,
    existingResults: List<ScanResult> = emptyList(),
    pendingReview: PendingScanReview?,
    isBusy: Boolean,
    isBatchMode: Boolean = false,
    isBatchPaused: Boolean = false,
    batchAutoAssignRoster: Boolean = true,
    batchQueue: List<BatchScanQueueItem> = emptyList(),
    lastBatchCapturedSeq: Int = 0,
    onSelectQuiz: (String) -> Unit,
    onSelectClass: (String?) -> Unit = {},
    onSelectRosterStudent: (String?) -> Unit = {},
    onNavigateToQuizzes: () -> Unit,
    onProcessBitmap: (Bitmap, QuizTemplate) -> Unit,
    onProcessPhotoUri: (Uri, QuizTemplate) -> Unit = { _, _ -> },
    onProcessBatchPhotoUris: (List<Uri>, QuizTemplate) -> Unit = { _, _ -> },
    onLiveFrameLocked: (QuizTemplate, OmrScanOutput, Bitmap?) -> Unit,
    onBatchLiveFrameLocked: (QuizTemplate, OmrScanOutput, Bitmap?) -> Unit = { _, _, _ -> },
    onRunSampleScan: (QuizTemplate) -> Unit,
    onRunBatchSampleScan: (QuizTemplate) -> Unit = {},
    onSetBatchMode: (Boolean) -> Unit = {},
    onToggleBatchPaused: (Boolean) -> Unit = {},
    onToggleBatchAutoAssignRoster: (Boolean) -> Unit = {},
    onInspectBatchItem: (String) -> Unit = {},
    onRetryFailedBatchItem: (String) -> Unit = {},
    onRemoveBatchItem: (String) -> Unit = {},
    onClearFailedBatchItems: () -> Unit = {},
    onClearBatchQueue: () -> Unit = {},
    onCommitBatchToAnalytics: () -> Unit = {},
    onTogglePendingAnswer: (Int, String) -> Unit,
    onUpdateTextAnswer: (Int, String) -> Unit,
    onUpdateStudentInfo: (String, String) -> Unit,
    onSelectPendingClass: (SchoolClass?) -> Unit = {},
    onSelectPendingRosterStudent: (RosterStudent?) -> Unit = {},
    onCommitResult: () -> Unit,
    onDismissReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val quiz = selectedQuiz ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            onProcessPhotoUri(uri, quiz)
        }
    }

    val batchPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(UiConfig.Scanner.BatchMaxMultiSelectPhotos)
    ) { uris ->
        val quiz = selectedQuiz ?: return@rememberLauncherForActivityResult
        if (uris.isNotEmpty()) {
            onProcessBatchPhotoUris(uris, quiz)
        }
    }

    if (quizzes.isEmpty() || selectedQuiz == null) {
        Box(modifier = modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.Quiz,
                title = s.createQuizFirstTitle,
                subtitle = s.createQuizFirstSubtitle,
                action = {
                    Button(onClick = onNavigateToQuizzes) {
                        Text(s.goToQuizzes)
                    }
                }
            )
        }
        return
    }

    // Live camera state is isolated inside LiveCameraCard to prevent 30fps screen-wide recompositions.

    var showPreScanStudentPicker by rememberSaveable { mutableStateOf(false) }
    var classDropdownExpanded by remember { mutableStateOf(false) }
    val gradedStudentIdsForQuiz = remember(existingResults, selectedQuiz.id) {
        existingResults
            .filter { it.quizId == selectedQuiz.id && it.studentId.isNotBlank() }
            .map { it.studentId }
            .toSet()
    }
    val gradedNamesForQuiz = remember(existingResults, selectedQuiz.id) {
        existingResults
            .filter { it.quizId == selectedQuiz.id }
            .map { it.studentName.trim().lowercase() }
            .toSet()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = UiConfig.Layout.ScreenHorizontalPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
    ) {
        QuizSelectorDropdown(
            quizzes = quizzes,
            selectedQuiz = selectedQuiz,
            onSelectQuiz = onSelectQuiz
        )

        ScanModeToggleBar(
            isBatchMode = isBatchMode,
            isBatchPaused = isBatchPaused,
            autoAssignRoster = batchAutoAssignRoster,
            hasRoster = classes.isNotEmpty() || students.isNotEmpty(),
            queueCount = batchQueue.size,
            onSetBatchMode = onSetBatchMode,
            onToggleBatchPaused = onToggleBatchPaused,
            onToggleAutoAssignRoster = onToggleBatchAutoAssignRoster
        )

        if (classes.isNotEmpty() || students.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    FilterChip(
                        selected = selectedClass != null,
                        onClick = { classDropdownExpanded = true },
                        leadingIcon = {
                            Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                text = selectedClass?.name ?: s.allClassesFilter,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_class_selector_chip")
                    )
                    if (classDropdownExpanded) {
                        DropdownMenu(
                            expanded = true,
                            onDismissRequest = { classDropdownExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(s.allClassesFilter) },
                                onClick = {
                                    onSelectClass(null)
                                    classDropdownExpanded = false
                                }
                            )
                            classes.forEach { cls ->
                                DropdownMenuItem(
                                    text = {
                                        Text("${cls.name} (${s.localizedNumber(cls.studentCount)})")
                                    },
                                    onClick = {
                                        onSelectClass(cls.id)
                                        classDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                FilterChip(
                    selected = selectedRosterStudent != null,
                    onClick = { showPreScanStudentPicker = true },
                    leadingIcon = {
                        Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            text = selectedRosterStudent?.fullName ?: s.nextStudentLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = if (selectedRosterStudent != null) {
                        {
                            IconButton(
                                onClick = { onSelectRosterStudent(null) },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = s.clearStudentSelection, modifier = Modifier.size(14.dp))
                            }
                        }
                    } else null,
                    modifier = Modifier
                        .weight(1.25f)
                        .testTag("scan_next_student_chip")
                )
            }
        }

        LiveCameraCard(
            selectedQuiz = selectedQuiz,
            hasCameraPermission = hasCameraPermission,
            isReviewOpen = pendingReview != null,
            isBusy = isBusy,
            isBatchMode = isBatchMode,
            isBatchPaused = isBatchPaused,
            lastBatchCapturedSeq = lastBatchCapturedSeq,
            onRequestCameraPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onLiveFrameLocked = { quiz, scanOut, bmp ->
                if (isBatchMode) {
                    onBatchLiveFrameLocked(quiz, scanOut, bmp)
                } else {
                    onLiveFrameLocked(quiz, scanOut, bmp)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    if (isBatchMode) {
                        batchPhotoPickerLauncher.launch(req)
                    } else {
                        photoPickerLauncher.launch(req)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("import_sheet_photo_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isBatchMode) s.importBatchPhotosLabel else s.importPhoto, maxLines = 1)
            }

            OutlinedButton(
                onClick = {
                    if (isBatchMode) onRunBatchSampleScan(selectedQuiz)
                    else onRunSampleScan(selectedQuiz)
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("test_sample_scan_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.testSheetCv, maxLines = 1)
            }
        }

        if (isBatchMode || batchQueue.isNotEmpty()) {
            BatchQueueTrayCard(
                queueItems = batchQueue,
                isBusy = isBusy,
                onInspectItem = onInspectBatchItem,
                onRetryItem = onRetryFailedBatchItem,
                onRemoveItem = onRemoveBatchItem,
                onClearFailedItems = onClearFailedBatchItems,
                onClearQueue = onClearBatchQueue,
                onCommitBatchToAnalytics = onCommitBatchToAnalytics
            )
        }
    }

    if (showPreScanStudentPicker) {
        RosterStudentPickerDialog(
            classes = classes,
            students = students,
            initialClassId = selectedClass?.id.orEmpty(),
            gradedStudentIds = gradedStudentIdsForQuiz,
            gradedStudentNames = gradedNamesForQuiz,
            onSelectStudent = { st ->
                onSelectRosterStudent(st.id)
                showPreScanStudentPicker = false
            },
            onDismiss = { showPreScanStudentPicker = false }
        )
    }

    if (pendingReview != null) {
        ScanReviewDialog(
            review = pendingReview,
            classes = classes,
            students = students,
            existingResults = existingResults,
            isBusy = isBusy,
            onToggleAnswer = onTogglePendingAnswer,
            onUpdateTextAnswer = onUpdateTextAnswer,
            onUpdateStudentInfo = onUpdateStudentInfo,
            onSelectPendingClass = onSelectPendingClass,
            onSelectPendingStudent = onSelectPendingRosterStudent,
            onSave = onCommitResult,
            onDismiss = onDismissReview
        )
    }
}

@Composable
private fun LiveCameraCard(
    selectedQuiz: QuizTemplate,
    hasCameraPermission: Boolean,
    isReviewOpen: Boolean,
    isBusy: Boolean,
    isBatchMode: Boolean,
    isBatchPaused: Boolean = false,
    lastBatchCapturedSeq: Int,
    onRequestCameraPermission: () -> Unit,
    onLiveFrameLocked: (QuizTemplate, OmrScanOutput, Bitmap?) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    var liveOverlay by remember { mutableStateOf<OmrScanOutput?>(null) }
    var autoCaptureEnabled by rememberSaveable { mutableStateOf(true) }
    var torchEnabled by rememberSaveable { mutableStateOf(false) }
    var captureTriggered by remember { mutableStateOf(false) }
    var captureCooldownUntilMs by remember { mutableLongStateOf(0L) }
    var wasReviewOpen by remember { mutableStateOf(false) }
    var awaitingSheetSwap by remember { mutableStateOf(false) }
    var lastCapturedCorners by remember { mutableStateOf<SheetCorners?>(null) }
    var swapAbsentFrames by remember { mutableStateOf(0) }
    var batchFlashSeq by remember { mutableStateOf<Int?>(null) }
    val stabilityTracker = remember(selectedQuiz.id) {
        OmrStabilityTracker(requiredFrames = UiConfig.Scanner.BatchStabilityFramesRequired)
    }
    val latestLockedFrameRef = remember { AtomicReference<LockedYFrameSnapshot?>(null) }

    LaunchedEffect(selectedQuiz.id, isBatchMode) {
        stabilityTracker.reset()
        liveOverlay = null
        latestLockedFrameRef.set(null)
        captureTriggered = false
        awaitingSheetSwap = false
        lastCapturedCorners = null
        swapAbsentFrames = 0
    }

    LaunchedEffect(lastBatchCapturedSeq) {
        if (isBatchMode && lastBatchCapturedSeq > 0) {
            batchFlashSeq = lastBatchCapturedSeq
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(UiConfig.Scanner.BatchFlashBannerDurationMs)
            batchFlashSeq = null
        }
    }

    LaunchedEffect(isReviewOpen, isBusy) {
        if (isReviewOpen) {
            wasReviewOpen = true
        } else if (wasReviewOpen) {
            wasReviewOpen = false
            captureCooldownUntilMs = SystemClock.elapsedRealtime() + UiConfig.Scanner.SingleReviewCooldownMs
            stabilityTracker.reset()
            latestLockedFrameRef.set(null)
            liveOverlay = null
        }
        if ((!isBusy || isBatchMode) && !isReviewOpen) {
            captureTriggered = false
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF090E1A))
        ) {
            if (hasCameraPermission) {
                val isAnalyzerPaused = isReviewOpen ||
                    (isBatchMode && isBatchPaused) ||
                    (!isBatchMode && (isBusy || captureTriggered))
                OmrCameraPreview(
                    quiz = selectedQuiz,
                    torchEnabled = torchEnabled,
                    paused = isAnalyzerPaused,
                    onAnalysisResult = { out, snapshot ->
                        if (isAnalyzerPaused) return@OmrCameraPreview
                        liveOverlay = out
                        if (snapshot != null) {
                            latestLockedFrameRef.set(snapshot)
                        }
                        if (isBatchMode && awaitingSheetSwap) {
                            val prev = lastCapturedCorners
                            val cur = out.corners
                            if (out.status != ScanStatus.LOCKED_AND_GRADED || cur == null) {
                                swapAbsentFrames++
                                if (swapAbsentFrames >= UiConfig.Scanner.BatchSwapAbsentFramesRequired) {
                                    awaitingSheetSwap = false
                                    swapAbsentFrames = 0
                                    lastCapturedCorners = null
                                }
                            } else if (prev != null) {
                                swapAbsentFrames = 0
                                val minDim = min(out.imageWidth, out.imageHeight).coerceAtLeast(1).toFloat()
                                val shift = cur.largestMarkerShiftFrom(prev)
                                if ((shift / minDim) >= UiConfig.Scanner.BatchSameSheetShiftThreshold) {
                                    awaitingSheetSwap = false
                                    lastCapturedCorners = null
                                }
                            }
                            if (awaitingSheetSwap) {
                                stabilityTracker.reset()
                                return@OmrCameraPreview
                            }
                        }

                        if (autoCaptureEnabled && SystemClock.elapsedRealtime() >= captureCooldownUntilMs) {
                            val stability = stabilityTracker.update(out)
                            if (stability.readyToCapture) {
                                val snap = latestLockedFrameRef.getAndSet(null)
                                if (snap != null) {
                                    val bmp = OmrScannerEngine.yBytesToBitmap(
                                        snap.yBytes, snap.width, snap.height, snap.rowStride, snap.rotationDegrees
                                    )
                                    if (isBatchMode) {
                                        captureCooldownUntilMs =
                                            SystemClock.elapsedRealtime() + UiConfig.Scanner.BatchCaptureCooldownMs
                                        lastCapturedCorners = out.corners
                                        awaitingSheetSwap = true
                                        swapAbsentFrames = 0
                                        stabilityTracker.reset()
                                    } else {
                                        captureTriggered = true
                                    }
                                    onLiveFrameLocked(selectedQuiz, out, bmp)
                                }
                            }
                        } else {
                            stabilityTracker.reset()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                OmrArOverlay(
                    output = liveOverlay,
                    modifier = Modifier.fillMaxSize()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val (pillText, pillColor) = when {
                        isBatchMode && isBatchPaused -> s.batchPausedPill to AmberWarn
                        isBatchMode && awaitingSheetSwap -> s.swapSheetPrompt to OpticalTeal
                        liveOverlay?.status == ScanStatus.LOCKED_AND_GRADED -> s.fourCornersLocked to EmeraldGrade
                        liveOverlay?.status == ScanStatus.PARTIAL_MARKERS -> s.alignFourCorners to AmberWarn
                        else -> s.pointCameraPrompt to Color(0xFF334155)
                    }
                    Surface(
                        color = pillColor.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(99.dp)
                    ) {
                        Text(
                            text = pillText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape
                    ) {
                        IconButton(onClick = { torchEnabled = !torchEnabled }) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = "Torch",
                                tint = Color.White
                            )
                        }
                    }
                }

                if (batchFlashSeq != null) {
                    Surface(
                        color = EmeraldGrade.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(99.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = s.formatText(s.batchCapturedFlashFormat, batchFlashSeq),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = autoCaptureEnabled,
                        onClick = { autoCaptureEnabled = !autoCaptureEnabled },
                        label = { Text(if (autoCaptureEnabled) s.autoLockOn else s.manualMode) }
                    )

                    Button(
                        onClick = {
                            val current = liveOverlay
                            val snap = latestLockedFrameRef.getAndSet(null)
                            if (current != null && current.status == ScanStatus.LOCKED_AND_GRADED && snap != null && (isBatchMode || !captureTriggered)) {
                                stabilityTracker.reset()
                                val bmp = OmrScannerEngine.yBytesToBitmap(
                                    snap.yBytes, snap.width, snap.height, snap.rowStride, snap.rotationDegrees
                                )
                                if (isBatchMode) {
                                    captureCooldownUntilMs =
                                        SystemClock.elapsedRealtime() + UiConfig.Scanner.BatchCaptureCooldownMs
                                    lastCapturedCorners = current.corners
                                    awaitingSheetSwap = true
                                    swapAbsentFrames = 0
                                } else {
                                    captureTriggered = true
                                }
                                onLiveFrameLocked(selectedQuiz, current, bmp)
                            }
                        },
                        enabled = liveOverlay?.status == ScanStatus.LOCKED_AND_GRADED && (isBatchMode || (!isBusy && !captureTriggered)),
                        shape = CircleShape,
                        modifier = Modifier.testTag("manual_capture_button")
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(s.gradeNow)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = OpticalTealBright,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = s.cameraPermissionTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = s.cameraPermissionRationale,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1)
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onRequestCameraPermission,
                        modifier = Modifier.testTag("grant_camera_button")
                    ) {
                        Text(s.enableCamera)
                    }
                }
            }

            if (isBusy && !isBatchMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = OpticalTealBright)
                }
            }
        }
    }
}

@Composable
private fun OmrCameraPreview(
    quiz: QuizTemplate,
    torchEnabled: Boolean,
    paused: Boolean,
    onAnalysisResult: (OmrScanOutput, LockedYFrameSnapshot?) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var providerRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var analysisRef by remember { mutableStateOf<ImageAnalysis?>(null) }
    var isDisposed by remember { mutableStateOf(false) }

    val spec = remember(quiz) { SheetSpec.fromQuiz(quiz) }
    val currentPaused by rememberUpdatedState(paused)
    val currentSpec by rememberUpdatedState(spec)
    val currentOnAnalysisResult by rememberUpdatedState(onAnalysisResult)

    LaunchedEffect(torchEnabled, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(torchEnabled)
    }

    DisposableEffect(lifecycleOwner) {
        isDisposed = false
        onDispose {
            isDisposed = true
            analysisRef?.clearAnalyzer()
            runCatching { cameraRef?.cameraControl?.enableTorch(false) }
            runCatching { providerRef?.unbindAll() }
            executor.shutdownNow()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FIT_CENTER
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                if (isDisposed) return@addListener
                val provider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                providerRef = provider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 960),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysisRef = analysis

                analysis.setAnalyzer(executor) { imageProxy: ImageProxy ->
                    try {
                        if (!isDisposed && !currentPaused) {
                            val activeSpec = currentSpec
                            val yPlane = imageProxy.planes[0]
                            val buffer = yPlane.buffer
                            val bytes = ByteArray(buffer.remaining())
                            buffer.get(bytes)
                            val rotDeg = imageProxy.imageInfo.rotationDegrees
                            val result = OmrScannerEngine.scanYPlane(
                                yBytes = bytes,
                                width = imageProxy.width,
                                height = imageProxy.height,
                                rowStride = yPlane.rowStride,
                                rotationDegrees = rotDeg,
                                spec = activeSpec
                            )
                            val snap = if (result.status == ScanStatus.LOCKED_AND_GRADED) {
                                LockedYFrameSnapshot(
                                    yBytes = bytes,
                                    width = imageProxy.width,
                                    height = imageProxy.height,
                                    rowStride = yPlane.rowStride,
                                    rotationDegrees = rotDeg
                                )
                            } else null
                            previewView.post {
                                if (!isDisposed && !currentPaused) {
                                    currentOnAnalysisResult(result, snap)
                                }
                            }
                        }
                    } finally {
                        imageProxy.close()
                    }
                }

                runCatching {
                    provider.unbindAll()
                    cameraRef = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = modifier
    )
}

@Composable
private fun OmrArOverlay(
    output: OmrScanOutput?,
    modifier: Modifier = Modifier
) {
    val guidePath = remember { Path() }
    val quadPath = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val guidePadX = w * 0.08f
        val guidePadY = h * 0.08f
        val cornerLen = minOf(w, h) * 0.07f
        val guideColor = Color.White.copy(alpha = 0.45f)
        val stroke = Stroke(width = 3.dp.toPx())

        guidePath.reset()
        guidePath.moveTo(guidePadX, guidePadY + cornerLen)
        guidePath.lineTo(guidePadX, guidePadY)
        guidePath.lineTo(guidePadX + cornerLen, guidePadY)

        guidePath.moveTo(w - guidePadX - cornerLen, guidePadY)
        guidePath.lineTo(w - guidePadX, guidePadY)
        guidePath.lineTo(w - guidePadX, guidePadY + cornerLen)

        guidePath.moveTo(guidePadX, h - guidePadY - cornerLen)
        guidePath.lineTo(guidePadX, h - guidePadY)
        guidePath.lineTo(guidePadX + cornerLen, h - guidePadY)

        guidePath.moveTo(w - guidePadX - cornerLen, h - guidePadY)
        guidePath.lineTo(w - guidePadX, h - guidePadY)
        guidePath.lineTo(w - guidePadX, h - guidePadY - cornerLen)
        drawPath(guidePath, color = guideColor, style = stroke)

        val scan = output ?: return@Canvas
        if (scan.imageWidth <= 0 || scan.imageHeight <= 0) return@Canvas
        val scale = minOf(w / scan.imageWidth.toFloat(), h / scan.imageHeight.toFloat())
        val offsetX = (w - scan.imageWidth * scale) * 0.5f
        val offsetY = (h - scan.imageHeight * scale) * 0.5f

        scan.candidateMarkers.forEach { pt ->
            drawCircle(
                color = AmberWarn.copy(alpha = 0.7f),
                radius = 7.dp.toPx(),
                center = Offset(offsetX + pt.x * scale, offsetY + pt.y * scale)
            )
        }

        scan.corners?.let { quad ->
            quadPath.reset()
            quadPath.moveTo(offsetX + quad.topLeft.x * scale, offsetY + quad.topLeft.y * scale)
            quadPath.lineTo(offsetX + quad.topRight.x * scale, offsetY + quad.topRight.y * scale)
            quadPath.lineTo(offsetX + quad.bottomRight.x * scale, offsetY + quad.bottomRight.y * scale)
            quadPath.lineTo(offsetX + quad.bottomLeft.x * scale, offsetY + quad.bottomLeft.y * scale)
            quadPath.close()
            drawPath(quadPath, color = EmeraldGrade, style = stroke)
        }

        val bubbleStroke = Stroke(width = 2.5.dp.toPx())
        scan.bubbleEvaluations.forEach { eval ->
            if (eval.isMarked || eval.isAmbiguous) {
                val color = if (eval.isAmbiguous) AmberWarn else OpticalTealBright
                drawCircle(
                    color = color,
                    radius = (eval.radiusPx * scale).coerceAtLeast(5f),
                    center = Offset(offsetX + eval.centerImg.x * scale, offsetY + eval.centerImg.y * scale),
                    style = bubbleStroke
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanReviewDialog(
    review: PendingScanReview,
    classes: List<SchoolClass>,
    students: List<RosterStudent>,
    existingResults: List<ScanResult>,
    isBusy: Boolean,
    onToggleAnswer: (Int, String) -> Unit,
    onUpdateTextAnswer: (Int, String) -> Unit,
    onUpdateStudentInfo: (String, String) -> Unit,
    onSelectPendingClass: (SchoolClass?) -> Unit,
    onSelectPendingStudent: (RosterStudent?) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var showOverlayOnThumb by rememberSaveable(review.quiz.id) { mutableStateOf(true) }
    var showFullPhotoViewer by rememberSaveable(review.quiz.id) { mutableStateOf(false) }
    var showStudentPicker by rememberSaveable(review.quiz.id) { mutableStateOf(false) }
    var reviewClassMenuExpanded by remember { mutableStateOf(false) }

    val evaluation = remember(review.quiz, review.editableAnswers, review.editableTextAnswers) {
        OmrGrader.grade(review.quiz, review.editableAnswers, review.editableTextAnswers)
    }
    val gradedIds = remember(existingResults, review.quiz.id) {
        existingResults.filter { it.quizId == review.quiz.id && it.studentId.isNotBlank() }
            .map { it.studentId }.toSet()
    }
    val gradedNames = remember(existingResults, review.quiz.id) {
        existingResults.filter { it.quizId == review.quiz.id }
            .map { it.studentName.trim().lowercase() }.toSet()
    }
    // Warn (but still allow saving) when this student already has a saved result for the exam.
    val alreadyGraded = remember(existingResults, review.quiz.id, review.studentId, review.studentName) {
        StudentMatching.findDuplicate(review.quiz.id, review.studentId, review.studentName, existingResults) != null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.WideWidthFraction)
                .heightIn(max = UiConfig.Dialog.ViewerMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = UiConfig.Dialog.HeaderHorizontalPadding,
                            vertical = UiConfig.Dialog.HeaderVerticalPadding
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.instantGradeReview, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = review.quiz.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ConfidenceBadge(review.scanOutput.confidence.toDouble())
                        TextButton(onClick = onDismiss) { Text(s.discard) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            ),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "${evaluation.score} / ${evaluation.maxScore}",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${evaluation.correctCount} ${s.correctWord} • ${evaluation.partialCount} ${s.partialWord} • ${evaluation.wrongCount} ${s.wrongWord} • ${evaluation.blankCount} ${s.blankWord}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                ScoreBadge(evaluation.percentage)
                            }
                        }
                    }

                    // Captured Answer Sheet Picture Preview Card
                    review.previewBitmap?.let { rawBmp ->
                        val displayBmp = if (showOverlayOnThumb && review.annotatedBitmap != null) {
                            review.annotatedBitmap
                        } else {
                            rawBmp
                        }
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Image,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = s.capturedSheetPhoto,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        FilterChip(
                                            selected = showOverlayOnThumb,
                                            onClick = { showOverlayOnThumb = !showOverlayOnThumb },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Layers,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text(s.showGradingOverlay, maxLines = 1) }
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(170.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF0F172A))
                                            .clickable { showFullPhotoViewer = true }
                                            .testTag("review_sheet_photo_thumbnail"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = displayBmp.asImageBitmap(),
                                            contentDescription = s.capturedSheetPhoto,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(99.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.ZoomIn,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = s.tapToEnlargeSheet,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (review.scanOutput.ambiguousQuestions.isNotEmpty()) {
                        item {
                            Surface(
                                color = AmberWarn.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = AmberWarn
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${s.verifyLightMarksPrefix} Q${review.scanOutput.ambiguousQuestions.sorted().joinToString(", Q")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    if (classes.isNotEmpty() || students.isNotEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            FilterChip(
                                                selected = review.classId.isNotBlank(),
                                                onClick = { reviewClassMenuExpanded = true },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                                                },
                                                label = {
                                                    Text(
                                                        text = review.className.ifBlank { s.noClassSelected },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("review_class_chip")
                                            )
                                            if (reviewClassMenuExpanded) {
                                                DropdownMenu(
                                                    expanded = true,
                                                    onDismissRequest = { reviewClassMenuExpanded = false }
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text(s.noClassSelected) },
                                                        onClick = {
                                                            onSelectPendingClass(null)
                                                            reviewClassMenuExpanded = false
                                                        }
                                                    )
                                                    classes.forEach { cls ->
                                                        DropdownMenuItem(
                                                            text = { Text("${cls.name} (${s.localizedNumber(cls.studentCount)})") },
                                                            onClick = {
                                                                onSelectPendingClass(cls)
                                                                reviewClassMenuExpanded = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Button(
                                            onClick = { showStudentPicker = true },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.testTag("review_pick_student_btn")
                                        ) {
                                            Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(s.pickSavedStudent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = review.studentName,
                                onValueChange = { if (it.length <= UiConfig.Inputs.MaxShortNameLength) onUpdateStudentInfo(it, review.studentCode) },
                                label = { Text(s.studentNameRequired) },
                                placeholder = { Text("e.g. Nadia Benali") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("review_student_name_input")
                            )
                            OutlinedTextField(
                                value = review.studentCode,
                                onValueChange = { if (it.length <= UiConfig.Inputs.MaxCodeLength) onUpdateStudentInfo(review.studentName, it) },
                                label = { Text(s.studentIdLabel) },
                                placeholder = { Text("1042") },
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    }

                    if (alreadyGraded) {
                        item {
                            Text(
                                text = s.duplicateStudentWarning,
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberWarn,
                                modifier = Modifier.testTag("review_duplicate_student_warning")
                            )
                        }
                    }

                    item {
                        Text(
                            text = s.tapBubblesToAdjust,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    items(
                        count = evaluation.breakdowns.size,
                        key = { evaluation.breakdowns[it].questionNumber },
                        contentType = { "review_question_row" }
                    ) { idx ->
                        val item = evaluation.breakdowns[idx]
                        val qNum = item.questionNumber
                        val isAmbiguous = qNum in review.scanOutput.ambiguousQuestions
                        val statusColor = when (item.status) {
                            QuestionGradeStatus.CORRECT -> EmeraldGrade
                            QuestionGradeStatus.PARTIAL -> AmberWarn
                            QuestionGradeStatus.WRONG -> RoseError
                            QuestionGradeStatus.BLANK -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isAmbiguous) AmberWarn.copy(alpha = 0.08f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Q${qNum.toString().padStart(2, '0')}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        QuestionTypePill(
                                            type = item.questionType,
                                            customName = item.customTypeName
                                        )
                                    }
                                    val keyDisplay = if (item.questionType == QuestionType.TEXT_ANSWER) {
                                        "${s.expectedKeyPrefix} ${item.expectedText.ifBlank { "-" }}"
                                    } else {
                                        "${s.expectedKeyPrefix} ${item.correctAnswers.joinToString("")}"
                                    }
                                    Text(
                                        text = keyDisplay,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor
                                    )
                                }

                                when (item.questionType) {
                                    QuestionType.YES_NO -> {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("Y" to s.yesLabel, "N" to s.noLabel).forEach { (code, lbl) ->
                                                val isSelected = code in item.studentAnswers
                                                val isKey = code in item.correctAnswers
                                                BubbleToggleChip(
                                                    letter = code,
                                                    displayLabel = lbl,
                                                    isWidePill = true,
                                                    selected = isSelected,
                                                    isCorrectHighlight = when {
                                                        isSelected && isKey -> true
                                                        isSelected && !isKey -> false
                                                        !isSelected && isKey -> true
                                                        else -> null
                                                    },
                                                    onClick = { onToggleAnswer(qNum, code) }
                                                )
                                            }
                                        }
                                    }
                                    QuestionType.SINGLE_CHOICE, QuestionType.MULTI_CHOICE_3, QuestionType.MULTI_CHOICE -> {
                                        val opts = item.validOptions.ifEmpty { review.quiz.validOptionsFor(qNum) }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            opts.forEach { letter ->
                                                val isSelected = letter in item.studentAnswers
                                                val isKey = letter in item.correctAnswers
                                                BubbleToggleChip(
                                                    letter = letter,
                                                    selected = isSelected,
                                                    isCorrectHighlight = when {
                                                        isSelected && isKey -> true
                                                        isSelected && !isKey -> false
                                                        !isSelected && isKey -> true
                                                        else -> null
                                                    },
                                                    onClick = { onToggleAnswer(qNum, letter) }
                                                )
                                            }
                                        }
                                    }
                                    QuestionType.TEXT_ANSWER -> {
                                        val statusLabel = when (item.status) {
                                            QuestionGradeStatus.CORRECT -> s.correctWord
                                            QuestionGradeStatus.PARTIAL -> s.partialWord
                                            QuestionGradeStatus.WRONG -> s.wrongWord
                                            QuestionGradeStatus.BLANK -> s.blankWord
                                        }
                                        Surface(
                                            color = statusColor.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "$statusLabel (${item.earnedPoints}p)",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (item.questionType == QuestionType.TEXT_ANSWER) {
                                review.croppedTextBoxes[qNum]?.let { cropBmp ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = s.writtenAnswerSnapshot,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Image(
                                            bitmap = cropBmp.asImageBitmap(),
                                            contentDescription = "${s.writtenAnswerSnapshot} Q$qNum",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.White)
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = review.editableTextAnswers[qNum].orEmpty(),
                                    onValueChange = { onUpdateTextAnswer(qNum, it) },
                                    label = { Text(s.typeStudentTextAnswer) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("review_text_answer_input_$qNum")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Button(
                        onClick = onSave,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("commit_scan_result_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (review.batchItemId != null) s.updateQueuedSheetBtn else s.saveResultLocally)
                    }
                }
            }
        }
    }

    if (showStudentPicker) {
        RosterStudentPickerDialog(
            classes = classes,
            students = students,
            initialClassId = review.classId,
            gradedStudentIds = gradedIds,
            gradedStudentNames = gradedNames,
            onSelectStudent = { st ->
                onSelectPendingStudent(st)
                showStudentPicker = false
            },
            onDismiss = { showStudentPicker = false }
        )
    }

    if (showFullPhotoViewer && review.previewBitmap != null) {
        SheetPhotoViewerDialog(
            bitmap = review.previewBitmap,
            title = review.studentName.ifBlank { review.quiz.title },
            subtitle = "${review.quiz.title} • ${evaluation.score}/${evaluation.maxScore} (${evaluation.percentage}%)",
            annotatedBitmap = review.annotatedBitmap,
            onDismiss = { showFullPhotoViewer = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RosterStudentPickerDialog(
    classes: List<SchoolClass>,
    students: List<RosterStudent>,
    initialClassId: String,
    gradedStudentIds: Set<String>,
    gradedStudentNames: Set<String>,
    onSelectStudent: (RosterStudent) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var activeClassFilterId by rememberSaveable(initialClassId) { mutableStateOf(initialClassId) }
    var search by rememberSaveable(initialClassId) { mutableStateOf("") }

    val filtered = remember(students, activeClassFilterId, search) {
        val q = search.trim().lowercase()
        students.filter { st ->
            val matchesClass = activeClassFilterId.isBlank() || st.classId == activeClassFilterId
            val matchesSearch = q.isEmpty() ||
                st.fullName.lowercase().contains(q) ||
                st.studentCode.lowercase().contains(q) ||
                st.className.lowercase().contains(q)
            matchesClass && matchesSearch
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.StandardWidthFraction)
                .heightIn(max = UiConfig.Dialog.MediumMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.pickSavedStudent, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }

                if (classes.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = activeClassFilterId.isBlank(),
                            onClick = { activeClassFilterId = "" },
                            label = { Text(s.allClassesFilter) }
                        )
                        classes.forEach { cls ->
                            FilterChip(
                                selected = activeClassFilterId == cls.id,
                                onClick = { activeClassFilterId = cls.id },
                                label = { Text(cls.name) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(s.searchStudentPickerHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_picker_search_input")
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                text = s.noStudentsInClass,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { st ->
                            val isGraded = st.id in gradedStudentIds || st.fullName.trim().lowercase() in gradedStudentNames
                            Surface(
                                onClick = { onSelectStudent(st) },
                                color = if (isGraded) {
                                    EmeraldGrade.copy(alpha = 0.08f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isGraded) EmeraldGrade.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pick_student_row_${st.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = st.fullName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOf(st.className, st.studentCode).filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isGraded) {
                                        Surface(
                                            color = EmeraldGrade.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "✓ ${s.alreadyGradedTag}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = EmeraldGrade,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
