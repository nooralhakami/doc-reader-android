package com.nooralhakami.docreader.reader.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

data class PdfPageSize(
    val widthPt: Int,
    val heightPt: Int,
) {
    val aspectRatio: Float get() = if (heightPt > 0) widthPt.toFloat() / heightPt.toFloat() else 0.707f
}

/**
 * Hardware-friendly PDF page renderer built on Android's zero-byte platform `PdfRenderer`.
 * Serializes access through a [Mutex] on `Dispatchers.IO` (as required by `PdfRenderer`),
 * uses `RGB_565` (half the RAM of `ARGB_8888`), and clamps bitmap dimensions so even
 * 500% zoom never triggers OOM on 2 GB RAM devices.
 */
class PdfRenderEngine private constructor(
    private val fileDescriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pageSizes: List<PdfPageSize>,
    private val cache: PdfPageCache = PdfPageCache(),
) : Closeable {

    private val mutex = Mutex()
    @Volatile
    private var closed = false

    val pageCount: Int get() = pageSizes.size
    val cacheSizeBytes: Int get() = cache.sizeBytes

    fun getCachedPage(pageIndex: Int, targetWidthPx: Int, isThumbnail: Boolean = false): Bitmap? {
        val clampedWidth = clampWidth(targetWidthPx, isThumbnail)
        return cache.get(PageRenderKey(pageIndex, clampedWidth, isThumbnail))
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        isThumbnail: Boolean = false,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) return@withContext null
        val clampedWidth = clampWidth(targetWidthPx, isThumbnail)
        val key = PageRenderKey(pageIndex, clampedWidth, isThumbnail)
        cache.get(key)?.let { if (!it.isRecycled) return@withContext it }

        mutex.withLock {
            if (closed) return@withContext null
            cache.get(key)?.let { if (!it.isRecycled) return@withContext it }

            val size = pageSizes[pageIndex]
            val ratio = if (size.widthPt > 0) clampedWidth.toFloat() / size.widthPt.toFloat() else 1f
            val bmpWidth = clampedWidth
            val bmpHeight = (size.heightPt * ratio).toInt().coerceIn(1, MAX_DIMENSION_PX)

            val bitmap = try {
                Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.RGB_565)
            } catch (_: OutOfMemoryError) {
                cache.evictAll()
                Bitmap.createBitmap(
                    (bmpWidth / 2).coerceAtLeast(128),
                    (bmpHeight / 2).coerceAtLeast(128),
                    Bitmap.Config.RGB_565,
                )
            }
            bitmap.eraseColor(Color.WHITE)

            try {
                renderer.openPage(pageIndex).use { page ->
                    val matrix = Matrix().apply {
                        setScale(
                            bitmap.width.toFloat() / page.width.toFloat(),
                            bitmap.height.toFloat() / page.height.toFloat(),
                        )
                    }
                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
                cache.put(key, bitmap)
                bitmap
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Pre-renders adjacent pages off the main thread for jank-free 60 fps scrolling.
     */
    suspend fun preRenderNeighbors(currentPage: Int, targetWidthPx: Int) {
        val neighbors = listOf(currentPage + 1, currentPage - 1, currentPage + 2)
        for (idx in neighbors) {
            if (closed) break
            if (idx in 0 until pageCount && getCachedPage(idx, targetWidthPx) == null) {
                renderPage(idx, targetWidthPx)
            }
        }
    }

    private fun clampWidth(requested: Int, isThumbnail: Boolean): Int {
        return if (isThumbnail) {
            requested.coerceIn(72, 220)
        } else {
            // Round to 64 px buckets to improve cache hit rate during minor layout changes
            val rounded = ((requested.coerceIn(240, MAX_DIMENSION_PX) + 32) / 64) * 64
            rounded.coerceIn(240, MAX_DIMENSION_PX)
        }
    }

    override fun close() {
        closed = true
        cache.evictAll()
        try {
            renderer.close()
        } catch (_: Exception) {
        }
        try {
            fileDescriptor.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val MAX_DIMENSION_PX = 1920

        /**
         * Opens [file] with the platform `PdfRenderer`.
         * Throws `SecurityException` for password-protected PDFs or `IOException` if corrupt.
         */
        suspend fun open(file: File): PdfRenderEngine = withContext(Dispatchers.IO) {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: Exception) {
                pfd.close()
                throw e
            }
            val sizes = ArrayList<PdfPageSize>(renderer.pageCount)
            for (i in 0 until renderer.pageCount) {
                renderer.openPage(i).use { page ->
                    sizes.add(PdfPageSize(page.width, page.height))
                }
            }
            PdfRenderEngine(pfd, renderer, sizes)
        }
    }
}
