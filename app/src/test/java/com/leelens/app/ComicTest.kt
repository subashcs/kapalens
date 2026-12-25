package com.pagetoon.app

import com.pagetoon.app.engine.ComicFilter
import com.pagetoon.app.engine.ComicStyle
import com.pagetoon.app.model.ComicDoc
import com.pagetoon.app.model.PageLayout
import com.pagetoon.app.model.Panel
import com.pagetoon.app.model.moved
import com.pagetoon.app.model.placeIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicTest {
    private val w = 240
    private val h = 160
    private fun grey(v: Int) = (255 shl 24) or (v shl 16) or (v shl 8) or v
    private fun lum(p: Int) = ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255)) / 3

    /** Mid-grey on the left, light grey on the right. */
    private val edge = IntArray(w * h) { if (it % w < w / 2) grey(110) else grey(220) }

    @Test fun everyStyleGivesOpaquePixelsAndChangesThePhoto() {
        for (s in ComicStyle.entries) {
            val out = ComicFilter.apply(edge, w, h, s, s.defaults)!!
            assertEquals(w * h, out.size)
            assertTrue(s.label, out.all { it ushr 24 == 255 })
            assertTrue(s.label, !out.contentEquals(edge))
        }
    }

    @Test fun inkDrawsALineAtAnEdge() {
        val s = ComicStyle.TOON
        val inked = ComicFilter.apply(edge, w, h, s, s.defaults.copy(ink = 1f), unit = 1f)!!
        val plain = ComicFilter.apply(edge, w, h, s, s.defaults.copy(ink = 0f), unit = 1f)!!
        val row = h / 2 * w
        val nearEdge = (w / 2 - 6)..(w / 2 + 6)
        assertTrue(nearEdge.minOf { lum(inked[row + it]) } < nearEdge.minOf { lum(plain[row + it]) } - 40)
        assertEquals(lum(plain[row + 20]), lum(inked[row + 20]))
    }

    @Test fun monochromeStylesHaveNoColour() {
        val red = IntArray(w * h) { if (it % w < w / 2) 0xFFCC2020.toInt() else 0xFF20CC40.toInt() }
        for (s in listOf(ComicStyle.MANGA, ComicStyle.NOIR)) {
            val out = ComicFilter.apply(red, w, h, s, s.defaults)!!
            assertTrue(out.all { (it shr 16 and 255) == (it and 255) })
        }
    }

    @Test fun handlesTinyAndFlatImages() {
        for (s in ComicStyle.entries) {
            assertNotNull(ComicFilter.apply(intArrayOf(grey(0)), 1, 1, s, s.defaults))
            assertNotNull(ComicFilter.apply(IntArray(300) { grey(255) }, 300, 1, s, s.defaults))
        }
    }

    @Test fun stopsWhenReplaced() {
        assertNull(ComicFilter.apply(edge, w, h, ComicStyle.POP, ComicStyle.POP.defaults) { false })
    }

    @Test fun photoAlwaysCoversItsPanel() {
        for (layout in PageLayout.entries) for (aspect in listOf(.3f, 1f, 3f)) {
            val doc = ComicDoc(layout, List(4) { Panel("a", aspect) })
            for ((box, panel) in doc.panelBoxes().zip(doc.panels)) {
                for (pan in listOf(-9000f, 0f, 9000f)) {
                    val at = panel.moved(box, pan, pan, 1.7f).placeIn(box)
                    assertTrue(at.left <= box.left + .1f && at.right >= box.right - .1f)
                    assertTrue(at.top <= box.top + .1f && at.bottom >= box.bottom - .1f)
                }
            }
        }
    }

    @Test fun panelsStayOnThePageWithoutOverlapping() {
        for (layout in PageLayout.entries) {
            val doc = ComicDoc(layout)
            val b = doc.panelBoxes()
            assertTrue(b.all { it.left > 0 && it.right < 1000f && it.top > 0 && it.bottom < doc.pageHeight })
            for (i in b.indices) for (j in i + 1 until b.size) {
                assertTrue(b[i].right <= b[j].left || b[j].right <= b[i].left || b[i].bottom <= b[j].top || b[j].bottom <= b[i].top)
            }
        }
    }
}
