package com.nooralhakami.docreader.reader.pdf

import android.graphics.Bitmap
import android.util.LruCache

data class PageRenderKey(
    val pageIndex: Int,
    val widthPx: Int,
    val isThumbnail: Boolean = false,
)

/**
 * Bounded LRU bitmap cache sized strictly for 2 GB RAM devices.
 * Default cap: `min(32 MB, runtime.maxMemory() / 8)` so total resident PDF memory stays
 * well under the 256 MB ceiling even while scrolling 300-page documents.
 */
class PdfPageCache(
    maxBytes: Int = computeSafeBudgetBytes(),
) {
    private val cache = object : LruCache<PageRenderKey, Bitmap>(maxBytes.coerceAtLeast(2 * 1024 * 1024)) {
        override fun sizeOf(key: PageRenderKey, value: Bitmap): Int = value.allocationByteCount

        override fun entryRemoved(
            evicted: Boolean,
            key: PageRenderKey,
            oldValue: Bitmap,
            newValue: Bitmap?,
        ) {
            // Note: Compose ImageBitmap may briefly hold a reference during the current frame,
            // so we avoid forcefully calling recycle() if a bitmap might still be drawn;
            // instead, bounded LRU eviction frees native/pixel allocations predictably on GC.
        }
    }

    val maxSizeBytes: Int get() = cache.maxSize()
    val sizeBytes: Int get() = cache.size()

    fun get(key: PageRenderKey): Bitmap? = cache.get(key)

    fun put(key: PageRenderKey, bitmap: Bitmap) {
        if (!bitmap.isRecycled && bitmap.allocationByteCount <= cache.maxSize() / 2) {
            cache.put(key, bitmap)
        }
    }

    fun evictAll() {
        cache.evictAll()
    }

    companion object {
        private const val HARD_CAP_BYTES = 32 * 1024 * 1024

        fun computeSafeBudgetBytes(
            maxHeapBytes: Long = Runtime.getRuntime().maxMemory(),
        ): Int {
            val eighthHeap = (maxHeapBytes / 8L).coerceAtLeast(4L * 1024L * 1024L)
            return minOf(eighthHeap, HARD_CAP_BYTES.toLong()).toInt()
        }
    }
}
