package com.example.omr

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Size limits for reading an uploaded or imported zip archive (such as an .xlsx file).
 * A tiny compressed file can expand to gigabytes ("zip bomb"), so every limit counts
 * decompressed bytes, not the size of the file.
 */
data class ZipReadLimits(
    val maxEntries: Int = 4096,
    /** Largest single entry kept in memory. */
    val maxEntryBytes: Long = 16L * 1024 * 1024,
    /** Total size of all entries kept in memory. */
    val maxKeptBytes: Long = 48L * 1024 * 1024,
    /** Total bytes decompressed, including entries that are skipped. */
    val maxInflatedBytes: Long = 256L * 1024 * 1024
)

object BoundedZipReader {
    private const val TOO_LARGE = "File is too large or not a valid spreadsheet"

    /**
     * Reads the entries of a zip archive into memory while enforcing [limits].
     * Entry names are normalized (leading '/' removed, lowercased). Only entries for which
     * [keep] returns true are stored; the others are decompressed and discarded so they
     * still count toward [ZipReadLimits.maxInflatedBytes].
     *
     * @throws IllegalArgumentException when a limit is exceeded.
     */
    fun readEntries(
        bytes: ByteArray,
        limits: ZipReadLimits = ZipReadLimits(),
        keep: (String) -> Boolean = { true }
    ): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        val buffer = ByteArray(16 * 1024)
        var entryCount = 0
        var keptBytes = 0L
        var inflatedBytes = 0L

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                require(entryCount <= limits.maxEntries) { "$TOO_LARGE (too many entries)" }
                val key = entry.name.trimStart('/').lowercase(Locale.US)
                val wanted = !entry.isDirectory && keep(key)
                val out = if (wanted) ByteArrayOutputStream() else null
                var entryBytes = 0L
                while (true) {
                    val n = zis.read(buffer)
                    if (n < 0) break
                    inflatedBytes += n
                    require(inflatedBytes <= limits.maxInflatedBytes) { TOO_LARGE }
                    if (out != null) {
                        entryBytes += n
                        keptBytes += n
                        require(entryBytes <= limits.maxEntryBytes) { TOO_LARGE }
                        require(keptBytes <= limits.maxKeptBytes) { TOO_LARGE }
                        out.write(buffer, 0, n)
                    }
                }
                if (out != null) entries[key] = out.toByteArray()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }
}

object BoundedIo {
    /** Largest spreadsheet (.xlsx / .csv) the app will open from local storage. */
    const val MAX_SPREADSHEET_FILE_BYTES = 20 * 1024 * 1024

    /**
     * Reads [input] fully, failing instead of exhausting memory when it holds more
     * than [maxBytes].
     *
     * @throws IllegalArgumentException when the stream is larger than [maxBytes].
     */
    fun readAtMost(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= maxBytes) { "File is too large (limit ${maxBytes / (1024 * 1024)} MB)" }
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
