package com.kapalens.app

import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Adjust
import com.kapalens.app.export.exportBatch
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Blend
import com.kapalens.app.engine.Clip
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Histogram
import com.kapalens.app.engine.Hsl
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.Mask
import com.kapalens.app.engine.MaskKind
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.engine.PhotoAnalyzer
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.engine.Pt
import com.kapalens.app.engine.SuperheroCartoon
import com.kapalens.app.engine.STRAIGHT
import com.kapalens.app.model.BATCH_LIMIT
import com.kapalens.app.model.Batch
import com.kapalens.app.model.BatchHistory
import com.kapalens.app.model.Crop
import com.kapalens.app.model.Draft
import com.kapalens.app.model.EditDoc
import com.kapalens.app.model.Framing
import com.kapalens.app.model.LookField
import com.kapalens.app.model.decodeDraft
import com.kapalens.app.model.encodeDraft
import com.kapalens.app.model.withColourAndEffectFrom
import com.kapalens.app.model.withLookField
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
        for (f in listOf(PhotoFilter.MONO, PhotoFilter.COAL, PhotoFilter.NEWS)) {
            assertTrue(run(colours, Look(filter = f)).all { r(it) == g(it) && g(it) == b(it) })
        }
    }

    @Test fun filterLabelsAreUnique() {
        val labels = PhotoFilter.entries.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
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

    @Test fun stopsWhenCancelled() = assertNull(PhotoEngine.apply(ramp, w, h, Look(), active = { false }))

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
        assertTrue("Expected a modest exposure lift that does not flatten a dark photo", result.autoAdjust[Adj.EXPOSURE] in 0.03f..0.12f)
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

    private fun inStrips(src: IntArray, w: Int, h: Int, look: Look, over: IntArray?, step: Int, masks: List<Mask> = emptyList()): IntArray {
        val margin = PhotoEngine.reach(w, h, look)
        val out = IntArray(w * h)
        for (from in 0 until h step step) {
            val to = minOf(from + step, h)
            val first = maxOf(from - margin, 0)
            val last = minOf(to + margin, h)
            fun held(px: IntArray) = px.copyOfRange(first * w, last * w)
            PhotoEngine.strip(held(src), w, h, first, from, to, look, over?.let(::held), masks)!!.copyInto(out, from * w)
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

    @Test fun lookFieldReplacesOnlyThatField() {
        val target = EditDoc(
            photo = "a.photo",
            framing = Framing(turns = 1),
            look = Look(filter = PhotoFilter.NONE, strength = 1f, adjust = Adjust().with(Adj.EXPOSURE, .1f)),
            overlay = "over.photo",
            texts = listOf(com.kapalens.app.model.TextItem(1, "Hi")),
        )
        val from = Look(
            filter = PhotoFilter.HONEY, strength = .4f,
            adjust = Adjust().with(Adj.EXPOSURE, .8f).with(Adj.CONTRAST, .3f),
            effect = Effect.VHS, effectAmount = .9f,
        )
        val filtered = target.withLookField(from, LookField.FILTER)
        assertEquals(PhotoFilter.HONEY, filtered.look.filter)
        assertEquals(.1f, filtered.look.adjust[Adj.EXPOSURE], 0f)
        assertEquals(1, filtered.framing.turns)
        assertEquals("over.photo", filtered.overlay)
        val exposed = target.withLookField(from, LookField.ADJUST, adjust = Adj.EXPOSURE)
        assertEquals(.8f, exposed.look.adjust[Adj.EXPOSURE], 0f)
        assertEquals(0f, exposed.look.adjust[Adj.CONTRAST], 0f)
    }

    @Test fun colourAndEffectCopyLeavesCropTextOverlayAndBlend() {
        val source = EditDoc(photo = "s.photo", look = Look(filter = PhotoFilter.COAL, effect = Effect.VHS, blend = Blend.MULTIPLY, blendAmount = 1f))
        val target = EditDoc(
            photo = "t.photo", framing = Framing(turns = 2), overlay = "o.photo",
            look = Look(blend = Blend.SCREEN), texts = listOf(com.kapalens.app.model.TextItem(2, "Keep")),
        )
        val out = target.withColourAndEffectFrom(source)
        assertEquals(PhotoFilter.COAL, out.look.filter)
        assertEquals(Effect.VHS, out.look.effect)
        assertEquals(Blend.SCREEN, out.look.blend)
        assertEquals(2, out.framing.turns)
        assertEquals("o.photo", out.overlay)
        assertEquals("Keep", out.texts.single().text)
    }

    @Test fun appendingPhotosKeepsTheExistingEdits() {
        val start = Batch(listOf(EditDoc(photo = "a.photo", look = Look(filter = PhotoFilter.HONEY))))
        val next = start.append(listOf(EditDoc(photo = "b.photo"), EditDoc(photo = "c.photo")))
        assertEquals(listOf("a.photo", "b.photo", "c.photo"), next.photos.map { it.photo })
        assertEquals(PhotoFilter.HONEY, next.photos[0].look.filter)
        assertEquals(PhotoFilter.NONE, next.photos[1].look.filter)
    }

    @Test fun withoutRemovesOnlyTheNamedPhotos() {
        val batch = Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"), EditDoc(photo = "c.photo")))
        val kept = batch.without(setOf("b.photo"))
        assertEquals(listOf("a.photo", "c.photo"), kept.photos.map { it.photo })
        assertTrue(batch.without(setOf("a.photo", "b.photo", "c.photo")).photos.isEmpty())
    }

    @Test fun appendStopsAtTheBatchLimit() {
        val start = Batch((1 until BATCH_LIMIT).map { EditDoc(photo = "$it.photo") })
        val next = start.append(listOf(EditDoc(photo = "keep.photo"), EditDoc(photo = "drop.photo")))
        assertEquals(BATCH_LIMIT, next.photos.size)
        assertEquals("keep.photo", next.photos.last().photo)
        assertEquals(1, start.remaining)
    }

    @Test fun batchLookChangeTouchesOnlyTheSelection() {
        val a = EditDoc(photo = "a.photo")
        val b = EditDoc(photo = "b.photo", look = Look(adjust = Adjust().with(Adj.WARMTH, .2f)))
        val batch = Batch(listOf(a, b)).applyLookField(setOf("a.photo"), Look(filter = PhotoFilter.HONEY), LookField.FILTER)
        assertEquals(PhotoFilter.HONEY, batch.photos[0].look.filter)
        assertEquals(PhotoFilter.NONE, batch.photos[1].look.filter)
        assertEquals(.2f, batch.photos[1].look.adjust[Adj.WARMTH], 0f)
    }

    @Test fun undoRestoresEveryPhotoInTheBatch() {
        val start = Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo")))
        val history = BatchHistory()
        history.checkpoint(start)
        val edited = start.applyLookField(setOf("a.photo", "b.photo"), Look(filter = PhotoFilter.HONEY), LookField.FILTER)
        val undone = history.undo(edited)!!
        assertEquals(PhotoFilter.NONE, undone.photos[0].look.filter)
        assertEquals(PhotoFilter.NONE, undone.photos[1].look.filter)
        val redone = history.redo(undone)!!
        assertEquals(PhotoFilter.HONEY, redone.photos[0].look.filter)
    }

    @Test fun draftVersion2RoundTripsAndVersion1LoadsAsOnePhoto() {
        val batch = Batch(listOf(
            EditDoc(photo = "a.photo", aspect = 1.5f, look = Look(filter = PhotoFilter.HONEY)),
            EditDoc(photo = "b.photo", aspect = .8f),
        ))
        val encoded = encodeDraft(Draft(batch, "b.photo", listOf("a.photo", "b.photo")))
        val loaded = decodeDraft(encoded) { true }!!
        assertEquals("b.photo", loaded.open)
        assertEquals(listOf("a.photo", "b.photo"), loaded.selected)
        assertEquals(PhotoFilter.HONEY, loaded.batch.photos[0].look.filter)
        val v1 = """{"photo":"old.photo","aspect":1.2,"overlay":"","turns":0,"flip":false,"crop":[0,0,1,1],"filter":"NONE","strength":1,"adjust":{},"hsl":[[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]],"curves":[[[0,0],[1,1]],[[0,0],[1,1]],[[0,0],[1,1]],[[0,0],[1,1]]],"effect":"NONE","effectAmount":0.6,"blend":"SCREEN","blendAmount":0.6,"texts":[]}"""
        val migrated = decodeDraft(v1) { it == "old.photo" }!!
        assertEquals(1, migrated.batch.photos.size)
        assertEquals("old.photo", migrated.open)
    }

    @Test fun draftDropsOnlyTheMissingPhoto() {
        val text = encodeDraft(Draft(Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"))), "a.photo", listOf("a.photo", "b.photo")))
        val loaded = decodeDraft(text) { it == "b.photo" }!!
        assertEquals(listOf("b.photo"), loaded.batch.photos.map { it.photo })
        assertEquals("b.photo", loaded.open)
    }

    @Test fun neighbourPhotoFollowsBatchOrderAndStopsAtTheEnds() {
        val batch = Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"), EditDoc(photo = "c.photo")))
        assertEquals("b.photo", batch.photoAfter("a.photo", 1))
        assertEquals("a.photo", batch.photoAfter("b.photo", -1))
        assertEquals("c.photo", batch.photoAfter("b.photo", 1))
        assertNull(batch.photoAfter("a.photo", -1))
        assertNull(batch.photoAfter("c.photo", 1))
        assertNull(batch.photoAfter("missing.photo", 1))
        assertNull(Batch(listOf(EditDoc(photo = "a.photo"))).photoAfter("a.photo", 1))
    }

    @Test fun isolationKeepsALookChangeOnTheOpenPhoto() {
        val batch = Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo")))
        val selected = setOf("a.photo", "b.photo")
        val isolated = batch.replace(batch.photos[0].withLookField(Look(filter = PhotoFilter.HONEY), LookField.FILTER))
        assertEquals(PhotoFilter.HONEY, isolated.photos[0].look.filter)
        assertEquals(PhotoFilter.NONE, isolated.photos[1].look.filter)
        val applied = isolated.applyColourAndEffect(selected, isolated.photos[0])
        assertEquals(PhotoFilter.HONEY, applied.photos[1].look.filter)
    }

    @Test fun exporterSkipsAFailedPhotoAndKeepsGoing() {
        val docs = listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"), EditDoc(photo = "c.photo"))
        val written = mutableListOf<String>()
        val report = exportBatch(docs, { false }, { it.photo!! }, { doc, _, _ ->
            if (doc.photo == "b.photo") error("fail")
            written += doc.photo!!
        }, { _, _ -> })
        assertEquals(listOf("a.photo", "c.photo"), report.saved)
        assertEquals(listOf("b.photo"), report.failed)
        assertEquals(listOf("a.photo", "c.photo"), written)
    }

    @Test fun autoDoesNotCoolAWarmPhoto() {
        val warm = IntArray(64 * 64) { 0xFFC07040.toInt() }
        val result = PhotoAnalyzer.analyze(warm)
        assertTrue(result.metrics.warmthBias > 0.08f)
        assertTrue(result.autoAdjust[Adj.WARMTH] >= 0f)
        assertTrue(PhotoFilter.HONEY in result.recommendedFilters)
    }

    @Test fun autoDoesNotBrightenADarkPhotoIntoAFightWithMidnight() {
        val dark = IntArray(64 * 64) { 0xFF202020.toInt() }
        val result = PhotoAnalyzer.analyze(dark)
        assertTrue(result.metrics.meanLuma < 0.32f)
        assertTrue(PhotoFilter.MIDNIGHT in result.recommendedFilters)
        assertTrue(result.autoAdjust[Adj.EXPOSURE] <= 0.12f)
    }

    @Test fun exporterCancelKeepsFinishedPhotos() {
        val docs = listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"))
        var n = 0
        val report = exportBatch(docs, { n >= 1 }, { it.photo!! }, { _, _, _ -> n++ }, { _, _ -> })
        assertEquals(listOf("a.photo"), report.saved)
        assertTrue(report.cancelled)
    }

    @Test fun midGreyHasNoClippingAndPeaksInTheMiddle() {
        val px = IntArray(32 * 32) { rgb(128, 128, 128) }
        val reading = Histogram.read(px, 32, 32)
        assertEquals(32 * 32, reading.red[128])
        assertEquals(32 * 32, reading.green[128])
        assertEquals(32 * 32, reading.blue[128])
        assertTrue(reading.clips.all { it == Clip.NONE.ordinal.toByte() })
        assertEquals("Histogram", Histogram.label(reading))
    }

    @Test fun blackIsShadowClipAndWhiteIsHighlightClip() {
        val black = Histogram.read(IntArray(16) { rgb(0, 0, 0) }, 4, 4)
        val white = Histogram.read(IntArray(16) { rgb(255, 255, 255) }, 4, 4)
        assertTrue(black.clips.all { it == Clip.SHADOW.ordinal.toByte() })
        assertTrue(white.clips.all { it == Clip.HIGHLIGHT.ordinal.toByte() })
        assertEquals("Histogram. Shadows clipped", Histogram.label(black))
        assertEquals("Histogram. Highlights clipped", Histogram.label(white))
    }

    @Test fun oneClippedChannelMarksThePixel() {
        val highlight = Histogram.read(intArrayOf(rgb(255, 40, 40)), 1, 1)
        val shadow = Histogram.read(intArrayOf(rgb(40, 0, 40)), 1, 1)
        val both = Histogram.read(intArrayOf(rgb(0, 255, 40)), 1, 1)
        assertEquals(Clip.HIGHLIGHT.ordinal.toByte(), highlight.clips[0])
        assertEquals(Clip.SHADOW.ordinal.toByte(), shadow.clips[0])
        assertEquals(Clip.HIGHLIGHT.ordinal.toByte(), both.clips[0])
    }

    @Test fun raisingExposureMovesTheHistogramRight() {
        val dark = IntArray(64 * 64) { rgb(40, 40, 40) }
        val before = Histogram.read(dark, 64, 64)
        val lifted = PhotoEngine.apply(dark, 64, 64, Look(adjust = Adjust().with(Adj.EXPOSURE, .8f)))!!
        val after = Histogram.read(lifted, 64, 64)
        fun mean(bins: IntArray): Float {
            var sum = 0L
            var n = 0L
            for (i in bins.indices) {
                sum += i.toLong() * bins[i]
                n += bins[i]
            }
            return sum.toFloat() / n
        }
        assertTrue(mean(after.red) > mean(before.red))
    }

    @Test fun badHistogramInputFailsCleanly() {
        try {
            Histogram.read(intArrayOf(), 0, 0)
            throw AssertionError("empty input should fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
        try {
            Histogram.read(intArrayOf(rgb(1, 2, 3)), 2, 2)
            throw AssertionError("size mismatch should fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }

    @Test fun hardRectangleAndOvalCoverTheirInsides() {
        val rect = Mask(1, MaskKind.RECT, .25f, .25f, .75f, .75f, feather = 0f)
        val oval = Mask(2, MaskKind.OVAL, .25f, .25f, .75f, .75f, feather = 0f)
        assertEquals(1f, rect.coverage(.5f, .5f), 0f)
        assertEquals(0f, rect.coverage(.1f, .1f), 0f)
        assertEquals(1f, oval.coverage(.5f, .5f), 0f)
        assertEquals(0f, oval.coverage(.26f, .26f), 0f)
    }

    @Test fun featherSoftensTheEdgeAndInvertFlipsCoverage() {
        val soft = Mask(1, MaskKind.RECT, .2f, .2f, .8f, .8f, feather = .4f)
        val edge = soft.coverage(.22f, .5f)
        assertTrue(edge in 0.05f..0.95f)
        assertEquals(1f, soft.coverage(.5f, .5f), .02f)
        val inverted = soft.copy(invert = true)
        assertEquals(1f - soft.coverage(.5f, .5f), inverted.coverage(.5f, .5f), 1e-4f)
        assertEquals(1f - soft.coverage(.1f, .1f), inverted.coverage(.1f, .1f), 1e-4f)
    }

    @Test fun localExposureLeavesTheOutsideUnchanged() {
        val src = IntArray(w * h) { rgb(80, 80, 80) }
        val mask = Mask(1, MaskKind.RECT, 0f, 0f, .5f, 1f, feather = 0f, look = Look(adjust = Adjust().with(Adj.EXPOSURE, .8f)))
        val out = PhotoEngine.apply(src, w, h, Look(), masks = listOf(mask))!!
        val plain = PhotoEngine.apply(src, w, h, Look())!!
        val lifted = PhotoEngine.apply(src, w, h, Look(adjust = Adjust().with(Adj.EXPOSURE, .8f)))!!
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (x < w / 2) assertEquals(lifted[i], out[i])
            else assertEquals(plain[i], out[i])
        }
    }

    @Test fun twoLocalMasksStack() {
        val src = IntArray(32 * 32) { rgb(90, 90, 90) }
        val left = Mask(1, MaskKind.RECT, 0f, 0f, .5f, 1f, feather = 0f, look = Look(adjust = Adjust().with(Adj.EXPOSURE, .6f)))
        val right = Mask(2, MaskKind.RECT, .5f, 0f, 1f, 1f, feather = 0f, look = Look(filter = PhotoFilter.MONO))
        val out = PhotoEngine.apply(src, 32, 32, Look(), masks = listOf(left, right))!!
        assertTrue(g(out[0]) > 90)
        val rightPx = out[31]
        assertEquals(r(rightPx), g(rightPx))
        assertEquals(g(rightPx), b(rightPx))
    }

    @Test fun localMasksMatchInStrips() {
        val src = IntArray(w * h) { rgb(it % w, 70, 140) }
        val masks = listOf(
            Mask(1, MaskKind.OVAL, .1f, .1f, .6f, .9f, feather = .3f, look = Look(adjust = Adjust().with(Adj.WARMTH, .5f))),
        )
        val whole = PhotoEngine.apply(src, w, h, Look(filter = PhotoFilter.HONEY), masks = masks)!!
        assertArrayEquals(whole, inStrips(src, w, h, Look(filter = PhotoFilter.HONEY), null, 17, masks))
    }

    @Test fun turningKeepsAMaskOnTheSameSubject() {
        val mask = Mask(1, MaskKind.RECT, 0f, .4f, .3f, .6f)
        val turned = mask.mapped(0, false, 1, false)
        assertEquals(.4f, turned.left, 1e-4f)
        assertEquals(0f, turned.top, 1e-4f)
        assertEquals(.6f, turned.right, 1e-4f)
        assertEquals(.3f, turned.bottom, 1e-4f)
        val doc = EditDoc(photo = "a.photo", masks = listOf(mask)).withFraming(Framing(turns = 1))
        assertEquals(turned.left, doc.masks.single().left, 1e-4f)
        assertEquals(1, doc.framing.turns)
    }

    @Test fun draftVersion3KeepsMasksAndVersion2LoadsWithoutThem() {
        val mask = Mask(3, MaskKind.OVAL, .2f, .2f, .8f, .7f, feather = .3f, invert = true, look = Look(filter = PhotoFilter.HONEY, strength = .5f))
        val encoded = encodeDraft(Draft(Batch(listOf(EditDoc(photo = "a.photo", masks = listOf(mask)))), "a.photo", listOf("a.photo")))
        val loaded = decodeDraft(encoded) { true }!!
        val back = loaded.batch.photos.single().masks.single()
        assertEquals(MaskKind.OVAL, back.kind)
        assertEquals(.3f, back.feather, 0f)
        assertTrue(back.invert)
        assertEquals(PhotoFilter.HONEY, back.look.filter)
        val v2 = """{"version":2,"open":"a.photo","selected":["a.photo"],"photos":[{"photo":"a.photo","aspect":1,"overlay":"","turns":0,"flip":false,"crop":[0,0,1,1],"filter":"NONE","strength":1,"adjust":{},"hsl":[[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]],"curves":[[[0,0],[1,1]],[[0,0],[1,1]],[[0,0],[1,1]],[[0,0],[1,1]]],"effect":"NONE","effectAmount":0.6,"blend":"SCREEN","blendAmount":0.6,"texts":[]}]}"""
        assertTrue(decodeDraft(v2) { true }!!.batch.photos.single().masks.isEmpty())
    }

    @Test fun hardFreehandCoversItsInside() {
        val mask = Mask.drawnFree(1, listOf(Pt(.2f, .2f), Pt(.8f, .2f), Pt(.8f, .8f), Pt(.2f, .8f)))!!.copy(feather = 0f)
        assertEquals(MaskKind.FREE, mask.kind)
        assertEquals(1f, mask.coverage(.5f, .5f), 0f)
        assertEquals(0f, mask.coverage(.1f, .1f), 0f)
        assertEquals(0f, mask.coverage(.5f, .1f), 0f)
    }

    @Test fun freehandFeatherSoftensTheEdgeAndInvertFlipsCoverage() {
        val mask = Mask.drawnFree(1, listOf(Pt(.2f, .2f), Pt(.8f, .2f), Pt(.8f, .8f), Pt(.2f, .8f)))!!.copy(feather = .4f)
        val edge = mask.coverage(.22f, .5f)
        assertTrue(edge in 0.05f..0.95f)
        assertEquals(1f, mask.coverage(.5f, .5f), .05f)
        val inverted = mask.copy(invert = true)
        assertEquals(1f - mask.coverage(.5f, .5f), inverted.coverage(.5f, .5f), 1e-4f)
        assertEquals(1f - mask.coverage(.1f, .1f), inverted.coverage(.1f, .1f), 1e-4f)
    }

    @Test fun localFreehandExposureLeavesTheOutsideUnchanged() {
        val src = IntArray(32 * 32) { rgb(80, 80, 80) }
        val mask = Mask.drawnFree(
            1, listOf(Pt(0f, 0f), Pt(.5f, 0f), Pt(.5f, 1f), Pt(0f, 1f)),
        )!!.copy(feather = 0f, look = Look(adjust = Adjust().with(Adj.EXPOSURE, .8f)))
        val out = PhotoEngine.apply(src, 32, 32, Look(), masks = listOf(mask))!!
        val plain = PhotoEngine.apply(src, 32, 32, Look())!!
        val lifted = PhotoEngine.apply(src, 32, 32, Look(adjust = Adjust().with(Adj.EXPOSURE, .8f)))!!
        for (y in 0 until 32) for (x in 0 until 32) {
            val i = y * 32 + x
            if (x < 16) assertEquals(lifted[i], out[i])
            else assertEquals(plain[i], out[i])
        }
    }

    @Test fun freehandMasksMatchInStrips() {
        val src = IntArray(w * h) { rgb(it % w, 70, 140) }
        val masks = listOf(
            Mask.drawnFree(1, listOf(Pt(.1f, .1f), Pt(.6f, .15f), Pt(.55f, .9f), Pt(.12f, .8f)))!!
                .copy(feather = .3f, look = Look(adjust = Adjust().with(Adj.WARMTH, .5f))),
        )
        val whole = PhotoEngine.apply(src, w, h, Look(filter = PhotoFilter.HONEY), masks = masks)!!
        assertArrayEquals(whole, inStrips(src, w, h, Look(filter = PhotoFilter.HONEY), null, 17, masks))
    }

    @Test fun turningKeepsAFreehandMaskOnTheSameSubject() {
        val mask = Mask.drawnFree(1, listOf(Pt(0f, .4f), Pt(.3f, .4f), Pt(.3f, .6f), Pt(0f, .6f)))!!
        val turned = mask.mapped(0, false, 1, false)
        assertEquals(.4f, turned.left, 1e-4f)
        assertEquals(0f, turned.top, 1e-4f)
        assertEquals(.6f, turned.right, 1e-4f)
        assertEquals(.3f, turned.bottom, 1e-4f)
        assertEquals(turned.points.size, mask.points.size)
        val doc = EditDoc(photo = "a.photo", masks = listOf(mask)).withFraming(Framing(turns = 1))
        assertEquals(turned.left, doc.masks.single().left, 1e-4f)
        assertEquals(MaskKind.FREE, doc.masks.single().kind)
    }

    @Test fun draftKeepsAFreehandPath() {
        val mask = Mask.drawnFree(4, listOf(Pt(.2f, .2f), Pt(.7f, .25f), Pt(.65f, .8f), Pt(.22f, .7f)))!!
            .copy(feather = .3f, invert = true, look = Look(filter = PhotoFilter.HONEY, strength = .5f))
        val encoded = encodeDraft(Draft(Batch(listOf(EditDoc(photo = "a.photo", masks = listOf(mask)))), "a.photo", listOf("a.photo")))
        val back = decodeDraft(encoded) { true }!!.batch.photos.single().masks.single()
        assertEquals(MaskKind.FREE, back.kind)
        assertEquals(mask.points.size, back.points.size)
        assertEquals(mask.points[1].x, back.points[1].x, 1e-4f)
        assertEquals(.3f, back.feather, 0f)
        assertTrue(back.invert)
        assertEquals(PhotoFilter.HONEY, back.look.filter)
    }

    @Test fun tinyFreehandStrokeIsIgnored() {
        assertNull(Mask.drawnFree(1, listOf(Pt(.5f, .5f), Pt(.51f, .5f), Pt(.51f, .51f))))
    }

    @Test fun superheroCartoonKeepsSizeAndDrawsInkOnAnEdge() {
        val w = 48
        val h = 32
        val src = IntArray(w * h) { i ->
            val x = i % w
            if (x < w / 2) rgb(20, 20, 20) else rgb(240, 240, 240)
        }
        val out = SuperheroCartoon.apply(src, w, h)!!
        assertEquals(src.size, out.size)
        assertFalse(src.contentEquals(out))
        val edge = out[h / 2 * w + w / 2]
        val flat = out[h / 2 * w + w / 2 + 6]
        fun luma(p: Int) = (p shr 16 and 255) * .299f + (p shr 8 and 255) * .587f + (p and 255) * .114f
        assertTrue("Expected a darker ink line on the colour edge", luma(edge) < luma(flat) - 20f)
    }

    @Test fun superheroCartoonRejectsABadSize() {
        try {
            SuperheroCartoon.apply(intArrayOf(rgb(1, 2, 3)), 2, 2)
            throw AssertionError("size mismatch should fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }
}
