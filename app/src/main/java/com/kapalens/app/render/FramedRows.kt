package com.kapalens.app.render

import com.kapalens.app.model.Framing
import kotlin.math.roundToInt

/**
 * Reads the turned, flipped and cropped photo a few rows at a time, without making a turned copy of it.
 *
 * @param read returns the pixels of a rectangle (x, y, width, height) of the untouched photo
 */
class FramedRows(
    private val photoW: Int, private val photoH: Int, private val framing: Framing,
    private val read: (Int, Int, Int, Int) -> IntArray,
) {
    private val turnedW = if (framing.turns % 2 == 0) photoW else photoH
    private val turnedH = if (framing.turns % 2 == 0) photoH else photoW
    private val left = (framing.crop.left * turnedW).roundToInt().coerceIn(0, turnedW - 1)
    private val top = (framing.crop.top * turnedH).roundToInt().coerceIn(0, turnedH - 1)
    val width = (framing.crop.width * turnedW).roundToInt().coerceIn(1, turnedW - left)
    val height = (framing.crop.height * turnedH).roundToInt().coerceIn(1, turnedH - top)

    /** Where a pixel of the framed picture sits in the untouched photo. */
    private fun source(x: Int, y: Int): Pair<Int, Int> {
        val tx = if (framing.flip) turnedW - 1 - (left + x) else left + x
        val ty = top + y
        return when (framing.turns % 4) {
            0 -> tx to ty
            1 -> ty to photoH - 1 - tx
            2 -> photoW - 1 - tx to photoH - 1 - ty
            else -> photoW - 1 - ty to tx
        }
    }

    fun rows(first: Int, count: Int): IntArray {
        val (ax, ay) = source(0, first)
        val (bx, by) = source(width - 1, first + count - 1)
        val x0 = minOf(ax, bx)
        val y0 = minOf(ay, by)
        val w = maxOf(ax, bx) - x0 + 1
        val px = read(x0, y0, w, maxOf(ay, by) - y0 + 1)
        if (framing.turns % 4 == 0 && !framing.flip) return px

        // Steps through px for one pixel right and one row down in the framed picture.
        val start = (ay - y0) * w + ax - x0
        val (rx, ry) = source(1, first)
        val (dx, dy) = source(0, first + 1)
        val right = (ry - ay) * w + rx - ax
        val down = (dy - ay) * w + dx - ax
        return IntArray(width * count) { start + it % width * right + it / width * down }.also { at ->
            for (i in at.indices) at[i] = px[at[i]]
        }
    }
}
