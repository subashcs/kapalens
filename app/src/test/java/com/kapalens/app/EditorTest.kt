package com.kapalens.app

import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Adjust
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Blend
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Hsl
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.engine.Pt
import com.kapalens.app.engine.STRAIGHT
import com.kapalens.app.model.Crop
import com.kapalens.app.model.Framing
import com.kapalens.app.render.FramedRows
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorTest {
    private val w = 256
    private val h = 64
    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = p shr 16 and 255
    private fun g(p: Int) = p shr 8 and 255
    private fun b(p: Int) = p and 255
    private val ramp = IntArray(w * h) { val v = it % w; rgb(v, v, v) }
    private val colours = IntArray(w * h) { rgb(it % w, (it / w) * 4, 255 - it % w) }
    private fun run(src: IntArray, look: Look, over: IntArray? = null) = PhotoEngine.apply(src, w, h, look, over)!!
    private fun adj(a: Adj, v: Float) = Look(adjust = Adjust().with(a, v))

    @Test fun untouchedPhotoComesOutExactly() = assertArrayEquals(colours, run(colours, Look()))

    @Test fun everyFilterChangesThePhotoAndStrengthZeroDoesNot() {
        for (f in PhotoFilter.entries - PhotoFilter.NONE) {
            val out = run(colours, Look(filter = f))
            assertTrue(f.label, out.all { it ushr 24 == 255 })
            assertFalse(f.label, out.contentEquals(colours))
            assertArrayEquals(f.label, colours, run(colours, Look(filter = f, strength = 0f)))
        }
    }

    @Test fun blackAndWhiteFiltersHaveNoColour() {
        for (f in listOf(PhotoFilter.MONO, PhotoFilter.COAL)) {
            assertTrue(run(colours, Look(filter = f)).all { r(it) == g(it) && g(it) == b(it) })
        }
    }

    @Test fun everySliderDoesSomething() {
        for (a in Adj.entries) for (v in if (a.signed) listOf(-1f, 1f) else listOf(1f)) {
            assertFalse("${a.label} $v", run(colours, adj(a, v)).contentEquals(colours))
        }
    }

    @Test fun toneSlidersNeverSwapLightAndDark() {
        for (a in listOf(Adj.EXPOSURE, Adj.CONTRAST, Adj.HIGHLIGHTS, Adj.SHADOWS, Adj.FADE)) {
            for (v in if (a.signed) listOf(-1f, 1f) else listOf(1f)) {
                val row = run(ramp, adj(a, v)).take(w).map { g(it) }
                assertTrue("${a.label} $v", row.zipWithNext().all { (x, y) -> y >= x })
            }
        }
    }

    @Test fun hslOnlyTouchesItsOwnColour() {
        val px = IntArray(w * h) { when (it % 3) { 0 -> rgb(200, 20, 20); 1 -> rgb(20, 60, 200); else -> rgb(128, 128, 128) } }
        val hsl = List(Band.entries.size) { if (it == Band.RED.ordinal) Hsl(sat = -1f) else Hsl() }
        val out = run(px, Look(hsl = hsl))
        assertEquals(r(out[0]), g(out[0]))
        assertEquals(px[1], out[1])
        assertEquals(px[2], out[2])
    }

    @Test fun curvesPassThroughTheirPointsWithoutOvershoot() {
        val pts = listOf(Pt(0f, 0f), Pt(.2f, .6f), Pt(.8f, .65f), Pt(1f, 1f))
        val lut = PhotoEngine.curveLut(pts)
        assertEquals(.6f, lut[51], .01f)
        assertEquals(.65f, lut[204], .01f)
        assertTrue(lut.toList().zipWithNext().all { (a, b) -> b >= a - 1e-5f })
        assertEquals(.5f, PhotoEngine.curveLut(STRAIGHT)[128], .01f)
    }

    @Test fun doubleExposureBlends() {
        val black = IntArray(w * h) { rgb(0, 0, 0) }
        val white = IntArray(w * h) { rgb(255, 255, 255) }
        assertArrayEquals(colours, run(colours, Look(blend = Blend.SCREEN, blendAmount = 1f), black))
        assertArrayEquals(colours, run(colours, Look(blend = Blend.MULTIPLY, blendAmount = 1f), white))
        assertArrayEquals(colours, run(colours, Look(blendAmount = 0f), white))
    }

    @Test fun effectsWorkAndHandleTinyImages() {
        val full = Adjust(List(Adj.entries.size) { 1f })
        for (e in Effect.entries) {
            if (e != Effect.NONE) assertFalse(e.label, run(colours, Look(effect = e, effectAmount = 1f)).contentEquals(colours))
            assertNotNull(PhotoEngine.apply(intArrayOf(rgb(9, 9, 9)), 1, 1, Look(effect = e, adjust = full)))
            assertNotNull(PhotoEngine.apply(IntArray(300) { rgb(9, 90, 200) }, 300, 1, Look(effect = e, adjust = full)))
        }
    }

    @Test fun stopsWhenCancelled() = assertNull(PhotoEngine.apply(ramp, w, h, Look()) { false })

    @Test fun turningAndFlippingReturnToTheStart() {
        val start = Framing(crop = Crop(.125f, .25f, .5f, .875f))
        for (f in listOf(start, start.flippedAcross())) {
            assertEquals(f, f.turned().turned().turned().turned())
            assertEquals(f, f.flippedAcross().flippedAcross())
            assertEquals(f, f.flippedDown().flippedDown())
            assertEquals(f.turned().turned(), f.flippedAcross().flippedDown())
        }
    }

    @Test fun cropStaysInsideThePhotoAndKeepsItsShape() {
        for (shape in listOf(null, .5f, 1f, 2f)) for (left in listOf(true, false)) for (top in listOf(true, false)) {
            for (x in listOf(-1f, .3f, .6f, 2f)) for (y in listOf(-1f, .4f, 2f)) {
                val c = Crop(.25f, .25f, .75f, .75f).resized(left, top, x, y, shape).moved(x, y)
                assertTrue("$c", c.left >= -1e-4f && c.top >= -1e-4f && c.right <= 1.0001f && c.bottom <= 1.0001f)
                assertTrue("$c", c.width > .04f && c.height > .04f)
                if (shape != null) assertEquals(shape, c.width / c.height, .01f)
            }
        }
        assertEquals(1f, Crop.centred(2f).width, 1e-4f)
        assertEquals(.5f, Crop.centred(2f).height, 1e-4f)
    }

    @Test
    fun analyzerLiftsUnderexposedImage() {
        val dark = IntArray(64 * 64) { 0xFF202020.toInt() }
        val result = com.kapalens.app.engine.PhotoAnalyzer.analyze(dark)
        assertTrue("Expected positive exposure lift", result.autoAdjust[Adj.EXPOSURE] > 0.1f)
        assertTrue("Expected non-empty recommendations", result.recommendedFilters.isNotEmpty())
    }

    @Test
    fun analyzerRecoversOverexposedImage() {
        val bright = IntArray(64 * 64) { 0xFFF2F2F2.toInt() }
        val result = com.kapalens.app.engine.PhotoAnalyzer.analyze(bright)
        assertTrue("Expected negative exposure or highlight recovery",
            result.autoAdjust[Adj.EXPOSURE] < -0.1f || result.autoAdjust[Adj.HIGHLIGHTS] < -0.1f)
    }

    @Test
    fun analyzerNeutralizesCoolBlueCast() {
        val cool = IntArray(64 * 64) { 0xFF6070A0.toInt() }
        val result = com.kapalens.app.engine.PhotoAnalyzer.analyze(cool)
        assertTrue("Expected positive warmth correction for blue cast", result.autoAdjust[Adj.WARMTH] > 0.05f)
    }

    // ---- Full-size export in strips ----

    private fun inStrips(src: IntArray, w: Int, h: Int, look: Look, over: IntArray?, step: Int): IntArray {
        val margin = PhotoEngine.reach(w, h, look)
        val out = IntArray(w * h)
        for (from in 0 until h step step) {
            val to = minOf(from + step, h)
            val first = maxOf(from - margin, 0)
            val last = minOf(to + margin, h)
            fun held(px: IntArray) = px.copyOfRange(first * w, last * w)
            PhotoEngine.strip(held(src), w, h, first, from, to, look, over?.let(::held))!!.copyInto(out, from * w)
        }
        return out
    }

    @Test fun stripsMatchTheWholeImageExactly() {
        // Tall enough for sharpening and RGB shift to reach several rows.
        val w = 1300
        val h = 1700
        val random = java.util.Random(4)
        val src = IntArray(w * h) { random.nextInt() or (255 shl 24) }
        val over = IntArray(w * h) { random.nextInt() or (255 shl 24) }
        val all = Adjust(List(Adj.entries.size) { .7f })
        for (e in Effect.entries) {
            val look = Look(PhotoFilter.HONEY, adjust = all, effect = e, effectAmount = 1f)
            val whole = PhotoEngine.apply(src, w, h, look, over)!!
            for (step in listOf(97, 640)) assertArrayEquals("${e.label} $step", whole, inStrips(src, w, h, look, over, step))
        }
    }

    @Test fun framedRowsTurnFlipAndCropLikeTheEditor() {
        // Pixels are numbered:  0 1 2
        //                       3 4 5
        val read = { x: Int, y: Int, w: Int, h: Int -> IntArray(w * h) { (y + it / w) * 3 + x + it % w } }
        fun all(f: Framing) = FramedRows(3, 2, f, read).let { v -> (0 until v.height).flatMap { v.rows(it, 1).toList() } }
        assertEquals(listOf(0, 1, 2, 3, 4, 5), all(Framing()))
        assertEquals(listOf(3, 0, 4, 1, 5, 2), all(Framing(turns = 1)))
        assertEquals(listOf(5, 4, 3, 2, 1, 0), all(Framing(turns = 2)))
        assertEquals(listOf(2, 5, 1, 4, 0, 3), all(Framing(turns = 3)))
        assertEquals(listOf(2, 1, 0, 5, 4, 3), all(Framing(flip = true)))
        assertEquals(listOf(0, 3, 1, 4, 2, 5), all(Framing(turns = 1, flip = true)))
        assertEquals(listOf(4, 5), all(Framing(crop = Crop(1 / 3f, .5f, 1f, 1f))))
        for (turns in 0..3) for (flip in listOf(false, true)) {
            val v = FramedRows(3, 2, Framing(turns, flip), read)
            assertEquals(all(Framing(turns, flip)), v.rows(0, v.height).toList())
        }
    }
}
