package com.nooralhakami.docreader.core.encoding

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Result of automatic character encoding detection.
 *
 * Designed as a pure-Kotlin, zero-copyleft alternative to juniversalchardet (MPL/GPL/LGPL)
 * with specialized Arabic scoring for legacy Windows-1256 and ISO-8859-6 documents.
 */
data class DetectedEncoding(
    val charsetName: String,
    val displayName: String,
    val confidence: Float,
    val hasBom: Boolean = false,
    val hadReplacementErrors: Boolean = false,
    val isEmpty: Boolean = false,
)

/**
 * Supported manual encoding overrides presented in the reader settings.
 */
enum class SupportedEncoding(val charsetName: String, val displayName: String) {
    AUTO("AUTO", "تلقائي (Auto)"),
    UTF_8("UTF-8", "UTF-8"),
    UTF_16_LE("UTF-16LE", "UTF-16 LE"),
    UTF_16_BE("UTF-16BE", "UTF-16 BE"),
    WINDOWS_1256("windows-1256", "Windows-1256 (العربية)"),
    ISO_8859_6("ISO-8859-6", "ISO-8859-6 (العربية)"),
    WINDOWS_1252("windows-1252", "Windows-1252 (Latin)"),
}

object EncodingDetector {

    private const val MAX_SAMPLE_BYTES = 64 * 1024

    // High-frequency Arabic letters in Windows-1256:
    // ا=0xC7, ل=0xE1, م=0xE3, ن=0xE4, ي=0xED, و=0xE6, ر=0xD1, ت=0xCA, ب=0xC8, ع=0xD9, ف=0xDD, ق=0xDE, س=0xD3, د=0xCF, ه=0xE5
    private val WIN1256_FREQUENT_LETTERS = intArrayOf(
        0xC7, 0xE1, 0xE3, 0xE4, 0xED, 0xE6, 0xD1, 0xCA,
        0xC8, 0xD9, 0xDD, 0xDE, 0xD3, 0xCF, 0xE5, 0xC9,
        0xC3, 0xC5, 0xC2, 0xCD, 0xCC, 0xDF, 0xD5, 0xD6,
        0xD8, 0xDA, 0xD2, 0xD4, 0xD0, 0xCE, 0xCB, 0xEC,
    ).toHashSet()

    // High-frequency Arabic letters in ISO-8859-6 (shifted relative to Windows-1256)
    private val ISO88596_LETTERS = (0xC1..0xDA).toHashSet() + (0xE0..0xF2).toHashSet()

    // Bytes unassigned in Windows-1256 or strongly indicating non-Arabic control garbage
    private val WIN1256_INVALID = intArrayOf(0x81, 0x8D, 0x8E, 0x8F, 0x90, 0x9D).toHashSet()

    /**
     * Detects the most likely encoding from the leading sample bytes of a file.
     */
    fun detect(sample: ByteArray, length: Int = sample.size): DetectedEncoding {
        val len = length.coerceIn(0, minOf(sample.size, MAX_SAMPLE_BYTES))
        if (len == 0) {
            return DetectedEncoding(
                charsetName = "UTF-8",
                displayName = "UTF-8",
                confidence = 1.0f,
                isEmpty = true,
            )
        }

        // 1. Check Byte Order Marks (BOM)
        if (len >= 3 &&
            sample[0] == 0xEF.toByte() &&
            sample[1] == 0xBB.toByte() &&
            sample[2] == 0xBF.toByte()
        ) {
            return DetectedEncoding("UTF-8", "UTF-8 (BOM)", 1.0f, hasBom = true)
        }
        if (len >= 4 &&
            sample[0] == 0xFF.toByte() &&
            sample[1] == 0xFE.toByte() &&
            sample[2] == 0x00.toByte() &&
            sample[3] == 0x00.toByte()
        ) {
            return DetectedEncoding("UTF-32LE", "UTF-32 LE (BOM)", 1.0f, hasBom = true)
        }
        if (len >= 4 &&
            sample[0] == 0x00.toByte() &&
            sample[1] == 0x00.toByte() &&
            sample[2] == 0xFE.toByte() &&
            sample[3] == 0xFF.toByte()
        ) {
            return DetectedEncoding("UTF-32BE", "UTF-32 BE (BOM)", 1.0f, hasBom = true)
        }
        if (len >= 2 && sample[0] == 0xFF.toByte() && sample[1] == 0xFE.toByte()) {
            return DetectedEncoding("UTF-16LE", "UTF-16 LE (BOM)", 1.0f, hasBom = true)
        }
        if (len >= 2 && sample[0] == 0xFE.toByte() && sample[1] == 0xFF.toByte()) {
            return DetectedEncoding("UTF-16BE", "UTF-16 BE (BOM)", 1.0f, hasBom = true)
        }

        // 2. Check BOM-less UTF-16 heuristic (lots of 0x00 bytes on alternating positions)
        val utf16Guess = detectBomlessUtf16(sample, len)
        if (utf16Guess != null) return utf16Guess

        // 3. Check strict UTF-8 validity (ASCII-only also validates cleanly as UTF-8)
        val utf8Check = checkUtf8Validity(sample, len)
        if (utf8Check.isValid) {
            val confidence = if (utf8Check.hasMultiByte) 0.99f else 0.95f
            return DetectedEncoding("UTF-8", "UTF-8", confidence)
        }

        // 4. Score single-byte Arabic encodings (Windows-1256 vs ISO-8859-6) and Windows-1252
        val win1256Score = scoreWindows1256(sample, len)
        val iso88596Score = scoreIso88596(sample, len)
        val brokenRatio = utf8Check.invalidSequences.toFloat() / maxOf(1, len)
        val highByteCount = countHighBytes(sample, len)
        val binaryControlCount = countSuspiciousControls(sample, len)

        // Binary-like or severely corrupted stream
        val heavilyCorrupted = binaryControlCount.toFloat() / maxOf(1, len) > 0.05f

        return when {
            win1256Score >= 0.45f && win1256Score >= iso88596Score && !heavilyCorrupted -> {
                DetectedEncoding(
                    charsetName = "windows-1256",
                    displayName = "Windows-1256",
                    confidence = win1256Score.coerceIn(0.45f, 0.94f),
                    hadReplacementErrors = false,
                )
            }
            iso88596Score >= 0.45f && !heavilyCorrupted -> {
                DetectedEncoding(
                    charsetName = "ISO-8859-6",
                    displayName = "ISO-8859-6",
                    confidence = iso88596Score.coerceIn(0.45f, 0.90f),
                    hadReplacementErrors = false,
                )
            }
            heavilyCorrupted || (highByteCount > 0 && brokenRatio > 0.15f && win1256Score < 0.2f) -> {
                DetectedEncoding(
                    charsetName = "UTF-8",
                    displayName = "UTF-8 (lossy)",
                    confidence = 0.25f,
                    hadReplacementErrors = true,
                )
            }
            highByteCount > 0 && win1256Score > 0.15f -> {
                DetectedEncoding(
                    charsetName = "windows-1256",
                    displayName = "Windows-1256",
                    confidence = (0.4f + win1256Score * 0.4f).coerceAtMost(0.85f),
                    hadReplacementErrors = false,
                )
            }
            else -> {
                DetectedEncoding(
                    charsetName = "windows-1252",
                    displayName = "Windows-1252",
                    confidence = 0.60f,
                    hadReplacementErrors = brokenRatio > 0.05f,
                )
            }
        }
    }

    /**
     * Decodes [bytes] safely using [charsetName], replacing malformed sequences with U+FFFD
     * so broken encodings never throw exceptions or crash the reader.
     */
    fun decodeBytes(bytes: ByteArray, charsetName: String, stripBom: Boolean = true): Pair<String, Boolean> {
        val charset = try {
            Charset.forName(charsetName)
        } catch (_: Exception) {
            Charsets.UTF_8
        }
        val offset = if (stripBom) bomLength(bytes, charset) else 0
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        val buffer = ByteBuffer.wrap(bytes, offset, (bytes.size - offset).coerceAtLeast(0))
        val text = decoder.decode(buffer).toString()
        val hadErrors = text.contains('\uFFFD') && !bytesContainsUtf8ReplacementChar(bytes)
        return text to hadErrors
    }

    fun bomLength(bytes: ByteArray, charset: Charset): Int {
        val name = charset.name().uppercase()
        return when {
            name == "UTF-8" && bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> 3
            name.startsWith("UTF-16") && bytes.size >= 2 &&
                ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                    (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())) -> 2
            name.startsWith("UTF-32") && bytes.size >= 4 &&
                ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() && bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte()) ||
                    (bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() && bytes[2] == 0xFE.toByte() && bytes[3] == 0xFF.toByte())) -> 4
            else -> 0
        }
    }

    private fun bytesContainsUtf8ReplacementChar(bytes: ByteArray): Boolean {
        for (i in 0 until bytes.size - 2) {
            if (bytes[i] == 0xEF.toByte() && bytes[i + 1] == 0xBF.toByte() && bytes[i + 2] == 0xBD.toByte()) {
                return true
            }
        }
        return false
    }

    private data class Utf8CheckResult(
        val isValid: Boolean,
        val hasMultiByte: Boolean,
        val invalidSequences: Int,
    )

    private fun checkUtf8Validity(data: ByteArray, len: Int): Utf8CheckResult {
        var i = 0
        var hasMultiByte = false
        var invalid = 0

        while (i < len) {
            val b = data[i].toInt() and 0xFF
            when {
                b <= 0x7F -> i++
                b in 0xC2..0xDF -> {
                    if (i + 1 >= len) break // Truncated tail at buffer boundary
                    val b1 = data[i + 1].toInt() and 0xFF
                    if (b1 in 0x80..0xBF) {
                        hasMultiByte = true
                        i += 2
                    } else {
                        invalid++
                        i++
                    }
                }
                b in 0xE0..0xEF -> {
                    if (i + 2 >= len) break
                    val b1 = data[i + 1].toInt() and 0xFF
                    val b2 = data[i + 2].toInt() and 0xFF
                    val validSecond = when (b) {
                        0xE0 -> b1 in 0xA0..0xBF
                        0xED -> b1 in 0x80..0x9F
                        else -> b1 in 0x80..0xBF
                    }
                    if (validSecond && b2 in 0x80..0xBF) {
                        hasMultiByte = true
                        i += 3
                    } else {
                        invalid++
                        i++
                    }
                }
                b in 0xF0..0xF4 -> {
                    if (i + 3 >= len) break
                    val b1 = data[i + 1].toInt() and 0xFF
                    val b2 = data[i + 2].toInt() and 0xFF
                    val b3 = data[i + 3].toInt() and 0xFF
                    val validSecond = when (b) {
                        0xF0 -> b1 in 0x90..0xBF
                        0xF4 -> b1 in 0x80..0x8F
                        else -> b1 in 0x80..0xBF
                    }
                    if (validSecond && b2 in 0x80..0xBF && b3 in 0x80..0xBF) {
                        hasMultiByte = true
                        i += 4
                    } else {
                        invalid++
                        i++
                    }
                }
                else -> {
                    invalid++
                    i++
                }
            }
        }
        return Utf8CheckResult(isValid = invalid == 0, hasMultiByte = hasMultiByte, invalidSequences = invalid)
    }

    private fun detectBomlessUtf16(data: ByteArray, len: Int): DetectedEncoding? {
        if (len < 6) return null
        var evenZeros = 0
        var oddZeros = 0
        var evenArabicHigh = 0
        var oddArabicHigh = 0
        val pairs = len / 2
        for (i in 0 until pairs) {
            val even = data[i * 2].toInt() and 0xFF
            val odd = data[i * 2 + 1].toInt() and 0xFF
            if (even == 0) evenZeros++
            if (odd == 0) oddZeros++
            if (even == 0x06) evenArabicHigh++
            if (odd == 0x06) oddArabicHigh++
        }
        val leScore = (oddZeros + oddArabicHigh).toFloat() / pairs
        val beScore = (evenZeros + evenArabicHigh).toFloat() / pairs
        return when {
            leScore > 0.65f && oddZeros + oddArabicHigh > evenZeros + evenArabicHigh + 2 ->
                DetectedEncoding("UTF-16LE", "UTF-16 LE", leScore.coerceAtMost(0.95f))
            beScore > 0.65f && evenZeros + evenArabicHigh > oddZeros + oddArabicHigh + 2 ->
                DetectedEncoding("UTF-16BE", "UTF-16 BE", beScore.coerceAtMost(0.95f))
            else -> null
        }
    }

    private fun scoreWindows1256(data: ByteArray, len: Int): Float {
        var highBytes = 0
        var arabicHits = 0
        var invalidHits = 0
        var lamAlefOrAlBigrams = 0
        var prev = -1

        for (i in 0 until len) {
            val b = data[i].toInt() and 0xFF
            if (b >= 0x80) {
                highBytes++
                if (b in WIN1256_INVALID) invalidHits++
                if (b in WIN1256_FREQUENT_LETTERS || b in 0xE7..0xEA || b == 0xDC || b == 0xBA || b == 0xBF) {
                    arabicHits++
                }
                // Classic Arabic prefix "ال" (0xC7 0xE1) and common word-final/medial bigrams
                if (prev == 0xC7 && b == 0xE1) lamAlefOrAlBigrams += 3
                if (prev == 0xE1 && b == 0xC7) lamAlefOrAlBigrams += 2
                if (prev == 0xE1 && b == 0xE3) lamAlefOrAlBigrams += 1
                if (prev == 0xC7 && b == 0xE4) lamAlefOrAlBigrams += 1
            }
            prev = b
        }
        if (highBytes == 0) return 0f
        if (invalidHits.toFloat() / highBytes > 0.10f) return 0f
        val letterRatio = arabicHits.toFloat() / highBytes
        val bigramBonus = (lamAlefOrAlBigrams.toFloat() / highBytes).coerceAtMost(0.35f)
        return (letterRatio * 0.75f + bigramBonus).coerceIn(0f, 1f)
    }

    private fun scoreIso88596(data: ByteArray, len: Int): Float {
        var highBytes = 0
        var validHits = 0
        var invalidHits = 0
        for (i in 0 until len) {
            val b = data[i].toInt() and 0xFF
            if (b >= 0x80) {
                highBytes++
                if (b in ISO88596_LETTERS || b == 0xA0 || b == 0xAC || b == 0xBB || b == 0xBF) {
                    validHits++
                } else if (b in 0x80..0x9F || b in 0xDB..0xDF || b in 0xF3..0xFF) {
                    invalidHits++
                }
            }
        }
        if (highBytes == 0) return 0f
        if (invalidHits > 0) return 0f
        return (validHits.toFloat() / highBytes).coerceIn(0f, 0.9f)
    }

    private fun countHighBytes(data: ByteArray, len: Int): Int {
        var count = 0
        for (i in 0 until len) if ((data[i].toInt() and 0xFF) >= 0x80) count++
        return count
    }

    private fun countSuspiciousControls(data: ByteArray, len: Int): Int {
        var count = 0
        for (i in 0 until len) {
            val b = data[i].toInt() and 0xFF
            // Exclude TAB (0x09), LF (0x0A), CR (0x0D)
            if (b < 0x20 && b != 0x09 && b != 0x0A && b != 0x0D) count++
        }
        return count
    }
}
