package com.kapalens.app.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScanMode(val label: String) {
    ORIGINAL("Original"),
    COLOR("Colour"),
    GRAYSCALE("Greyscale"),
    BW("Black & white"),
}

data class RotatedPixels(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
)

/**
 * Pure document scanner clean-up and rotation engine.
 * Kept free of Android framework imports so preview, export, and unit tests share one path.
 */
object ScanEngine {

    private fun clampByte(v: Float): Int = when {
        v <= 0f -> 0
        v >= 255f -> 255
        else -> v.roundToInt()
    }

    private fun clamp01(v: Float): Float = when {
        v <= 0f -> 0f
        v >= 1f -> 1f
        else -> v
    }

    fun rotateArgb(pixels: IntArray, width: Int, height: Int, turns: Int): RotatedPixels {
        val t = ((turns % 4) + 4) % 4
        if (t == 0) return RotatedPixels(pixels.copyOf(), width, height)
        val outW = if (t % 2 == 1) height else width
        val outH = if (t % 2 == 1) width else height
        val out = IntArray(outW * outH)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val nx: Int
                val ny: Int
                when (t) {
                    1 -> { nx = height - 1 - y; ny = x }
                    2 -> { nx = width - 1 - x; ny = height - 1 - y }
                    else -> { nx = y; ny = width - 1 - x }
                }
                out[ny * outW + nx] = pixels[y * width + x]
            }
        }
        return RotatedPixels(out, outW, outH)
    }

    private fun buildIntegral(src: FloatArray, w: Int, h: Int): DoubleArray {
        val stride = w + 1
        val integral = DoubleArray(stride * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0.0
            for (x in 0 until w) {
                rowSum += src[y * w + x]
                integral[(y + 1) * stride + (x + 1)] = integral[y * stride + (x + 1)] + rowSum
            }
        }
        return integral
    }

    private fun boxMean(integral: DoubleArray, w: Int, h: Int, x: Int, y: Int, r: Int): Float {
        val stride = w + 1
        val x0 = max(0, x - r)
        val y0 = max(0, y - r)
        val x1 = min(w - 1, x + r)
        val y1 = min(h - 1, y + r)
        val area = (x1 - x0 + 1) * (y1 - y0 + 1)
        val sum = integral[(y1 + 1) * stride + (x1 + 1)] -
            integral[y0 * stride + (x1 + 1)] -
            integral[(y1 + 1) * stride + x0] +
            integral[y0 * stride + x0]
        return (sum / area).toFloat()
    }

    fun applyScanMode(pixels: IntArray, width: Int, height: Int, mode: ScanMode): IntArray {
        if (mode == ScanMode.ORIGINAL) return pixels.copyOf()
        val n = width * height
        val luma = FloatArray(n)
        for (i in 0 until n) {
            val p = pixels[i]
            val r = (p ushr 16) and 255
            val g = (p ushr 8) and 255
            val b = p and 255
            luma[i] = 0.2126f * r + 0.7152f * g + 0.0722f * b
        }

        val integral = buildIntegral(luma, width, height)
        val bgRadius = max(8, (min(width, height) / 14f).roundToInt())
        val out = IntArray(n)

        when (mode) {
            ScanMode.COLOR -> {
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val i = y * width + x
                        val bg = max(32f, boxMean(integral, width, height, x, y, bgRadius))
                        val gain = min(2.4f, 245f / bg)
                        val p = pixels[i]
                        var r = ((p ushr 16) and 255) * gain
                        var g = ((p ushr 8) and 255) * gain
                        var b = (p and 255) * gain

                        val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                        val c = (l - 128f) * 1.18f + 132f
                        val ratio = if (l > 1f) c / l else 1f
                        r *= ratio
                        g *= ratio
                        b *= ratio

                        val avg = (r + g + b) / 3f
                        r = avg + (r - avg) * 1.15f
                        g = avg + (g - avg) * 1.15f
                        b = avg + (b - avg) * 1.15f

                        out[i] = (0xFF shl 24) or (clampByte(r) shl 16) or (clampByte(g) shl 8) or clampByte(b)
                    }
                }
            }
            ScanMode.GRAYSCALE -> {
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val i = y * width + x
                        val bg = max(32f, boxMean(integral, width, height, x, y, bgRadius))
                        val norm = (luma[i] / bg) * 245f
                        val v = clampByte((norm - 128f) * 1.32f + 136f)
                        out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    }
                }
            }
            ScanMode.BW -> {
                val bwRadius = max(6, (min(width, height) / 24f).roundToInt())
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val i = y * width + x
                        val localMean = boxMean(integral, width, height, x, y, bwRadius)
                        val threshold = localMean * 0.88f
                        val t = clamp01((luma[i] - threshold + 7f) / 14f)
                        val v = clampByte(t * 255f)
                        out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    }
                }
            }
            ScanMode.ORIGINAL -> Unit
        }
        return out
    }
}
