package com.kapalens.app.engine

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class MaskKind(val label: String) { OVAL("Oval"), RECT("Rectangle"), FREE("Freehand") }

/** Box edges are fractions of the turned and flipped photo, before cropping. */
data class Mask(
    val id: Long,
    val kind: MaskKind = MaskKind.OVAL,
    val left: Float = .3f,
    val top: Float = .3f,
    val right: Float = .7f,
    val bottom: Float = .7f,
    val feather: Float = .2f,
    val invert: Boolean = false,
    val look: Look = Look(),
    val points: List<Pt> = emptyList(),
) {
    val width get() = right - left
    val height get() = bottom - top

    fun moved(dx: Float, dy: Float): Mask {
        val x = (left + dx).coerceIn(0f, max(1f - width, 0f))
        val y = (top + dy).coerceIn(0f, max(1f - height, 0f))
        val mx = x - left
        val my = y - top
        return copy(
            left = x, top = y, right = min(x + width, 1f), bottom = min(y + height, 1f),
            points = if (kind == MaskKind.FREE) points.map { Pt(it.x + mx, it.y + my) } else points,
        )
    }

    fun resized(onLeft: Boolean, onTop: Boolean, x: Float, y: Float): Mask {
        val ax = if (onLeft) right else left
        val ay = if (onTop) bottom else top
        val roomX = if (onLeft) ax else 1f - ax
        val roomY = if (onTop) ay else 1f - ay
        val w = (if (onLeft) ax - x else x - ax).coerceIn(min(MIN, roomX), roomX)
        val h = (if (onTop) ay - y else y - ay).coerceIn(min(MIN, roomY), roomY)
        val next = copy(
            left = if (onLeft) ax - w else ax, top = if (onTop) ay - h else ay,
            right = if (onLeft) ax else ax + w, bottom = if (onTop) ay else ay + h,
        )
        if (kind != MaskKind.FREE || points.isEmpty()) return next
        val sx = if (width > 1e-5f) next.width / width else 1f
        val sy = if (height > 1e-5f) next.height / height else 1f
        return next.copy(points = points.map { Pt(next.left + (it.x - left) * sx, next.top + (it.y - top) * sy) })
    }

    /** Coverage in the turned photo, `0f..1f`. */
    fun coverage(u: Float, v: Float): Float {
        val inside = when (kind) {
            MaskKind.RECT -> rectCoverage(u, v)
            MaskKind.OVAL -> ovalCoverage(u, v)
            MaskKind.FREE -> freeCoverage(u, v)
        }
        return if (invert) 1f - inside else inside
    }

    /** Maps this box from one framing’s turned space into another’s. Crop is ignored. */
    fun mapped(fromTurns: Int, fromFlip: Boolean, toTurns: Int, toFlip: Boolean): Mask {
        if (fromTurns % 4 == toTurns % 4 && fromFlip == toFlip) return this
        if (kind == MaskKind.FREE && points.isNotEmpty()) {
            val mapped = points.map {
                val p = mapPoint(it.x, it.y, fromTurns, fromFlip, toTurns, toFlip)
                Pt(p.first, p.second)
            }
            return boxed(mapped)
        }
        val corners = listOf(left to top, right to top, left to bottom, right to bottom)
            .map { mapPoint(it.first, it.second, fromTurns, fromFlip, toTurns, toFlip) }
        return copy(
            left = corners.minOf { it.first },
            top = corners.minOf { it.second },
            right = corners.maxOf { it.first },
            bottom = corners.maxOf { it.second },
        )
    }

    /** Box in the current cropped picture, as fractions of that picture. */
    fun inPicture(cropLeft: Float, cropTop: Float, cropWidth: Float, cropHeight: Float): Mask {
        val w = max(cropWidth, 1e-4f)
        val h = max(cropHeight, 1e-4f)
        return copy(
            left = (left - cropLeft) / w,
            top = (top - cropTop) / h,
            right = (right - cropLeft) / w,
            bottom = (bottom - cropTop) / h,
            points = if (kind == MaskKind.FREE) points.map { Pt((it.x - cropLeft) / w, (it.y - cropTop) / h) } else points,
        )
    }

    fun localLook(): Look {
        val tonal = Adjust(Adj.entries.map { if (it in TONAL) look.adjust[it] else 0f })
        return Look(filter = look.filter, strength = look.strength, adjust = tonal)
    }

    fun hasLocalGrade(): Boolean {
        val local = localLook()
        return (local.filter != PhotoFilter.NONE && local.strength > 0f) || local.adjust.values.any { it != 0f }
    }

    private fun boxed(mapped: List<Pt>) = copy(
        left = mapped.minOf { it.x },
        top = mapped.minOf { it.y },
        right = mapped.maxOf { it.x },
        bottom = mapped.maxOf { it.y },
        points = mapped,
    )

    private fun rectCoverage(u: Float, v: Float): Float {
        val dx = min(u - left, right - u)
        val dy = min(v - top, bottom - v)
        val d = min(dx, dy)
        if (d <= 0f) return 0f
        val f = featherWidth()
        return if (f <= 1e-5f) 1f else smooth(d / f)
    }

    private fun ovalCoverage(u: Float, v: Float): Float {
        val hw = max(width / 2f, 1e-4f)
        val hh = max(height / 2f, 1e-4f)
        val nx = (u - (left + right) / 2f) / hw
        val ny = (v - (top + bottom) / 2f) / hh
        val r = sqrt(nx * nx + ny * ny)
        if (r >= 1f) return 0f
        val f = feather.coerceIn(0f, 1f)
        if (f <= 1e-5f) return 1f
        val inner = 1f - f
        return if (r <= inner) 1f else smooth((1f - r) / f)
    }

    private fun freeCoverage(u: Float, v: Float): Float {
        if (points.size < 3) return 0f
        if (u < left || u > right || v < top || v > bottom) return 0f
        if (!inside(u, v)) return 0f
        val f = featherWidth()
        if (f <= 1e-5f) return 1f
        return smooth(edgeDistance(u, v) / f)
    }

    private fun inside(u: Float, v: Float): Boolean {
        var hit = false
        var j = points.lastIndex
        for (i in points.indices) {
            val a = points[i]
            val b = points[j]
            if ((a.y > v) != (b.y > v) && u < (b.x - a.x) * (v - a.y) / (b.y - a.y + 1e-12f) + a.x) hit = !hit
            j = i
        }
        return hit
    }

    private fun edgeDistance(u: Float, v: Float): Float {
        var best = Float.POSITIVE_INFINITY
        var j = points.lastIndex
        for (i in points.indices) {
            best = min(best, segmentDistance(u, v, points[j], points[i]))
            j = i
        }
        return best
    }

    private fun featherWidth() = feather.coerceIn(0f, 1f) * min(width, height) * .5f

    companion object {
        const val MIN = .04f
        const val LIMIT = 8
        const val PATH_STEP = .008f
        const val PATH_MAX = 96
        val TONAL = setOf(
            Adj.EXPOSURE, Adj.CONTRAST, Adj.HIGHLIGHTS, Adj.SHADOWS,
            Adj.WARMTH, Adj.TINT, Adj.SATURATION, Adj.FADE,
        )

        fun drawn(id: Long, kind: MaskKind, x0: Float, y0: Float, x1: Float, y1: Float): Mask? {
            if (kind == MaskKind.FREE) return null
            val left = min(x0, x1).coerceIn(0f, 1f)
            val top = min(y0, y1).coerceIn(0f, 1f)
            val right = max(x0, x1).coerceIn(0f, 1f)
            val bottom = max(y0, y1).coerceIn(0f, 1f)
            if (right - left < MIN || bottom - top < MIN) return null
            return Mask(id, kind, left, top, right, bottom)
        }

        fun liveFree(path: List<Pt>): Mask? {
            val pts = simplify(path)
            if (pts.isEmpty()) return null
            return Mask(
                0, MaskKind.FREE,
                pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y },
                points = pts,
            )
        }

        fun drawnFree(id: Long, path: List<Pt>): Mask? {
            val live = liveFree(path) ?: return null
            if (live.points.size < 3 || live.width < MIN || live.height < MIN) return null
            return live.copy(id = id)
        }

        fun simplify(path: List<Pt>): List<Pt> {
            if (path.isEmpty()) return emptyList()
            val out = mutableListOf(path.first().clamped())
            for (p in path.drop(1)) {
                val c = p.clamped()
                val last = out.last()
                if (hypot(c.x - last.x, c.y - last.y) >= PATH_STEP) out += c
            }
            val end = path.last().clamped()
            if (out.last() != end) out += end
            while (out.size > PATH_MAX) {
                val slim = mutableListOf(out.first())
                for (i in 1 until out.lastIndex) if (i % 2 == 0) slim += out[i]
                slim += out.last()
                if (slim.size == out.size) break
                out.clear()
                out.addAll(slim)
            }
            return out
        }
    }
}

private fun Pt.clamped() = Pt(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))

private fun segmentDistance(u: Float, v: Float, a: Pt, b: Pt): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len = dx * dx + dy * dy
    val t = if (len <= 1e-12f) 0f else (((u - a.x) * dx + (v - a.y) * dy) / len).coerceIn(0f, 1f)
    return hypot(u - (a.x + t * dx), v - (a.y + t * dy))
}

private fun smooth(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** Turned-and-flipped point, matching `Framing`: turn clockwise, then mirror across if flipped. */
internal fun mapPoint(
    u: Float, v: Float, fromTurns: Int, fromFlip: Boolean, toTurns: Int, toFlip: Boolean,
): Pair<Float, Float> {
    var x = u
    var y = v
    if (fromFlip) x = 1f - x
    repeat(fromTurns % 4) {
        val nx = y
        val ny = 1f - x
        x = nx
        y = ny
    }
    repeat(toTurns % 4) {
        val nx = 1f - y
        val ny = x
        x = nx
        y = ny
    }
    if (toFlip) x = 1f - x
    return x to y
}

fun hitMask(mask: Mask, u: Float, v: Float, slack: Float): Boolean =
    u in (mask.left - slack)..(mask.right + slack) && v in (mask.top - slack)..(mask.bottom + slack)
