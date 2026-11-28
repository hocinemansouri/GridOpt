package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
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
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.i18n.LocalAppStrings
import com.example.omr.OmrGrader
import com.example.omr.OmrScanOutput
import com.example.omr.OmrScannerEngine
import com.example.omr.QuestionGradeStatus
import com.example.omr.ScanStatus
import com.example.omr.SheetSpec
import com.example.ui.PendingScanReview
import com.example.ui.components.BubbleToggleChip
import com.example.ui.components.ConfidenceBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.QuestionTypePill
import com.example.ui.components.QuizSelectorDropdown
import com.example.ui.components.ScoreBadge
import com.example.ui.components.SheetPhotoViewerDialog
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.OpticalTealBright
import com.example.ui.theme.RoseError
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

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
    pendingReview: PendingScanReview?,
    isBusy: Boolean,
    onSelectQuiz: (String) -> Unit,
    onNavigateToQuizzes: () -> Unit,
    onProcessBitmap: (Bitmap, QuizTemplate) -> Unit,
    onLiveFrameLocked: (QuizTemplate, OmrScanOutput, Bitmap?) -> Unit,
    onRunSampleScan: (QuizTemplate) -> Unit,
    onTogglePendingAnswer: (Int, String) -> Unit,
    onUpdateTextAnswer: (Int, String) -> Unit,
    onUpdateStudentInfo: (String, String) -> Unit,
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
            val bmp = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
            }.getOrNull()
            if (bmp != null) {
                onProcessBitmap(bmp, quiz)
            }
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

    var liveOverlay by remember { mutableStateOf<OmrScanOutput?>(null) }
    var autoCaptureEnabled by remember { mutableStateOf(true) }
    var torchEnabled by remember { mutableStateOf(false) }
    var consecutiveLockCount by remember { mutableIntStateOf(0) }
    var lastStableSignature by remember { mutableStateOf<String?>(null) }
    val latestLockedFrameRef = remember { AtomicReference<LockedYFrameSnapshot?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuizSelectorDropdown(
            quizzes = quizzes,
            selectedQuiz = selectedQuiz,
            onSelectQuiz = onSelectQuiz
        )

        Card(
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF090E1A))
            ) {
                if (hasCameraPermission) {
                    OmrCameraPreview(
                        quiz = selectedQuiz,
                        torchEnabled = torchEnabled,
                        paused = pendingReview != null || isBusy,
                        onAnalysisResult = { out, snapshot ->
                            liveOverlay = out
                            if (snapshot != null) {
                                latestLockedFrameRef.set(snapshot)
                            }
                            if (autoCaptureEnabled && out.status == ScanStatus.LOCKED_AND_GRADED && out.confidence >= 0.72f) {
                                val sig = out.detectedAnswers.entries.joinToString(";") { "${it.key}:${it.value.joinToString("")}" }
                                if (sig == lastStableSignature) {
                                    consecutiveLockCount++
                                    if (consecutiveLockCount >= 2) {
                                        consecutiveLockCount = 0
                                        lastStableSignature = null
                                        val bmp = latestLockedFrameRef.get()?.let { snap ->
                                            OmrScannerEngine.yBytesToBitmap(
                                                snap.yBytes, snap.width, snap.height, snap.rowStride, snap.rotationDegrees
                                            )
                                        }
                                        onLiveFrameLocked(selectedQuiz, out, bmp)
                                    }
                                } else {
                                    lastStableSignature = sig
                                    consecutiveLockCount = 1
                                }
                            } else {
                                consecutiveLockCount = 0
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
                        val (pillText, pillColor) = when (liveOverlay?.status) {
                            ScanStatus.LOCKED_AND_GRADED -> s.fourCornersLocked to EmeraldGrade
                            ScanStatus.PARTIAL_MARKERS -> s.alignFourCorners to AmberWarn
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
                                if (current != null && current.status == ScanStatus.LOCKED_AND_GRADED) {
                                    val bmp = latestLockedFrameRef.get()?.let { snap ->
                                        OmrScannerEngine.yBytesToBitmap(
                                            snap.yBytes, snap.width, snap.height, snap.rowStride, snap.rotationDegrees
                                        )
                                    }
                                    onLiveFrameLocked(selectedQuiz, current, bmp)
                                }
                            },
                            enabled = liveOverlay?.status == ScanStatus.LOCKED_AND_GRADED,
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
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.testTag("grant_camera_button")
                        ) {
                            Text(s.enableCamera)
                        }
                    }
                }

                if (isBusy) {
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("import_sheet_photo_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.importPhoto, maxLines = 1)
            }

            OutlinedButton(
                onClick = { onRunSampleScan(selectedQuiz) },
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
    }

    if (pendingReview != null) {
        ScanReviewDialog(
            review = pendingReview,
            isBusy = isBusy,
            onToggleAnswer = onTogglePendingAnswer,
            onUpdateTextAnswer = onUpdateTextAnswer,
            onUpdateStudentInfo = onUpdateStudentInfo,
            onSave = onCommitResult,
            onDismiss = onDismissReview
        )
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

    val spec = remember(quiz) { SheetSpec.fromQuiz(quiz) }

    LaunchedEffect(torchEnabled, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(torchEnabled)
    }

    DisposableEffect(Unit) {
        onDispose {
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FIT_CENTER
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                val provider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(executor) { imageProxy: ImageProxy ->
                    try {
                        if (!paused) {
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
                                spec = spec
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
                            previewView.post { onAnalysisResult(result, snap) }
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
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val guidePadX = w * 0.08f
        val guidePadY = h * 0.08f
        val cornerLen = minOf(w, h) * 0.07f
        val guideColor = Color.White.copy(alpha = 0.45f)
        val stroke = Stroke(width = 3.dp.toPx())

        drawPath(
            Path().apply {
                moveTo(guidePadX, guidePadY + cornerLen)
                lineTo(guidePadX, guidePadY)
                lineTo(guidePadX + cornerLen, guidePadY)
            },
            color = guideColor,
            style = stroke
        )
        drawPath(
            Path().apply {
                moveTo(w - guidePadX - cornerLen, guidePadY)
                lineTo(w - guidePadX, guidePadY)
                lineTo(w - guidePadX, guidePadY + cornerLen)
            },
            color = guideColor,
            style = stroke
        )
        drawPath(
            Path().apply {
                moveTo(guidePadX, h - guidePadY - cornerLen)
                lineTo(guidePadX, h - guidePadY)
                lineTo(guidePadX + cornerLen, h - guidePadY)
            },
            color = guideColor,
            style = stroke
        )
        drawPath(
            Path().apply {
                moveTo(w - guidePadX - cornerLen, h - guidePadY)
                lineTo(w - guidePadX, h - guidePadY)
                lineTo(w - guidePadX, h - guidePadY - cornerLen)
            },
            color = guideColor,
            style = stroke
        )

        val scan = output ?: return@Canvas
        if (scan.imageWidth <= 0 || scan.imageHeight <= 0) return@Canvas
        val sx = w / scan.imageWidth.toFloat()
        val sy = h / scan.imageHeight.toFloat()

        scan.candidateMarkers.forEach { pt ->
            drawCircle(
                color = AmberWarn.copy(alpha = 0.7f),
                radius = 7.dp.toPx(),
                center = Offset(pt.x * sx, pt.y * sy)
            )
        }

        scan.corners?.let { quad ->
            val path = Path().apply {
                moveTo(quad.topLeft.x * sx, quad.topLeft.y * sy)
                lineTo(quad.topRight.x * sx, quad.topRight.y * sy)
                lineTo(quad.bottomRight.x * sx, quad.bottomRight.y * sy)
                lineTo(quad.bottomLeft.x * sx, quad.bottomLeft.y * sy)
                close()
            }
            drawPath(path, color = EmeraldGrade, style = Stroke(width = 3.dp.toPx()))
        }

        scan.bubbleEvaluations.forEach { eval ->
            if (eval.isMarked || eval.isAmbiguous) {
                val color = if (eval.isAmbiguous) AmberWarn else OpticalTealBright
                drawCircle(
                    color = color,
                    radius = (eval.radiusPx * minOf(sx, sy)).coerceAtLeast(5f),
                    center = Offset(eval.centerImg.x * sx, eval.centerImg.y * sy),
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanReviewDialog(
    review: PendingScanReview,
    isBusy: Boolean,
    onToggleAnswer: (Int, String) -> Unit,
    onUpdateTextAnswer: (Int, String) -> Unit,
    onUpdateStudentInfo: (String, String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var showOverlayOnThumb by remember { mutableStateOf(true) }
    var showFullPhotoViewer by remember { mutableStateOf(false) }

    val evaluation = remember(review.quiz, review.editableAnswers, review.editableTextAnswers) {
        OmrGrader.grade(review.quiz, review.editableAnswers, review.editableTextAnswers)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 780.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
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

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = review.studentName,
                                onValueChange = { if (it.length <= 80) onUpdateStudentInfo(it, review.studentCode) },
                                label = { Text(s.studentNameRequired) },
                                placeholder = { Text("e.g. Nadia Benali") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("review_student_name_input")
                            )
                            OutlinedTextField(
                                value = review.studentCode,
                                onValueChange = { if (it.length <= 24) onUpdateStudentInfo(review.studentName, it) },
                                label = { Text(s.studentIdLabel) },
                                placeholder = { Text("1042") },
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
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

                    items(evaluation.breakdowns.size) { idx ->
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
                        Text(s.saveResultLocally)
                    }
                }
            }
        }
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
