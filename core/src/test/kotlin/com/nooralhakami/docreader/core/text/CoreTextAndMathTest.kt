package com.nooralhakami.docreader.core.text

import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset

class CoreTextAndMathTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun arabicTextUtilsDirectionDigitsAndNormalization() {
        assertEquals(TextDirectionHint.RTL, ArabicTextUtils.detectDirection("مرحباً بالعالم"))
        assertEquals(TextDirectionHint.LTR, ArabicTextUtils.detectDirection("Hello world"))
        assertEquals(TextDirectionHint.NEUTRAL, ArabicTextUtils.detectDirection("12345 ..."))

        assertEquals("١٢٣ / ٤٥٦", ArabicTextUtils.formatDigits("123 / 456", useArabicIndic = true))
        assertEquals("123 / 456", ArabicTextUtils.formatDigits("١٢٣ / ٤٥٦", useArabicIndic = false))

        assertTrue(ArabicTextUtils.matchesSearch("الْقِرَاءَةُ المُمتِعَة", "القراءه"))
        assertTrue(ArabicTextUtils.matchesSearch("إبراهيم وأحمد", "ابراهيم"))
        assertFalse(ArabicTextUtils.matchesSearch("كتاب قديم", "سيارة"))
    }

    @Test
    fun readingPositionMathClampsSafely() {
        assertEquals(0f, ReadingPositionMath.progressPercent(0, 0), 0.001f)
        assertEquals(100f, ReadingPositionMath.progressPercent(0, 1), 0.001f)
        assertEquals(50f, ReadingPositionMath.progressPercent(5, 11), 0.001f)
        assertEquals(10, ReadingPositionMath.clampIndex(99, 11))
        assertEquals(0, ReadingPositionMath.clampIndex(-5, 11))
        assertEquals(0, ReadingPositionMath.oneBasedToZeroBased(1, 20))
        assertEquals(19, ReadingPositionMath.oneBasedToZeroBased(999, 20))
        assertEquals(5, ReadingPositionMath.fractionToIndex(0.5f, 11))
    }

    @Test
    fun chunkedTextIndexHandlesWindows1256AndSearch() {
        val file = tempFolder.newFile("arabic_win1256.txt")
        val content = buildString {
            repeat(150) { i ->
                append("سطر رقم ").append(i + 1).append(" — هذه تجربة قراءة عربية بترميز قديم.\r\n")
            }
            append("الكلمة المفتاحية: مكتبة الإسكندرية\r\n")
        }
        file.writeBytes(content.toByteArray(Charset.forName("windows-1256")))

        ChunkedTextIndex.build(file).use { idx ->
            assertEquals("windows-1256", idx.activeCharsetName.lowercase())
            assertEquals(TextDirectionHint.RTL, idx.dominantDirection)
            assertEquals(151, idx.totalLines)
            val lines = idx.readLines(149, 2)
            assertTrue(lines[0].contains("150"))
            assertTrue(lines[1].contains("الإسكندرية"))

            val hits = idx.search("الاسكندريه", normalizeArabic = true)
            assertEquals(1, hits.size)
            assertEquals(150, hits[0].lineIndex)
        }
    }

    @Test
    fun chunkedTextIndexHandlesEmptyFile() {
        val file = tempFolder.newFile("empty.txt")
        ChunkedTextIndex.build(file).use { idx ->
            assertTrue(idx.isEmpty)
            assertEquals(0, idx.totalLines)
            assertTrue(idx.readLines(0, 10).isEmpty())
            assertTrue(idx.search("test").isEmpty())
        }
    }
}
