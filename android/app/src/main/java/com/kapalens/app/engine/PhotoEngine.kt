package com.kapalens.app.engine

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Edits ARGB pixels. Pure Kotlin, so it runs in plain unit tests.
 *
 * Order: filter -> sliders -> HSL -> curves -> double exposure -> local masks -> sharpen -> effect -> vignette and grain.
 * Sizes scale with the image, so the preview matches the full-size export.
 */
object PhotoEngine {

    /** [overlay] is the double-exposure photo at the same size. Null result means [active] turned false. */
    fun apply(
        src: IntArray, w: Int, h: Int, look: Look, overlay: IntArray? = null,
        masks: List<Mask> = emptyList(), active: () -> Boolean = { true },
    ): IntArray? {
        require(w > 0 && h > 0 && src.size >= w * h) { "Bad image size" }
        return strip(src, w, h, 0, 0, h, look, overlay, masks, active)
    }

    /** How many rows above and below a strip can affect it. */
    fun reach(w: Int, h: Int, look: Look): Int {
        val unit = min(w, h) / 1080f
        val sharp = if (look.adjust[Adj.SHARPNESS] > 0f) sharpenReach(unit) else 0
        return sharp + if (look.effect == Effect.SPLIT) splitRows(look.effectAmount, h) else 0
    }

    /**
     * Rows [from] until [to] of a [w] x [h] image, so a huge photo never has to be unpacked all at once.
     * [src] and [overlay] start at row [first], and must hold [reach] extra rows on each side where the image has them.
     */
    fun strip(
        src: IntArray, w: Int, h: Int, first: Int, from: Int, to: Int, look: Look, overlay: IntArray? = null,
        masks: List<Mask> = emptyList(), active: () -> Boolean = { true },
    ): IntArray? {
        val held = min(src.size / w, h - first)
        val margin = reach(w, h, look)
        require(from in first until to && to <= h) { "Bad strip" }
        require(first <= max(from - margin, 0) && first + held >= min(to + margin, h)) { "Strip needs more rows around it" }
        require(overlay == null || overlay.size >= w * held) { "Bad overlay size" }
        val unit = min(w, h) / 1080f
        var now = IntArray(w * held)
        grade(src, now, w, held, look, overlay)
        if (!active()) return null
        mixMasks(now, w, h, first, held, masks)
        if (!active()) return null

        val sharp = look.adjust[Adj.SHARPNESS]
        val effect = look.effect != Effect.NONE && look.effectAmount > 0f
        if (sharp > 0f || effect) {
            var spare = IntArray(w * held)
            if (sharp > 0f) {
                sharpen(now, spare, w, held, sharp * 1.6f, unit)
                val t = now; now = spare; spare = t
                if (!active()) return null
            }
            if (effect) {
                effect(now, spare, w, h, first, held, look.effect, look.effectAmount, unit)
                now = spare
                if (!active()) return null
            }
        }
        if (from != first || to != first + held) now = now.copyOfRange((from - first) * w, (to - first) * w)
        finish(now, w, h, from, to - from, look.adjust[Adj.VIGNETTE], look.adjust[Adj.GRAIN], unit)
        return if (active()) now else null
    }

    // ---- Colour ----

    private fun grade(src: IntArray, out: IntArray, w: Int, h: Int, look: Look, overlay: IntArray?) {
        val f = look.filter
        val filterOn = f != PhotoFilter.NONE && look.strength > 0f
        val fr = channelLut(f.low.r, f.high.r, f.mid.r, f.contrast)
        val fg = channelLut(f.low.g, f.high.g, f.mid.g, f.contrast)
        val fb = channelLut(f.low.b, f.high.b, f.mid.b, f.contrast)

        val a = look.adjust
        val adjustOn = a.values.any { it != 0f }
        val gain = 2f.pow(a[Adj.EXPOSURE] * 1.5f)
        val con = 1f + a[Adj.CONTRAST] * if (a[Adj.CONTRAST] > 0f) .8f else .6f
        // Limits keep the tone curve rising everywhere, so tones never swap order.
        val hi = a[Adj.HIGHLIGHTS].let { it * if (it > 0f) .14f else .3f }
        val sh = a[Adj.SHADOWS].let { it * if (it > 0f) .3f else .14f }
        val warm = a[Adj.WARMTH] * .18f
        val tint = a[Adj.TINT]
        val sat = 1f + a[Adj.SATURATION]
        val fade = a[Adj.FADE]

        val hslOn = look.hsl.any { it != Hsl() }
        val curvesOn = look.curves.any { it != STRAIGHT }
        val all = curveLut(look.curves[0])
        val cr = curveLut(look.curves[1]); val cg = curveLut(look.curves[2]); val cb = curveLut(look.curves[3])
        val mix = if (overlay == null) 0f else look.blendAmount

        rows(h) { row ->
            val c = FloatArray(3)
            for (i in row * w until (row + 1) * w) {
                val p = src[i]
                var r = (p shr 16 and 255) / 255f
                var g = (p shr 8 and 255) / 255f
                var b = (p and 255) / 255f

                if (filterOn) {
                    val l = luma(r, g, b)
                    val dark = (1f - l) * (1f - l)
                    val lit = l * l
                    val nr = read(fr, l + (r - l) * f.sat) + f.shade.r * dark + f.light.r * lit
                    val ng = read(fg, l + (g - l) * f.sat) + f.shade.g * dark + f.light.g * lit
                    val nb = read(fb, l + (b - l) * f.sat) + f.shade.b * dark + f.light.b * lit
                    r = clamp(r + (nr - r) * look.strength)
                    g = clamp(g + (ng - g) * look.strength)
                    b = clamp(b + (nb - b) * look.strength)
                }
                if (adjustOn) {
                    r *= gain * (1f + warm + tint * .05f)
                    g *= gain * (1f - tint * .12f)
                    b *= gain * (1f - warm + tint * .05f)
                    val l0 = clamp(luma(r, g, b))
                    if (l0 > .001f && (hi != 0f || sh != 0f)) {
                        val d = sh * 6.75f * l0 * (1f - l0) * (1f - l0) + hi * 6.75f * l0 * l0 * (1f - l0)
                        val k = (l0 + d) / l0
                        r *= k; g *= k; b *= k
                    }
                    r = (r - .5f) * con + .5f; g = (g - .5f) * con + .5f; b = (b - .5f) * con + .5f
                    val l = luma(r, g, b)
                    r = l + (r - l) * sat; g = l + (g - l) * sat; b = l + (b - l) * sat
                    val scale = 1f - .28f * fade
                    val lift = .16f * fade
                    r = clamp(r * scale + lift); g = clamp(g * scale + lift); b = clamp(b * scale + lift)
                }
                if (hslOn) {
                    c[0] = r; c[1] = g; c[2] = b
                    shiftBands(c, look.hsl)
                    r = c[0]; g = c[1]; b = c[2]
                }
                if (curvesOn) {
                    r = read(cr, read(all, r)); g = read(cg, read(all, g)); b = read(cb, read(all, b))
                }
                if (overlay != null && mix > 0f) {
                    val o = overlay[i]
                    r += (blend(r, (o shr 16 and 255) / 255f, look.blend) - r) * mix
                    g += (blend(g, (o shr 8 and 255) / 255f, look.blend) - g) * mix
                    b += (blend(b, (o and 255) / 255f, look.blend) - b) * mix
                }
                out[i] = pack(r, g, b)
            }
        }
    }

    /** Local filter and tonal Adjust, mixed by each mask. Coordinates are fractions of this picture. */
    private fun mixMasks(px: IntArray, w: Int, h: Int, first: Int, held: Int, masks: List<Mask>) {
        val live = masks.filter { it.hasLocalGrade() }
        if (live.isEmpty()) return
        val local = IntArray(px.size)
        for (mask in live) {
            grade(px, local, w, held, mask.localLook(), null)
            rows(held) { row ->
                val v = (first + row + .5f) / h
                for (x in 0 until w) {
                    val a = mask.coverage((x + .5f) / w, v)
                    if (a <= 0f) continue
                    val i = row * w + x
                    px[i] = mix(px[i], local[i], a)
                }
            }
        }
    }

    private fun mix(from: Int, to: Int, a: Float): Int {
        if (a >= 1f) return to
        val r = (from shr 16 and 255) + (((to shr 16 and 255) - (from shr 16 and 255)) * a)
        val g = (from shr 8 and 255) + (((to shr 8 and 255) - (from shr 8 and 255)) * a)
        val b = (from and 255) + (((to and 255) - (from and 255)) * a)
        return pack(r / 255f, g / 255f, b / 255f)
    }

    private fun blend(a: Float, b: Float, mode: Blend) = when (mode) {
        Blend.SCREEN -> 1f - (1f - a) * (1f - b)
        Blend.LIGHTEN -> max(a, b)
        Blend.MULTIPLY -> a * b
        Blend.OVERLAY -> if (a < .5f) 2f * a * b else 1f - 2f * (1f - a) * (1f - b)
    }

    private fun channelLut(low: Float, high: Float, mid: Float, contrast: Float) = FloatArray(256) {
        val x = it / 255f
        // Blends towards an S-curve (or away from it), which keeps black and white in place.
        val s = x * x * (3f - 2f * x)
        val v = x + (s - x) * (contrast - 1f) * 2f + mid * 4f * x * (1f - x)
        low + clamp(v) * (high - low)
    }

    /** Smooth curve through the points that never overshoots them (Fritsch-Carlson). */
    fun curveLut(points: List<Pt>): FloatArray {
        val p = points.sortedBy { it.x }
        val n = p.size
        if (n == 1) return FloatArray(256) { p[0].y }
        val d = FloatArray(n - 1) { (p[it + 1].y - p[it].y) / max(p[it + 1].x - p[it].x, 1e-4f) }
        val m = FloatArray(n) {
            when (it) {
                0 -> d[0]
                n - 1 -> d[n - 2]
                else -> if (d[it - 1] * d[it] <= 0f) 0f else (d[it - 1] + d[it]) / 2f
            }
        }
        for (i in 0 until n - 1) {
            if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / d[i]
            val b = m[i + 1] / d[i]
            val s = a * a + b * b
            if (s > 9f) { val t = 3f / sqrt(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
        }
        return FloatArray(256) {
            val x = it / 255f
            if (x <= p[0].x) return@FloatArray p[0].y
            if (x >= p[n - 1].x) return@FloatArray p[n - 1].y
            val i = (0 until n - 1).last { k -> p[k].x <= x }
            val step = max(p[i + 1].x - p[i].x, 1e-4f)
            val t = (x - p[i].x) / step
            val t2 = t * t
            val t3 = t2 * t
            clamp(
                (2 * t3 - 3 * t2 + 1) * p[i].y + (t3 - 2 * t2 + t) * step * m[i] +
                    (3 * t2 - 2 * t3) * p[i + 1].y + (t3 - t2) * step * m[i + 1],
            )
        }
    }

    /** Neighbouring bands fade into each other; greys are left alone. */
    private fun shiftBands(c: FloatArray, hsl: List<Hsl>) {
        val hi = max(c[0], max(c[1], c[2]))
        val lo = min(c[0], min(c[1], c[2]))
        val chroma = hi - lo
        if (chroma < .004f) return
        var hue = when (hi) {
            c[0] -> 60f * ((c[1] - c[2]) / chroma)
            c[1] -> 60f * ((c[2] - c[0]) / chroma + 2f)
            else -> 60f * ((c[0] - c[1]) / chroma + 4f)
        }
        if (hue < 0f) hue += 360f
        val bands = Band.entries
        var i = bands.size - 1
        while (bands[i].hue > hue) i--
        val j = (i + 1) % bands.size
        val end = if (j == 0) 360f else bands[j].hue
        val t = (hue - bands[i].hue) / (end - bands[i].hue)
        val a = hsl[i]
        val b = hsl[j]
        val dh = a.hue + (b.hue - a.hue) * t
        val ds = a.sat + (b.sat - a.sat) * t
        val dl = a.lum + (b.lum - a.lum) * t
        if (dh == 0f && ds == 0f && dl == 0f) return

        var l = (hi + lo) / 2f
        val room = 1f - abs(2f * l - 1f)
        val s0 = if (room < .001f) 0f else min(chroma / room, 1f)
        val s = clamp(s0 * (1f + ds))
        l = clamp(l + dl * .3f * min(1f, chroma * 2f))
        val h = (hue + dh * 30f + 360f) % 360f / 60f
        val ch = (1f - abs(2f * l - 1f)) * s
        val x = ch * (1f - abs(h % 2f - 1f))
        val m = l - ch / 2f
        val r: Float; val g: Float; val bl: Float
        when (h.toInt()) {
            0 -> { r = ch; g = x; bl = 0f }
            1 -> { r = x; g = ch; bl = 0f }
            2 -> { r = 0f; g = ch; bl = x }
            3 -> { r = 0f; g = x; bl = ch }
            4 -> { r = x; g = 0f; bl = ch }
            else -> { r = ch; g = 0f; bl = x }
        }
        c[0] = r + m; c[1] = g + m; c[2] = bl + m
    }

    // ---- Detail and effects ----

    private fun sharpenReach(unit: Float) = (unit * 1.2f).roundToInt().coerceAtLeast(1)
    private fun splitRows(amount: Float, h: Int) = (.005f * amount * h).roundToInt()

    private fun sharpen(src: IntArray, out: IntArray, w: Int, h: Int, amount: Float, unit: Float) {
        val d = sharpenReach(unit)
        rows(h) { row ->
            val up = max(row - d, 0) * w
            val down = min(row + d, h - 1) * w
            val o = row * w
            for (x in 0 until w) {
                val p = src[o + x]
                val near = luma(src[up + x]) + luma(src[down + x]) + luma(src[o + max(x - d, 0)]) + luma(src[o + min(x + d, w - 1)])
                // Works on brightness alone, so edges gain no colour fringes.
                val add = (luma(p) - near / 4f) * amount
                out[o + x] = pack((p shr 16 and 255) / 255f + add, (p shr 8 and 255) / 255f + add, (p and 255) / 255f + add)
            }
        }
    }

    private fun effect(
        src: IntArray, out: IntArray, w: Int, h: Int, first: Int, held: Int, effect: Effect, amount: Float, unit: Float,
    ) = rows(held) { row ->
        val o = row * w
        val v = (first + row + .5f) / h
        fun at(x: Int) = src[o + x.coerceIn(0, w - 1)]
        when (effect) {
            Effect.NONE -> System.arraycopy(src, o, out, o, w)
            Effect.GLITCH -> {
                // Two sizes of torn strip, so the breaks do not look evenly spaced.
                val big = floor(v * 13f).toInt()
                val small = floor(v * 61f).toInt()
                var shift = 0f
                if (noise(big, 3) > .6f) shift += (noise(big, 7) - .5f) * .16f
                if (noise(small, 11) > .8f) shift += (noise(small, 17) - .5f) * .12f
                val s = (shift * amount * w).roundToInt()
                val split = ((.004f + abs(shift) * .12f) * 2f * amount * w).roundToInt()
                for (x in 0 until w) out[o + x] = join(at(x + s - split), at(x + s), at(x + s + split))
            }
            Effect.SPLIT -> {
                val dx = (.018f * amount * w).roundToInt()
                val dy = splitRows(amount, h)
                val up = (row - dy).coerceAtLeast(0) * w
                val down = (row + dy).coerceAtMost(held - 1) * w
                for (x in 0 until w) {
                    out[o + x] = join(src[up + max(x - dx, 0)], src[o + x], src[down + min(x + dx, w - 1)])
                }
            }
            Effect.VHS -> {
                val line = floor(v * 240f).toInt()
                val tear = if (v > .93f) (v - .93f) * 1.1f else 0f
                val shift = ((sin(v * 46f) * .0022f + (noise(line, 5) - .5f) * .004f + tear) * amount * w).roundToInt()
                val smear = max((.006f * amount * w).roundToInt(), 1)
                val scan = 1f - .2f * amount * (.5f + .5f * sin(v * 240f * 2f * PI))
                val snow = if (noise(line, 23) > .985f) .3f * amount else .05f * amount
                for (x in 0 until w) {
                    val l = luma(at(x + shift))
                    // Tape keeps brightness fairly sharp but smears colour sideways.
                    var r = 0f; var g = 0f; var b = 0f
                    for (k in 1..4) {
                        val q = at(x + shift - k * smear)
                        r += (q shr 16 and 255); g += (q shr 8 and 255); b += (q and 255)
                    }
                    r /= 1020f; g /= 1020f; b /= 1020f
                    val soft = luma(r, g, b)
                    val n = (noise((x / (3f * unit.coerceAtLeast(.34f))).toInt(), line) - .5f) * 2f * snow
                    val lift = .05f * amount
                    val k = 1f + .25f * amount
                    val p = at(x + shift)
                    fun mix(sharp: Int, blurred: Float) =
                        sharp / 255f * (1f - amount) + (l + (blurred - soft) * k) * amount
                    out[o + x] = pack(
                        (mix(p shr 16 and 255, r) + n) * scan + lift,
                        (mix(p shr 8 and 255, g) + n) * scan + lift * .7f,
                        (mix(p and 255, b) + n) * scan + lift * 1.4f,
                    )
                }
            }
            Effect.LEAK_WARM, Effect.LEAK_ROSE -> {
                val warm = effect == Effect.LEAK_WARM
                for (x in 0 until w) {
                    val u = (x + .5f) / w
                    val p = src[o + x]
                    val a: Float
                    val b: Float
                    if (warm) {
                        a = glow(u - 1.02f, v - .3f, .3f, .55f)
                        b = glow(u - .96f, v - .85f, .5f, .28f) * .7f
                    } else {
                        a = glow(u + .02f, v - .15f, .42f, .4f)
                        b = glow(u - .3f, v - 1.04f, .6f, .22f) * .8f
                    }
                    val lr = (a + b) * amount
                    val lg = (if (warm) a * .5f + b * .22f else a * .22f + b * .3f) * amount
                    val lb = (if (warm) a * .1f + b * .12f else a * .5f + b * .85f) * amount
                    out[o + x] = pack(
                        screen((p shr 16 and 255) / 255f, lr), screen((p shr 8 and 255) / 255f, lg), screen((p and 255) / 255f, lb),
                    )
                }
            }
        }
    }

    private fun finish(px: IntArray, w: Int, h: Int, first: Int, count: Int, vignette: Float, grain: Float, unit: Float) {
        if (vignette <= 0f && grain <= 0f) return
        val cell = max(1.5f * unit, .5f)
        rows(count) { row ->
            val y = first + row
            val dy = (y + .5f) / h * 2f - 1f
            for (x in 0 until w) {
                val p = px[row * w + x]
                val dx = (x + .5f) / w * 2f - 1f
                val edge = smoothstep(.25f, 1.9f, dx * dx + dy * dy)
                val k = 1f - vignette * .85f * edge
                val r = (p shr 16 and 255) / 255f * k
                val g = (p shr 8 and 255) / 255f * k
                val b = (p and 255) / 255f * k
                val l = luma(r, g, b)
                // Strongest in midtones, as on film.
                val n = if (grain > 0f) (smoothNoise(x / cell, y / cell) - .5f) * grain * .5f * (.35f + 2.6f * l * (1f - l)) else 0f
                px[row * w + x] = pack(r + n, g + n, b + n)
            }
        }
    }

    // ---- Small helpers ----

    private const val PI = 3.1415927f

    private fun glow(x: Float, y: Float, sx: Float, sy: Float) = exp(-(x * x / (sx * sx) + y * y / (sy * sy)))
    private fun screen(a: Float, b: Float) = 1f - (1f - a) * (1f - clamp(b))
    private fun join(r: Int, g: Int, b: Int) = (255 shl 24) or (r and 0xFF0000) or (g and 0xFF00) or (b and 0xFF)
    private fun luma(r: Float, g: Float, b: Float) = .299f * r + .587f * g + .114f * b
    private fun luma(p: Int) = ((p shr 16 and 255) * .299f + (p shr 8 and 255) * .587f + (p and 255) * .114f) / 255f
    private fun clamp(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v

    private fun read(lut: FloatArray, v: Float): Float {
        val p = clamp(v) * 255f
        val i = min(p.toInt(), 254)
        return lut[i] + (lut[i + 1] - lut[i]) * (p - i)
    }

    private fun smoothstep(a: Float, b: Float, v: Float): Float {
        val t = clamp((v - a) / (b - a))
        return t * t * (3f - 2f * t)
    }

    /** Repeatable noise, so the preview and the export share one pattern. */
    private fun noise(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0xFFFF) / 65535f
    }

    private fun smoothNoise(x: Float, y: Float): Float {
        val i = x.toInt()
        val j = y.toInt()
        val u = x - i
        val v = y - j
        val a = noise(i, j) + (noise(i + 1, j) - noise(i, j)) * u
        val b = noise(i, j + 1) + (noise(i + 1, j + 1) - noise(i, j + 1)) * u
        return a + (b - a) * v
    }

    private fun pack(r: Float, g: Float, b: Float): Int =
        (255 shl 24) or ((clamp(r) * 255f + .5f).toInt() shl 16) or ((clamp(g) * 255f + .5f).toInt() shl 8) or (clamp(b) * 255f + .5f).toInt()

    private inline fun rows(h: Int, crossinline body: (Int) -> Unit) =
        IntStream.range(0, h).parallel().forEach { body(it) }
}
