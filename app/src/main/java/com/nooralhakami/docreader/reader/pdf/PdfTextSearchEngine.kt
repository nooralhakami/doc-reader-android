package com.nooralhakami.docreader.reader.pdf

import android.content.Context
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

data class PdfOutlineEntry(
    val title: String,
    val level: Int,
    val pageIndex: Int,
)

data class PdfSearchHit(
    val pageIndex: Int,
    val snippet: String,
)

/**
 * Lazy text extraction, outline (TOC), and search engine powered by `PdfBox-Android` (Apache-2.0).
 *
 * Uses `MemoryUsageSetting.setupTempFileOnly()` so huge PDFs do not blow heap memory on
 * 2 GB RAM devices. Automatically degrades to render-only when the file exceeds safety
 * thresholds or encounters an `OutOfMemoryError`.
 */
class PdfTextSearchEngine(
    private val context: Context,
    private val pdfFile: File,
    private val pageCount: Int,
) : Closeable {

    private val mutex = Mutex()
    private var document: PDDocument? = null

    @Volatile
    var isRenderOnly: Boolean = false
        private set

    @Volatile
    private var initAttempted = false

    val exceedsSafeLimits: Boolean
        get() = pdfFile.length() > MAX_INDEX_FILE_BYTES || pageCount > MAX_INDEX_PAGES

    private suspend fun ensureLoaded(): PDDocument? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isRenderOnly) return@withContext null
            document?.let { return@withContext it }
            if (initAttempted) return@withContext null
            initAttempted = true

            if (exceedsSafeLimits) {
                isRenderOnly = true
                return@withContext null
            }

            try {
                PDFBoxResourceLoader.init(context.applicationContext)
                val loaded = PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly())
                document = loaded
                loaded
            } catch (_: OutOfMemoryError) {
                isRenderOnly = true
                null
            } catch (_: Exception) {
                isRenderOnly = true
                null
            }
        }
    }

    suspend fun extractOutline(): List<PdfOutlineEntry> = withContext(Dispatchers.IO) {
        val doc = ensureLoaded() ?: return@withContext emptyList()
        mutex.withLock {
            val entries = ArrayList<PdfOutlineEntry>()
            try {
                val root = doc.documentCatalog?.documentOutline ?: return@withContext emptyList()
                walkOutline(doc, root.firstChild, level = 1, out = entries, maxEntries = 500)
            } catch (_: Exception) {
                // Malformed outline shouldn't crash reading
            }
            entries
        }
    }

    private fun walkOutline(
        doc: PDDocument,
        first: PDOutlineItem?,
        level: Int,
        out: MutableList<PdfOutlineEntry>,
        maxEntries: Int,
    ) {
        var current = first
        while (current != null && out.size < maxEntries) {
            val title = current.title?.trim().orEmpty()
            val pageIdx = try {
                val targetPage = current.findDestinationPage(doc)
                if (targetPage != null) doc.pages.indexOf(targetPage).coerceAtLeast(0) else 0
            } catch (_: Exception) {
                0
            }
            if (title.isNotEmpty()) {
                out.add(PdfOutlineEntry(title = title, level = level.coerceAtMost(5), pageIndex = pageIdx))
            }
            if (level < 5) {
                walkOutline(doc, current.firstChild, level + 1, out, maxEntries)
            }
            current = current.nextSibling
        }
    }

    suspend fun extractPageText(pageIndex: Int): String = withContext(Dispatchers.IO) {
        val doc = ensureLoaded() ?: return@withContext ""
        if (pageIndex !in 0 until pageCount) return@withContext ""
        mutex.withLock {
            try {
                val stripper = PDFTextStripper().apply {
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                    sortByPosition = true
                }
                stripper.getText(doc).trim()
            } catch (_: Exception) {
                ""
            }
        }
    }

    /**
     * Performs streaming page-by-page search with Arabic diacritic/Alef/presentation-form
     * normalization and reversed-glyph fallback for older Arabic PDFs.
     */
    suspend fun search(
        query: String,
        maxHits: Int = 150,
        isCancelled: () -> Boolean = { false },
    ): List<PdfSearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val doc = ensureLoaded() ?: return@withContext emptyList()
        val hits = ArrayList<PdfSearchHit>()
        mutex.withLock {
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            for (pageIdx in 0 until minOf(pageCount, doc.numberOfPages)) {
                if (isCancelled() || hits.size >= maxHits) break
                try {
                    stripper.startPage = pageIdx + 1
                    stripper.endPage = pageIdx + 1
                    val text = stripper.getText(doc)
                    if (ArabicTextUtils.matchesSearch(
                            haystack = text,
                            needle = query,
                            normalizeArabic = true,
                            checkReversedArabic = true,
                        )
                    ) {
                        val snippet = extractSnippet(text, query)
                        hits.add(PdfSearchHit(pageIndex = pageIdx, snippet = snippet))
                    }
                } catch (_: OutOfMemoryError) {
                    isRenderOnly = true
                    break
                } catch (_: Exception) {
                    // Skip problematic single page without crashing
                }
            }
        }
        hits
    }

    private fun extractSnippet(pageText: String, query: String): String {
        val compact = pageText.replace(Regex("\\s+"), " ").trim()
        val normCompact = ArabicTextUtils.normalizeForSearch(compact)
        val normQuery = ArabicTextUtils.normalizeForSearch(query)
        val idx = normCompact.indexOf(normQuery).let {
            if (it >= 0) it else normCompact.indexOf(normQuery.reversed())
        }
        if (idx < 0) return compact.take(110)
        val start = (idx - 35).coerceAtLeast(0)
        val end = (idx + query.length + 55).coerceAtMost(compact.length)
        return (if (start > 0) "…" else "") + compact.substring(start, end) + (if (end < compact.length) "…" else "")
    }

    override fun close() {
        try {
            document?.close()
        } catch (_: Exception) {
        }
        document = null
    }

    companion object {
        private const val MAX_INDEX_FILE_BYTES = 50L * 1024L * 1024L // 50 MB
        private const val MAX_INDEX_PAGES = 800
    }
}
