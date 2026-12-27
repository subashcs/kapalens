package com.kapalens.app.model

import com.kapalens.app.engine.Look
import com.kapalens.app.engine.Mask
import kotlin.math.max
import kotlin.math.min

/** Fractions of the turned and flipped photo. */
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val width get() = right - left
    val height get() = bottom - top

    fun moved(dx: Float, dy: Float): Crop {
        val x = (left + dx).coerceIn(0f, max(1f - width, 0f))
        val y = (top + dy).coerceIn(0f, max(1f - height, 0f))
        return Crop(x, y, min(x + width, 1f), min(y + height, 1f))
    }

    /** Drags one corner to a point. [shape] is width / height in fractions, or null for any shape. */
    fun resized(onLeft: Boolean, onTop: Boolean, x: Float, y: Float, shape: Float?): Crop {
        val ax = if (onLeft) right else left
        val ay = if (onTop) bottom else top
        val roomX = if (onLeft) ax else 1f - ax
        val roomY = if (onTop) ay else 1f - ay
        var w = (if (onLeft) ax - x else x - ax).coerceIn(min(MIN, roomX), roomX)
        var h = (if (onTop) ay - y else y - ay).coerceIn(min(MIN, roomY), roomY)
        if (shape != null) {
            w = max(w, h * shape)
            h = w / shape
            val fit = min(1f, min(roomX / w, roomY / h))
            w *= fit; h *= fit
        }
        return Crop(
            if (onLeft) ax - w else ax, if (onTop) ay - h else ay,
            if (onLeft) ax else ax + w, if (onTop) ay else ay + h,
        )
    }

    companion object {
        const val MIN = .1f
        val FULL = Crop()

        /** The largest centred crop of this shape. */
        fun centred(shape: Float): Crop {
            val w = min(1f, shape)
            val h = min(1f, 1f / shape)
            return Crop((1f - w) / 2f, (1f - h) / 2f, (1f + w) / 2f, (1f + h) / 2f)
        }
    }
}

/** The photo is turned clockwise [turns] times, then mirrored left to right if [flip], then cropped. */
data class Framing(val turns: Int = 0, val flip: Boolean = false, val crop: Crop = Crop.FULL) {
    fun turned() = Framing(
        (turns + if (flip) 3 else 1) % 4, flip,
        crop.run { Crop(1f - bottom, left, 1f - top, right) },
    )
    fun flippedAcross() = Framing(turns, !flip, crop.run { Crop(1f - right, top, 1f - left, bottom) })
    fun flippedDown() = Framing((turns + 2) % 4, !flip, crop.run { Crop(left, 1f - bottom, right, 1f - top) })
}

enum class TextFont(val label: String, val family: String) {
    SANS("Sans", "sans-serif-medium"), SERIF("Serif", "serif"), HEAVY("Heavy", "sans-serif-black"),
    NARROW("Narrow", "sans-serif-condensed"), SCRIPT("Script", "cursive"), TYPED("Typed", "monospace"),
}

enum class TextFinish(val label: String) { PLAIN("Plain"), SHADOW("Shadow"), OUTLINE("Outline"), LABEL("Label") }

/** Centre [x]/[y] are fractions of the finished picture; [size] is letter height over picture width. */
data class TextItem(
    val id: Long, val text: String, val x: Float = .5f, val y: Float = .5f, val size: Float = .09f, val angle: Float = 0f,
    val color: Int = -1, val font: TextFont = TextFont.SANS, val finish: TextFinish = TextFinish.SHADOW,
)

/** [photo] and [overlay] are file names in the draft folder; [aspect] is the untouched photo's. */
data class EditDoc(
    val photo: String? = null,
    val aspect: Float = 1f,
    val framing: Framing = Framing(),
    val look: Look = Look(),
    val overlay: String? = null,
    val texts: List<TextItem> = emptyList(),
    val masks: List<Mask> = emptyList(),
) {
    /** Shape after turning but before cropping. */
    val frameAspect get() = if (framing.turns % 2 == 0) aspect else 1f / aspect
    val files get() = setOfNotNull(photo, overlay)

    fun withFraming(next: Framing) = copy(
        framing = next,
        masks = masks.map { it.mapped(framing.turns, framing.flip, next.turns, next.flip) },
    )
}
