package com.kapalens.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kapalens.app.EditorViewModel
import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Adjust
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Blend
import com.kapalens.app.engine.Channel
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Hsl
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.engine.Pt
import com.kapalens.app.engine.Mask
import com.kapalens.app.engine.MaskKind
import com.kapalens.app.engine.STRAIGHT
import com.kapalens.app.model.Crop
import com.kapalens.app.model.EditDoc
import com.kapalens.app.model.Framing
import com.kapalens.app.model.LookField
import com.kapalens.app.model.TextFinish
import com.kapalens.app.model.TextFont
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class Ratio(val label: String, private val value: Float?) {
    FREE("Free", null), ORIGINAL("Original", 0f), SQUARE("1:1", 1f), PORTRAIT("4:5", .8f), CLASSIC("3:4", .75f),
    STORY("9:16", .5625f), WIDE("16:9", 16f / 9f), PHOTO("3:2", 1.5f);

    /** Width / height as fractions of the photo, or null for any shape. */
    fun shape(doc: EditDoc): Float? = value?.let { if (it == 0f) 1f else it / doc.frameAspect }
}

// ---- Shared pieces ----

@Composable
private fun Strip(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content,
)

/** [mark] shows that this choice has been changed from its default. */
@Composable
private fun Chip(label: String, on: Boolean, mark: Boolean = false, click: () -> Unit) = Row(
    Modifier.height(44.dp).clip(RoundedCornerShape(6.dp)).background(if (on) Chalk else Color.Transparent)
        .border(1.dp, if (on) Chalk else Edge, RoundedCornerShape(6.dp))
        .selectable(on, role = Role.RadioButton, onClick = click).padding(horizontal = 14.dp),
    Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
) {
    Text(label, color = if (on) Bench else Chalk, fontWeight = FontWeight.Medium, maxLines = 1)
    if (mark) Box(Modifier.size(6.dp).background(if (on) SafelightDeep else Safelight, CircleShape))
}

/** [recommended] marks a choice that suits the open photo. */
@Composable
private fun Thumb(label: String, picture: Bitmap?, on: Boolean, recommended: Boolean = false, click: () -> Unit) = Column(
    Modifier.width(76.dp).selectable(on, role = Role.RadioButton, onClick = click),
    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
) {
    Box(Modifier.size(76.dp).background(Edge).then(if (on) Modifier.border(3.dp, Safelight) else Modifier)) {
        if (picture != null) Image(remember(picture) { picture.asImageBitmap() }, null, Modifier.fillMaxSize().padding(if (on) 3.dp else 0.dp))
        if (recommended) Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(6.dp).background(Safelight, CircleShape)
                .semantics { contentDescription = "Recommended" },
        )
    }
    Text(label, color = if (on) Safelight else Dim, fontSize = 13.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
}

/** One undo step per drag. Signed sliders fill outwards from the middle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dial(vm: EditorViewModel, label: String, value: Float, signed: Boolean = false, from: Float = 0f, to: Float = 1f, change: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    val low = if (signed) -1f else from
    Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(84.dp), color = Chalk, fontSize = 14.sp, maxLines = 1)
        Slider(
            value,
            {
                if (!dragging) { dragging = true; vm.checkpoint() }
                change(if (signed && kotlin.math.abs(it) < .03f) 0f else it)
            },
            Modifier.weight(1f).semantics { contentDescription = label },
            onValueChangeFinished = { dragging = false },
            valueRange = low..to,
            track = {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val at = size.width * (value - low) / (to - low)
                    val zero = if (signed) size.width / 2 else 0f
                    drawRect(Edge)
                    drawRect(Safelight, Offset(minOf(at, zero), 0f), Size(kotlin.math.abs(at - zero), size.height))
                    if (signed) drawRect(Dim, Offset(zero - 1.dp.toPx(), -4.dp.toPx()), Size(2.dp.toPx(), size.height + 8.dp.toPx()))
                }
            },
            thumb = { Box(Modifier.size(20.dp).background(Chalk, CircleShape)) },
        )
        val shown = if (signed) value * 100 else (value - from) / (to - from) * 100
        Text("${shown.roundToInt()}", Modifier.width(42.dp), color = Dim, fontSize = 14.sp, textAlign = TextAlign.End)
    }
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(horizontal = 18.dp), color = Dim, fontSize = 14.sp, textAlign = TextAlign.Center)

@Composable
private fun Panel(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) { content() }

// ---- Tools ----

@Composable
fun FilterTools(vm: EditorViewModel) = Panel {
    val look = vm.doc.look
    val recommended = vm.analysis?.recommendedFilters.orEmpty()
    Strip {
        PhotoFilter.entries.forEach { f ->
            Thumb(f.label, vm.filterThumbs[f], f == look.filter, recommended = f in recommended) {
                if (f != look.filter) { vm.checkpoint(); vm.setLook(vm.doc.look.copy(filter = f, strength = 1f), LookField.FILTER) }
            }
        }
    }
    if (look.filter != PhotoFilter.NONE) Dial(vm, "Strength", look.strength) { vm.setLook(vm.doc.look.copy(strength = it), LookField.STRENGTH) }
    else Box(Modifier.height(44.dp), Alignment.Center) { Hint("Touch and hold the photo to see the original.") }
}

@Composable
fun AdjustTools(vm: EditorViewModel) = Panel {
    var chosen by rememberSaveable { mutableStateOf(Adj.EXPOSURE) }
    val a = vm.doc.look.adjust
    Strip { Adj.entries.forEach { Chip(it.label, it == chosen, a[it] != 0f) { chosen = it } } }
    Dial(vm, chosen.label, a[chosen], chosen.signed) { v -> vm.setLook(vm.doc.look.let { it.copy(adjust = it.adjust.with(chosen, v)) }, LookField.ADJUST, adjust = chosen) }
    Row {
        TextButton(vm::applyAutoEnhance, enabled = vm.analysis != null) { Text("Auto") }
        TextButton({ vm.checkpoint(); vm.setLook(vm.doc.look.copy(adjust = Adjust()), LookField.ADJUST_ALL) }, enabled = a != Adjust()) { Text("Reset all") }
    }
}

private enum class LocalPane { FILTER, ADJUST, FEATHER }

@Composable
fun LocalTools(vm: EditorViewModel) = Column(
    Modifier.fillMaxWidth().fillMaxHeight(),
    Arrangement.spacedBy(10.dp),
    Alignment.CenterHorizontally,
) {
    fun live() = vm.doc.masks.find { it.id == vm.selectedMask }
    val mask = live()
    var pane by rememberSaveable { mutableStateOf(LocalPane.FILTER) }
    var chosen by rememberSaveable { mutableStateOf(Adj.EXPOSURE) }
    Strip {
        if (mask == null) MaskKind.entries.forEach { kind ->
            Chip(kind.label, vm.maskKind == kind) { vm.maskKind = kind }
        } else {
            LocalPane.entries.forEach { p ->
                Chip(p.name.lowercase().replaceFirstChar { it.uppercase() }, pane == p) { pane = p }
            }
            Chip("Invert", mask.invert) {
                live()?.let { vm.checkpoint(); vm.setMask(it.copy(invert = !it.invert)) }
            }
            TextButton({ vm.deleteMask(mask.id) }) { Text("Delete") }
        }
        if (mask == null || vm.doc.masks.size > 1) vm.doc.masks.forEachIndexed { i, item ->
            Chip("${i + 1}", item.id == vm.selectedMask, item.hasLocalGrade()) { vm.selectedMask = item.id }
        }
    }
    if (mask == null) {
        Box(Modifier.height(44.dp), Alignment.Center) {
            Hint(if (vm.doc.masks.isEmpty()) "Drag on the photo to draw a shape." else "Tap a shape on the photo to change it.")
        }
        return@Column
    }
    when (pane) {
        LocalPane.FILTER -> {
            Strip {
                PhotoFilter.entries.forEach { f ->
                    Thumb(f.label, vm.filterThumbs[f], f == mask.look.filter) {
                        live()?.let { now ->
                            if (f != now.look.filter) {
                                vm.checkpoint()
                                vm.setMaskLook(now.look.copy(filter = f, strength = 1f))
                            }
                        }
                    }
                }
            }
            if (mask.look.filter != PhotoFilter.NONE) {
                Dial(vm, "Strength", mask.look.strength) { v -> live()?.let { vm.setMaskLook(it.look.copy(strength = v)) } }
            } else Box(Modifier.height(44.dp), Alignment.Center) {
                Hint(if (mask.hasLocalGrade()) "Hold the photo to compare." else "Pick a filter, or Adjust this shape.")
            }
        }
        LocalPane.ADJUST -> {
            val tonal = Adj.entries.filter { it in Mask.TONAL }
            Strip { tonal.forEach { Chip(it.label, it == chosen, mask.look.adjust[it] != 0f) { chosen = it } } }
            val adj = if (chosen in Mask.TONAL) chosen else Adj.EXPOSURE
            Dial(vm, adj.label, mask.look.adjust[adj], adj.signed) { v ->
                live()?.let { vm.setMaskLook(it.look.copy(adjust = it.look.adjust.with(adj, v))) }
            }
        }
        LocalPane.FEATHER -> Dial(vm, "Feather", mask.feather) { v -> live()?.let { vm.setMask(it.copy(feather = v)) } }
    }
}

@Composable
fun CropTools(vm: EditorViewModel, ratio: Ratio, choose: (Ratio) -> Unit) = Panel {
    val f = vm.doc.framing
    Strip {
        Ratio.entries.forEach { r ->
            Chip(r.label, r == ratio) {
                choose(r)
                r.shape(vm.doc)?.let { vm.checkpoint(); vm.setFraming(vm.doc.framing.copy(crop = Crop.centred(it))) }
            }
        }
    }
    Strip {
        // A fixed shape no longer fits once the photo is on its side.
        TextButton({ choose(Ratio.FREE); vm.checkpoint(); vm.setFraming(vm.doc.framing.turned()) }) { Text("Rotate") }
        TextButton({ vm.checkpoint(); vm.setFraming(vm.doc.framing.flippedAcross()) }) { Text("Flip across") }
        TextButton({ vm.checkpoint(); vm.setFraming(vm.doc.framing.flippedDown()) }) { Text("Flip down") }
        TextButton({ choose(Ratio.FREE); vm.checkpoint(); vm.setFraming(Framing()) }, enabled = f != Framing()) { Text("Reset") }
    }
}

@Composable
fun EffectTools(vm: EditorViewModel) = Panel {
    val look = vm.doc.look
    Strip {
        Effect.entries.forEach { e ->
            Thumb(e.label, vm.effectThumbs[e], e == look.effect) {
                if (e != look.effect) { vm.checkpoint(); vm.setLook(vm.doc.look.copy(effect = e), LookField.EFFECT) }
            }
        }
    }
    if (look.effect != Effect.NONE) Dial(vm, "Amount", look.effectAmount) { vm.setLook(vm.doc.look.copy(effectAmount = it), LookField.EFFECT_AMOUNT) }
    else Box(Modifier.height(44.dp), Alignment.Center) { Hint("Choose an effect, then set how strong it is.") }
}

@Composable
fun BlendTools(vm: EditorViewModel, pick: () -> Unit) = Panel {
    val look = vm.doc.look
    if (vm.doc.overlay == null) {
        Hint("Lay a second photo over this one.")
        Button(pick, shape = RoundedCornerShape(6.dp)) { Text("Choose second photo", fontWeight = FontWeight.Bold) }
    } else {
        Strip {
            Blend.entries.forEach { b ->
                Chip(b.label, b == look.blend) { if (b != look.blend) { vm.checkpoint(); vm.setLook(vm.doc.look.copy(blend = b)) } }
            }
        }
        Dial(vm, "Amount", look.blendAmount) { vm.setLook(vm.doc.look.copy(blendAmount = it)) }
        Row {
            TextButton(pick) { Text("Change photo") }
            TextButton(vm::removeOverlay) { Text("Remove") }
        }
    }
}

@Composable
fun HslTools(vm: EditorViewModel) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    var band by rememberSaveable { mutableStateOf(Band.RED) }
    val all = vm.doc.look.hsl
    val now = all[band.ordinal]
    fun put(h: Hsl) = vm.setLook(vm.doc.look.let { l -> l.copy(hsl = l.hsl.toMutableList().also { it[band.ordinal] = h }) }, LookField.HSL, band = band)
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), Arrangement.SpaceBetween) {
        Band.entries.forEach { b ->
            Box(
                Modifier.weight(1f).height(44.dp).selectable(b == band, role = Role.RadioButton) { band = b }
                    .semantics { contentDescription = b.label },
                Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).border(2.dp, if (b == band) Chalk else Color.Transparent, CircleShape)
                        .padding(5.dp).background(Color.hsl(b.hue, .72f, .56f), CircleShape),
                    Alignment.Center,
                ) { if (all[b.ordinal] != Hsl()) Box(Modifier.size(6.dp).background(Color.White, CircleShape)) }
            }
        }
    }
    Dial(vm, "Hue", now.hue, true) { v -> put(vm.doc.look.hsl[band.ordinal].copy(hue = v)) }
    Dial(vm, "Saturation", now.sat, true) { v -> put(vm.doc.look.hsl[band.ordinal].copy(sat = v)) }
    Dial(vm, "Luminance", now.lum, true) { v -> put(vm.doc.look.hsl[band.ordinal].copy(lum = v)) }
    TextButton({
        vm.checkpoint()
        Band.entries.forEach { b -> vm.setLook(vm.doc.look.copy(hsl = List(Band.entries.size) { Hsl() }), LookField.HSL, band = b) }
    }, Modifier.height(36.dp), enabled = all.any { it != Hsl() }) {
        Text("Reset all")
    }
}

private val Channel.tint
    get() = when (this) {
        Channel.ALL -> Chalk
        Channel.RED -> Color(0xFFFF7468)
        Channel.GREEN -> Color(0xFF6FD08A)
        Channel.BLUE -> Color(0xFF78AEFF)
    }

@Composable
fun CurveTools(vm: EditorViewModel) = Row(
    Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
) {
    var channel by rememberSaveable { mutableStateOf(Channel.ALL) }
    val live by rememberUpdatedState(channel)
    val curves = vm.doc.look.curves
    fun put(points: List<Pt>) = vm.setLook(vm.doc.look.let { l -> l.copy(curves = l.curves.toMutableList().also { it[live.ordinal] = points }) }, LookField.CURVE, channel = live)
    Canvas(
        Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).background(Bench)
            .semantics { contentDescription = "${channel.label} tone curve" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val start = vm.doc.look.curves[live.ordinal]
                    fun at(p: Offset) = Pt((p.x / size.width).coerceIn(0f, 1f), (1f - p.y / size.height).coerceIn(0f, 1f))
                    val touch = at(down.position)
                    val near = start.indices.minBy { hypot(start[it].x - touch.x, start[it].y - touch.y) }
                    val grab = hypot(start[near].x - touch.x, start[near].y - touch.y) < .14f
                    if (!grab && start.size >= 8) return@awaitEachGesture
                    vm.checkpoint()
                    val points = if (grab) start else (start + touch).sortedBy { it.x }
                    val i = if (grab) near else points.indexOf(touch)
                    val end = i == 0 || i == points.lastIndex
                    if (!grab) put(points)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val p = change.position
                        val out = 28.dp.toPx()
                        // Pulling a point well outside the box throws it away.
                        val gone = !end && (p.x < -out || p.y < -out || p.x > size.width + out || p.y > size.height + out)
                        put(if (gone) points.filterIndexed { k, _ -> k != i } else points.toMutableList().also {
                            val left = if (i == 0) 0f else points[i - 1].x + .02f
                            val right = if (i == points.lastIndex) 1f else points[i + 1].x - .02f
                            val to = at(p)
                            it[i] = Pt(to.x.coerceIn(minOf(left, right), maxOf(left, right)), to.y)
                        })
                        change.consume()
                    }
                }
            },
    ) {
        for (i in 1..3) {
            val v = size.width * i / 4
            drawLine(Tray, Offset(v, 0f), Offset(v, size.height), 1.dp.toPx())
            drawLine(Tray, Offset(0f, v), Offset(size.width, v), 1.dp.toPx())
        }
        fun trace(c: Channel, alpha: Float) {
            val lut = PhotoEngine.curveLut(curves[c.ordinal])
            val path = Path()
            lut.forEachIndexed { i, y ->
                val x = i / 255f * size.width
                if (i == 0) path.moveTo(x, (1 - y) * size.height) else path.lineTo(x, (1 - y) * size.height)
            }
            drawPath(path, c.tint, alpha, Stroke(2.dp.toPx()))
        }
        Channel.entries.filter { it != channel && curves[it.ordinal] != STRAIGHT }.forEach { trace(it, .35f) }
        trace(channel, 1f)
        curves[channel.ordinal].forEach { drawCircle(channel.tint, 5.dp.toPx(), Offset(it.x * size.width, (1 - it.y) * size.height)) }
    }
    Column(Modifier.weight(1f)) {
        Channel.entries.forEach { c ->
            Row(
                Modifier.fillMaxWidth().height(36.dp).selectable(c == channel, role = Role.RadioButton) { channel = c },
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).background(c.tint, CircleShape))
                Text(c.label, color = if (c == channel) Safelight else Chalk, fontWeight = if (c == channel) FontWeight.Bold else FontWeight.Normal)
            }
        }
        Row(Modifier.height(40.dp)) {
            TextButton({ vm.checkpoint(); put(STRAIGHT) }, enabled = curves[channel.ordinal] != STRAIGHT) { Text("Reset") }
        }
    }
}

private val INKS = listOf(
    0xFFFFFFFF, 0xFF16181A, 0xFFF4E3C1, 0xFFFFC83D, 0xFFFF7A45, 0xFFE23D4B, 0xFFF29BBB, 0xFF9B7BE0, 0xFF3E7BE0, 0xFF56C2B8, 0xFF4F9A54,
).map { Color(it) }

@Composable
fun TextTools(vm: EditorViewModel, add: () -> Unit, edit: (Long) -> Unit) {
    val t = vm.doc.texts.find { it.id == vm.selectedText }
    if (t == null) return Panel {
        Hint(if (vm.doc.texts.isEmpty()) "Add words, then drag them into place." else "Tap any text on the photo to change it.")
        Button(add, shape = RoundedCornerShape(6.dp)) { Text("Add text", fontWeight = FontWeight.Bold) }
    }
    fun change(next: com.kapalens.app.model.TextItem) { if (next != t) { vm.checkpoint(); vm.setText(next) } }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        Strip {
            TextFont.entries.forEach { f -> Chip(f.label, f == t.font) { change(t.copy(font = f)) } }
            Spacer(Modifier.width(10.dp))
            TextFinish.entries.forEach { f -> Chip(f.label, f == t.finish) { change(t.copy(finish = f)) } }
        }
        Strip {
            INKS.forEachIndexed { i, c ->
                val on = c.toArgb() == t.color
                Box(
                    Modifier.size(44.dp).selectable(on, role = Role.RadioButton) { change(t.copy(color = c.toArgb())) }
                        .semantics { contentDescription = "Text colour ${i + 1}" },
                    Alignment.Center,
                ) {
                    Box(Modifier.size(32.dp).border(2.dp, if (on) Safelight else Edge, CircleShape).padding(4.dp).background(c, CircleShape))
                }
            }
        }
        Dial(vm, "Size", t.size, from = TEXT_MIN, to = TEXT_MAX) { v -> vm.doc.texts.find { it.id == t.id }?.let { vm.setText(it.copy(size = v)) } }
        Row(Modifier.fillMaxWidth(), Arrangement.Center) {
            TextButton({ edit(t.id) }) { Text("Edit words") }
            TextButton({ vm.deleteText(t.id) }) { Text("Delete") }
            TextButton({ vm.selectedText = null }) { Text("Done") }
        }
    }
}
