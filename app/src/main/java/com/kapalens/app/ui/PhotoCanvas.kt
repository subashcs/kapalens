package com.kapalens.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kapalens.app.EditorViewModel
import com.kapalens.app.engine.HistogramReading
import com.kapalens.app.model.Crop
import com.kapalens.app.render.PhotoRenderer
import kotlin.math.hypot

/** The photo, with either the crop frame or the text on top. Hold it to see the original. */
@Composable
fun PhotoCanvas(vm: EditorViewModel, shape: Float?, textMode: Boolean, modifier: Modifier, onEditText: (Long) -> Unit) {
    val shown = vm.preview ?: return
    var comparing by remember { mutableStateOf(false) }
    val picture = if (comparing) shown.before else shown.after
    val reading: HistogramReading? = if (comparing) vm.originalReading else vm.editReading
    val image = remember(picture) { picture.asImageBitmap() }
    BoxWithConstraints(modifier) {
        val histSlot = 108.dp
        val aspect = picture.width.toFloat() / picture.height
        val width = minOf((maxWidth - histSlot).coerceAtLeast(0.dp), maxHeight * aspect)
        val height = width / aspect
        // Prefer a centred photo, then slide it left only far enough to clear the graph.
        val left = minOf((maxWidth - width) / 2, (maxWidth - histSlot - width).coerceAtLeast(0.dp))
        val top = (maxHeight - height) / 2
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(left, top).size(width, height)) {
                Image(image, if (comparing) "Original photo" else "Your edited photo", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                if (vm.showClipMarks) ClipMarks(reading)
                when {
                    shown.whole && vm.cropping -> CropFrame(vm, shape)
                    shown.whole -> Unit
                    else -> TextLayer(vm, textMode, comparing, { comparing = it }, onEditText)
                }
            }
            Column(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp), horizontalAlignment = Alignment.End) {
                HistogramGraph(reading)
                ClipToggle(vm.showClipMarks, { vm.showClipMarks = !vm.showClipMarks }, Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun TextLayer(
    vm: EditorViewModel, textMode: Boolean, comparing: Boolean, compare: (Boolean) -> Unit, onEditText: (Long) -> Unit,
) {
    val edit by rememberUpdatedState(onEditText)
    val gestures = if (textMode) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val at = down.position
            val hit = vm.doc.texts.lastOrNull { PhotoRenderer.hit(it, w, h, at.x, at.y, 10.dp.toPx()) }
            // With words selected, a pinch can start anywhere, since small text is hard to pinch.
            var target = hit?.id
            var moving = false
            var travelled = Offset.Zero
            while (true) {
                val event = awaitPointerEvent()
                val fingers = event.changes.count { it.pressed }
                if (fingers == 0) break
                if (target == null && fingers > 1) target = vm.selectedText
                val pan = event.calculatePan()
                val zoom = event.calculateZoom()
                travelled += pan
                if (!moving && target != null && (travelled.getDistance() > viewConfiguration.touchSlop || fingers > 1)) {
                    moving = true
                    vm.selectedText = target
                    vm.checkpoint()
                }
                if (!moving) continue
                vm.doc.texts.find { it.id == target }?.let { t ->
                    vm.setText(t.copy(
                        x = (t.x + pan.x / w).coerceIn(0f, 1f), y = (t.y + pan.y / h).coerceIn(0f, 1f),
                        size = (t.size * zoom).coerceIn(TEXT_MIN, TEXT_MAX), angle = t.angle + event.calculateRotation(),
                    ))
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
            if (!moving) when {
                hit == null -> vm.selectedText = null
                vm.selectedText == hit.id -> edit(hit.id)
                else -> vm.selectedText = hit.id
            }
        }
    } else Modifier.pointerInput(Unit) {
        detectTapGestures(onPress = { compare(true); try { tryAwaitRelease() } finally { compare(false) } })
    }
    Canvas(Modifier.fillMaxSize().then(gestures)) {
        if (comparing) return@Canvas
        drawIntoCanvas { PhotoRenderer.drawTexts(it.nativeCanvas, size.width, size.height, vm.doc.texts) }
        if (textMode) vm.doc.texts.find { it.id == vm.selectedText }?.let { t ->
            val (hw, hh) = PhotoRenderer.halfSize(t, size.width)
            val c = Offset(t.x * size.width, t.y * size.height)
            rotate(t.angle, c) { drawRect(Safelight, c - Offset(hw, hh), Size(hw * 2, hh * 2), style = Stroke(1.5.dp.toPx())) }
        }
    }
}

const val TEXT_MIN = .025f
const val TEXT_MAX = .4f

@Composable
private fun CropFrame(vm: EditorViewModel, shape: Float?) {
    val ratio by rememberUpdatedState(shape)
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = "Crop frame. Drag a corner to resize or the middle to move." }
            .pointerInput(Unit) {
                var corner: Pair<Boolean, Boolean>? = null
                var inside = false
                detectDragGestures(
                    onDragStart = { p ->
                        val c = vm.doc.framing.crop
                        val nearest = listOf(true to true, false to true, true to false, false to false).map { (l, t) ->
                            (l to t) to hypot(p.x - (if (l) c.left else c.right) * size.width, p.y - (if (t) c.top else c.bottom) * size.height)
                        }.minBy { it.second }
                        corner = nearest.first.takeIf { nearest.second < 40.dp.toPx() }
                        inside = p.x / size.width in c.left..c.right && p.y / size.height in c.top..c.bottom
                        if (corner != null || inside) vm.checkpoint()
                    },
                ) { change, drag ->
                    change.consume()
                    val f = vm.doc.framing
                    val grabbed = corner
                    val next = when {
                        grabbed != null -> f.crop.resized(grabbed.first, grabbed.second, change.position.x / size.width, change.position.y / size.height, ratio)
                        inside -> f.crop.moved(drag.x / size.width, drag.y / size.height)
                        else -> return@detectDragGestures
                    }
                    vm.setFraming(f.copy(crop = next))
                }
            },
    ) {
        val c: Crop = vm.doc.framing.crop
        val l = c.left * size.width; val t = c.top * size.height
        val r = c.right * size.width; val b = c.bottom * size.height
        val shade = Color(0xB3000000)
        drawRect(shade, Offset.Zero, Size(size.width, t))
        drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
        drawRect(shade, Offset(0f, t), Size(l, b - t))
        drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
        val thin = 1.dp.toPx()
        for (i in 1..2) {
            val x = l + (r - l) * i / 3
            val y = t + (b - t) * i / 3
            drawLine(Color(0x80FFFFFF), Offset(x, t), Offset(x, b), thin)
            drawLine(Color(0x80FFFFFF), Offset(l, y), Offset(r, y), thin)
        }
        drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(thin))
        val arm = minOf(20.dp.toPx(), (r - l) / 2, (b - t) / 2)
        val thick = 4.dp.toPx()
        for ((x, sx) in listOf(l to 1f, r to -1f)) for ((y, sy) in listOf(t to 1f, b to -1f)) {
            drawLine(Safelight, Offset(x - sx * thick / 2, y), Offset(x + sx * arm, y), thick)
            drawLine(Safelight, Offset(x, y - sy * thick / 2), Offset(x, y + sy * arm), thick)
        }
    }
}
