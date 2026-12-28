package com.nooralhakami.docreader.core.text

import com.nooralhakami.docreader.core.encoding.DetectedEncoding
import com.nooralhakami.docreader.core.encoding.EncodingDetector
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * Search match inside a plain-text file.
 */
data class TextSearchMatch(
    val lineIndex: Int,
    val preview: String,
)

/**
 * Sparse line-offset index over a plain-text file so a 20 MB+ document opens quickly
 * and uses minimal RAM (< 2 MB index overhead for 20 MB files).
 *
 * All I/O methods MUST be invoked off the main thread.
 */
class ChunkedTextIndex private constructor(
    private val file: File,
    val detectedEncoding: DetectedEncoding,
    val activeCharsetName: String,
    val totalLines: Int,
    private val isUtf16: Boolean,
    private val isUtf32: Boolean,
    private val startByteOffset: Long,
    private val checkpointOffsets: LongArray,
    val checkpointStride: Int,
    val dominantDirection: TextDirectionHint,
    val hadDecodeErrors: Boolean,
) : Closeable {

    private val rafLock = Any()
    private val raf = RandomAccessFile(file, "r")
    private val charset: Charset = try {
        Charset.forName(activeCharsetName)
    } catch (_: Exception) {
        Charsets.UTF_8
    }

    val isEmpty: Boolean get() = file.length() <= startByteOffset || totalLines == 0

    /**
     * Reads [count] consecutive lines starting at zero-based [startLine].
     */
    fun readLines(startLine: Int, count: Int): List<String> {
        if (isEmpty || count <= 0 || startLine >= totalLines) return emptyList()
        val safeStart = startLine.coerceAtLeast(0)
        val endExclusive = minOf(totalLines, safeStart + count)
        val checkpointIdx = safeStart / checkpointStride
        val checkpointLine = checkpointIdx * checkpointStride
        var offset = checkpointOffsets[checkpointIdx]

        val results = ArrayList<String>(endExclusive - safeStart)
        synchronized(rafLock) {
            raf.seek(offset)
            val charWidth = when {
                isUtf32 -> 4
                isUtf16 -> 2
                else -> 1
            }
            val buffer = ByteArray(IO_BUFFER_SIZE)
            val lineBytes = java.io.ByteArrayOutputStream(256)
            var currentLine = checkpointLine

            outer@ while (currentLine < endExclusive) {
                val read = raf.read(buffer)
                if (read <= 0) {
                    if (lineBytes.size() > 0 && currentLine >= safeStart) {
                        results.add(decodeLine(lineBytes.toByteArray()))
                    }
                    break
                }
                var i = 0
                while (i < read) {
                    val isLf = when (charWidth) {
                        1 -> buffer[i] == '\n'.code.toByte()
                        2 -> {
                            val b0 = buffer[i].toInt() and 0xFF
                            val b1 = if (i + 1 < read) buffer[i + 1].toInt() and 0xFF else 0
                            if (activeCharsetName.equals("UTF-16BE", ignoreCase = true)) {
                                b0 == 0 && b1 == 0x0A
                            } else {
                                b0 == 0x0A && b1 == 0
                            }
                        }
                        else -> {
                            if (activeCharsetName.equals("UTF-32BE", ignoreCase = true)) {
                                i + 3 < read && buffer[i] == 0.toByte() && buffer[i + 1] == 0.toByte() &&
                                    buffer[i + 2] == 0.toByte() && buffer[i + 3] == 0x0A.toByte()
                            } else {
                                i + 3 < read && buffer[i] == 0x0A.toByte() && buffer[i + 1] == 0.toByte() &&
                                    buffer[i + 2] == 0.toByte() && buffer[i + 3] == 0.toByte()
                            }
                        }
                    }

                    if (isLf) {
                        if (currentLine >= safeStart) {
                            results.add(decodeLine(lineBytes.toByteArray()))
                        }
                        lineBytes.reset()
                        currentLine++
                        if (currentLine >= endExclusive) break@outer
                    } else if (currentLine >= safeStart) {
                        val copyLen = minOf(charWidth, read - i)
                        lineBytes.write(buffer, i, copyLen)
                    }
                    i += charWidth
                }
                offset += read
            }
        }
        return results
    }

    /**
     * Reads a single zero-based line.
     */
    fun readLine(lineIndex: Int): String {
        return readLines(lineIndex, 1).firstOrNull().orEmpty()
    }

    /**
     * Streams the file line-by-line looking for [query] up to [maxResults] matches.
     * Supports Arabic diacritic/Alef normalization.
     */
    fun search(
        query: String,
        normalizeArabic: Boolean = true,
        maxResults: Int = 200,
        isCancelled: () -> Boolean = { false },
    ): List<TextSearchMatch> {
        if (query.isBlank() || isEmpty) return emptyList()
        val matches = ArrayList<TextSearchMatch>(minOf(64, maxResults))
        val normQuery = if (normalizeArabic) ArabicTextUtils.normalizeForSearch(query) else query

        FileInputStream(file).use { fis ->
            if (startByteOffset > 0) fis.skip(startByteOffset)
            fis.bufferedReader(charset).useLines { seq ->
                var index = 0
                for (line in seq) {
                    if (isCancelled() || matches.size >= maxResults) break
                    val found = if (normalizeArabic) {
                        ArabicTextUtils.normalizeForSearch(line).contains(normQuery)
                    } else {
                        line.contains(query, ignoreCase = true)
                    }
                    if (found) {
                        val preview = if (line.length > 140) line.take(140) + "…" else line
                        matches.add(TextSearchMatch(lineIndex = index, preview = preview))
                    }
                    index++
                }
            }
        }
        return matches
    }

    private fun decodeLine(raw: ByteArray): String {
        val text = EncodingDetector.decodeBytes(raw, activeCharsetName, stripBom = false).first
        return text.trimEnd('\r')
    }

    override fun close() {
        synchronized(rafLock) {
            try {
                raf.close()
            } catch (_: Exception) {
                // Safe close
            }
        }
    }

    companion object {
        private const val IO_BUFFER_SIZE = 64 * 1024
        private const val SAMPLE_SIZE = 64 * 1024
        const val DEFAULT_CHECKPOINT_STRIDE = 64

        /**
         * Builds a sparse line-offset index for [file].
         * If [manualCharsetName] is null or "AUTO", encoding is detected automatically.
         */
        fun build(
            file: File,
            manualCharsetName: String? = null,
            checkpointStride: Int = DEFAULT_CHECKPOINT_STRIDE,
        ): ChunkedTextIndex {
            val fileLen = file.length()
            if (fileLen == 0L) {
                val emptyEnc = EncodingDetector.detect(ByteArray(0))
                val active = manualCharsetName?.takeIf { it != "AUTO" } ?: emptyEnc.charsetName
                return ChunkedTextIndex(
                    file = file,
                    detectedEncoding = emptyEnc,
                    activeCharsetName = active,
                    totalLines = 0,
                    isUtf16 = active.startsWith("UTF-16", ignoreCase = true),
                    isUtf32 = active.startsWith("UTF-32", ignoreCase = true),
                    startByteOffset = 0L,
                    checkpointOffsets = longArrayOf(0L),
                    checkpointStride = checkpointStride,
                    dominantDirection = TextDirectionHint.NEUTRAL,
                    hadDecodeErrors = false,
                )
            }

            // Read leading sample for encoding & direction detection
            val sampleLen = minOf(fileLen, SAMPLE_SIZE.toLong()).toInt()
            val sample = ByteArray(sampleLen)
            FileInputStream(file).use { fis ->
                var readTotal = 0
                while (readTotal < sampleLen) {
                    val n = fis.read(sample, readTotal, sampleLen - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
            }

            val detected = EncodingDetector.detect(sample, sampleLen)
            val activeName = manualCharsetName?.takeIf { it.isNotBlank() && it != "AUTO" } ?: detected.charsetName
            val activeCharset = try {
                Charset.forName(activeName)
            } catch (_: Exception) {
                Charsets.UTF_8
            }
            val startOffset = EncodingDetector.bomLength(sample, activeCharset).toLong()
            val isUtf16 = activeName.startsWith("UTF-16", ignoreCase = true)
            val isUtf32 = activeName.startsWith("UTF-32", ignoreCase = true)
            val isBigEndian = activeName.endsWith("BE", ignoreCase = true)
            val charWidth = when {
                isUtf32 -> 4
                isUtf16 -> 2
                else -> 1
            }

            val (sampleText, sampleDecodeErrors) = EncodingDetector.decodeBytes(sample, activeName, stripBom = true)
            val direction = ArabicTextUtils.detectDirection(sampleText)

            // Build sparse byte-offset checkpoints every [checkpointStride] lines
            val checkpoints = ArrayList<Long>(maxOf(16, (fileLen / 4096L).toInt().coerceAtMost(4096)))
            checkpoints.add(startOffset)
            var lineCount = 0
            var bytePos = startOffset
            var sawAnyByteAfterNewline = false

            BufferedInputStream(FileInputStream(file), IO_BUFFER_SIZE).use { bis ->
                if (startOffset > 0) bis.skip(startOffset)
                val buffer = ByteArray(IO_BUFFER_SIZE)
                while (true) {
                    val read = bis.read(buffer)
                    if (read <= 0) break
                    var i = 0
                    while (i < read) {
                        val isLf = when (charWidth) {
                            1 -> buffer[i] == '\n'.code.toByte()
                            2 -> {
                                if (i + 1 >= read) false
                                else if (isBigEndian) buffer[i] == 0.toByte() && buffer[i + 1] == 0x0A.toByte()
                                else buffer[i] == 0x0A.toByte() && buffer[i + 1] == 0.toByte()
                            }
                            else -> {
                                if (i + 3 >= read) false
                                else if (isBigEndian) {
                                    buffer[i] == 0.toByte() && buffer[i + 1] == 0.toByte() &&
                                        buffer[i + 2] == 0.toByte() && buffer[i + 3] == 0x0A.toByte()
                                } else {
                                    buffer[i] == 0x0A.toByte() && buffer[i + 1] == 0.toByte() &&
                                        buffer[i + 2] == 0.toByte() && buffer[i + 3] == 0.toByte()
                                }
                            }
                        }
                        if (isLf) {
                            lineCount++
                            sawAnyByteAfterNewline = false
                            val nextOffset = bytePos + i + charWidth
                            if (lineCount % checkpointStride == 0) {
                                checkpoints.add(nextOffset)
                            }
                        } else {
                            sawAnyByteAfterNewline = true
                        }
                        i += charWidth
                    }
                    bytePos += read
                }
            }

            val totalLines = if (fileLen > startOffset) {
                if (sawAnyByteAfterNewline || lineCount == 0) lineCount + 1 else lineCount
            } else {
                0
            }

            return ChunkedTextIndex(
                file = file,
                detectedEncoding = detected,
                activeCharsetName = activeName,
                totalLines = totalLines,
                isUtf16 = isUtf16,
                isUtf32 = isUtf32,
                startByteOffset = startOffset,
                checkpointOffsets = checkpoints.toLongArray(),
                checkpointStride = checkpointStride,
                dominantDirection = direction,
                hadDecodeErrors = sampleDecodeErrors || detected.hadReplacementErrors,
            )
        }
    }
}
