package com.kapalens.app.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.kapalens.app.EditorViewModel
import com.kapalens.app.model.BATCH_LIMIT
import kotlinx.coroutines.launch

private enum class Tool(val label: String) {
    FILTERS("Filters"), ADJUST("Adjust"), CROP("Crop"), EFFECTS("Effects"), TEXT("Text"), HSL("HSL"), CURVES("Curves"), BLEND("Double exposure"),
}

/** Text being written: an existing item's id, or [NEW_TEXT]. */
private const val NEW_TEXT = -1L

@Composable
fun EditorScreen(vm: EditorViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tool by rememberSaveable { mutableStateOf(Tool.FILTERS) }
    var ratio by rememberSaveable { mutableStateOf(Ratio.FREE) }
    var options by rememberSaveable { mutableStateOf(false) }
    var writing by rememberSaveable { mutableStateOf<Long?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) vm.setOverlay(it) }
    val addPhotos = rememberLauncherForActivityResult(PickMultipleVisualMedia(BATCH_LIMIT)) { if (it.isNotEmpty()) vm.add(it) }

    LaunchedEffect(tool) {
        vm.cropping = tool == Tool.CROP
        if (tool != Tool.TEXT) vm.selectedText = null
    }

    fun send(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
        context.startActivity(Intent.createChooser(intent, null))
    }
    fun save() = vm.save { uris ->
        scope.launch {
            val text = if (uris.size == 1) "Saved to your gallery" else "${uris.size} photos saved to your gallery"
            if (snackbar.showSnackbar(text, "Share") == SnackbarResult.ActionPerformed) vm.share(::send)
        }
    }

    BackHandler { if (vm.selectedText != null) vm.selectedText = null else vm.leaveEditor() }

    val photo: @Composable (Modifier) -> Unit = { m ->
        PhotoCanvas(vm, ratio.shape(vm.doc), tool == Tool.TEXT, m.padding(12.dp)) { writing = it }
    }
    val tools: @Composable (Modifier) -> Unit = { m ->
        Column(m.background(Tray)) {
            // One fixed height, so the photo does not jump between tools.
            Box(Modifier.fillMaxWidth().height(212.dp), Alignment.Center) {
                when (tool) {
                    Tool.FILTERS -> FilterTools(vm)
                    Tool.ADJUST -> AdjustTools(vm)
                    Tool.CROP -> CropTools(vm, ratio) { ratio = it }
                    Tool.EFFECTS -> EffectTools(vm)
                    Tool.TEXT -> TextTools(vm, { writing = NEW_TEXT }, { writing = it })
                    Tool.HSL -> HslTools(vm)
                    Tool.CURVES -> CurveTools(vm)
                    Tool.BLEND -> BlendTools(vm) { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                }
            }
            Row(Modifier.fillMaxWidth().background(Bench).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
                Tool.entries.forEach { t ->
                    val on = t == tool
                    Box(Modifier.height(52.dp).selectable(on, role = Role.Tab) { tool = t }.padding(horizontal = 14.dp), Alignment.Center) {
                        Text(t.label, color = if (on) Safelight else Dim, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Bench).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(vm::leaveEditor) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Chalk) }
            Spacer(Modifier.weight(1f))
            TextButton(vm::undo, enabled = vm.canUndo) { Text("Undo") }
            TextButton(vm::redo, enabled = vm.canRedo) { Text("Redo") }
            IconButton({ options = true }) { Icon(Icons.Filled.Settings, "Settings", tint = Chalk) }
            IconButton({ vm.share(::send) }) { Icon(Icons.Filled.Share, "Share", tint = Chalk) }
            Button({ save() }, Modifier.padding(start = 4.dp, end = 8.dp), shape = RoundedCornerShape(6.dp)) {
                Text(if (vm.selected.size > 1) "Save ${vm.selected.size}" else "Save", fontWeight = FontWeight.Bold)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth > maxHeight * 1.15f && maxWidth > 560.dp) Column {
                Row(Modifier.weight(1f)) {
                    photo(Modifier.weight(1f).fillMaxHeight())
                    tools(Modifier.width(360.dp).align(Alignment.Bottom))
                }
                BatchBar(vm, add = { addPhotos.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { vm.retryExport(false, ::send) }
            } else Column {
                photo(Modifier.weight(1f).fillMaxWidth())
                BatchBar(vm, add = { addPhotos.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { vm.retryExport(false, ::send) }
                tools(Modifier.fillMaxWidth())
            }
        }
    }

    if (options) SettingsDialog(vm) { options = false }
    writing?.let { id ->
        val item = vm.doc.texts.find { it.id == id }
        if (item != null || id == NEW_TEXT) TextDialog(item?.text.orEmpty(), { writing = null }) { words ->
            writing = null
            if (item == null) vm.addText(words)
            else if (words != item.text) { vm.checkpoint(); vm.setText(item.copy(text = words)) }
        }
    }
}

@Composable
private fun SettingsDialog(vm: EditorViewModel, close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text("Settings") },
    text = {
        Column {
            Option("Histogram", "Show the RGB graph over the photo.", vm.showHistogram, vm::chooseHistogram)
            Option("Clipping", "Mark lost shadows in blue and lost highlights in red.", vm.showClipMarks, vm::chooseClipMarks)
            Option("Keep camera details", "Date, camera, lens, exposure, author and copyright. Location is never included.", vm.keepDetails, vm::chooseDetails)
        }
    },
    confirmButton = { TextButton(close) { Text("Done") } },
)

@Composable
private fun Option(label: String, about: String, on: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(label, fontWeight = FontWeight.Medium)
        Text(about, color = Dim)
    }
    Switch(on, null)
}

@Composable
private fun TextDialog(start: String, close: () -> Unit, done: (String) -> Unit) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (start.isEmpty()) "Add text" else "Edit text") },
        text = {
            OutlinedTextField(
                value, { if (it.text.length <= 200) value = it },
                Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Your words") }, maxLines = 5,
            )
        },
        confirmButton = { TextButton({ done(value.text.trim()) }, enabled = value.text.isNotBlank()) { Text("Done") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun BatchBar(vm: EditorViewModel, add: () -> Unit, retry: () -> Unit) {
    val thumbs = remember { mutableStateMapOf<String, android.graphics.Bitmap>() }
    vm.batch.photos.forEach { doc ->
        val name = doc.photo ?: return@forEach
        LaunchedEffect(name, doc.look, doc.framing) { vm.renderThumb(doc)?.let { thumbs[name] = it } }
    }
    Column(Modifier.fillMaxWidth().background(Tray)) {
        if (vm.selected.size > 1) {
            Text(
                if (vm.isolated) "Isolated editing" else "Editing ${vm.selected.size} photos",
                color = Safelight, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp)) {
            Box(
                Modifier.padding(end = 6.dp).size(56.dp)
                    .border(1.dp, Edge, RoundedCornerShape(4.dp))
                    .clickable(onClick = add),
                Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, "Add photos", tint = Safelight)
            }
            vm.batch.photos.forEach { doc ->
                val name = doc.photo ?: return@forEach
                val open = name == vm.doc.photo
                val on = name in vm.selected
                Box(
                    Modifier.padding(end = 6.dp).size(56.dp)
                        .border(if (open) 3.dp else if (on) 2.dp else 1.dp, if (open || on) Safelight else Edge, RoundedCornerShape(4.dp))
                        .pointerInput(name) {
                            detectTapGestures(
                                onTap = { vm.openPhoto(name) },
                                onLongPress = { vm.toggleFilmstrip(name) },
                            )
                        },
                ) {
                    thumbs[name]?.let { Image(it.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
            }
        }
        if (vm.batch.photos.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                TextButton({ vm.isolate(!vm.isolated) }) { Text(if (vm.isolated) "Stop isolating" else "Isolate") }
                TextButton(vm::keepOnThisPhoto, enabled = vm.isolated) { Text("Keep on this photo") }
                TextButton(vm::applyToBatch, enabled = vm.selected.size > 1) { Text("Apply to batch") }
                TextButton(vm::copyEdits) { Text("Copy edits") }
                TextButton(vm::pasteEdits, enabled = vm.copiedLook != null) { Text("Paste edits") }
                TextButton(vm::selectAll) { Text("Select all") }
                TextButton(vm::removeSelected, enabled = vm.selected.isNotEmpty()) { Text("Remove") }
                if (vm.exportFailed.isNotEmpty()) TextButton(retry) { Text("Retry") }
            }
        }
    }
}
