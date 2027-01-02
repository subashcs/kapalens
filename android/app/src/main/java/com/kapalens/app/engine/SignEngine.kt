package com.kapalens.app.engine

import com.kapalens.app.model.NormalizedRect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure signature placement helpers — no Android framework imports.
 * Preview and flatten export share [compositeArgb].
 */
object SignEngine {

    fun caption(printedName: String?, includeDate: Boolean, isoDate: String): String? {
        val name = printedName?.trim().orEmpty()
        return when {
            name.isNotEmpty() && includeDate -> "$name · $isoDate"
            name.isNotEmpty() -> name
            includeDate -> isoDate
            else -> null
        }
    }

    /** Returns `[left, top, right, bottom)` in page pixel space. */
    fun pixelRect(rect: NormalizedRect, pageW: Int, pageH: Int): IntArray {
        val r = rect.clamped()
        val left = (r.x * pageW).roundToInt().coerceIn(0, pageW)
        val top = (r.y * pageH).roundToInt().coerceIn(0, pageH)
        val right = ((r.x + r.w) * pageW).roundToInt().coerceIn(left, pageW)
        val bottom = ((r.y + r.h) * pageH).roundToInt().coerceIn(top, pageH)
        return intArrayOf(left, top, right, bottom)
    }

    /**
     * Alpha-composites [stamp] into a copy of [page] scaled into [rect].
     * Stamp pixels are ARGB packed ints; destination stays opaque.
     */
    fun compositeArgb(
        page: IntArray,
        pageW: Int,
        pageH: Int,
        stamp: IntArray,
        stampW: Int,
        stampH: Int,
        rect: NormalizedRect,
    ): IntArray {
        require(page.size == pageW * pageH) { "Page buffer size mismatch." }
        require(stamp.size == stampW * stampH) { "Stamp buffer size mismatch." }
        require(stampW > 0 && stampH > 0) { "Stamp must be non-empty." }

        val out = page.copyOf()
        val box = pixelRect(rect, pageW, pageH)
        val left = box[0]
        val top = box[1]
        val right = box[2]
        val bottom = box[3]
        val dstW = right - left
        val dstH = bottom - top
        if (dstW <= 0 || dstH <= 0) return out

        for (y in top until bottom) {
            val v = (y - top + 0.5f) / dstH
            val sy = min(stampH - 1, max(0, (v * stampH).toInt()))
            for (x in left until right) {
                val u = (x - left + 0.5f) / dstW
                val sx = min(stampW - 1, max(0, (u * stampW).toInt()))
                val src = stamp[sy * stampW + sx]
                val sa = (src ushr 24) and 255
                if (sa == 0) continue
                val di = y * pageW + x
                if (sa == 255) {
                    out[di] = src or (0xFF shl 24)
                    continue
                }
                val dst = out[di]
                val inv = 255 - sa
                val r = (((src ushr 16) and 255) * sa + ((dst ushr 16) and 255) * inv + 127) / 255
                val g = (((src ushr 8) and 255) * sa + ((dst ushr 8) and 255) * inv + 127) / 255
                val b = ((src and 255) * sa + (dst and 255) * inv + 127) / 255
                out[di] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}
