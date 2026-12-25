package com.pagetoon.app.engine

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Turns ARGB pixels into comic art. Pure Kotlin, so it runs in plain unit tests.
 *
 * Pipeline: stretch contrast -> edge-preserving smoothing -> ink lines (difference of
 * Gaussians) -> flat tones -> halftone dots -> style-specific colouring.
 * Every size scales with the image, so a preview matches the full-size export.
 */
object ComicFilter {

    /** Returns null if [active] turned false part-way, meaning a newer request replaced this one. */
    fun apply(
        src: IntArray, w: Int, h: Int, style: ComicStyle, adj: Adjust,
        unit: Float = min(w, h) / 1080f,
        active: () -> Boolean = { true },
    ): IntArray? {
        require(w > 0 && h > 0 && src.size >= w * h) { "Bad image size" }
        val n = w * h
        var y = FloatArray(n)
        var cb = FloatArray(n)
        var cr = FloatArray(n)
        split(src, w, h, y, cb, cr)
        if (!active()) return null

        val radius = (4.5f * unit).roundToInt().coerceIn(1, 8)
        val range = .16f - .11f * adj.detail
        var t0 = FloatArray(n); var t1 = FloatArray(n); var t2 = FloatArray(n)
        repeat(2) {
            smooth(y, cb, cr, t0, t1, t2, w, h, radius, range, horizontal = true)
            smooth(t0, t1, t2, y, cb, cr, w, h, radius, range, horizontal = false)
            if (!active()) return null
        }

        // Reuse the temporary planes for the two blurs to keep peak memory down.
        val sigma = (style.line * unit).coerceAtLeast(.5f)
        blur(y, t0, t2, w, h, sigma)
        blur(y, t1, t2, w, h, sigma * 1.6f)
        if (!active()) return null

        val low = .034f + (.0045f - .034f) * adj.ink
        val high = low * 1.9f + .004f
        val inkOn = adj.ink > .01f
        val levels = 3 + (adj.detail * 6).roundToInt()
        val cell = (style.cell * unit).coerceAtLeast(3f)
        val sat = style.saturation * adj.color * 2f
        val out = IntArray(n)

        rows(h) { row ->
            val c = FloatArray(3)
            for (x in 0 until w) {
                val i = row * w + x
                val lum = y[i].coerceIn(0f, 1f)
                val line = if (inkOn) smoothstep(low, high, t1[i] - t0[i]) else 0f
                when (style.tone) {
                    Tone.COLOR -> {
                        toRgb(flatten(lum, levels), cb[i] * sat, cr[i] * sat, c)
                        val shade = 1f - .42f * adj.dots * dot(x, row, cell, (1f - lum) * .8f)
                        scale(c, shade * (1f - line))
                    }
                    Tone.MANGA -> {
                        val black = 1f - smoothstep(.17f, .21f, lum)
                        val tone = if (lum < .66f) (.72f - lum) * 1.1f * adj.dots * 1.4f else 0f
                        fill(c, (1f - black) * (1f - line) * (1f - dot(x, row, cell, tone)))
                    }
                    Tone.NOIR -> {
                        val cut = .4f
                        val light = smoothstep(cut - .03f, cut + .03f, lum)
                        val mid = smoothstep(.2f, .25f, lum) * .3f
                        val grey = maxOf(light, mid)
                        // White rim lines keep shapes readable inside solid black.
                        val rim = if (inkOn) smoothstep(low, high, t0[i] - t1[i]) * (1f - light) * .75f else 0f
                        val ink = maxOf(grey * (1f - line), rim)
                        fill(c, ink * (1f - adj.dots * dot(x, row, cell, if (lum < .62f) .4f else 0f)))
                    }
                    Tone.SKETCH -> {
                        val gap = 9f * unit.coerceAtLeast(.4f)
                        val a = if (lum < .5f) hatch((x + row).toFloat(), gap, (.5f - lum) * 1.1f) else 0f
                        val b = if (lum < .27f) hatch((x - row).toFloat(), gap, (.27f - lum) * 1.6f) else 0f
                        val v = 1f - maxOf(line * .92f, maxOf(a, b) * adj.dots * 1.3f).coerceAtMost(.95f)
                        c[0] = .12f + .86f * v; c[1] = .12f + .845f * v; c[2] = .14f + .79f * v
                    }
                    Tone.NEWSPRINT -> {
                        toRgb(flatten(lum, levels) * .8f + .2f, cb[i] * sat, cr[i] * sat, c)
                        val shade = (1f - .5f * adj.dots * dot(x, row, cell, 1.05f - lum)) * (1f - line * .92f)
                        c[0] = c[0].coerceIn(0f, 1f) * shade * .97f + .02f
                        c[1] = c[1].coerceIn(0f, 1f) * shade * .91f + .02f
                        c[2] = c[2].coerceIn(0f, 1f) * shade * .76f + .02f
                    }
                    Tone.DUOTONE -> {
                        ramp(flatten(lum, levels), c)
                        val shade = 1f - .4f * adj.dots * dot(x, row, cell, (1f - lum) * .8f)
                        scale(c, shade * (1f - line * .9f))
                    }
                }
                out[i] = pack(c)
            }
        }
        return if (active()) out else null
    }

    /** Splits into brightness and colour planes, stretching contrast so dim photos still read. */
    private fun split(src: IntArray, w: Int, h: Int, y: FloatArray, cb: FloatArray, cr: FloatArray) {
        rows(h) { row ->
            for (i in row * w until (row + 1) * w) {
                val p = src[i]
                val r = (p shr 16 and 255) / 255f
                val g = (p shr 8 and 255) / 255f
                val b = (p and 255) / 255f
                val l = .299f * r + .587f * g + .114f * b
                y[i] = l
                cb[i] = b - l
                cr[i] = r - l
            }
        }
        val n = w * h
        val hist = IntArray(256)
        for (i in 0 until n) hist[(y[i] * 255f).toInt().coerceIn(0, 255)]++
        val lo = percentile(hist, n / 100)
        val hi = percentile(hist, n - 1 - n / 100)
        // Capped, so a nearly flat image is not blown up into noise.
        val gain = 1f / (hi - lo).coerceAtLeast(.5f)
        val base = if (hi - lo < .5f) ((lo + hi) / 2f - .25f).coerceIn(0f, .5f) else lo
        val chroma = gain.coerceAtMost(1.35f)
        rows(h) { row ->
            for (i in row * w until (row + 1) * w) {
                y[i] = ((y[i] - base) * gain).coerceIn(0f, 1f)
                cb[i] *= chroma
                cr[i] *= chroma
            }
        }
    }

    private fun percentile(hist: IntArray, target: Int): Float {
        var seen = 0
        for (i in hist.indices) { seen += hist[i]; if (seen > target) return i / 255f }
        return 1f
    }

    /** One direction of a bilateral filter: averages neighbours of similar brightness only. */
    private fun smooth(
        y: FloatArray, cb: FloatArray, cr: FloatArray, oy: FloatArray, ob: FloatArray, or: FloatArray,
        w: Int, h: Int, radius: Int, range: Float, horizontal: Boolean,
    ) {
        val space = FloatArray(radius + 1) { exp(-(it * it) / (2f * (radius * .6f) * (radius * .6f))) }
        val similar = FloatArray(256) { val d = it / 255f; exp(-(d * d) / (2f * range * range)) }
        val step = if (horizontal) 1 else w
        rows(h) { row ->
            for (x in 0 until w) {
                val i = row * w + x
                val pos = if (horizontal) x else row
                val end = if (horizontal) w - 1 else h - 1
                val from = maxOf(-radius, -pos)
                val to = minOf(radius, end - pos)
                val centre = y[i]
                var sum = 0f; var a = 0f; var b = 0f; var c = 0f
                for (k in from..to) {
                    val j = i + k * step
                    val v = y[j]
                    val weight = space[abs(k)] * similar[(abs(v - centre) * 255f).toInt().coerceAtMost(255)]
                    sum += weight; a += v * weight; b += cb[j] * weight; c += cr[j] * weight
                }
                oy[i] = a / sum; ob[i] = b / sum; or[i] = c / sum
            }
        }
    }

    private fun blur(src: FloatArray, dst: FloatArray, tmp: FloatArray, w: Int, h: Int, sigma: Float) {
        val r = ceil(sigma * 2.5f).toInt().coerceAtLeast(1)
        val k = FloatArray(2 * r + 1) { val d = it - r; exp(-(d * d) / (2f * sigma * sigma)) }
        val total = k.sum()
        for (i in k.indices) k[i] /= total
        rows(h) { row ->
            val o = row * w
            for (x in 0 until w) {
                var s = 0f
                for (j in -r..r) s += src[o + (x + j).coerceIn(0, w - 1)] * k[j + r]
                tmp[o + x] = s
            }
        }
        rows(h) { row ->
            for (x in 0 until w) {
                var s = 0f
                for (j in -r..r) s += tmp[(row + j).coerceIn(0, h - 1) * w + x] * k[j + r]
                dst[row * w + x] = s
            }
        }
    }

    /** Flat bands of tone with a soft, jaggy-free step between them. */
    private fun flatten(v: Float, levels: Int): Float {
        val pos = v * levels
        val near = floor(pos + .5f)
        return ((near + .5f * tanh(7f * (pos - near))) / levels).coerceIn(0f, 1f)
    }

    /** Anti-aliased dot on a 45 degree screen; [ink] is the share of paper covered. */
    private fun dot(x: Int, y: Int, cell: Float, ink: Float): Float {
        if (ink <= .02f) return 0f
        val u = (x + y) * .70710677f / cell
        val v = (x - y) * .70710677f / cell
        val du = u - floor(u) - .5f
        val dv = v - floor(v) - .5f
        val radius = sqrt(ink.coerceAtMost(1f) / Math.PI.toFloat()) * 1.12f
        return ((radius - sqrt(du * du + dv * dv)) * cell + .5f).coerceIn(0f, 1f)
    }

    private fun hatch(p: Float, gap: Float, width: Float): Float {
        val t = p / gap
        return ((width.coerceAtMost(.42f) - abs(t - floor(t) - .5f)) * gap * .7f + .5f).coerceIn(0f, 1f)
    }

    private val RAMP = arrayOf(
        floatArrayOf(.07f, .06f, .20f), floatArrayOf(.36f, .13f, .47f),
        floatArrayOf(.93f, .30f, .42f), floatArrayOf(1f, .72f, .42f), floatArrayOf(1f, .96f, .84f),
    )

    private fun ramp(v: Float, c: FloatArray) {
        val p = v.coerceIn(0f, 1f) * (RAMP.size - 1)
        val i = p.toInt().coerceAtMost(RAMP.size - 2)
        for (k in 0..2) c[k] = RAMP[i][k] + (RAMP[i + 1][k] - RAMP[i][k]) * (p - i)
    }

    private fun toRgb(l: Float, cb: Float, cr: Float, c: FloatArray) {
        c[0] = l + cr
        c[1] = l - (.299f * cr + .114f * cb) / .587f
        c[2] = l + cb
    }

    private fun scale(c: FloatArray, f: Float) { for (k in 0..2) c[k] = c[k].coerceIn(0f, 1f) * f }
    private fun fill(c: FloatArray, v: Float) { c[0] = v; c[1] = v; c[2] = v }

    private fun pack(c: FloatArray): Int {
        val r = (c[0].coerceIn(0f, 1f) * 255f + .5f).toInt()
        val g = (c[1].coerceIn(0f, 1f) * 255f + .5f).toInt()
        val b = (c[2].coerceIn(0f, 1f) * 255f + .5f).toInt()
        return (255 shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun smoothstep(a: Float, b: Float, v: Float): Float {
        val t = ((v - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private inline fun rows(h: Int, crossinline body: (Int) -> Unit) =
        IntStream.range(0, h).parallel().forEach { body(it) }
}
