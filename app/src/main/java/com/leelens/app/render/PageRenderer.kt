package com.pagetoon.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.pagetoon.app.model.Box
import com.pagetoon.app.model.Bubble
import com.pagetoon.app.model.BubbleType
import com.pagetoon.app.model.ComicDoc
import com.pagetoon.app.model.PAGE_WIDTH
import com.pagetoon.app.model.placeIn
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Draws the page. Used for both the editor and the exported image, so the two always match. */
object PageRenderer {
    private const val INK = 0xFF17130F.toInt()
    private const val YELLOW = 0xFFFFD43B.toInt()
    private val lettering: Typeface = Typeface.create("casual", Typeface.BOLD)
    private val heavy: Typeface = Typeface.create("sans-serif-black", Typeface.ITALIC)
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** [photos] is asked for one panel at a time so an export need not hold them all in memory. */
    fun draw(canvas: Canvas, widthPx: Float, doc: ComicDoc, photos: (Int) -> Bitmap?) {
        canvas.save()
        val s = widthPx / PAGE_WIDTH
        canvas.scale(s, s)
        canvas.clipRect(0f, 0f, PAGE_WIDTH, doc.pageHeight)
        canvas.drawColor(Color.WHITE)
        doc.panelBoxes().forEachIndexed { i, box ->
            val rect = box.toRect()
            val bmp = photos(i)
            if (bmp != null) {
                canvas.save()
                canvas.clipRect(rect)
                canvas.drawBitmap(bmp, null, doc.panels[i].placeIn(box).toRect(), photoPaint)
                canvas.restore()
            } else canvas.drawRect(rect, fill(0xFFF1E8D2.toInt()))
            canvas.drawRect(rect, stroke(6f))
        }
        doc.bubbles.forEach { drawBubble(canvas, it) }
        canvas.restore()
    }

    fun bounds(b: Bubble): Box {
        val t = text(b)
        val (hw, hh) = halfSize(b, t)
        return Box(b.x - hw, b.y - hh, b.x + hw, b.y + hh)
    }

    private fun text(b: Bubble): StaticLayout {
        val sound = b.type == BubbleType.SOUND
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            typeface = if (sound || b.type == BubbleType.SHOUT) heavy else lettering
            textSize = (if (sound) 120f else 40f) * b.size
        }
        val shown = b.text.ifBlank { " " }
        val limit = (if (sound) 900f else 340f) * b.size
        val natural = shown.split('\n').maxOf { paint.measureText(it) } + 2f
        return StaticLayout.Builder.obtain(shown, 0, shown.length, paint, ceil(min(natural, limit)).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
            .setIncludePad(false)
            .build()
    }

    private fun halfSize(b: Bubble, t: StaticLayout): Pair<Float, Float> {
        val w = (0 until t.lineCount).maxOf { t.getLineWidth(it) } / 2f
        val h = t.height / 2f
        val u = b.size
        return when (b.type) {
            BubbleType.CAPTION -> w + 20f * u to h + 14f * u
            BubbleType.SOUND -> w + 14f * u to h + 8f * u
            BubbleType.SHOUT -> w * 1.42f + 36f * u to h * 1.42f + 38f * u
            else -> max(w * 1.24f + 24f * u, 62f * u) to h * 1.36f + 24f * u
        }
    }

    private fun drawBubble(canvas: Canvas, b: Bubble) {
        val t = text(b)
        val (hw, hh) = halfSize(b, t)
        val line = 5f * b.size.coerceIn(.7f, 1.6f)
        if (b.type == BubbleType.SOUND) {
            canvas.save()
            canvas.rotate(-7f, b.x, b.y)
            t.paint.style = Paint.Style.STROKE
            t.paint.strokeJoin = Paint.Join.ROUND
            t.paint.strokeWidth = 20f * b.size
            drawText(canvas, t, b)
            t.paint.style = Paint.Style.FILL
            t.paint.color = YELLOW
            drawText(canvas, t, b)
            canvas.restore()
            return
        }
        val shape = when (b.type) {
            BubbleType.CAPTION -> Path().apply { addRect(b.x - hw, b.y - hh, b.x + hw, b.y + hh, Path.Direction.CW) }
            BubbleType.SHOUT -> burst(b, hw, hh)
            BubbleType.THOUGHT -> cloud(b, hw, hh)
            else -> Path().apply {
                addOval(b.x - hw, b.y - hh, b.x + hw, b.y + hh, Path.Direction.CW)
                op(tail(b, hw, hh), Path.Op.UNION)
            }
        }
        canvas.drawPath(shape, fill(if (b.type == BubbleType.CAPTION) YELLOW else Color.WHITE))
        canvas.drawPath(shape, stroke(line))
        if (b.type == BubbleType.THOUGHT) {
            // Trail of shrinking puffs from the cloud's edge to the tail tip.
            val (ex, ey) = edge(b, hw * 1.08f, hh * 1.12f)
            for (k in 0..2) {
                val f = (k + .6f) / 2.6f
                val r = (17f - 5f * k) * b.size
                val cx = ex + (b.tailX - ex) * f
                val cy = ey + (b.tailY - ey) * f
                canvas.drawCircle(cx, cy, r, fill(Color.WHITE))
                canvas.drawCircle(cx, cy, r, stroke(line))
            }
        }
        drawText(canvas, t, b)
    }

    private fun drawText(canvas: Canvas, t: StaticLayout, b: Bubble) {
        canvas.save()
        canvas.translate(b.x - t.width / 2f, b.y - t.height / 2f)
        t.draw(canvas)
        canvas.restore()
    }

    private fun edge(b: Bubble, hw: Float, hh: Float): Pair<Float, Float> {
        val dx = b.tailX - b.x
        val dy = b.tailY - b.y
        val d = hypot(dx / hw, dy / hh)
        return if (d < 1f) b.tailX to b.tailY else b.x + dx / d to b.y + dy / d
    }

    private fun tail(b: Bubble, hw: Float, hh: Float): Path {
        val dx = b.tailX - b.x
        val dy = b.tailY - b.y
        val d = hypot(dx, dy)
        if (hypot(dx / hw, dy / hh) <= 1.02f) return Path()
        val half = min(hw, hh) * .34f
        val nx = -dy / d * half
        val ny = dx / d * half
        // Start inside the balloon so the join is hidden by the union.
        val sx = b.x + dx / d * min(hw, hh) * .5f
        val sy = b.y + dy / d * min(hw, hh) * .5f
        return Path().apply {
            moveTo(sx + nx, sy + ny)
            lineTo(b.tailX, b.tailY)
            lineTo(sx - nx, sy - ny)
            close()
        }
    }

    private fun cloud(b: Bubble, hw: Float, hh: Float): Path {
        val path = Path().apply { addOval(b.x - hw, b.y - hh, b.x + hw, b.y + hh, Path.Direction.CW) }
        val puffs = 11
        for (i in 0 until puffs) {
            val a = 2 * PI * i / puffs
            val r = min(hw, hh) * (if (i % 2 == 0) .42f else .36f)
            val puff = Path().apply {
                addCircle(b.x + cos(a).toFloat() * hw * .86f, b.y + sin(a).toFloat() * hh * .82f, r, Path.Direction.CW)
            }
            path.op(puff, Path.Op.UNION)
        }
        return path
    }

    private fun burst(b: Bubble, hw: Float, hh: Float): Path {
        val points = 15
        return Path().apply {
            for (i in 0 until points * 2) {
                val a = 2 * PI * i / (points * 2) - PI / 2
                val f = if (i % 2 == 1) .78f else if (i % 4 == 0) 1.06f else .96f
                val x = b.x + cos(a).toFloat() * hw * f
                val y = b.y + sin(a).toFloat() * hh * f
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    private fun Box.toRect() = RectF(left, top, right, bottom)
    private fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
    private fun stroke(w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK; style = Paint.Style.STROKE; strokeWidth = w; strokeJoin = Paint.Join.ROUND
    }
}
