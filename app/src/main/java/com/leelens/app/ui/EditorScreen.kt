package com.pagetoon.app.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.pagetoon.app.EditorViewModel
import com.pagetoon.app.engine.Adjust
import com.pagetoon.app.engine.ComicStyle
import com.pagetoon.app.model.Bubble
import com.pagetoon.app.model.BubbleType
import com.pagetoon.app.model.PageLayout
import kotlinx.coroutines.launch

private enum class Tab(val label: String) { STYLE("Style"), ADJUST("Adjust"), TEXT("Text"), LAYOUT("Layout") }

@Composable
fun EditorScreen(vm: EditorViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.STYLE) }
    var pickFor by rememberSaveable { mutableIntStateOf(0) }
    var replace by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var comparing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) vm.addPhotos(pickFor, listOf(uri)) }
    fun pick(panel: Int) { pickFor = panel; picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    fun send(uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(intent, null))
    }
    fun save() = vm.save { uri ->
        scope.launch {
            if (snackbar.showSnackbar("Saved to your gallery", "Share") == SnackbarResult.ActionPerformed) send(uri)
        }
    }

    BackHandler { if (vm.selectedBubble != null) vm.selectedBubble = null else vm.goHome() }

    val page: @Composable (Modifier) -> Unit = { m ->
        Box(m.background(Desk)) {
            PageCanvas(
                vm, comparing, Modifier.fillMaxSize().padding(14.dp),
                onPanelTap = { if (vm.doc.panels[it].photo == null) pick(it) else replace = it },
                onEditBubble = { editing = it },
            )
        }
    }
    val tools: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Box(Modifier.fillMaxWidth().heightIn(min = 148.dp).padding(vertical = 10.dp), Alignment.Center) {
                when (tab) {
                    Tab.STYLE -> StyleRow(vm)
                    Tab.ADJUST -> Sliders(vm) { comparing = it }
                    Tab.TEXT -> TextTools(vm) { editing = it }
                    Tab.LAYOUT -> LayoutRow(vm)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                Tab.entries.forEach { t ->
                    val on = t == tab
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (on) Yellow else Color.Transparent)
                            .selectable(on, role = Role.Tab) { tab = t },
                        Alignment.Center,
                    ) { Text(t.label, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = Ink) }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(vm::goHome) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to start") }
            Spacer(Modifier.weight(1f))
            TextButton(vm::undo, enabled = vm.canUndo) { Text("Undo") }
            IconButton({ vm.share(::send) }) { Icon(Icons.Filled.Share, "Share") }
            Button({ save() }, Modifier.padding(start = 4.dp, end = 8.dp), shape = RoundedCornerShape(8.dp)) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth > maxHeight * 1.15f && maxWidth > 560.dp) Row {
                page(Modifier.weight(1f).fillMaxHeight())
                tools(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()))
            } else Column {
                page(Modifier.weight(1f).fillMaxWidth())
                tools(Modifier.fillMaxWidth())
            }
        }
    }

    replace?.let { panel ->
        AlertDialog(
            onDismissRequest = { replace = null },
            title = { Text("Replace this photo?") },
            text = { Text("To reframe it instead, drag it or pinch to zoom.") },
            confirmButton = { TextButton({ replace = null; pick(panel) }) { Text("Choose photo") } },
            dismissButton = { TextButton({ replace = null }) { Text("Cancel") } },
        )
    }
    editing?.let { id ->
        val bubble = vm.doc.bubbles.find { it.id == id }
        if (bubble != null) TextDialog(bubble, { editing = null }) { text ->
            editing = null
            if (text != bubble.text) { vm.checkpoint(); vm.setBubble(bubble.copy(text = text)) }
        }
    }
}

@Composable
private fun TextDialog(bubble: Bubble, close: () -> Unit, done: (String) -> Unit) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(bubble.text, TextRange(0, bubble.text.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(bubble.type.label) },
        text = {
            OutlinedTextField(
                value, { if (it.text.length <= 160) value = it },
                Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Words") }, maxLines = 5,
            )
        },
        confirmButton = { TextButton({ done(value.text.trim()) }, enabled = value.text.isNotBlank()) { Text("Done") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun Choice(label: String, on: Boolean, click: () -> Unit, picture: @Composable () -> Unit) {
    Column(
        Modifier.selectable(on, role = Role.RadioButton, onClick = click),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(8.dp)).background(Desk)
                .border(if (on) 4.dp else 1.5.dp, if (on) Red else Ink, RoundedCornerShape(8.dp)),
            Alignment.Center,
        ) { picture() }
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun StyleRow(vm: EditorViewModel) = Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp),
) {
    ComicStyle.entries.forEach { s ->
        Choice(s.label, s == vm.doc.style, { vm.setStyle(s) }) {
            vm.thumbs[s]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
        }
    }
}

@Composable
private fun LayoutRow(vm: EditorViewModel) = Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp),
) {
    PageLayout.entries.forEach { l ->
        Choice(l.label, l == vm.doc.layout, { vm.setLayout(l) }) {
            val aspect = l.aspect ?: .8f
            Canvas(Modifier.size((56 * minOf(1f, aspect)).dp, (56 / maxOf(1f, aspect)).dp)) {
                val g = 2.dp.toPx()
                l.cells.forEach { c ->
                    val at = Offset(c.left * size.width + g, c.top * size.height + g)
                    val s = Size(c.width * size.width - 2 * g, c.height * size.height - 2 * g)
                    drawRect(Color.White, at, s)
                    drawRect(Ink, at, s, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun Sliders(vm: EditorViewModel, compare: (Boolean) -> Unit) = Column(Modifier.padding(horizontal = 18.dp)) {
    val a = vm.doc.adjust
    AdjustSlider(vm, "Ink", a.ink) { v, now -> now.copy(ink = v) }
    AdjustSlider(vm, "Detail", a.detail) { v, now -> now.copy(detail = v) }
    AdjustSlider(vm, if (vm.doc.style == ComicStyle.SKETCH) "Shading" else "Dots", a.dots) { v, now -> now.copy(dots = v) }
    if (vm.doc.style.usesColor) AdjustSlider(vm, "Colour", a.color) { v, now -> now.copy(color = v) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box(
            Modifier.height(48.dp).pointerInput(Unit) {
                detectTapGestures(onPress = { compare(true); try { tryAwaitRelease() } finally { compare(false) } })
            },
            Alignment.CenterStart,
        ) { Text("Hold to see the photo", style = MaterialTheme.typography.labelLarge) }
        TextButton(
            { vm.checkpoint(); vm.setAdjust(vm.doc.style.defaults) }, enabled = a != vm.doc.style.defaults,
        ) { Text("Reset") }
    }
}

@Composable
private fun AdjustSlider(vm: EditorViewModel, label: String, value: Float, change: (Float, Adjust) -> Adjust) {
    var dragging by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
        Slider(
            value,
            {
                if (!dragging) { dragging = true; vm.checkpoint() }
                vm.setAdjust(change(it, vm.doc.adjust))
            },
            Modifier.weight(1f).semantics { contentDescription = label },
            onValueChangeFinished = { dragging = false },
        )
    }
}

@Composable
private fun TextTools(vm: EditorViewModel, edit: (Long) -> Unit) = Column(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
) {
    val chosen = vm.doc.bubbles.find { it.id == vm.selectedBubble }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
        BubbleType.entries.forEach { t ->
            val on = chosen?.type == t
            // With lettering selected these change its shape; otherwise they add a new one.
            Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Yellow else Color.White)
                    .border(1.5.dp, Ink, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) {
                        if (chosen == null) vm.addBubble(t)
                        else if (!on) {
                            vm.checkpoint()
                            val text = if (chosen.text == chosen.type.sample) t.sample else chosen.text
                            vm.setBubble(chosen.copy(type = t, text = text))
                        }
                    }.padding(horizontal = 16.dp),
                Alignment.Center,
            ) { Text(if (chosen == null) "+ ${t.label}" else t.label, fontWeight = FontWeight.Bold) }
        }
    }
    if (chosen != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ edit(chosen.id) }, shape = RoundedCornerShape(8.dp)) { Text("Edit words") }
        OutlinedButton({ vm.deleteBubble(chosen.id) }, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.5.dp, Ink)) { Text("Delete", color = Ink) }
        TextButton({ vm.selectedBubble = null }) { Text("Done") }
    } else Text(
        if (vm.doc.bubbles.isEmpty()) "Add words, then drag them into place." else "Tap any words on the page to change them.",
        Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
