package com.nooralhakami.docreader

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nooralhakami.docreader.core.encoding.EncodingDetector
import com.nooralhakami.docreader.core.markdown.MarkdownBlockParser
import com.nooralhakami.docreader.core.text.ChunkedTextIndex
import com.nooralhakami.docreader.core.update.UpdateDecision
import com.nooralhakami.docreader.core.update.UpdateManifestParser
import com.nooralhakami.docreader.core.update.UpdatePolicyEvaluator
import com.nooralhakami.docreader.data.BookmarkEntity
import com.nooralhakami.docreader.data.CollectionEntity
import com.nooralhakami.docreader.data.DocumentCollectionCrossRef
import com.nooralhakami.docreader.data.DocumentEntity
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.data.ReaderDatabase
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.reader.pdf.PdfPageCache
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Multi-API Robolectric verification covering:
 * - Privacy hard rules (zero INTERNET, zero REQUEST_INSTALL_PACKAGES, zero broad storage permissions)
 * - Opt-in update defaults (OFF by default) & update.json schema evaluation
 * - Room persistence for documents, bookmarks, collections, and position restore
 * - Bounded PdfPageCache memory cap
 * - All 7 Phase 5 test fixtures (zero crashes, timing & < 256 MB memory ceiling)
 * - API 26, API 30, API 33, API 35 compatibility + Arabic locale & 200% font scale
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 30, 33, 35], qualifiers = "ar-rSA-ldrtl-hdpi")
class DocReaderRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: ReaderDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun manifestContainsNoInternetOrStoragePermissions() {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("INTERNET must NOT be present", "android.permission.INTERNET" in perms)
        assertFalse("ACCESS_NETWORK_STATE must NOT be present", "android.permission.ACCESS_NETWORK_STATE" in perms)
        assertFalse("REQUEST_INSTALL_PACKAGES must NOT be present", "android.permission.REQUEST_INSTALL_PACKAGES" in perms)
        assertFalse("READ_EXTERNAL_STORAGE must NOT be present", "android.permission.READ_EXTERNAL_STORAGE" in perms)
        assertFalse("WRITE_EXTERNAL_STORAGE must NOT be present", "android.permission.WRITE_EXTERNAL_STORAGE" in perms)
        assertFalse("MANAGE_EXTERNAL_STORAGE must NOT be present", "android.permission.MANAGE_EXTERNAL_STORAGE" in perms)
    }

    @Test
    fun updateDefaultsAreDisabledAndRepoUpdateJsonParses() {
        val defaults = ReaderPreferences()
        assertFalse("updateCheckOptIn must default to false", defaults.updateCheckOptIn)
        assertFalse("useDynamicColor must default to false for consistent reading themes", defaults.useDynamicColor)
        assertTrue("useExpressiveMotion should default to true (lightweight)", defaults.useExpressiveMotion)

        val updateFile = File("../update.json")
        if (updateFile.exists()) {
            val manifest = UpdateManifestParser.parse(updateFile.readText(Charsets.UTF_8)).getOrThrow()
            assertTrue("latestVersion must be non-blank", manifest.latestVersion.isNotBlank())
            assertTrue("downloadUrl must use https", manifest.downloadUrl.startsWith("https://"))
            val disabledDecision = UpdatePolicyEvaluator.evaluate(
                currentVersion = "1.0.0",
                currentVersionCode = 1,
                manifest = manifest,
                optInEnabled = false,
            )
            assertTrue(
                "Policy must stay disabled when opt-in is false",
                disabledDecision is UpdateDecision.DisabledByPrivacyDefault,
            )
        }
    }

    @Test
    fun roomPersistsDocumentsBookmarksCollectionsAndRestorePosition() = runBlocking {
        val dao = db.readerDao()
        val uri = "content://com.android.providers.downloads.documents/document/42"
        dao.insertDocumentIgnore(
            DocumentEntity(
                uri = uri,
                displayName = "كتاب-تجريبي.pdf",
                format = DocumentFormat.PDF.name,
                sizeBytes = 1024L * 512L,
                lastOpenedAt = 100L,
            )
        )
        dao.updateReadingProgress(uri, timestamp = 500L, position = 73, totalUnits = 200, progressPercent = 37)
        val restored = dao.getDocument(uri)
        assertNotNull(restored)
        assertEquals(73, restored!!.lastPosition)
        assertEquals(37, restored.progressPercent)

        val bmId = dao.insertBookmark(BookmarkEntity(documentUri = uri, position = 73, label = "صفحة 74"))
        val bookmarks = dao.observeBookmarks(uri).first()
        assertEquals(1, bookmarks.size)
        assertEquals(bmId, bookmarks[0].id)

        val colId = dao.insertCollection(CollectionEntity(name = "مراجع"))
        dao.addDocumentToCollection(DocumentCollectionCrossRef(uri, colId))
        val colDocs = dao.observeDocumentsInCollection(colId).first()
        assertEquals(1, colDocs.size)
        assertEquals(uri, colDocs[0].uri)

        dao.setFavorite(uri, true)
        assertEquals(1, dao.observeFavorites().first().size)
    }

    @Test
    fun pdfPageCacheStaysBoundedUnder32MB() {
        val budget = PdfPageCache.computeSafeBudgetBytes(maxHeapBytes = 512L * 1024L * 1024L)
        assertTrue("Budget should be <= 32 MB, got $budget", budget <= 32 * 1024 * 1024)
        val smallHeapBudget = PdfPageCache.computeSafeBudgetBytes(maxHeapBytes = 128L * 1024L * 1024L)
        assertEquals(16 * 1024 * 1024, smallHeapBudget)
    }

    @Test
    @Config(sdk = [33], qualifiers = "ar-rSA-ldrtl-hdpi")
    fun arabicLocaleAnd200PercentFontScaleStringsResolve() {
        val scaledConfig = Configuration(context.resources.configuration).apply {
            fontScale = 2.0f
        }
        val scaledCtx = context.createConfigurationContext(scaledConfig)
        val appName = scaledCtx.getString(R.string.app_name)
        assertTrue(appName.isNotBlank())
        assertEquals("200", (scaledCtx.resources.configuration.fontScale * 100).toInt().toString())
        assertTrue(scaledCtx.getString(R.string.pdf_render_only_banner).isNotBlank())
        assertTrue(scaledCtx.getString(R.string.encoding_broken_banner).isNotBlank())
    }

    @Test
    @Config(sdk = [33])
    fun allSevenFixturesParseAndStayUnder256MbMemoryCeiling() {
        PDFBoxResourceLoader.init(context)
        val fixturesDir = File("../test-fixtures")
        assertTrue("Expected test-fixtures directory at ${fixturesDir.absolutePath}", fixturesDir.exists())

        val runtime = Runtime.getRuntime()
        val limitBytes = 256L * 1024L * 1024L

        fun gcUsedMb(): Long {
            runtime.gc()
            Thread.sleep(30)
            runtime.gc()
            return (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)
        }

        val baselineMb = gcUsedMb()
        println("BENCHMARK baseline (Robolectric 4-SDK JVM): heap=${baselineMb} MB")
        val maxDeltaBytes = 96L * 1024L * 1024L

        // 1. Outlined bilingual PDF
        val outlinedPdf = File(fixturesDir, "outlined-bilingual.pdf")
        assertTrue(outlinedPdf.exists())
        val tOutStart = System.currentTimeMillis()
        PDDocument.load(outlinedPdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            assertEquals(12, doc.numberOfPages)
            val outline = doc.documentCatalog?.documentOutline
            assertNotNull("Outline root must exist", outline)
            var topCount = 0
            var cur = outline!!.firstChild
            while (cur != null) {
                topCount++
                cur = cur.nextSibling
            }
            assertEquals(3, topCount) // 3 top-level chapters with nested children
            val stripper = PDFTextStripper().apply { startPage = 1; endPage = 1 }
            assertTrue(stripper.getText(doc).contains("DocReaderOutlineHit1"))
        }
        val outAfter = gcUsedMb()
        println("BENCHMARK outlined-bilingual.pdf: ${System.currentTimeMillis() - tOutStart} ms, total=${outAfter} MB, delta=${outAfter - baselineMb} MB")

        // 2. 200-page Arabic-indexed PDF
        val pdf200 = File(fixturesDir, "arabic-200-pages.pdf")
        assertTrue(pdf200.exists())
        val tPdfStart = System.currentTimeMillis()
        PDDocument.load(pdf200, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            assertEquals(200, doc.numberOfPages)
            val stripper = PDFTextStripper().apply { startPage = 150; endPage = 150 }
            assertTrue(stripper.getText(doc).contains("safha-150"))
            val outline = doc.documentCatalog?.documentOutline
            var chapters = 0
            var cur = outline?.firstChild
            while (cur != null) {
                chapters++
                cur = cur.nextSibling
            }
            assertEquals(10, chapters)
        }
        val pdfAfter = gcUsedMb()
        println("BENCHMARK arabic-200-pages.pdf: ${System.currentTimeMillis() - tPdfStart} ms, total=${pdfAfter} MB, delta=${pdfAfter - baselineMb} MB")
        assertTrue("200-page PDF retained delta exceeded 96 MB", (pdfAfter - baselineMb) * 1024L * 1024L < maxDeltaBytes)

        // 3. 5 MB GFM Markdown
        val mdFile = File(fixturesDir, "large-5mb-gfm.md")
        assertTrue(mdFile.exists())
        val tMdStart = System.currentTimeMillis()
        val mdText = mdFile.readText(Charsets.UTF_8)
        val parsed = MarkdownBlockParser.parse(mdText)
        assertTrue("Expected many blocks in 5 MB MD", parsed.blocks.size > 1000)
        val mdElapsed = System.currentTimeMillis() - tMdStart
        val mdBlockCount = parsed.blocks.size
        val mdAfter = gcUsedMb()
        println("BENCHMARK large-5mb-gfm.md: ${mdElapsed} ms, blocks=${mdBlockCount}, total=${mdAfter} MB, delta=${mdAfter - baselineMb} MB")
        assertTrue("5 MB MD retained delta exceeded 96 MB", (mdAfter - baselineMb) * 1024L * 1024L < maxDeltaBytes)

        // 4. 20 MB plain text
        val txtFile = File(fixturesDir, "large-20mb-text.txt")
        assertTrue(txtFile.exists())
        val tTxtStart = System.currentTimeMillis()
        ChunkedTextIndex.build(txtFile).use { idx ->
            assertTrue("Expected > 100k lines in 20 MB TXT", idx.totalLines > 100_000)
            val mid = idx.readLines(idx.totalLines / 2, 5)
            assertEquals(5, mid.size)
            val txtElapsed = System.currentTimeMillis() - tTxtStart
            val txtLines = idx.totalLines
            val txtAfter = gcUsedMb()
            println("BENCHMARK large-20mb-text.txt: ${txtElapsed} ms, lines=${txtLines}, total=${txtAfter} MB, delta=${txtAfter - baselineMb} MB")
            assertTrue("20 MB TXT retained delta exceeded 96 MB", (txtAfter - baselineMb) * 1024L * 1024L < maxDeltaBytes)
            assertTrue("Total heap exceeded 256 MB", txtAfter * 1024L * 1024L < limitBytes)
        }

        // 5. Windows-1256 Arabic file
        val winFile = File(fixturesDir, "arabic-windows-1256.txt")
        assertTrue(winFile.exists())
        ChunkedTextIndex.build(winFile).use { idx ->
            assertEquals("windows-1256", idx.activeCharsetName.lowercase())
            val firstLine = idx.readLine(0)
            assertTrue("Expected Arabic header, got: $firstLine", firstLine.contains("بسم الله"))
            println("BENCHMARK arabic-windows-1256.txt: charset=${idx.activeCharsetName}, lines=${idx.totalLines}")
        }

        // 6. Broken encoding file
        val brokenFile = File(fixturesDir, "broken-encoding.txt")
        assertTrue(brokenFile.exists())
        val brokenBytes = brokenFile.readBytes()
        val det = EncodingDetector.detect(brokenBytes)
        val (decodedBroken, _) = EncodingDetector.decodeBytes(brokenBytes, det.charsetName)
        assertTrue(decodedBroken.contains("Valid header line"))
        assertTrue(decodedBroken.contains("End line"))
        println("BENCHMARK broken-encoding.txt: detected=${det.displayName}, decodedLen=${decodedBroken.length}")

        // 7. Empty file (0 bytes)
        val emptyFile = File(fixturesDir, "empty.txt")
        assertTrue(emptyFile.exists())
        ChunkedTextIndex.build(emptyFile).use { idx ->
            assertTrue(idx.isEmpty)
            assertEquals(0, idx.totalLines)
            println("BENCHMARK empty.txt: isEmpty=${idx.isEmpty}, totalLines=${idx.totalLines}")
        }
    }
}
