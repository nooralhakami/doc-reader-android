package com.nooralhakami.docreader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.FontFamily
import com.nooralhakami.docreader.data.FontChoice
import com.nooralhakami.docreader.data.ReaderTheme

data class ReaderPalette(
    val theme: ReaderTheme,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val accent: Color,
    val onAccent: Color,
    val codeBackground: Color,
    val divider: Color,
    val isDark: Boolean,
)

val PaperPalette = ReaderPalette(
    theme = ReaderTheme.PAPER,
    background = Color(0xFFFAF8F4),
    surface = Color(0xFFF3EFE8),
    surfaceVariant = Color(0xFFE7E1D6),
    onBackground = Color(0xFF1E1B18),
    onSurfaceVariant = Color(0xFF5C554C),
    accent = Color(0xFF1B5E55),
    onAccent = Color(0xFFFFFFFF),
    codeBackground = Color(0xFFEDE8DF),
    divider = Color(0xFFD9D1C5),
    isDark = false,
)

val SepiaPalette = ReaderPalette(
    theme = ReaderTheme.SEPIA,
    background = Color(0xFFF4ECD8),
    surface = Color(0xFFEBDFC3),
    surfaceVariant = Color(0xFFDFCFAF),
    onBackground = Color(0xFF3B2F1E),
    onSurfaceVariant = Color(0xFF6B5940),
    accent = Color(0xFF8C4A1C),
    onAccent = Color(0xFFFFFFFF),
    codeBackground = Color(0xFFE5D7B8),
    divider = Color(0xFFCBBBA0),
    isDark = false,
)

val NightPalette = ReaderPalette(
    theme = ReaderTheme.NIGHT,
    background = Color(0xFF16181D),
    surface = Color(0xFF1F232B),
    surfaceVariant = Color(0xFF2B313C),
    onBackground = Color(0xFFE6E1D8),
    onSurfaceVariant = Color(0xFFA6ABB5),
    accent = Color(0xFF5BC0B2),
    onAccent = Color(0xFF0A2A26),
    codeBackground = Color(0xFF232832),
    divider = Color(0xFF323946),
    isDark = true,
)

val TrueBlackPalette = ReaderPalette(
    theme = ReaderTheme.TRUE_BLACK,
    background = Color(0xFF000000),
    surface = Color(0xFF101215),
    surfaceVariant = Color(0xFF1C2026),
    onBackground = Color(0xFFDADADA),
    onSurfaceVariant = Color(0xFF9A9FA8),
    accent = Color(0xFF5BC0B2),
    onAccent = Color(0xFF051C19),
    codeBackground = Color(0xFF14171C),
    divider = Color(0xFF262A32),
    isDark = true,
)

fun paletteFor(theme: ReaderTheme): ReaderPalette = when (theme) {
    ReaderTheme.PAPER -> PaperPalette
    ReaderTheme.SEPIA -> SepiaPalette
    ReaderTheme.NIGHT -> NightPalette
    ReaderTheme.TRUE_BLACK -> TrueBlackPalette
}

val LocalReaderPalette = staticCompositionLocalOf { PaperPalette }

fun FontChoice.toComposeFontFamily(): FontFamily = when (this) {
    FontChoice.SYSTEM -> FontFamily.SansSerif
    FontChoice.SERIF -> FontFamily.Serif
    FontChoice.MONO -> FontFamily.Monospace
}

/**
 * Luminance inversion matrix that inverts black text on white paper to soft light text
 * on dark background while applying a ~180° hue rotation so embedded photographs and
 * charts keep natural-looking colors instead of becoming photographic negatives.
 */
fun imageSafeNightModeColorMatrix(isTrueBlack: Boolean): ColorMatrix {
    val bgLift = if (isTrueBlack) 0f else 22f
    // Smart invert (approximate CSS filter: invert(0.92) hue-rotate(180deg))
    val scale = if (isTrueBlack) -0.92f else -0.86f
    return ColorMatrix(
        floatArrayOf(
            // Hue-preserving luminance inversion matrix
            scale * 0.213f + 0.787f * (-scale) * -1f - 0.574f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    ).let {
        // Explicit exact matrix for invert(s) * hueRotate(180deg):
        // invert(-k) followed by hueRotate(180°) with neutral RGB offset
        val m = floatArrayOf(
            // R row
            0.333f * scale, -0.667f * scale, -0.667f * scale, 0f, 255f * (-scale) + bgLift,
            // G row
            -0.667f * scale, 0.333f * scale, -0.667f * scale, 0f, 255f * (-scale) + bgLift,
            // B row
            -0.667f * scale, -0.667f * scale, 0.333f * scale, 0f, 255f * (-scale) + bgLift,
            // A row
            0f, 0f, 0f, 1f, 0f,
        )
        // Use standard W3C CSS hue-rotate(180) * invert matrix:
        val i = if (isTrueBlack) 1.0f else 0.90f
        val inv = ColorMatrix(
            floatArrayOf(
                1f - 2f * i, 0f, 0f, 0f, 255f * i,
                0f, 1f - 2f * i, 0f, 0f, 255f * i,
                0f, 0f, 1f - 2f * i, 0f, 255f * i,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        // Multiply by hueRotate(180°):
        // R' = -0.574R + 1.430G + 0.144B
        // G' =  0.426R + 0.430G + 0.144B
        // B' =  0.426R + 1.430G - 0.856B
        val hue180 = floatArrayOf(
            -0.574f, 1.430f, 0.144f, 0f, 0f,
            0.426f, 0.430f, 0.144f, 0f, 0f,
            0.426f, 1.430f, -0.856f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        val out = FloatArray(20)
        val b = inv.values
        for (row in 0..3) {
            for (col in 0..4) {
                var sum = 0f
                for (k in 0..3) {
                    sum += hue180[row * 5 + k] * b[k * 5 + col]
                }
                if (col == 4) sum += hue180[row * 5 + 4]
                out[row * 5 + col] = sum
            }
        }
        // Gentle offset for Night (vs True Black)
        if (!isTrueBlack) {
            out[4] += bgLift
            out[9] += bgLift
            out[14] += bgLift
        }
        ColorMatrix(out)
    }
}

private fun paletteToColorScheme(p: ReaderPalette): ColorScheme {
    return if (p.isDark) {
        darkColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            background = p.background,
            onBackground = p.onBackground,
            surface = p.surface,
            onSurface = p.onBackground,
            surfaceVariant = p.surfaceVariant,
            onSurfaceVariant = p.onSurfaceVariant,
            outline = p.divider,
        )
    } else {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            background = p.background,
            onBackground = p.onBackground,
            surface = p.surface,
            onSurface = p.onBackground,
            surfaceVariant = p.surfaceVariant,
            onSurfaceVariant = p.onSurfaceVariant,
            outline = p.divider,
        )
    }
}

@Composable
fun DocReaderTheme(
    readerTheme: ReaderTheme,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(readerTheme)
    CompositionLocalProvider(LocalReaderPalette provides palette) {
        MaterialTheme(
            colorScheme = paletteToColorScheme(palette),
            typography = Typography(),
            content = content,
        )
    }
}
