package com.kapalens.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import com.kapalens.app.render.PhotoRenderer.pixels
import kotlin.math.sin

/** A small painted lake at sunrise, used to show the filters before a photo is chosen. */
fun sampleScene(w: Int, h: Int): IntArray {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun wash(top: Float, bottom: Float, vararg colors: Long) {
        p.shader = LinearGradient(0f, top * h, 0f, bottom * h, colors.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP)
    }
    wash(0f, .6f, 0xFF3F7FB5, 0xFF9CC3D6, 0xFFF6CFA0)
    c.drawRect(0f, 0f, w.toFloat(), h * .62f, p)
    p.shader = null
    p.color = 0xFFFFF0C9.toInt()
    c.drawCircle(w * .66f, h * .4f, w * .085f, p)

    fun ridge(base: Float, tall: Float, a: Float, b: Float, vararg colors: Long) {
        val path = Path().apply {
            moveTo(0f, h * .64f)
            for (x in 0..w step 2) {
                val u = x.toFloat() / w
                lineTo(x.toFloat(), h * (base - tall * (.55f * sin(u * a + b) + .3f * sin(u * a * 2.3f + b * 2f) + .12f * sin(u * a * 6f))))
            }
            lineTo(w.toFloat(), h * .64f)
            close()
        }
        wash(base - tall, .64f, *colors)
        c.drawPath(path, p)
    }
    ridge(.45f, .12f, 5f, .4f, 0xFF7B93AE, 0xFFB9B6B4)
    ridge(.53f, .08f, 7f, 2.2f, 0xFF3E6A63, 0xFF6C8D74)
    wash(.62f, 1f, 0xFFE3BE98, 0xFF5D93AB, 0xFF1F4C68)
    c.drawRect(0f, h * .62f, w.toFloat(), h.toFloat(), p)
    p.shader = null
    p.color = 0x90FFEBC2.toInt()
    for (i in 0 until 9) {
        val half = w * (.1f - i * .007f) * (if (i % 2 == 0) 1f else .6f)
        val y = h * (.645f + i * .033f)
        c.drawRect(w * .66f - half, y, w * .66f + half, y + h * .008f, p)
    }
    // A red boat gives the filters a strong colour to work on.
    p.color = 0xFFC83A2C.toInt()
    c.drawPath(Path().apply {
        moveTo(w * .16f, h * .765f); lineTo(w * .44f, h * .765f); lineTo(w * .39f, h * .82f); lineTo(w * .21f, h * .82f); close()
    }, p)
    p.color = 0xFFF7F1E4.toInt()
    c.drawPath(Path().apply { moveTo(w * .3f, h * .5f); lineTo(w * .3f, h * .745f); lineTo(w * .42f, h * .745f); close() }, p)
    return bmp.pixels()
}
