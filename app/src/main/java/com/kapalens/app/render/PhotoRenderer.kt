package com.kapalens.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.model.EditDoc
import com.kapalens.app.model.Framing
import com.kapalens.app.model.TextFinish
import com.kapalens.app.model.TextItem
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Framing and lettering. Used for both the editor and the exported picture, so the two always match. */
object PhotoRenderer {

    private fun framed(photo: Bitmap, framing: Framing) = FramedRows(photo.width, photo.height, framing) { x, y, w, h ->
        IntArray(w * h).also { photo.getPixels(it, 0, w, x, y, w, h) }
    }

    /** Width and height after turning and cropping. */
    fun size(photo: Bitmap, framing: Framing) = framed(photo, framing).run { width to height }

    fun frame(photo: Bitmap, framing: Framing): Bitmap =
        framed(photo, framing).run { Bitmap.createBitmap(rows(0, height), width, height, Bitmap.Config.ARGB_8888) }

    /** Rows of [photo] scaled and centred to cover a [w] x [h] picture; all of them unless told otherwise. */
    fun cover(photo: Bitmap, w: Int, h: Int, first: Int = 0, count: Int = h): IntArray {
        val out = Bitmap.createBitmap(w, count, Bitmap.Config.ARGB_8888)
        val k = max(w.toFloat() / photo.width, h.toFloat() / photo.height)
        val dw = photo.width * k
        val dh = photo.height * k
        val at = RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
        Canvas(out).apply { translate(0f, -first.toFloat()) }.drawBitmap(photo, null, at, Paint(Paint.FILTER_BITMAP_FLAG))
        return out.pixels().also { out.recycle() }
    }

    /**
     * The finished picture at the photo's own resolution. Bitmaps live outside the Java heap, so only one strip
     * is ever unpacked into it. Null means [active] turned false.
     */
    fun finish(photo: Bitmap, overlay: Bitmap?, doc: EditDoc, active: () -> Boolean): Bitmap? {
        val source = framed(photo, doc.framing)
        val w = source.width
        val h = source.height
        val margin = PhotoEngine.reach(w, h, doc.look)
        val step = max(STRIP_PIXELS / w, max(margin, 1))
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (from in 0 until h step step) {
            val to = min(from + step, h)
            val first = max(from - margin, 0)
            val count = min(to + margin, h) - first
            val art = PhotoEngine.strip(
                source.rows(first, count), w, h, first, from, to, doc.look, overlay?.let { cover(it, w, h, first, count) },
                doc.masks.map { it.inPicture(doc.framing.crop.left, doc.framing.crop.top, doc.framing.crop.width, doc.framing.crop.height) },
                active,
            )
            if (art == null) { out.recycle(); return null }
            out.setPixels(art, 0, w, 0, from, w, to - from)
        }
        drawTexts(Canvas(out), w.toFloat(), h.toFloat(), doc.texts)
        return out
    }

    private const val STRIP_PIXELS = 3_000_000

    fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun layout(t: TextItem, w: Float): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = t.color
            typeface = Typeface.create(t.font.family, Typeface.NORMAL)
            textSize = max(t.size * w, 1f)
        }
        val natural = t.text.split('\n').maxOf { paint.measureText(it) } + 2f
        return StaticLayout.Builder.obtain(t.text, 0, t.text.length, paint, ceil(min(natural, w * .92f)).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
    }

    /** Half width and half height of the text's box, before turning. */
    fun halfSize(t: TextItem, w: Float): Pair<Float, Float> {
        val l = layout(t, w)
        val pad = t.size * w * .3f
        return l.width / 2f + pad to l.height / 2f + pad * .6f
    }

    fun hit(t: TextItem, w: Float, h: Float, px: Float, py: Float, slack: Float): Boolean {
        val (hw, hh) = halfSize(t, w)
        val a = Math.toRadians(-t.angle.toDouble())
        val dx = px - t.x * w
        val dy = py - t.y * h
        val x = dx * cos(a) - dy * sin(a)
        val y = dx * sin(a) + dy * cos(a)
        return abs(x) <= hw + slack && abs(y) <= hh + slack
    }

    fun drawTexts(canvas: Canvas, w: Float, h: Float, texts: List<TextItem>) = texts.forEach { t ->
        val l = layout(t, w)
        val em = t.size * w
        // Black behind light letters, white behind dark ones.
        val back = if (Color.luminance(t.color) > .35f) Color.BLACK else Color.WHITE
        canvas.save()
        canvas.translate(t.x * w, t.y * h)
        canvas.rotate(t.angle)
        when (t.finish) {
            TextFinish.LABEL -> {
                val (hw, hh) = halfSize(t, w)
                canvas.drawRect(-hw, -hh, hw, hh, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = back })
            }
            TextFinish.SHADOW -> l.paint.setShadowLayer(em * .14f, 0f, em * .04f, back and 0xB0FFFFFF.toInt())
            else -> Unit
        }
        canvas.translate(-l.width / 2f, -l.height / 2f)
        if (t.finish == TextFinish.OUTLINE) {
            l.paint.style = Paint.Style.STROKE
            l.paint.strokeJoin = Paint.Join.ROUND
            l.paint.strokeWidth = em * .13f
            l.paint.color = back
            l.draw(canvas)
            l.paint.style = Paint.Style.FILL
            l.paint.color = t.color
        }
        l.draw(canvas)
        canvas.restore()
    }
}
