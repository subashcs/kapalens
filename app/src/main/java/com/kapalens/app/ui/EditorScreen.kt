package com.kapalens.app.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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

    LaunchedEffect(tool) {
        vm.cropping = tool == Tool.CROP
        if (tool != Tool.TEXT) vm.selectedText = null
    }

    fun send(uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(intent, null))
    }
    fun save() = vm.save { uri ->
        scope.launch { if (snackbar.showSnackbar("Saved to your gallery", "Share") == SnackbarResult.ActionPerformed) send(uri) }
    }

    BackHandler { if (vm.selectedText != null) vm.selectedText = null else vm.goHome() }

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
            IconButton(vm::goHome) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to start", tint = Chalk) }
            Spacer(Modifier.weight(1f))
            TextButton(vm::undo, enabled = vm.canUndo) { Text("Undo") }
            TextButton(vm::redo, enabled = vm.canRedo) { Text("Redo") }
            IconButton({ options = true }) { Icon(Icons.Filled.Settings, "Save and share options", tint = Chalk) }
            IconButton({ vm.share(::send) }) { Icon(Icons.Filled.Share, "Share", tint = Chalk) }
            Button({ save() }, Modifier.padding(start = 4.dp, end = 8.dp), shape = RoundedCornerShape(6.dp)) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth > maxHeight * 1.15f && maxWidth > 560.dp) Row {
                photo(Modifier.weight(1f).fillMaxHeight())
                tools(Modifier.width(360.dp).align(Alignment.Bottom))
            } else Column {
                photo(Modifier.weight(1f).fillMaxWidth())
                tools(Modifier.fillMaxWidth())
            }
        }
    }

    if (options) ExportOptions(vm) { options = false }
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
private fun ExportOptions(vm: EditorViewModel, close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text("Save and share options") },
    text = {
        Option("Keep camera details", "Date, camera, lens, exposure, author and copyright. Location is never included.", vm.keepDetails, vm::chooseDetails)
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
