package com.kapalens.app.engine

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Turns a photo into a cinematic comic still: smoothed colour, posterized paint, and ink lines.
 * Pure Kotlin, so the last fallback can run in plain unit tests.
 */
object SuperheroCartoon {

    fun apply(src: IntArray, w: Int, h: Int, active: () -> Boolean = { true }): IntArray? {
        require(w > 0 && h > 0 && src.size >= w * h) { "Bad image size" }
        val radius = max(1, min(w, h) / 180)
        val blurred = boxBlur(src, w, h, radius) ?: return null
        if (!active()) return null
        val painted = posterize(blurred, w, h) ?: return null
        if (!active()) return null
        return ink(src, painted, w, h, active)
    }

    private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray? {
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        rows(h) { y ->
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (i in x0..x1) {
                    val p = src[y * w + i]
                    r += p shr 16 and 255
                    g += p shr 8 and 255
                    b += p and 255
                    n++
                }
                tmp[y * w + x] = pack(r / n, g / n, b / n)
            }
        }
        rows(h) { y ->
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                for (j in y0..y1) {
                    val p = tmp[j * w + x]
                    r += p shr 16 and 255
                    g += p shr 8 and 255
                    b += p and 255
                    n++
                }
                out[y * w + x] = pack(r / n, g / n, b / n)
            }
        }
        return out
    }

    private fun posterize(src: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        rows(h) { y ->
            for (x in 0 until w) {
                val p = src[y * w + x]
                var r = (p shr 16 and 255) / 255f
                var g = (p shr 8 and 255) / 255f
                var b = (p and 255) / 255f
                val l = luma(r, g, b)
                val sat = 1.28f
                r = l + (r - l) * sat
                g = l + (g - l) * sat
                b = l + (b - l) * sat
                val contrast = 1.18f
                r = (r - .5f) * contrast + .5f
                g = (g - .5f) * contrast + .5f
                b = (b - .5f) * contrast + .5f
                // Cool shadows and warm highlights, like a movie poster grade.
                r += if (l < .45f) -.04f else .05f
                b += if (l < .45f) .06f else -.03f
                out[y * w + x] = pack(level(r), level(g), level(b))
            }
        }
        return out
    }

    private fun ink(src: IntArray, painted: IntArray, w: Int, h: Int, active: () -> Boolean): IntArray? {
        val luma = FloatArray(w * h)
        rows(h) { y ->
            for (x in 0 until w) luma[y * w + x] = luma(src[y * w + x])
        }
        if (!active()) return null
        val out = painted.copyOf()
        val threshold = 0.12f
        rows(h) { y ->
            for (x in 0 until w) {
                val gx = at(luma, w, h, x + 1, y) - at(luma, w, h, x - 1, y)
                val gy = at(luma, w, h, x, y + 1) - at(luma, w, h, x, y - 1)
                val edge = abs(gx) + abs(gy)
                if (edge > threshold) {
                    val p = out[y * w + x]
                    val k = (1f - ((edge - threshold) * 3.2f).coerceAtMost(.9f))
                    out[y * w + x] = pack(
                        ((p shr 16 and 255) * k).toInt(),
                        ((p shr 8 and 255) * k).toInt(),
                        ((p and 255) * k).toInt(),
                    )
                }
            }
        }
        return if (active()) out else null
    }

    private fun at(luma: FloatArray, w: Int, h: Int, x: Int, y: Int) =
        luma[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]

    private fun level(v: Float): Int {
        val x = v.coerceIn(0f, 1f)
        val steps = 6f
        return ((x * steps).toInt().coerceAtMost(5) * (255f / 5f) + .5f).toInt()
    }

    private fun luma(p: Int) = ((p shr 16 and 255) * .299f + (p shr 8 and 255) * .587f + (p and 255) * .114f) / 255f
    private fun luma(r: Float, g: Float, b: Float) = .299f * r + .587f * g + .114f * b
    private fun pack(r: Int, g: Int, b: Int) =
        (255 shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun pack(r: Float, g: Float, b: Float) = pack(
        (r.coerceIn(0f, 1f) * 255f + .5f).toInt(),
        (g.coerceIn(0f, 1f) * 255f + .5f).toInt(),
        (b.coerceIn(0f, 1f) * 255f + .5f).toInt(),
    )

    private inline fun rows(h: Int, crossinline body: (Int) -> Unit) =
        IntStream.range(0, h).parallel().forEach { body(it) }
}
