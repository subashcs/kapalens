package com.pagetoon.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pagetoon.app.EditorViewModel
import com.pagetoon.app.model.Bubble
import com.pagetoon.app.model.PAGE_WIDTH
import com.pagetoon.app.model.moved
import com.pagetoon.app.render.PageRenderer
import kotlin.math.hypot

private enum class Grab { BODY, TAIL, SIZE }

/** The page itself. Drag lettering to move it; drag or pinch a panel to frame its photo. */
@Composable
fun PageCanvas(
    vm: EditorViewModel, showOriginal: Boolean, modifier: Modifier,
    onPanelTap: (Int) -> Unit, onEditBubble: (Long) -> Unit,
) {
    val panelTap by rememberUpdatedState(onPanelTap)
    val editBubble by rememberUpdatedState(onEditBubble)
    BoxWithConstraints(modifier, Alignment.Center) {
        val aspect = PAGE_WIDTH / vm.doc.pageHeight
        val width = minOf(maxWidth, maxHeight * aspect)
        Canvas(
            Modifier.size(width, width / aspect).shadow(6.dp)
                .semantics { contentDescription = "Comic page, ${vm.doc.layout.label} layout, ${vm.doc.style.label} style" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val scale = PAGE_WIDTH / size.width
                        val start = down.position * scale
                        val reach = 26.dp.toPx() * scale
                        val doc = vm.doc
                        fun near(x: Float, y: Float) = hypot(start.x - x, start.y - y) < reach

                        val chosen = doc.bubbles.find { it.id == vm.selectedBubble }
                        var grab = Grab.BODY
                        var target: Bubble? = null
                        if (chosen != null) {
                            val b = PageRenderer.bounds(chosen)
                            if (near(b.right, b.bottom)) { target = chosen; grab = Grab.SIZE }
                            else if (chosen.type.hasTail && near(chosen.tailX, chosen.tailY)) { target = chosen; grab = Grab.TAIL }
                        }
                        if (target == null) target = doc.bubbles.lastOrNull { PageRenderer.bounds(it).contains(start.x, start.y) }
                        val boxes = doc.panelBoxes()
                        val panel = boxes.indexOfFirst { it.contains(start.x, start.y) }

                        var moving = false
                        var travelled = Offset.Zero
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            travelled += pan
                            if (!moving && (travelled.getDistance() > viewConfiguration.touchSlop || zoom != 1f)) {
                                moving = true
                                if (target != null) vm.selectedBubble = target.id
                                if (target != null || (panel >= 0 && doc.panels[panel].photo != null)) vm.checkpoint()
                            }
                            if (!moving) continue
                            val d = pan * scale
                            val bubble = target?.let { t -> vm.doc.bubbles.find { it.id == t.id } }
                            if (bubble != null) {
                                vm.setBubble(bubble.drag(grab, d, event.changes.first().position * scale, vm.doc.pageHeight))
                            } else if (panel >= 0 && vm.doc.panels[panel].photo != null) {
                                vm.setPanel(panel, vm.doc.panels[panel].moved(boxes[panel], d.x, d.y, zoom))
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        if (!moving) when {
                            target != null && vm.selectedBubble == target.id && grab == Grab.BODY -> editBubble(target.id)
                            target != null -> vm.selectedBubble = target.id
                            vm.selectedBubble != null -> vm.selectedBubble = null
                            panel >= 0 -> panelTap(panel)
                        }
                    }
                },
        ) {
            val doc = vm.doc
            drawIntoCanvas { c ->
                PageRenderer.draw(c.nativeCanvas, size.width, doc) { i ->
                    doc.panels[i].photo?.let { if (showOriginal) vm.originals[it] else vm.filtered[it] ?: vm.originals[it] }
                }
            }
            val s = size.width / PAGE_WIDTH
            doc.panelBoxes().forEachIndexed { i, b ->
                if (doc.panels[i].photo == null) plus(Offset((b.left + b.right) / 2 * s, (b.top + b.bottom) / 2 * s))
            }
            doc.bubbles.find { it.id == vm.selectedBubble }?.let { handles(it, s) }
        }
    }
}

private fun Bubble.drag(grab: Grab, d: Offset, at: Offset, pageHeight: Float): Bubble = when (grab) {
    Grab.BODY -> {
        // The tail travels with the balloon; its centre may not leave the page.
        val nx = (x + d.x).coerceIn(0f, PAGE_WIDTH)
        val ny = (y + d.y).coerceIn(0f, pageHeight)
        copy(x = nx, y = ny, tailX = tailX + nx - x, tailY = tailY + ny - y)
    }
    Grab.TAIL -> copy(tailX = at.x.coerceIn(0f, PAGE_WIDTH), tailY = at.y.coerceIn(0f, pageHeight))
    Grab.SIZE -> {
        val b = PageRenderer.bounds(this)
        val now = hypot(b.right - x, b.bottom - y)
        val want = hypot(b.right + d.x - x, b.bottom + d.y - y)
        copy(size = (size * want / now).coerceIn(.45f, 3.5f))
    }
}

private fun DrawScope.plus(c: Offset) {
    drawCircle(Red, 24.dp.toPx(), c)
    val r = 9.dp.toPx()
    drawLine(Color.White, c - Offset(r, 0f), c + Offset(r, 0f), 3.dp.toPx())
    drawLine(Color.White, c - Offset(0f, r), c + Offset(0f, r), 3.dp.toPx())
}

private fun DrawScope.handles(b: Bubble, s: Float) {
    val box = PageRenderer.bounds(b)
    val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    drawRect(Red, Offset(box.left * s, box.top * s), Size(box.width * s, box.height * s), style = Stroke(1.5.dp.toPx(), pathEffect = dash))
    fun knob(x: Float, y: Float, fill: Color) {
        drawCircle(Color.White, 10.dp.toPx(), Offset(x * s, y * s))
        drawCircle(fill, 7.5.dp.toPx(), Offset(x * s, y * s))
    }
    knob(box.right, box.bottom, Red)
    if (b.type.hasTail) knob(b.tailX, b.tailY, Color(0xFF1D4E89))
}
