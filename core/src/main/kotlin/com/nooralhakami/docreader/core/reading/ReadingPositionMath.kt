package com.nooralhakami.docreader.core.reading

import kotlin.math.roundToInt

/**
 * Pure maths for reading progress, position clamping, and restore across PDF, Markdown, and TXT.
 * Handles empty files, single-page documents, and resized/edited files safely without division by zero.
 */
object ReadingPositionMath {

    /**
     * Computes progress percentage in `[0f, 100f]` from zero-based [position] and [totalItems].
     */
    fun progressPercent(position: Int, totalItems: Int): Float {
        if (totalItems <= 0) return 0f
        if (totalItems == 1) return 100f
        val clamped = position.coerceIn(0, totalItems - 1)
        return ((clamped.toFloat() / (totalItems - 1).toFloat()) * 100f).coerceIn(0f, 100f)
    }

    /**
     * Computes rounded integer percent in `[0, 100]`.
     */
    fun progressIntPercent(position: Int, totalItems: Int): Int =
        progressPercent(position, totalItems).roundToInt().coerceIn(0, 100)

    /**
     * Safely clamps a restored zero-based index (page, block, or line) into `[0, totalItems - 1]`.
     */
    fun clampIndex(savedIndex: Int, totalItems: Int): Int {
        if (totalItems <= 0) return 0
        return savedIndex.coerceIn(0, totalItems - 1)
    }

    /**
     * Converts a 1-based user input (e.g. "Go to page 5" / "Jump to line 120") into a safe zero-based index.
     */
    fun oneBasedToZeroBased(oneBasedInput: Int, totalItems: Int): Int {
        if (totalItems <= 0) return 0
        return (oneBasedInput - 1).coerceIn(0, totalItems - 1)
    }

    /**
     * Maps a normalized slider fraction `[0f, 1f]` to a zero-based page/line index.
     */
    fun fractionToIndex(fraction: Float, totalItems: Int): Int {
        if (totalItems <= 1) return 0
        val clamped = fraction.coerceIn(0f, 1f)
        return (clamped * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1)
    }

    /**
     * Maps a zero-based index to a normalized slider fraction `[0f, 1f]`.
     */
    fun indexToFraction(index: Int, totalItems: Int): Float {
        if (totalItems <= 1) return 0f
        return (index.coerceIn(0, totalItems - 1).toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
    }
}
