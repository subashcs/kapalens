package com.kapalens.app

import com.kapalens.app.engine.SignEngine
import com.kapalens.app.model.NormalizedRect
import com.kapalens.app.model.SIGN_MAX_PLACEMENTS
import com.kapalens.app.model.SignPlacement
import com.kapalens.app.model.SignSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignEngineTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun captionFormatsNameDateAndBoth() {
        assertNull(SignEngine.caption(null, false, "2027-01-02"))
        assertEquals("Ada", SignEngine.caption("Ada", false, "2027-01-02"))
        assertEquals("2027-01-02", SignEngine.caption(null, true, "2027-01-02"))
        assertEquals("Ada · 2027-01-02", SignEngine.caption("Ada", true, "2027-01-02"))
        assertEquals("Ada", SignEngine.caption("  Ada  ", false, "2027-01-02"))
    }

    @Test
    fun normalizedRectClampsToUnitSquare() {
        val r = NormalizedRect(-0.2f, 0.1f, 1.5f, 0.9f).clamped()
        assertEquals(0f, r.x, 0f)
        assertEquals(0.1f, r.y, 0f)
        assertEquals(1f, r.w, 0f)
        assertEquals(0.9f, r.h, 0.001f)
    }

    @Test
    fun pixelRectMapsNormalizedToInclusiveBounds() {
        val rect = NormalizedRect(0.25f, 0.5f, 0.5f, 0.25f)
        val box = SignEngine.pixelRect(rect, 200, 400)
        assertEquals(50, box[0])
        assertEquals(200, box[1])
        assertEquals(150, box[2])
        assertEquals(300, box[3])
    }

    @Test
    fun compositeArgbBlendsOpaqueStampInsideBoundsOnly() {
        val pageW = 10
        val pageH = 10
        val page = IntArray(pageW * pageH) { argb(255, 255, 255, 255) }
        val stampW = 2
        val stampH = 2
        val stamp = IntArray(stampW * stampH) { argb(255, 0, 0, 0) }
        val rect = NormalizedRect(0.4f, 0.4f, 0.2f, 0.2f)
        val out = SignEngine.compositeArgb(page, pageW, pageH, stamp, stampW, stampH, rect)
        val box = SignEngine.pixelRect(rect, pageW, pageH)
        for (y in 0 until pageH) {
            for (x in 0 until pageW) {
                val p = out[y * pageW + x]
                val inside = x >= box[0] && x < box[2] && y >= box[1] && y < box[3]
                if (inside) {
                    assertEquals(0, (p ushr 16) and 255)
                } else {
                    assertEquals(255, (p ushr 16) and 255)
                }
            }
        }
    }

    @Test
    fun sessionRejectsPastPlacementLimit() {
        var session = SignSession(pageCount = 2)
        repeat(SIGN_MAX_PLACEMENTS) { i ->
            val next = session.addPlacement(
                SignPlacement(
                    id = "p$i",
                    pageIndex = 0,
                    rect = NormalizedRect(0.1f, 0.1f, 0.2f, 0.1f),
                    assetPng = byteArrayOf(1, 2, 3),
                    printedName = null,
                    includeDate = false,
                ),
            )
            assertNotNull(next)
            session = next!!
        }
        assertFalse(session.canAddPlacement())
        assertNull(
            session.addPlacement(
                SignPlacement(
                    id = "overflow",
                    pageIndex = 0,
                    rect = NormalizedRect(0.1f, 0.1f, 0.2f, 0.1f),
                    assetPng = byteArrayOf(9),
                    printedName = null,
                    includeDate = false,
                ),
            ),
        )
        assertTrue(session.removePlacement("p0").canAddPlacement())
    }
}
