package com.pagetoon.app.model

import com.pagetoon.app.engine.Adjust
import com.pagetoon.app.engine.ComicStyle
import kotlin.math.max

/** Pages are always 1000 units wide, so positions do not depend on screen or export size. */
const val PAGE_WIDTH = 1000f
const val MAX_PANELS = 4

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
}

/** [cells] are fractions of the page; [aspect] is width / height, or null to follow the photo. */
enum class PageLayout(val label: String, val aspect: Float?, val cells: List<Box>) {
    SINGLE("Single", null, listOf(Box(0f, 0f, 1f, 1f))),
    DUO_STACK("Two rows", .8f, listOf(Box(0f, 0f, 1f, .5f), Box(0f, .5f, 1f, 1f))),
    DUO_SIDE("Side by side", 1.25f, listOf(Box(0f, 0f, .5f, 1f), Box(.5f, 0f, 1f, 1f))),
    TRIO("Splash", .8f, listOf(Box(0f, 0f, 1f, .56f), Box(0f, .56f, .5f, 1f), Box(.5f, .56f, 1f, 1f))),
    STORY("Story", .5625f, listOf(Box(0f, 0f, 1f, .34f), Box(0f, .34f, 1f, .67f), Box(0f, .67f, 1f, 1f))),
    GRID("Grid", 1f, listOf(Box(0f, 0f, .5f, .5f), Box(.5f, 0f, 1f, .5f), Box(0f, .5f, .5f, 1f), Box(.5f, .5f, 1f, 1f)));

    companion object {
        fun forPhotos(count: Int) = when (count) {
            0, 1 -> SINGLE
            2 -> DUO_STACK
            3 -> TRIO
            else -> GRID
        }
    }
}

/** [photo] is a file name in the draft folder. [dx]/[dy] are fractions of the panel. */
data class Panel(
    val photo: String? = null,
    val photoAspect: Float = 1f,
    val zoom: Float = 1f,
    val dx: Float = 0f,
    val dy: Float = 0f,
)

enum class BubbleType(val label: String, val sample: String) {
    SPEECH("Speech", "Say something!"),
    THOUGHT("Thought", "Hmm..."),
    SHOUT("Shout", "WATCH OUT!"),
    CAPTION("Caption", "Meanwhile..."),
    SOUND("Sound", "POW!");

    val hasTail get() = this == SPEECH || this == THOUGHT
}

/** Centre and tail tip are in page units. */
data class Bubble(
    val id: Long, val type: BubbleType, val text: String,
    val x: Float, val y: Float, val size: Float = 1f, val tailX: Float, val tailY: Float,
)

data class ComicDoc(
    val layout: PageLayout = PageLayout.SINGLE,
    val panels: List<Panel> = List(MAX_PANELS) { Panel() },
    val style: ComicStyle = ComicStyle.CLASSIC,
    val adjust: Adjust = ComicStyle.CLASSIC.defaults,
    val bubbles: List<Bubble> = emptyList(),
) {
    val hasPhotos get() = panels.any { it.photo != null }
    val pageHeight: Float
        get() = PAGE_WIDTH / (layout.aspect ?: panels[0].photoAspect.coerceIn(.5f, 2f))

    fun panelBoxes(): List<Box> {
        val margin = 22f
        val gap = 8f
        val w = PAGE_WIDTH - 2 * margin
        val h = pageHeight - 2 * margin
        return layout.cells.map {
            Box(
                margin + it.left * w + if (it.left > 0f) gap else 0f,
                margin + it.top * h + if (it.top > 0f) gap else 0f,
                margin + it.right * w - if (it.right < 1f) gap else 0f,
                margin + it.bottom * h - if (it.bottom < 1f) gap else 0f,
            )
        }
    }
}

/** Where a photo sits inside its panel: always covering it, with no blank edges. */
fun Panel.placeIn(box: Box): Box {
    val h0 = max(box.height, box.width / photoAspect)
    val h = h0 * zoom
    val w = h * photoAspect
    val left = ((box.width - w) / 2f + dx * box.width).coerceIn(minOf(box.width - w, 0f), 0f)
    val top = ((box.height - h) / 2f + dy * box.height).coerceIn(minOf(box.height - h, 0f), 0f)
    return Box(box.left + left, box.top + top, box.left + left + w, box.top + top + h)
}

/** Applies a gesture and drops any movement past the photo's edge, so dragging back responds at once. */
fun Panel.moved(box: Box, panX: Float, panY: Float, zoomBy: Float): Panel {
    val next = copy(zoom = (zoom * zoomBy).coerceIn(1f, 5f), dx = dx + panX / box.width, dy = dy + panY / box.height)
    val at = next.placeIn(box)
    return next.copy(
        dx = (at.left - box.left - (box.width - at.width) / 2f) / box.width,
        dy = (at.top - box.top - (box.height - at.height) / 2f) / box.height,
    )
}
