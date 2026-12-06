package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Keeps batch-queue sheet images on disk instead of in memory. A queued sheet otherwise holds
 * two full bitmaps (4-8 MB each), so a 100-sheet batch could use over 1 GB and get the app killed.
 *
 * Each ViewModel writes into its own session folder under [rootDir]. Folders left by earlier
 * sessions (e.g. after the process was killed mid-batch) are removed by [purgeOtherSessions].
 */
class BatchImageStore(private val rootDir: File) {
    private val sessionDir = File(rootDir, "session-" + UUID.randomUUID().toString().take(8))

    /** Deletes image folders from earlier sessions. The queue is in memory only, so they are orphans. */
    fun purgeOtherSessions() {
        rootDir.listFiles()?.forEach { child ->
            if (child != sessionDir) runCatching { child.deleteRecursively() }
        }
    }

    /** Saves [bitmap] for queue item [itemId] and returns the file path ("" on failure). */
    fun save(itemId: String, bitmap: Bitmap): String = runCatching {
        sessionDir.mkdirs()
        val file = File(sessionDir, "$itemId.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        file.absolutePath
    }.getOrDefault("")

    fun load(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun delete(path: String) {
        if (path.isNotBlank()) runCatching { File(path).delete() }
    }

    fun clearSession() {
        runCatching { sessionDir.deleteRecursively() }
    }

    companion object {
        /** Largest side, in pixels, of the thumbnail kept in memory for each queued sheet. */
        const val THUMBNAIL_MAX_PX = 160
        private const val JPEG_QUALITY = 92

        fun thumbnail(bitmap: Bitmap, maxDimensionPx: Int = THUMBNAIL_MAX_PX): Bitmap {
            val longest = max(bitmap.width, bitmap.height)
            if (longest <= maxDimensionPx) return bitmap
            val scale = maxDimensionPx.toFloat() / longest
            val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, w, h, true)
        }
    }
}
