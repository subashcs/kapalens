package com.kapalens.app

import com.kapalens.app.engine.PdfPage
import com.kapalens.app.engine.PdfWriter
import com.kapalens.app.engine.ScanEngine
import com.kapalens.app.engine.ScanMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanEngineTest {

    private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun rotateArgbSwapsDimensionsAndPixels() {
        val px = intArrayOf(
            rgb(255, 0, 0), rgb(0, 255, 0),
            rgb(0, 0, 255), rgb(255, 255, 0),
            rgb(0, 255, 255), rgb(255, 0, 255),
        )
        val rotated = ScanEngine.rotateArgb(px, 2, 3, 1)
        assertEquals(3, rotated.width)
        assertEquals(2, rotated.height)
        assertEquals(rgb(0, 255, 255), rotated.pixels[0])
        assertEquals(rgb(255, 0, 0), rotated.pixels[2])
    }

    @Test
    fun applyScanModeHandlesAllFourModes() {
        val w = 48
        val h = 48
        val px = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val ink = y in 20..24 && x in 10..38
                px[y * w + x] = if (ink) rgb(35, 30, 30) else rgb(185, 178, 165)
            }
        }

        assertArrayEquals(px, ScanEngine.applyScanMode(px, w, h, ScanMode.ORIGINAL))

        val color = ScanEngine.applyScanMode(px, w, h, ScanMode.COLOR)
        assertTrue(((color[4 * w + 4] ushr 16) and 255) > 220)

        val gray = ScanEngine.applyScanMode(px, w, h, ScanMode.GRAYSCALE)
        for (p in gray) {
            assertEquals((p ushr 16) and 255, (p ushr 8) and 255)
            assertEquals((p ushr 8) and 255, p and 255)
        }

        val bw = ScanEngine.applyScanMode(px, w, h, ScanMode.BW)
        assertTrue((bw[4 * w + 4] and 255) > 230)
        assertTrue((bw[22 * w + 24] and 255) < 30)
    }

    @Test
    fun pdfWriterBuildsValidMultiPagePdf() {
        val j1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val j2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val pdf = PdfWriter.build(
            listOf(
                PdfPage(j1, 1200, 1600),
                PdfPage(j2, 1000, 1400),
            ),
        )
        val text = pdf.toString(Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.contains("/Count 2"))
        assertTrue(text.contains("/Filter /DCTDecode"))
        assertTrue(text.contains("xref\n0 9\n"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
    }
}
