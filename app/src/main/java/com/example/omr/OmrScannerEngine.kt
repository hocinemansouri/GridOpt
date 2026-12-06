package com.example.omr

import android.graphics.Bitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class ScanStatus {
    NO_SHEET_FOUND,
    PARTIAL_MARKERS,
    LOCKED_AND_GRADED
}

data class Point2f(val x: Float, val y: Float)

data class SheetCorners(
    val topLeft: Point2f,
    val topRight: Point2f,
    val bottomLeft: Point2f,
    val bottomRight: Point2f
) {
    /**
     * How far the sheet moved since [previous]: the largest distance any marker moved.
     * Markers are paired by position, not by name, because the scanner may name the same
     * markers differently from one frame to the next when it decides which way up the sheet is.
     */
    fun largestMarkerShiftFrom(previous: SheetCorners): Float {
        val now = arrayOf(topLeft, topRight, bottomRight, bottomLeft)
        val before = arrayOf(previous.topLeft, previous.topRight, previous.bottomRight, previous.bottomLeft)
        return (0 until 4).minOf { turn ->
            (0 until 4).maxOf { i ->
                val a = now[i]
                val b = before[(i + turn) % 4]
                hypot(a.x - b.x, a.y - b.y)
            }
        }
    }
}

data class BubbleEvaluation(
    val target: BubbleTarget,
    val centerImg: Point2f,
    val radiusPx: Float,
    val fillScore: Float,
    val contrastDelta: Float,
    val isMarked: Boolean,
    val isAmbiguous: Boolean
)

data class OmrScanOutput(
    val status: ScanStatus,
    val imageWidth: Int,
    val imageHeight: Int,
    val corners: SheetCorners?,
    val candidateMarkers: List<Point2f>,
    val bubbleEvaluations: List<BubbleEvaluation>,
    val detectedAnswers: Map<Int, List<String>>,
    val ambiguousQuestions: Set<Int>,
    val confidence: Float
)

object OmrScannerEngine {

    fun scanBitmap(bitmap: Bitmap, spec: SheetSpec): OmrScanOutput {
        val maxDim = 1150
        val scale = if (max(bitmap.width, bitmap.height) > maxDim) {
            maxDim.toFloat() / max(bitmap.width, bitmap.height).toFloat()
        } else {
            1f
        }
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(16)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(16)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        val lum = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }
        return scanLuminance(lum, w, h, spec)
    }

    fun scanYPlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int,
        spec: SheetSpec
    ): OmrScanOutput {
        val rotW = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
        val rotH = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
        val maxDim = 840
        val step = max(1, max(rotW, rotH) / maxDim)
        val outW = (rotW / step).coerceAtLeast(16)
        val outH = (rotH / step).coerceAtLeast(16)
        val lum = FloatArray(outW * outH)

        for (oy in 0 until outH) {
            val ry = oy * step
            for (ox in 0 until outW) {
                val rx = ox * step
                val (sx, sy) = when (rotationDegrees) {
                    90 -> ry to (height - 1 - rx)
                    180 -> (width - 1 - rx) to (height - 1 - ry)
                    270 -> (width - 1 - ry) to rx
                    else -> rx to ry
                }
                val cx = sx.coerceIn(0, width - 1)
                val cy = sy.coerceIn(0, height - 1)
                val idx = cy * rowStride + cx
                lum[oy * outW + ox] = if (idx < yBytes.size) (yBytes[idx].toInt() and 0xFF).toFloat() else 255f
            }
        }
        return scanLuminance(lum, outW, outH, spec)
    }

    fun yBytesToBitmap(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int
    ): Bitmap {
        val rotW = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
        val rotH = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
        val maxDim = 1600
        val step = max(1, max(rotW, rotH) / maxDim)
        val outW = (rotW / step).coerceAtLeast(16)
        val outH = (rotH / step).coerceAtLeast(16)
        val pixels = IntArray(outW * outH)

        for (oy in 0 until outH) {
            val ry = oy * step
            for (ox in 0 until outW) {
                val rx = ox * step
                val (sx, sy) = when (rotationDegrees) {
                    90 -> ry to (height - 1 - rx)
                    180 -> (width - 1 - rx) to (height - 1 - ry)
                    270 -> (width - 1 - ry) to rx
                    else -> rx to ry
                }
                val cx = sx.coerceIn(0, width - 1)
                val cy = sy.coerceIn(0, height - 1)
                val idx = cy * rowStride + cx
                val yVal = if (idx < yBytes.size) (yBytes[idx].toInt() and 0xFF) else 255
                pixels[oy * outW + ox] = (0xFF shl 24) or (yVal shl 16) or (yVal shl 8) or yVal
            }
        }
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    /**
     * Captures and perspective-warps the detected 4-corner OMR sheet zone (including its margin
     * quiet zone around the 4 corner markers) into a crisp, upright bitmap for final grading.
     */
    fun extractAlignedSheetBitmap(
        sourceBitmap: Bitmap,
        scanOutput: OmrScanOutput,
        spec: SheetSpec,
        targetWidthPx: Int = 960
    ): Bitmap? {
        val corners = scanOutput.corners ?: return null
        if (scanOutput.imageWidth <= 0 || scanOutput.imageHeight <= 0) return null

        val scaleX = sourceBitmap.width.toFloat() / scanOutput.imageWidth.toFloat()
        val scaleY = sourceBitmap.height.toFloat() / scanOutput.imageHeight.toFloat()

        val homography = solveHomography(
            src = arrayOf(
                Point2f(0f, 0f),
                Point2f(1f, 0f),
                Point2f(0f, 1f),
                Point2f(1f, 1f)
            ),
            dst = arrayOf(
                Point2f(corners.topLeft.x * scaleX, corners.topLeft.y * scaleY),
                Point2f(corners.topRight.x * scaleX, corners.topRight.y * scaleY),
                Point2f(corners.bottomLeft.x * scaleX, corners.bottomLeft.y * scaleY),
                Point2f(corners.bottomRight.x * scaleX, corners.bottomRight.y * scaleY)
            )
        ) ?: return null

        val dims = spec.stripDimensionsCm
        val outW = targetWidthPx.coerceIn(480, 1400)
        val outH = (outW * (dims.totalHeightCm / dims.totalWidthCm))
            .roundToInt()
            .coerceIn(320, 2200)

        val padU = (dims.marginCm / dims.frameWidthCm).coerceIn(0.02f, 0.14f)
        val padV = (dims.marginCm / dims.frameHeightCm).coerceIn(0.02f, 0.14f)
        val uSpan = 1f + 2f * padU
        val vSpan = 1f + 2f * padV

        val srcW = sourceBitmap.width
        val srcH = sourceBitmap.height
        val srcPixels = IntArray(srcW * srcH)
        sourceBitmap.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)

        val outPixels = IntArray(outW * outH)
        val denomW = (outW - 1).coerceAtLeast(1).toFloat()
        val denomH = (outH - 1).coerceAtLeast(1).toFloat()

        for (py in 0 until outH) {
            val v = -padV + (py / denomH) * vSpan
            val rowOff = py * outW
            for (px in 0 until outW) {
                val u = -padU + (px / denomW) * uSpan
                val pt = applyHomography(homography, u, v)
                outPixels[rowOff + px] = sampleBilinearPixel(srcPixels, srcW, srcH, pt.x, pt.y)
            }
        }
        return Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    private fun sampleBilinearPixel(
        pixels: IntArray,
        w: Int,
        h: Int,
        x: Float,
        y: Float
    ): Int {
        if (x < 0f || y < 0f || x >= (w - 1).toFloat() || y >= (h - 1).toFloat()) {
            val cx = x.roundToInt().coerceIn(0, w - 1)
            val cy = y.roundToInt().coerceIn(0, h - 1)
            return pixels[cy * w + cx]
        }
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val fx = x - x0
        val fy = y - y0
        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy

        val c00 = pixels[y0 * w + x0]
        val c10 = pixels[y0 * w + x1]
        val c01 = pixels[y1 * w + x0]
        val c11 = pixels[y1 * w + x1]

        val r = (((c00 ushr 16) and 0xFF) * w00 +
            ((c10 ushr 16) and 0xFF) * w10 +
            ((c01 ushr 16) and 0xFF) * w01 +
            ((c11 ushr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val g = (((c00 ushr 8) and 0xFF) * w00 +
            ((c10 ushr 8) and 0xFF) * w10 +
            ((c01 ushr 8) and 0xFF) * w01 +
            ((c11 ushr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val b = ((c00 and 0xFF) * w00 +
            (c10 and 0xFF) * w10 +
            (c01 and 0xFF) * w01 +
            (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun cropTextBoxSnapshots(
        sourceBitmap: Bitmap,
        scanOutput: OmrScanOutput,
        spec: SheetSpec
    ): Map<Int, Bitmap> {
        val corners = scanOutput.corners ?: return emptyMap()
        val textBoxes = OmrSheetGeometry.computeTextBoxTargets(spec)
        if (textBoxes.isEmpty() || scanOutput.imageWidth <= 0 || scanOutput.imageHeight <= 0) {
            return emptyMap()
        }

        val scaleX = sourceBitmap.width.toFloat() / scanOutput.imageWidth.toFloat()
        val scaleY = sourceBitmap.height.toFloat() / scanOutput.imageHeight.toFloat()

        val homography = solveHomography(
            src = arrayOf(
                Point2f(0f, 0f),
                Point2f(1f, 0f),
                Point2f(0f, 1f),
                Point2f(1f, 1f)
            ),
            dst = arrayOf(
                Point2f(corners.topLeft.x * scaleX, corners.topLeft.y * scaleY),
                Point2f(corners.topRight.x * scaleX, corners.topRight.y * scaleY),
                Point2f(corners.bottomLeft.x * scaleX, corners.bottomLeft.y * scaleY),
                Point2f(corners.bottomRight.x * scaleX, corners.bottomRight.y * scaleY)
            )
        ) ?: return emptyMap()

        val srcW = sourceBitmap.width
        val srcH = sourceBitmap.height
        val srcPixels = IntArray(srcW * srcH)
        sourceBitmap.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)

        val outW = 340
        val outH = 74
        val result = linkedMapOf<Int, Bitmap>()
        for (box in textBoxes) {
            val cropPixels = IntArray(outW * outH)
            for (py in 0 until outH) {
                val v = box.vTop + (py.toFloat() / (outH - 1)) * (box.vBottom - box.vTop)
                for (px in 0 until outW) {
                    val u = box.uLeft + (px.toFloat() / (outW - 1)) * (box.uRight - box.uLeft)
                    val pt = applyHomography(homography, u, v)
                    val sx = pt.x.roundToInt().coerceIn(0, srcW - 1)
                    val sy = pt.y.roundToInt().coerceIn(0, srcH - 1)
                    cropPixels[py * outW + px] = srcPixels[sy * srcW + sx]
                }
            }
            result[box.questionNumber] = Bitmap.createBitmap(cropPixels, outW, outH, Bitmap.Config.ARGB_8888)
        }
        return result
    }

    fun scanLuminance(
        lum: FloatArray,
        w: Int,
        h: Int,
        spec: SheetSpec
    ): OmrScanOutput {
        // 0. Global Brightness & Contrast Gate: reject black, covered, or flat frames immediately
        if (!hasSufficientSheetContrast(lum, w, h)) {
            return OmrScanOutput(
                status = ScanStatus.NO_SHEET_FOUND,
                imageWidth = w,
                imageHeight = h,
                corners = null,
                candidateMarkers = emptyList(),
                bubbleEvaluations = emptyList(),
                detectedAnswers = emptyMap(),
                ambiguousQuestions = emptySet(),
                confidence = 0f
            )
        }

        // 1. Build Integral Image in O(W*H)
        val integral = DoubleArray(w * h)
        for (y in 0 until h) {
            var rowSum = 0.0
            val rowOff = y * w
            for (x in 0 until w) {
                rowSum += lum[rowOff + x]
                val above = if (y > 0) integral[(y - 1) * w + x] else 0.0
                integral[rowOff + x] = rowSum + above
            }
        }

        // 2. Noise-Resistant Bradley-Roth Adaptive Thresholding
        val bin = ByteArray(w * h)
        val halfWin = max(10, min(w, h) / 28)
        val tFactor = 0.84 // pixel < 0.84 * localMean AND >= 14 lum darker => dark ink
        val minLocalDrop = 14.0
        for (y in 0 until h) {
            val y0 = max(0, y - halfWin)
            val y1 = min(h - 1, y + halfWin)
            val rowOff = y * w
            for (x in 0 until w) {
                val x0 = max(0, x - halfWin)
                val x1 = min(w - 1, x + halfWin)
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = rectSum(integral, w, x0, y0, x1, y1)
                val localMean = sum / area
                val px = lum[rowOff + x].toDouble()
                if (px < localMean * tFactor && (localMean - px) >= minLocalDrop) {
                    bin[rowOff + x] = 1
                }
            }
        }

        // 3. Detect 4 Concentric Fiducial Markers (verified in both binary & luminance)
        val candidates = detectFiducialCandidates(lum, bin, w, h)
        val quadMatch = selectBestFiducialQuad(candidates, lum, w, h, spec)
            ?: return OmrScanOutput(
                status = if (candidates.size >= 2) ScanStatus.PARTIAL_MARKERS else ScanStatus.NO_SHEET_FOUND,
                imageWidth = w,
                imageHeight = h,
                corners = null,
                candidateMarkers = candidates.map { Point2f(it.cx, it.cy) },
                bubbleEvaluations = emptyList(),
                detectedAnswers = emptyMap(),
                ambiguousQuestions = emptySet(),
                confidence = 0f
            )

        val bestQuad = quadMatch.corners
        val homography = quadMatch.homography

        // 4. Evaluate Every Bubble via Local-Paper-Referenced Core vs Annulus Sampling
        val targets = OmrSheetGeometry.computeBubblePositions(spec)
        val rawSamples = ArrayList<RawBubbleSample>(targets.size)

        for (target in targets) {
            val center = applyHomography(homography, target.u, target.v)
            val rightEdge = applyHomography(homography, target.u + target.radiusU, target.v)
            val bottomEdge = applyHomography(homography, target.u, target.v + target.radiusV)
            val rx = hypot(rightEdge.x - center.x, rightEdge.y - center.y)
            val ry = hypot(bottomEdge.x - center.x, bottomEdge.y - center.y)
            val radiusPx = ((rx + ry) * 0.5f).coerceIn(3f, min(w, h) * 0.08f)

            val sample = sampleBubble(lum, w, h, center.x, center.y, radiusPx)
            rawSamples.add(RawBubbleSample(target, center, radiusPx, sample.fillScore, sample.contrastDelta))
        }

        // 5. Adaptive Multi-Answer Classification
        val sortedScores = rawSamples.map { it.fillScore }.sorted()
        val blankBaseline = if (sortedScores.isNotEmpty()) {
            sortedScores[(sortedScores.size * 0.25).toInt().coerceIn(0, sortedScores.lastIndex)]
        } else 0f

        val threshold = max(0.30f, blankBaseline + 0.19f).coerceAtMost(0.58f)
        val ambiguousLow = (threshold - 0.08f).coerceAtLeast(0.18f)
        val ambiguousHigh = (threshold + 0.04f).coerceAtMost(0.64f)

        val evaluations = ArrayList<BubbleEvaluation>(rawSamples.size)
        val answersMap = linkedMapOf<Int, MutableList<String>>()
        val ambiguousQuestions = linkedSetOf<Int>()
        var separationAccum = 0f

        for (s in rawSamples) {
            val isMarked = s.fillScore >= threshold && s.contrastDelta >= 22f
            val isAmbiguous = !isMarked && s.fillScore in ambiguousLow..ambiguousHigh && s.contrastDelta >= 15f
            if (isAmbiguous) {
                ambiguousQuestions.add(s.target.questionNumber)
            }
            if (isMarked) {
                answersMap.getOrPut(s.target.questionNumber) { mutableListOf() }
                    .add(s.target.optionLetter)
            }
            separationAccum += abs(s.fillScore - threshold).coerceAtMost(0.36f)
            evaluations.add(
                BubbleEvaluation(
                    target = s.target,
                    centerImg = s.centerImg,
                    radiusPx = s.radiusPx,
                    fillScore = s.fillScore,
                    contrastDelta = s.contrastDelta,
                    isMarked = isMarked,
                    isAmbiguous = isAmbiguous
                )
            )
        }

        val avgSeparation = if (evaluations.isNotEmpty()) separationAccum / evaluations.size else 0f
        val sepConfidence = ((avgSeparation / 0.22f) * 0.75f + 0.25f).coerceIn(0f, 1f)
        val ambiguityPenalty = (ambiguousQuestions.size.toFloat() / spec.questionCount.toFloat()) * 0.45f
        val confidence = (quadMatch.quality * 0.35f + sepConfidence * 0.65f - ambiguityPenalty)
            .coerceIn(0.15f, 0.99f)

        val finalAnswers = (1..spec.questionCount).associateWith { q ->
            answersMap[q]?.distinct()?.sorted().orEmpty()
        }

        return OmrScanOutput(
            status = ScanStatus.LOCKED_AND_GRADED,
            imageWidth = w,
            imageHeight = h,
            corners = bestQuad,
            candidateMarkers = candidates.map { Point2f(it.cx, it.cy) },
            bubbleEvaluations = evaluations,
            detectedAnswers = finalAnswers,
            ambiguousQuestions = ambiguousQuestions,
            confidence = confidence
        )
    }

    private fun hasSufficientSheetContrast(lum: FloatArray, w: Int, h: Int): Boolean {
        val hist = IntArray(256)
        val step = if (w * h > 160_000) 2 else 1
        var total = 0
        var y = 0
        while (y < h) {
            val rowOff = y * w
            var x = 0
            while (x < w) {
                val v = lum[rowOff + x].roundToInt().coerceIn(0, 255)
                hist[v]++
                total++
                x += step
            }
            y += step
        }
        if (total == 0) return false
        val p5Target = (total * 0.05).toInt()
        val p95Target = (total * 0.95).toInt()
        var acc = 0
        var p5 = 0
        var p95 = 255
        var foundP5 = false
        for (i in 0 until 256) {
            acc += hist[i]
            if (!foundP5 && acc >= p5Target) {
                p5 = i
                foundP5 = true
            }
            if (acc >= p95Target) {
                p95 = i
                break
            }
        }
        return p95 >= 75 && (p95 - p5) >= 38
    }

    private fun rectSum(integral: DoubleArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        val br = integral[y1 * w + x1]
        val top = if (y0 > 0) integral[(y0 - 1) * w + x1] else 0.0
        val left = if (x0 > 0) integral[y1 * w + (x0 - 1)] else 0.0
        val tl = if (x0 > 0 && y0 > 0) integral[(y0 - 1) * w + (x0 - 1)] else 0.0
        return br - top - left + tl
    }

    private data class MarkerCandidate(
        val cx: Float,
        val cy: Float,
        val size: Float,
        val score: Float
    )

    private data class QuadMatch(
        val corners: SheetCorners,
        val homography: DoubleArray,
        val quality: Float
    )

    private fun detectFiducialCandidates(
        lum: FloatArray,
        bin: ByteArray,
        w: Int,
        h: Int
    ): List<MarkerCandidate> {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val minDim = min(w, h).toFloat()
        val minSize = (minDim * 0.011f).roundToInt().coerceAtLeast(6)
        val maxSize = (minDim * 0.18f).roundToInt().coerceAtLeast(24)

        val candidates = ArrayList<MarkerCandidate>(24)

        for (y in 2 until h - 2) {
            val rowOff = y * w
            for (x in 2 until w - 2) {
                val startIdx = rowOff + x
                if (bin[startIdx].toInt() != 1 || visited[startIdx]) continue

                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var count = 0
                var sumX = 0L
                var sumY = 0L

                while (head < tail) {
                    val curr = queue[head++]
                    val cy = curr / w
                    val cx = curr % w
                    count++
                    sumX += cx
                    sumY += cy
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    if (count > maxSize * maxSize) continue

                    // 4-connected neighbors
                    if (cx > 0) {
                        val n = curr - 1
                        if (bin[n].toInt() == 1 && !visited[n]) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                    if (cx < w - 1) {
                        val n = curr + 1
                        if (bin[n].toInt() == 1 && !visited[n]) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                    if (cy > 0) {
                        val n = curr - w
                        if (bin[n].toInt() == 1 && !visited[n]) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                    if (cy < h - 1) {
                        val n = curr + w
                        if (bin[n].toInt() == 1 && !visited[n]) {
                            visited[n] = true; queue[tail++] = n
                        }
                    }
                }

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                if (bw !in minSize..maxSize || bh !in minSize..maxSize) continue

                val aspect = bw.toFloat() / bh.toFloat()
                if (aspect < 0.62f || aspect > 1.62f) continue

                val bboxArea = (bw * bh).toFloat()
                val fillRatio = count / bboxArea
                // Concentric outer ring occupies ~64% of bbox area (1 - 0.6^2 = 0.64)
                if (fillRatio < 0.30f || fillRatio > 0.90f) continue

                val cx = (minX + maxX) * 0.5f
                val cy = (minY + maxY) * 0.5f
                val estSize = sqrt(count.toFloat() / 0.64f).coerceIn(min(bw, bh) * 0.72f, max(bw, bh).toFloat())

                val concentricScore = scoreConcentricMarker(lum, bin, w, h, cx, cy, estSize, estSize)
                if (concentricScore >= 0.64f) {
                    // Refine center using inner core centroid (shielded by white ring)
                    val coreHalf = (estSize * 0.18f).roundToInt().coerceAtLeast(1)
                    var coreSumX = 0f
                    var coreSumY = 0f
                    var coreN = 0
                    val cMinX = (cx.roundToInt() - coreHalf).coerceIn(0, w - 1)
                    val cMaxX = (cx.roundToInt() + coreHalf).coerceIn(0, w - 1)
                    val cMinY = (cy.roundToInt() - coreHalf).coerceIn(0, h - 1)
                    val cMaxY = (cy.roundToInt() + coreHalf).coerceIn(0, h - 1)
                    for (py in cMinY..cMaxY) {
                        val pOff = py * w
                        for (px in cMinX..cMaxX) {
                            if (bin[pOff + px].toInt() == 1) {
                                coreSumX += px
                                coreSumY += py
                                coreN++
                            }
                        }
                    }
                    val refinedCx = sumX.toFloat() / count.toFloat()
                    val refinedCy = sumY.toFloat() / count.toFloat()
                    val finalCx = if (coreN >= 2) {
                        (coreSumX / coreN) * 0.50f + cx * 0.30f + refinedCx * 0.20f
                    } else {
                        cx * 0.65f + refinedCx * 0.35f
                    }
                    val finalCy = if (coreN >= 2) {
                        (coreSumY / coreN) * 0.50f + cy * 0.30f + refinedCy * 0.20f
                    } else {
                        cy * 0.65f + refinedCy * 0.35f
                    }
                    val sizeScore = 1f - abs(aspect - 1f) * 0.5f
                    candidates.add(
                        MarkerCandidate(
                            cx = finalCx,
                            cy = finalCy,
                            size = estSize,
                            score = concentricScore * 0.8f + sizeScore * 0.2f
                        )
                    )
                }
            }
        }
        return candidates.sortedByDescending { it.score }.take(14)
    }

    private fun scoreConcentricMarker(
        lum: FloatArray,
        bin: ByteArray,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        bw: Float,
        bh: Float
    ): Float {
        // Sample 3 concentric shells:
        // Core (r <= 0.11): expect DARK (1)
        // White ring (r in 0.20..0.27): expect LIGHT (0) & bright luminance
        // Outer black ring (r in 0.37..0.46): expect DARK (1)
        var coreDark = 0
        var coreTotal = 0
        var coreLumSum = 0f
        for (dy in -1..1) {
            for (dx in -1..1) {
                val px = (cx + dx * bw * 0.055f).roundToInt().coerceIn(0, w - 1)
                val py = (cy + dy * bh * 0.055f).roundToInt().coerceIn(0, h - 1)
                val idx = py * w + px
                coreTotal++
                coreLumSum += lum[idx]
                if (bin[idx].toInt() == 1) coreDark++
            }
        }
        val coreScore = coreDark.toFloat() / coreTotal
        val meanCoreLum = coreLumSum / coreTotal

        val dirs = arrayOf(
            -1f to 0f, 1f to 0f, 0f to -1f, 0f to 1f,
            -1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f
        )

        var whiteRingLight = 0
        var whiteLumSum = 0f
        var outerRingDark = 0
        var outerLumSum = 0f
        for ((dx, dy) in dirs) {
            // White ring at ~0.235 of marker size
            val wx = (cx + dx * bw * 0.235f).roundToInt().coerceIn(0, w - 1)
            val wy = (cy + dy * bh * 0.235f).roundToInt().coerceIn(0, h - 1)
            val wIdx = wy * w + wx
            whiteLumSum += lum[wIdx]
            if (bin[wIdx].toInt() == 0) whiteRingLight++

            // Outer black ring at ~0.415 of marker size
            val ox = (cx + dx * bw * 0.415f).roundToInt().coerceIn(0, w - 1)
            val oy = (cy + dy * bh * 0.415f).roundToInt().coerceIn(0, h - 1)
            val oIdx = oy * w + ox
            outerLumSum += lum[oIdx]
            if (bin[oIdx].toInt() == 1) outerRingDark++
        }

        val whiteScore = whiteRingLight / 8f
        val outerScore = outerRingDark / 8f
        val meanWhiteLum = whiteLumSum / 8f
        val meanOuterLum = outerLumSum / 8f

        // Require all 3 shells to be cleanly separated in both binary map and actual luminance
        if (coreScore < 0.62f || whiteScore < 0.62f || outerScore < 0.62f) return 0f
        if (meanWhiteLum < 82f) return 0f
        if ((meanWhiteLum - meanCoreLum) < 32f || (meanWhiteLum - meanOuterLum) < 28f) return 0f

        val contrastBonus = (((meanWhiteLum - max(meanCoreLum, meanOuterLum)) - 28f) / 120f).coerceIn(0f, 1f)
        return (coreScore * 0.25f + whiteScore * 0.30f + outerScore * 0.30f + contrastBonus * 0.15f)
    }

    private fun selectBestFiducialQuad(
        candidates: List<MarkerCandidate>,
        lum: FloatArray,
        w: Int,
        h: Int,
        spec: SheetSpec
    ): QuadMatch? {
        if (candidates.size < 4) return null
        val frameArea = (w * h).toFloat()
        val expectedAspect = spec.frameAspect.coerceIn(0.28f, 1.95f)
        var bestMatch: QuadMatch? = null
        var bestScore = Float.NEGATIVE_INFINITY

        val n = candidates.size
        for (i in 0 until n - 3) {
            for (j in i + 1 until n - 2) {
                for (k in j + 1 until n - 1) {
                    for (l in k + 1 until n) {
                        val pts = listOf(candidates[i], candidates[j], candidates[k], candidates[l])
                        // Order corners canonically: TL, TR, BR, BL
                        val tl = pts.minBy { it.cx + it.cy }
                        val br = pts.maxBy { it.cx + it.cy }
                        val tr = pts.maxBy { it.cx - it.cy }
                        val bl = pts.minBy { it.cx - it.cy }
                        if (setOf(tl, tr, br, bl).size != 4) continue

                        val pTL = Point2f(tl.cx, tl.cy)
                        val pTR = Point2f(tr.cx, tr.cy)
                        val pBR = Point2f(br.cx, br.cy)
                        val pBL = Point2f(bl.cx, bl.cy)

                        if (!isConvexQuad(pTL, pTR, pBR, pBL)) continue

                        val area = quadArea(pTL, pTR, pBR, pBL)
                        if (area < frameArea * 0.030f) continue

                        val topLen = dist(pTL, pTR)
                        val botLen = dist(pBL, pBR)
                        val leftLen = dist(pTL, pBL)
                        val rightLen = dist(pTR, pBR)
                        if (min(min(topLen, botLen), min(leftLen, rightLen)) < min(w, h) * 0.11f) continue

                        val hRatio = min(topLen, botLen) / max(topLen, botLen)
                        val vRatio = min(leftLen, rightLen) / max(leftLen, rightLen)
                        if (hRatio < 0.56f || vRatio < 0.56f) continue

                        val avgW = (topLen + botLen) * 0.5f
                        val avgH = (leftLen + rightLen) * 0.5f
                        val sheetAspect = avgW / avgH
                        if (sheetAspect < 0.25f || sheetAspect > 1.95f) continue

                        val aspectMismatch = max(sheetAspect / expectedAspect, expectedAspect / sheetAspect)
                        if (aspectMismatch > 1.75f) continue

                        if (tl.score < 0.64f || tr.score < 0.64f || bl.score < 0.64f || br.score < 0.64f) continue
                        val diag1 = dist(pTL, pBR)
                        val diag2 = dist(pTR, pBL)
                        if (diag1 < 1f || diag2 < 1f) continue
                        val diagRatio = min(diag1, diag2) / max(diag1, diag2)
                        if (diagRatio < 0.60f) continue

                        val sizeConsistency = min(min(tl.size, tr.size), min(bl.size, br.size)) /
                            max(max(tl.size, tr.size), max(bl.size, br.size))
                        if (sizeConsistency < 0.48f) continue

                        val homography = solveHomography(
                            src = arrayOf(
                                Point2f(0f, 0f),
                                Point2f(1f, 0f),
                                Point2f(0f, 1f),
                                Point2f(1f, 1f)
                            ),
                            dst = arrayOf(pTL, pTR, pBL, pBR)
                        ) ?: continue

                        // Verify the quad interior actually contains bright paper (rejects dark screens)
                        if (!hasLightPaperInterior(lum, w, h, homography)) continue

                        val markerQuality = (tl.score + tr.score + bl.score + br.score) / 4f
                        val aspectScore = (1f - (aspectMismatch - 1f) * 0.6f).coerceIn(0f, 1f)
                        val geomQuality = ((hRatio + vRatio + diagRatio + aspectScore) / 4f).coerceIn(0f, 1f)
                        val areaBonus = (area / frameArea).coerceIn(0f, 1f)
                        val totalScore = markerQuality * 2.0f + geomQuality * 1.6f + areaBonus * 0.5f

                        if (totalScore > bestScore) {
                            bestScore = totalScore
                            bestMatch = QuadMatch(
                                corners = SheetCorners(
                                    topLeft = pTL,
                                    topRight = pTR,
                                    bottomLeft = pBL,
                                    bottomRight = pBR
                                ),
                                homography = homography,
                                quality = (markerQuality * 0.60f + geomQuality * 0.40f).coerceIn(0f, 1f)
                            )
                        }
                    }
                }
            }
        }
        return bestMatch?.let { orientToPrintedBubbles(it, lum, w, h, spec) }
    }

    /**
     * The four corner markers are identical, so the corners above are named by where they sit
     * in the photo. A sheet photographed upside down (or sideways, when the frame is close to
     * square) would then be read with every answer in the wrong place. This tries each turn of
     * the corner names and keeps the one whose bubble positions land on printed bubble rings.
     * It switches only when another turn fits clearly better, so an unclear photo is read as before.
     */
    private fun orientToPrintedBubbles(
        match: QuadMatch,
        lum: FloatArray,
        w: Int,
        h: Int,
        spec: SheetSpec
    ): QuadMatch {
        val targets = OmrSheetGeometry.computeBubblePositions(spec)
        if (targets.size < ORIENTATION_MIN_BUBBLES) return match
        val c = match.corners
        // Corners clockwise, starting from the one currently named top-left.
        val clockwise = arrayOf(c.topLeft, c.topRight, c.bottomRight, c.bottomLeft)
        val expectedAspect = spec.frameAspect.coerceIn(0.28f, 1.95f)
        val currentFit = bubbleRingFit(match.homography, targets, lum, w, h)

        var best: QuadMatch? = null
        var bestFit = currentFit
        for (turn in 1..3) {
            val tl = clockwise[turn]
            val tr = clockwise[(turn + 1) % 4]
            val br = clockwise[(turn + 2) % 4]
            val bl = clockwise[(turn + 3) % 4]
            // A quarter turn swaps width and height, so it only fits a near-square frame.
            val width = (dist(tl, tr) + dist(bl, br)) * 0.5f
            val height = ((dist(tl, bl) + dist(tr, br)) * 0.5f).coerceAtLeast(1f)
            val aspect = width / height
            if (max(aspect / expectedAspect, expectedAspect / aspect) > 1.75f) continue
            val homography = solveHomography(
                src = arrayOf(Point2f(0f, 0f), Point2f(1f, 0f), Point2f(0f, 1f), Point2f(1f, 1f)),
                dst = arrayOf(tl, tr, bl, br)
            ) ?: continue
            val fit = bubbleRingFit(homography, targets, lum, w, h)
            if (fit > bestFit) {
                bestFit = fit
                best = QuadMatch(
                    corners = SheetCorners(topLeft = tl, topRight = tr, bottomLeft = bl, bottomRight = br),
                    homography = homography,
                    quality = match.quality
                )
            }
        }
        val clearlyBetter = bestFit >= 0.25f &&
            bestFit - currentFit >= 0.08f &&
            bestFit >= currentFit * 1.25f
        return if (best != null && clearlyBetter) best else match
    }

    /** Average share (0..1) of each bubble's edge that shows a dark printed ring. */
    private fun bubbleRingFit(
        homography: DoubleArray,
        targets: List<BubbleTarget>,
        lum: FloatArray,
        w: Int,
        h: Int
    ): Float {
        var sum = 0f
        for (t in targets) {
            val center = applyHomography(homography, t.u, t.v)
            val rightEdge = applyHomography(homography, t.u + t.radiusU, t.v)
            val bottomEdge = applyHomography(homography, t.u, t.v + t.radiusV)
            val rx = hypot(rightEdge.x - center.x, rightEdge.y - center.y)
            val ry = hypot(bottomEdge.x - center.x, bottomEdge.y - center.y)
            val radiusPx = ((rx + ry) * 0.5f).coerceIn(3f, min(w, h) * 0.08f)
            sum += ringCoverage(lum, w, h, center.x, center.y, radiusPx)
        }
        return sum / targets.size
    }

    /**
     * Looks along 16 directions from the centre. A direction counts when something clearly
     * darker than the surrounding paper sits near the bubble's edge (0.78r to 1.2r). A printed
     * ring and a filled bubble both cover every direction; text or blank paper covers few.
     */
    private fun ringCoverage(lum: FloatArray, w: Int, h: Int, cx: Float, cy: Float, r: Float): Float {
        val paperReach = r * 1.45f
        if (cx - paperReach < 0f || cy - paperReach < 0f ||
            cx + paperReach > w - 1 || cy + paperReach > h - 1
        ) return 0f

        val directions = 16
        val paper = FloatArray(directions)
        val darkest = FloatArray(directions)
        for (i in 0 until directions) {
            val angle = i * (2.0 * PI / directions)
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            paper[i] = lum[(cy + dy * paperReach).roundToInt() * w + (cx + dx * paperReach).roundToInt()]
            var d = 255f
            for (step in 0..6) {
                val s = r * (0.78f + step * 0.07f)
                val v = lum[(cy + dy * s).roundToInt() * w + (cx + dx * s).roundToInt()]
                if (v < d) d = v
            }
            darkest[i] = d
        }
        paper.sort()
        val paperLum = paper[(directions * 3) / 4]
        val minDrop = max(18f, paperLum * 0.14f)
        val covered = darkest.count { paperLum - it >= minDrop }
        return covered.toFloat() / directions
    }

    private const val ORIENTATION_MIN_BUBBLES = 8

    private fun hasLightPaperInterior(
        lum: FloatArray,
        w: Int,
        h: Int,
        homography: DoubleArray
    ): Boolean {
        val grid = floatArrayOf(0.16f, 0.33f, 0.50f, 0.67f, 0.84f)
        val samples = FloatArray(25)
        var idx = 0
        var brightCount = 0
        for (v in grid) {
            for (u in grid) {
                val pt = applyHomography(homography, u, v)
                val px = pt.x.roundToInt()
                val py = pt.y.roundToInt()
                if (px !in 0 until w || py !in 0 until h) return false
                val l = lum[py * w + px]
                samples[idx++] = l
                if (l >= 80f) brightCount++
            }
        }
        samples.sort()
        val p75 = samples[18]
        return brightCount >= 14 && p75 >= 95f
    }

    private fun isConvexQuad(p0: Point2f, p1: Point2f, p2: Point2f, p3: Point2f): Boolean {
        val pts = arrayOf(p0, p1, p2, p3)
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-3f) return false
            val s = if (cross > 0f) 1 else -1
            if (sign == 0) sign = s else if (sign != s) return false
        }
        return true
    }

    private fun quadArea(p0: Point2f, p1: Point2f, p2: Point2f, p3: Point2f): Float {
        val s1 = p0.x * p1.y + p1.x * p2.y + p2.x * p3.y + p3.x * p0.y
        val s2 = p0.y * p1.x + p1.y * p2.x + p2.y * p3.x + p3.y * p0.x
        return abs(s1 - s2) * 0.5f
    }

    private fun dist(a: Point2f, b: Point2f): Float = hypot(b.x - a.x, b.y - a.y)

    /**
     * Solves 8x8 DLT linear system for projective homography H mapping src[i] -> dst[i].
     * Returns 9-element row-major matrix [h0, h1, h2, h3, h4, h5, h6, h7, 1.0].
     */
    fun solveHomography(src: Array<Point2f>, dst: Array<Point2f>): DoubleArray? {
        if (src.size != 4 || dst.size != 4) return null
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val u = src[i].x.toDouble()
            val v = src[i].y.toDouble()
            val x = dst[i].x.toDouble()
            val y = dst[i].y.toDouble()

            a[2 * i][0] = u
            a[2 * i][1] = v
            a[2 * i][2] = 1.0
            a[2 * i][6] = -u * x
            a[2 * i][7] = -v * x
            a[2 * i][8] = x

            a[2 * i + 1][3] = u
            a[2 * i + 1][4] = v
            a[2 * i + 1][5] = 1.0
            a[2 * i + 1][6] = -u * y
            a[2 * i + 1][7] = -v * y
            a[2 * i + 1][8] = y
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivot = col
            var maxVal = abs(a[col][col])
            for (r in col + 1 until 8) {
                val v = abs(a[r][col])
                if (v > maxVal) {
                    maxVal = v
                    pivot = r
                }
            }
            if (maxVal < 1e-9) return null
            if (pivot != col) {
                val tmp = a[col]
                a[col] = a[pivot]
                a[pivot] = tmp
            }
            val div = a[col][col]
            for (c in col..8) a[col][c] /= div
            for (r in 0 until 8) {
                if (r == col) continue
                val factor = a[r][col]
                if (factor != 0.0) {
                    for (c in col..8) a[r][c] -= factor * a[col][c]
                }
            }
        }

        return doubleArrayOf(
            a[0][8], a[1][8], a[2][8],
            a[3][8], a[4][8], a[5][8],
            a[6][8], a[7][8], 1.0
        )
    }

    fun applyHomography(h: DoubleArray, u: Float, v: Float): Point2f {
        val denom = h[6] * u + h[7] * v + h[8]
        if (abs(denom) < 1e-9) return Point2f(0f, 0f)
        val x = ((h[0] * u + h[1] * v + h[2]) / denom).toFloat()
        val y = ((h[3] * u + h[4] * v + h[5]) / denom).toFloat()
        return Point2f(x, y)
    }

    private data class RawBubbleSample(
        val target: BubbleTarget,
        val centerImg: Point2f,
        val radiusPx: Float,
        val fillScore: Float,
        val contrastDelta: Float
    )

    private data class CoreAnnulusStats(val fillScore: Float, val contrastDelta: Float)

    private fun sampleBubble(
        lum: FloatArray,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        radiusPx: Float
    ): CoreAnnulusStats {
        val innerR = (radiusPx * 0.74f).coerceAtLeast(2f)
        val outerInnerR = radiusPx * 1.15f
        val outerOuterR = radiusPx * 1.48f

        val minX = (cx - outerOuterR).roundToInt().coerceIn(0, w - 1)
        val maxX = (cx + outerOuterR).roundToInt().coerceIn(0, w - 1)
        val minY = (cy - outerOuterR).roundToInt().coerceIn(0, h - 1)
        val maxY = (cy + outerOuterR).roundToInt().coerceIn(0, h - 1)

        val innerR2 = innerR * innerR
        val outerMin2 = outerInnerR * outerInnerR
        val outerMax2 = outerOuterR * outerOuterR

        val maxArea = ((maxX - minX + 1) * (maxY - minY + 1)).coerceAtLeast(1)
        val innerLums = FloatArray(maxArea)
        val outerLums = FloatArray(maxArea)
        var innerCount = 0
        var innerLumSum = 0f
        var outerCount = 0

        for (py in minY..maxY) {
            val dy = py - cy
            val dy2 = dy * dy
            val rowOff = py * w
            for (px in minX..maxX) {
                val dx = px - cx
                val d2 = dx * dx + dy2
                val v = lum[rowOff + px]
                if (d2 <= innerR2) {
                    innerLums[innerCount++] = v
                    innerLumSum += v
                } else if (d2 in outerMin2..outerMax2) {
                    outerLums[outerCount++] = v
                }
            }
        }

        val paperLum = if (outerCount > 0) {
            outerLums.sort(0, outerCount)
            outerLums[(outerCount * 0.70f).toInt().coerceIn(0, outerCount - 1)]
        } else {
            235f
        }

        if (innerCount == 0) {
            return CoreAnnulusStats(fillScore = 0f, contrastDelta = 0f)
        }

        var relDarkCount = 0
        val darkCutoff = paperLum * 0.78f
        for (i in 0 until innerCount) {
            val v = innerLums[i]
            if (v < darkCutoff && (paperLum - v) >= 16f) {
                relDarkCount++
            }
        }

        innerLums.sort(0, innerCount)
        val medianCoreLum = innerLums[innerCount / 2]
        val meanCoreLum = innerLumSum / innerCount

        val relDarkRatio = relDarkCount.toFloat() / innerCount
        val paperDenom = paperLum.coerceAtLeast(1f)
        val meanDropRatio = ((paperLum - meanCoreLum) / paperDenom).coerceIn(0f, 1f)
        val medianDropRatio = ((paperLum - medianCoreLum) / paperDenom).coerceIn(0f, 1f)
        val contrastDelta = (paperLum - meanCoreLum).coerceAtLeast(0f)

        val fillScore = (relDarkRatio * 0.45f + medianDropRatio * 0.32f + meanDropRatio * 0.23f).coerceIn(0f, 1f)
        return CoreAnnulusStats(fillScore = fillScore, contrastDelta = contrastDelta)
    }
}

data class StabilityUpdate(
    val readyToCapture: Boolean,
    val stableFrames: Int,
    val requiredFrames: Int,
    val hasFourCorners: Boolean,
    val isSteady: Boolean
)

/**
 * Ensures live camera auto-capture only triggers when all 4 corner fiducial squares are
 * locked and remain spatially steady across consecutive frames.
 */
class OmrStabilityTracker(
    val requiredFrames: Int = 3,
    private val maxCornerShiftRatio: Float = 0.025f,
    private val minConfidence: Float = 0.70f
) {
    private var prevCorners: SheetCorners? = null
    private var stableCount: Int = 0

    fun reset() {
        prevCorners = null
        stableCount = 0
    }

    fun update(output: OmrScanOutput): StabilityUpdate {
        val corners = output.corners
        if (output.status != ScanStatus.LOCKED_AND_GRADED || corners == null || output.confidence < minConfidence) {
            reset()
            return StabilityUpdate(
                readyToCapture = false,
                stableFrames = 0,
                requiredFrames = requiredFrames,
                hasFourCorners = false,
                isSteady = false
            )
        }

        val minDim = min(output.imageWidth, output.imageHeight).coerceAtLeast(1).toFloat()
        val previous = prevCorners
        val withinCornerJitter = if (previous != null) {
            val maxShift = maxOf(
                hypot(corners.topLeft.x - previous.topLeft.x, corners.topLeft.y - previous.topLeft.y),
                hypot(corners.topRight.x - previous.topRight.x, corners.topRight.y - previous.topRight.y),
                hypot(corners.bottomLeft.x - previous.bottomLeft.x, corners.bottomLeft.y - previous.bottomLeft.y),
                hypot(corners.bottomRight.x - previous.bottomRight.x, corners.bottomRight.y - previous.bottomRight.y)
            )
            (maxShift / minDim) <= maxCornerShiftRatio
        } else {
            false
        }

        stableCount = if (withinCornerJitter) stableCount + 1 else 1
        prevCorners = corners

        val ready = stableCount >= requiredFrames
        if (ready) {
            reset()
        }
        return StabilityUpdate(
            readyToCapture = ready,
            stableFrames = if (ready) requiredFrames else stableCount,
            requiredFrames = requiredFrames,
            hasFourCorners = true,
            isSteady = withinCornerJitter || stableCount == 1
        )
    }
}
