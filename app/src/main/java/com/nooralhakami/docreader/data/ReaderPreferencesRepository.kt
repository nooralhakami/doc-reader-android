package com.nooralhakami.docreader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nooralhakami.docreader.core.text.DirectionPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.readerDataStore: DataStore<Preferences> by preferencesDataStore(name = "reader_preferences")

class ReaderPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.readerDataStore)

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val FONT = stringPreferencesKey("font_choice")
        val FONT_SIZE = floatPreferencesKey("font_size_sp")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val MARGINS = intPreferencesKey("horizontal_margin_dp")
        val JUSTIFY = booleanPreferencesKey("justify_text")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val PAGE_TURN_ANIM = booleanPreferencesKey("page_turn_animation")
        val DIRECTION = stringPreferencesKey("direction_pref")
        val ARABIC_DIGITS = booleanPreferencesKey("arabic_indic_digits")
        val PDF_LAYOUT = stringPreferencesKey("pdf_layout")
        val PDF_FIT = stringPreferencesKey("pdf_fit")
        val PDF_NIGHT_INVERT = booleanPreferencesKey("pdf_night_invert")
        val MD_VIEW_MODE = stringPreferencesKey("md_view_mode")
        val MD_WRAP_RAW = booleanPreferencesKey("md_wrap_raw")
        val BRIGHTNESS = floatPreferencesKey("window_brightness")
    }

    val preferences: Flow<ReaderPreferences> = dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { p ->
            ReaderPreferences(
                theme = enumOrDefault(p[Keys.THEME], ReaderTheme.PAPER),
                fontChoice = enumOrDefault(p[Keys.FONT], FontChoice.SYSTEM),
                fontSizeSp = (p[Keys.FONT_SIZE] ?: 17f).coerceIn(12f, 32f),
                lineSpacingMultiplier = (p[Keys.LINE_SPACING] ?: 1.45f).coerceIn(1.1f, 2.2f),
                horizontalMarginDp = (p[Keys.MARGINS] ?: 18).coerceIn(8, 48),
                justifyText = p[Keys.JUSTIFY] ?: false,
                keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: false,
                pageTurnAnimation = p[Keys.PAGE_TURN_ANIM] ?: true,
                directionPreference = enumOrDefault(p[Keys.DIRECTION], DirectionPreference.AUTO),
                useArabicIndicDigits = p[Keys.ARABIC_DIGITS] ?: false,
                pdfLayoutMode = enumOrDefault(p[Keys.PDF_LAYOUT], PdfLayoutMode.CONTINUOUS),
                pdfFitMode = enumOrDefault(p[Keys.PDF_FIT], PdfFitMode.FIT_WIDTH),
                pdfNightInvert = p[Keys.PDF_NIGHT_INVERT] ?: false,
                markdownViewMode = enumOrDefault(p[Keys.MD_VIEW_MODE], MarkdownViewMode.RENDERED),
                markdownWrapRaw = p[Keys.MD_WRAP_RAW] ?: true,
                windowBrightness = p[Keys.BRIGHTNESS] ?: -1f,
            )
        }

    suspend fun update(transform: (ReaderPreferences) -> ReaderPreferences) {
        dataStore.edit { p ->
            val current = ReaderPreferences(
                theme = enumOrDefault(p[Keys.THEME], ReaderTheme.PAPER),
                fontChoice = enumOrDefault(p[Keys.FONT], FontChoice.SYSTEM),
                fontSizeSp = (p[Keys.FONT_SIZE] ?: 17f).coerceIn(12f, 32f),
                lineSpacingMultiplier = (p[Keys.LINE_SPACING] ?: 1.45f).coerceIn(1.1f, 2.2f),
                horizontalMarginDp = (p[Keys.MARGINS] ?: 18).coerceIn(8, 48),
                justifyText = p[Keys.JUSTIFY] ?: false,
                keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: false,
                pageTurnAnimation = p[Keys.PAGE_TURN_ANIM] ?: true,
                directionPreference = enumOrDefault(p[Keys.DIRECTION], DirectionPreference.AUTO),
                useArabicIndicDigits = p[Keys.ARABIC_DIGITS] ?: false,
                pdfLayoutMode = enumOrDefault(p[Keys.PDF_LAYOUT], PdfLayoutMode.CONTINUOUS),
                pdfFitMode = enumOrDefault(p[Keys.PDF_FIT], PdfFitMode.FIT_WIDTH),
                pdfNightInvert = p[Keys.PDF_NIGHT_INVERT] ?: false,
                markdownViewMode = enumOrDefault(p[Keys.MD_VIEW_MODE], MarkdownViewMode.RENDERED),
                markdownWrapRaw = p[Keys.MD_WRAP_RAW] ?: true,
                windowBrightness = p[Keys.BRIGHTNESS] ?: -1f,
            )
            val next = transform(current)
            p[Keys.THEME] = next.theme.name
            p[Keys.FONT] = next.fontChoice.name
            p[Keys.FONT_SIZE] = next.fontSizeSp.coerceIn(12f, 32f)
            p[Keys.LINE_SPACING] = next.lineSpacingMultiplier.coerceIn(1.1f, 2.2f)
            p[Keys.MARGINS] = next.horizontalMarginDp.coerceIn(8, 48)
            p[Keys.JUSTIFY] = next.justifyText
            p[Keys.KEEP_SCREEN_ON] = next.keepScreenOn
            p[Keys.PAGE_TURN_ANIM] = next.pageTurnAnimation
            p[Keys.DIRECTION] = next.directionPreference.name
            p[Keys.ARABIC_DIGITS] = next.useArabicIndicDigits
            p[Keys.PDF_LAYOUT] = next.pdfLayoutMode.name
            p[Keys.PDF_FIT] = next.pdfFitMode.name
            p[Keys.PDF_NIGHT_INVERT] = next.pdfNightInvert
            p[Keys.MD_VIEW_MODE] = next.markdownViewMode.name
            p[Keys.MD_WRAP_RAW] = next.markdownWrapRaw
            p[Keys.BRIGHTNESS] = next.windowBrightness
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return try {
            enumValueOf<T>(raw)
        } catch (_: IllegalArgumentException) {
            default
        }
    }
}
