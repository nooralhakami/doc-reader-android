package com.nooralhakami.docreader.data

import com.nooralhakami.docreader.core.text.DirectionPreference

enum class DocumentFormat(val extension: String, val badge: String) {
    PDF("pdf", "PDF"),
    MARKDOWN("md", "MD"),
    TEXT("txt", "TXT");

    companion object {
        fun fromMimeOrName(mimeType: String?, fileName: String?): DocumentFormat? {
            val mime = mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
            val ext = fileName?.lowercase()?.substringAfterLast('.', "").orEmpty()
            return when {
                mime == "application/pdf" || ext == "pdf" -> PDF
                mime == "text/markdown" || mime == "text/x-markdown" ||
                    ext == "md" || ext == "markdown" -> MARKDOWN
                mime == "text/plain" || ext == "txt" || ext == "text" || ext == "log" -> TEXT
                else -> null
            }
        }
    }
}

enum class ReaderTheme {
    PAPER,
    SEPIA,
    NIGHT,
    TRUE_BLACK,
}

enum class FontChoice {
    SYSTEM,
    SERIF,
    MONO,
}

enum class PdfLayoutMode {
    CONTINUOUS,
    SINGLE_PAGE,
}

enum class PdfFitMode {
    FIT_WIDTH,
    FIT_PAGE,
}

enum class MarkdownViewMode {
    RENDERED,
    RAW,
    SPLIT,
}

/**
 * Shared & format-specific reading preferences persisted locally in Jetpack DataStore.
 */
data class ReaderPreferences(
    val theme: ReaderTheme = ReaderTheme.PAPER,
    val fontChoice: FontChoice = FontChoice.SYSTEM,
    val fontSizeSp: Float = 17f,
    val lineSpacingMultiplier: Float = 1.45f,
    val horizontalMarginDp: Int = 18,
    val justifyText: Boolean = false,
    val keepScreenOn: Boolean = false,
    val pageTurnAnimation: Boolean = true,
    val directionPreference: DirectionPreference = DirectionPreference.AUTO,
    val useArabicIndicDigits: Boolean = false,
    val pdfLayoutMode: PdfLayoutMode = PdfLayoutMode.CONTINUOUS,
    val pdfFitMode: PdfFitMode = PdfFitMode.FIT_WIDTH,
    val pdfNightInvert: Boolean = false,
    val markdownViewMode: MarkdownViewMode = MarkdownViewMode.RENDERED,
    val markdownWrapRaw: Boolean = true,
    val windowBrightness: Float = -1f, // -1f = follow system brightness
    val useDynamicColor: Boolean = false, // Opt-in Material You on Android 12+ (API 31+)
    val useExpressiveMotion: Boolean = true, // Lightweight transitions; toggle off for ultra-weak devices
    val updateCheckOptIn: Boolean = false, // Privacy-first default OFF; zero INTERNET in default build
)
