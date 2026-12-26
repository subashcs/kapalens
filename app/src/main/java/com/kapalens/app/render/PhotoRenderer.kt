package com.kapalens.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.kapalens.app.model.Framing
import com.kapalens.app.model.TextFinish
import com.kapalens.app.model.TextItem
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Framing and lettering. Used for both the editor and the exported picture, so the two always match. */
object PhotoRenderer {

    fun frame(photo: Bitmap, framing: Framing): Bitmap {
        val matrix = Matrix().apply {
            postRotate(framing.turns * 90f)
            if (framing.flip) postScale(-1f, 1f)
        }
        val turned = if (matrix.isIdentity) photo else Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, matrix, false)
        val c = framing.crop
        val x = (c.left * turned.width).roundToInt().coerceIn(0, turned.width - 1)
        val y = (c.top * turned.height).roundToInt().coerceIn(0, turned.height - 1)
        val w = (c.width * turned.width).roundToInt().coerceIn(1, turned.width - x)
        val h = (c.height * turned.height).roundToInt().coerceIn(1, turned.height - y)
        return Bitmap.createBitmap(turned, x, y, w, h)
    }

    /** Pixels of [photo] scaled and centred to cover a [w] x [h] picture. */
    fun cover(photo: Bitmap, w: Int, h: Int): IntArray {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val k = max(w.toFloat() / photo.width, h.toFloat() / photo.height)
        val dw = photo.width * k
        val dh = photo.height * k
        val at = RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
        Canvas(out).drawBitmap(photo, null, at, Paint(Paint.FILTER_BITMAP_FLAG))
        return out.pixels().also { out.recycle() }
    }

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
