package com.nooralhakami.docreader.core.encoding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class EncodingDetectorTest {

    @Test
    fun detectsEmptyFile() {
        val result = EncodingDetector.detect(ByteArray(0))
        assertTrue(result.isEmpty)
        assertEquals("UTF-8", result.charsetName)
    }

    @Test
    fun detectsUtf8WithBom() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val text = "مرحباً بالعالم! Hello World.".toByteArray(Charsets.UTF_8)
        val result = EncodingDetector.detect(bom + text)
        assertEquals("UTF-8", result.charsetName)
        assertTrue(result.hasBom)
        val (decoded, hadErr) = EncodingDetector.decodeBytes(bom + text, result.charsetName)
        assertFalse(hadErr)
        assertEquals("مرحباً بالعالم! Hello World.", decoded)
    }

    @Test
    fun detectsUtf8WithoutBomArabic() {
        val text = "بسم الله الرحمن الرحيم — قارئ الوثائق السريع".toByteArray(Charsets.UTF_8)
        val result = EncodingDetector.detect(text)
        assertEquals("UTF-8", result.charsetName)
        assertFalse(result.hasBom)
    }

    @Test
    fun detectsUtf16LeAndBeWithBom() {
        val sample = "مرحباً Hello"
        val leBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val leBytes = leBom + sample.toByteArray(Charsets.UTF_16LE)
        val leDet = EncodingDetector.detect(leBytes)
        assertEquals("UTF-16LE", leDet.charsetName)
        assertTrue(leDet.hasBom)
        assertEquals(sample, EncodingDetector.decodeBytes(leBytes, leDet.charsetName).first)

        val beBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        val beBytes = beBom + sample.toByteArray(Charsets.UTF_16BE)
        val beDet = EncodingDetector.detect(beBytes)
        assertEquals("UTF-16BE", beDet.charsetName)
        assertTrue(beDet.hasBom)
        assertEquals(sample, EncodingDetector.decodeBytes(beBytes, beDet.charsetName).first)
    }

    @Test
    fun detectsArabicWindows1256() {
        val arabic = "هذا ملف نصي عربي قديم مكتوب بترميز ويندوز ١٢٥٦ للتجربة في القارئ دون إنترنت. اللغة العربية جميلة وواضحة."
        val win1256 = Charset.forName("windows-1256")
        val bytes = arabic.toByteArray(win1256)
        val result = EncodingDetector.detect(bytes)
        assertEquals("windows-1256", result.charsetName.lowercase())
        assertTrue(result.confidence >= 0.45f)
        val (decoded, hadErr) = EncodingDetector.decodeBytes(bytes, result.charsetName)
        assertFalse(hadErr)
        assertTrue(decoded.contains("اللغة العربية"))
    }

    @Test
    fun handlesBrokenEncodingWithoutCrashing() {
        val broken = byteArrayOf(
            0xC0.toByte(), 0xAF.toByte(), 0xFF.toByte(), 0xFE.toByte(), 0x00, 0x01, 0x02,
            0x81.toByte(), 0x8D.toByte(), 0x90.toByte(), 0xF8.toByte(), 0xFF.toByte(),
            'H'.code.toByte(), 'i'.code.toByte(),
        )
        val result = EncodingDetector.detect(broken)
        val (decoded, _) = EncodingDetector.decodeBytes(broken, result.charsetName)
        assertTrue(decoded.isNotEmpty())
        assertTrue(result.hadReplacementErrors || decoded.contains('\uFFFD'))
    }
}
