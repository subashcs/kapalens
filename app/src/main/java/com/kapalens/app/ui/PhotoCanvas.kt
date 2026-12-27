package com.kapalens.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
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
import com.kapalens.app.engine.Mask
import com.kapalens.app.engine.MaskKind
import com.kapalens.app.engine.Pt
import com.kapalens.app.engine.hitMask
import com.kapalens.app.model.Crop
import com.kapalens.app.render.PhotoRenderer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The photo, with either the crop frame or the text on top. Hold it to see the original. */
@Composable
fun PhotoCanvas(
    vm: EditorViewModel, shape: Float?, textMode: Boolean, localMode: Boolean, modifier: Modifier, onEditText: (Long) -> Unit,
) {
    val shown = vm.preview ?: return
    var comparing by remember { mutableStateOf(false) }
    val picture = if (comparing) shown.before else shown.after
    val reading: HistogramReading? = if (comparing) vm.originalReading else vm.editReading
    val image = remember(picture) { picture.asImageBitmap() }
    BoxWithConstraints(modifier) {
        val aspect = picture.width.toFloat() / picture.height
        val width = minOf(maxWidth, maxHeight * aspect)
        val height = width / aspect
        val left = (maxWidth - width) / 2
        val top = (maxHeight - height) / 2
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(left, top).size(width, height)) {
                Image(image, if (comparing) "Original photo" else "Your edited photo", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                if (vm.showClipMarks) ClipMarks(reading)
                if (vm.showHistogram) HistogramGraph(
                    reading,
                    Modifier.align(if (vm.cropping) Alignment.TopCenter else Alignment.TopEnd).padding(6.dp),
                )
                when {
                    shown.whole && vm.cropping -> CropFrame(vm, shape)
                    localMode -> LocalLayer(vm, comparing) { comparing = it }
                    shown.whole -> Unit
                    else -> {
                        TextLayer(vm, textMode, comparing, onEditText)
                        if (!textMode) CompareSwipeLayer(vm) { comparing = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextLayer(
    vm: EditorViewModel, textMode: Boolean, comparing: Boolean, onEditText: (Long) -> Unit,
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
    } else Modifier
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

/** Hold to see the original. A sideways slide opens the photo to the left or right. */
@Composable
private fun CompareSwipeLayer(vm: EditorViewModel, compare: (Boolean) -> Unit) {
    val compareNow by rememberUpdatedState(compare)
    val openNext by rememberUpdatedState<(Int) -> Unit> { vm.openNeighbour(it) }
    val canSwipe = vm.batch.photos.count { it.photo != null } > 1
    Box(
        Modifier.fillMaxSize()
            .semantics {
                contentDescription = if (canSwipe) "Hold to compare. Swipe to change photo." else "Hold to compare."
            }
            .pointerInput(canSwipe) {
                val slop = viewConfiguration.touchSlop
                val threshold = 56.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var dx = 0f
                    var dy = 0f
                    var swiping = false
                    compareNow(true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            dx += change.position.x - change.previousPosition.x
                            dy += change.position.y - change.previousPosition.y
                            if (canSwipe && !swiping && hypot(dx, dy) > slop && abs(dx) > abs(dy)) {
                                swiping = true
                                compareNow(false)
                            }
                            if (swiping) change.consume()
                        }
                    } finally {
                        compareNow(false)
                    }
                    if (swiping && abs(dx) >= threshold) openNext(if (dx < 0f) 1 else -1)
                }
            },
    )
}

const val TEXT_MIN = .025f
const val TEXT_MAX = .4f

@Composable
private fun LocalLayer(vm: EditorViewModel, comparing: Boolean, compare: (Boolean) -> Unit) {
    val compareNow by rememberUpdatedState(compare)
    var draft by remember { mutableStateOf<Mask?>(null) }
    val crop = if (vm.cropping || vm.preview?.whole == true) Crop.FULL else vm.doc.framing.crop
    Canvas(
        Modifier.fillMaxSize()
            .semantics { contentDescription = "Local shapes. Drag to draw. Hold to compare." }
            .pointerInput(vm.maskKind, crop) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    fun turned(p: Offset) = Offset(
                        crop.left + p.x / w * crop.width,
                        crop.top + p.y / h * crop.height,
                    )
                    val start = turned(down.position)
                    val slack = 28.dp.toPx() / min(w, h)
                    val selected = vm.doc.masks.find { it.id == vm.selectedMask }
                    val corner = selected?.let { m ->
                        listOf(true to true, false to true, true to false, false to false).map { (l, t) ->
                            (l to t) to hypot(
                                down.position.x - pictureX(if (l) m.left else m.right, crop, w),
                                down.position.y - pictureY(if (t) m.top else m.bottom, crop, h),
                            )
                        }.minBy { it.second }.takeIf { it.second < 40.dp.toPx() }?.first
                    }
                    val hit = vm.doc.masks.lastOrNull { hitMask(it, start.x, start.y, slack) }
                    var mode = when {
                        corner != null -> 1
                        selected != null && hitMask(selected, start.x, start.y, 0f) -> 2
                        hit != null -> 3
                        else -> 4
                    }
                    var moving = false
                    var held = false
                    var last = start
                    val stroke = mutableListOf(Pt(start.x, start.y))
                    val began = System.currentTimeMillis()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val now = turned(change.position)
                            val dist = hypot(change.position.x - down.position.x, change.position.y - down.position.y)
                            if (!moving && dist > viewConfiguration.touchSlop) {
                                moving = true
                                held = false
                                compareNow(false)
                                vm.checkpoint()
                                if (mode == 3 && hit != null) {
                                    vm.selectedMask = hit.id
                                    mode = 2
                                }
                            }
                            if (!moving && !held && System.currentTimeMillis() - began > 180) {
                                held = true
                                compareNow(true)
                            }
                            if (moving && !held) {
                                when (mode) {
                                    1 -> vm.doc.masks.find { it.id == vm.selectedMask }?.let {
                                        vm.setMask(it.resized(corner!!.first, corner.second, now.x, now.y))
                                    }
                                    2 -> vm.doc.masks.find { it.id == vm.selectedMask }?.let {
                                        vm.setMask(it.moved(now.x - last.x, now.y - last.y))
                                    }
                                    4 -> if (vm.doc.masks.size < Mask.LIMIT) {
                                        if (vm.maskKind == MaskKind.FREE) {
                                            stroke += Pt(now.x, now.y)
                                            draft = Mask.liveFree(stroke)
                                        } else draft = Mask.drawn(0, vm.maskKind, start.x, start.y, now.x, now.y)
                                            ?: Mask(0, vm.maskKind, min(start.x, now.x), min(start.y, now.y), max(start.x, now.x), max(start.y, now.y))
                                    }
                                }
                                last = now
                                change.consume()
                            }
                            if (!change.pressed) break
                        }
                    } finally {
                        compareNow(false)
                        // Commit here so a cancelled drag still keeps a finished shape.
                        if (moving && mode == 4) {
                            val drawn = if (vm.maskKind == MaskKind.FREE) Mask.drawnFree(vm.nextMaskId(), stroke)
                            else draft?.let { Mask.drawn(vm.nextMaskId(), vm.maskKind, it.left, it.top, it.right, it.bottom) }
                            if (drawn != null) vm.addMask(drawn)
                            else if (vm.doc.masks.size >= Mask.LIMIT) vm.message = "A photo holds 8 local shapes."
                        } else if (!moving && !held) {
                            vm.selectedMask = hit?.id
                        }
                        draft = null
                    }
                }
            },
    ) {
        if (comparing) return@Canvas
        val shownMasks = vm.doc.masks.map { it to it.inPicture(crop.left, crop.top, crop.width, crop.height) }
        val selected = shownMasks.find { it.first.id == vm.selectedMask }
        selected?.second?.let { wash(it) }
        shownMasks.forEach { (mask, picture) ->
            outline(picture, mask.id == vm.selectedMask)
        }
        draft?.inPicture(crop.left, crop.top, crop.width, crop.height)?.let { outline(it, true, close = it.kind != MaskKind.FREE) }
    }
}

private fun pictureX(u: Float, crop: Crop, w: Float) = (u - crop.left) / crop.width * w
private fun pictureY(v: Float, crop: Crop, h: Float) = (v - crop.top) / crop.height * h

private fun androidx.compose.ui.graphics.drawscope.DrawScope.outline(mask: Mask, selected: Boolean, close: Boolean = true) {
    val l = mask.left * size.width
    val t = mask.top * size.height
    val r = mask.right * size.width
    val b = mask.bottom * size.height
    val color = if (selected) Safelight else Color(0xCCF1F2F2)
    val stroke = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx())
    when (mask.kind) {
        MaskKind.OVAL -> drawOval(color, Offset(l, t), Size(r - l, b - t), style = stroke)
        MaskKind.RECT -> drawRect(color, Offset(l, t), Size(r - l, b - t), style = stroke)
        MaskKind.FREE -> pathOf(mask, close)?.let { drawPath(it, color, style = stroke) }
    }
    if (!selected) return
    val arm = minOf(16.dp.toPx(), (r - l) / 2, (b - t) / 2)
    val thick = 3.dp.toPx()
    for ((x, sx) in listOf(l to 1f, r to -1f)) for ((y, sy) in listOf(t to 1f, b to -1f)) {
        drawLine(Safelight, Offset(x - sx * thick / 2, y), Offset(x + sx * arm, y), thick)
        drawLine(Safelight, Offset(x, y - sy * thick / 2), Offset(x, y + sy * arm), thick)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.wash(mask: Mask) {
    val paint = Safelight.copy(alpha = 0.12f)
    val l = mask.left * size.width
    val t = mask.top * size.height
    val box = Size((mask.right - mask.left) * size.width, (mask.bottom - mask.top) * size.height)
    if (!mask.invert) {
        when (mask.kind) {
            MaskKind.OVAL -> drawOval(paint, Offset(l, t), box)
            MaskKind.RECT -> drawRect(paint, Offset(l, t), box)
            MaskKind.FREE -> pathOf(mask, close = true)?.let { drawPath(it, paint) }
        }
        return
    }
    val path = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
        when (mask.kind) {
            MaskKind.OVAL -> addOval(androidx.compose.ui.geometry.Rect(l, t, l + box.width, t + box.height))
            MaskKind.RECT -> addRect(androidx.compose.ui.geometry.Rect(l, t, l + box.width, t + box.height))
            MaskKind.FREE -> pathOf(mask, close = true)?.let { addPath(it) }
        }
    }
    drawPath(path, paint)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.pathOf(mask: Mask, close: Boolean): Path? {
    if (mask.points.size < 2) return null
    return Path().apply {
        moveTo(mask.points[0].x * size.width, mask.points[0].y * size.height)
        for (i in 1 until mask.points.size) lineTo(mask.points[i].x * size.width, mask.points[i].y * size.height)
        if (close && mask.points.size >= 3) close()
    }
}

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
