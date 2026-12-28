package com.nooralhakami.docreader.core.text

/**
 * Hint for paragraph or document base text direction.
 */
enum class TextDirectionHint {
    RTL,
    LTR,
    NEUTRAL,
}

/**
 * User-configurable direction override shared across PDF, Markdown, and TXT readers.
 */
enum class DirectionPreference {
    AUTO,
    RTL,
    LTR,
}

/**
 * Arabic-first text utilities: dominant direction detection, Western ↔ Arabic-Indic digits,
 * Arabic diacritic/letter normalization for search, and BiDi isolation helpers.
 */
object ArabicTextUtils {

    private const val FIRST_STRONG_ISOLATE_RTL = '\u2067'
    private const val FIRST_STRONG_ISOLATE_LTR = '\u2066'
    private const val POP_DIRECTIONAL_ISOLATE = '\u2069'

    /**
     * Detects the dominant writing direction of [text] using Unicode character directionality.
     * Scans up to [maxChars] to stay well within frame budgets on large documents.
     */
    fun detectDirection(text: CharSequence, maxChars: Int = 4096): TextDirectionHint {
        var rtlCount = 0
        var ltrCount = 0
        val limit = minOf(text.length, maxChars)
        var i = 0
        while (i < limit) {
            val ch = text[i]
            when (Character.getDirectionality(ch)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtlCount++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltrCount++
            }
            i++
        }
        return when {
            rtlCount == 0 && ltrCount == 0 -> TextDirectionHint.NEUTRAL
            rtlCount >= ltrCount -> TextDirectionHint.RTL
            else -> TextDirectionHint.LTR
        }
    }

    /**
     * Resolves whether content should render RTL given the user's [preference] and detected [hint].
     */
    fun resolveIsRtl(preference: DirectionPreference, hint: TextDirectionHint, localeIsRtl: Boolean = true): Boolean {
        return when (preference) {
            DirectionPreference.RTL -> true
            DirectionPreference.LTR -> false
            DirectionPreference.AUTO -> when (hint) {
                TextDirectionHint.RTL -> true
                TextDirectionHint.LTR -> false
                TextDirectionHint.NEUTRAL -> localeIsRtl
            }
        }
    }

    /**
     * Formats Western digits ('0'..'9') as Arabic-Indic digits ('٠'..'٩') when [useArabicIndic] is true,
     * or converts Arabic-Indic digits back to Western when false.
     */
    fun formatDigits(input: String, useArabicIndic: Boolean): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(
                when {
                    useArabicIndic && ch in '0'..'9' -> ('\u0660' + (ch - '0'))
                    !useArabicIndic && ch in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660'))
                    !useArabicIndic && ch in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0'))
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    fun formatNumber(value: Int, useArabicIndic: Boolean): String =
        formatDigits(value.toString(), useArabicIndic)

    /**
     * Normalizes Arabic text for forgiving search:
     * - Strips tashkeel / harakat (U+064B..U+065F, U+0670)
     * - Strips tatweel / kashida (U+0640)
     * - Normalizes Alef variants (أ إ آ ٱ -> ا)
     * - Normalizes Teh Marbuta (ة -> ه) and Alef Maksura (ى -> ي)
     * - Normalizes Arabic-Indic digits to Western digits
     * - Decomposes common Arabic Presentation Forms (often found in PDF text streams)
     * - Lowercases Latin letters
     */
    fun normalizeForSearch(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            // Strip diacritics & tatweel
            if (ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640' ||
                ch == '\u200E' || ch == '\u200F' || ch == '\u202A' || ch == '\u202B' || ch == '\u202C'
            ) {
                continue
            }
            val mapped = when (ch) {
                '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627' // Alef variants -> ا
                '\u0629' -> '\u0647' // ة -> ه
                '\u0649' -> '\u064A' // ى -> ي
                '\u0624' -> '\u0648' // ؤ -> و
                '\u0626' -> '\u064A' // ئ -> ي
                in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660'))
                in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0'))
                else -> decomposePresentationForm(ch)
            }
            sb.append(mapped.lowercaseChar())
        }
        return sb.toString()
    }

    /**
     * Wraps a paragraph or mixed Arabic/English phrase in Unicode BiDi isolates so
     * trailing punctuation is never reversed.
     */
    fun isolateDirection(text: String, isRtl: Boolean): String {
        if (text.isEmpty()) return text
        val opener = if (isRtl) FIRST_STRONG_ISOLATE_RTL else FIRST_STRONG_ISOLATE_LTR
        return "$opener$text$POP_DIRECTIONAL_ISOLATE"
    }

    /**
     * Checks whether [haystack] contains [needle], optionally using Arabic normalization.
     * For PDF-extracted text where glyphs may be stored in visual (reversed) order,
     * callers can enable [checkReversedArabic].
     */
    fun matchesSearch(
        haystack: String,
        needle: String,
        normalizeArabic: Boolean = true,
        checkReversedArabic: Boolean = false,
    ): Boolean {
        if (needle.isEmpty()) return false
        if (!normalizeArabic) return haystack.contains(needle, ignoreCase = true)
        val normHay = normalizeForSearch(haystack)
        val normNeedle = normalizeForSearch(needle)
        if (normHay.contains(normNeedle)) return true
        if (checkReversedArabic && detectDirection(needle) == TextDirectionHint.RTL) {
            return normHay.contains(normNeedle.reversed())
        }
        return false
    }

    private fun decomposePresentationForm(ch: Char): Char {
        return when (ch.code) {
            0xFE80 -> '\u0621' // ء
            in 0xFE81..0xFE82 -> '\u0622' // آ
            in 0xFE83..0xFE84 -> '\u0623' // أ
            in 0xFE85..0xFE86 -> '\u0624' // ؤ
            in 0xFE87..0xFE88 -> '\u0625' // إ
            in 0xFE89..0xFE8C -> '\u0626' // ئ
            in 0xFE8D..0xFE8E -> '\u0627' // ا
            in 0xFE8F..0xFE92 -> '\u0628' // ب
            in 0xFE93..0xFE94 -> '\u0629' // ة
            in 0xFE95..0xFE98 -> '\u062A' // ت
            in 0xFE99..0xFE9C -> '\u062B' // ث
            in 0xFE9D..0xFEA0 -> '\u062C' // ج
            in 0xFEA1..0xFEA4 -> '\u062D' // ح
            in 0xFEA5..0xFEA8 -> '\u062E' // خ
            in 0xFEA9..0xFEAA -> '\u062F' // د
            in 0xFEAB..0xFEAC -> '\u0630' // ذ
            in 0xFEAD..0xFEAE -> '\u0631' // ر
            in 0xFEAF..0xFEB0 -> '\u0632' // ز
            in 0xFEB1..0xFEB4 -> '\u0633' // س
            in 0xFEB5..0xFEB8 -> '\u0634' // ش
            in 0xFEB9..0xFEBC -> '\u0635' // ص
            in 0xFEBD..0xFEC0 -> '\u0636' // ض
            in 0xFEC1..0xFEC4 -> '\u0637' // ط
            in 0xFEC5..0xFEC8 -> '\u0638' // ظ
            in 0xFEC9..0xFECC -> '\u0639' // ع
            in 0xFECD..0xFED0 -> '\u063A' // غ
            in 0xFED1..0xFED4 -> '\u0641' // ف
            in 0xFED5..0xFED8 -> '\u0642' // ق
            in 0xFED9..0xFEDC -> '\u0643' // ك
            in 0xFEDD..0xFEE0 -> '\u0644' // ل
            in 0xFEE1..0xFEE4 -> '\u0645' // م
            in 0xFEE5..0xFEE8 -> '\u0646' // ن
            in 0xFEE9..0xFEEC -> '\u0647' // ه
            in 0xFEED..0xFEEE -> '\u0648' // و
            in 0xFEEF..0xFEF0 -> '\u0649' // ى
            in 0xFEF1..0xFEF4 -> '\u064A' // ي
            else -> ch
        }
    }
}
