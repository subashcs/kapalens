package com.kapalens.app.ui

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import com.kapalens.app.model.BATCH_LIMIT
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kapalens.app.EditorViewModel
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.engine.PhotoFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppRoot(vm: EditorViewModel) {
    val snackbar = remember { SnackbarHostState() }
    vm.message?.let { text ->
        LaunchedEffect(text) { snackbar.showSnackbar(text); vm.message = null }
    }
    Box(Modifier.fillMaxSize().background(Bench)) {
        when {
            !vm.ready -> Unit
            vm.editing -> EditorScreen(vm, snackbar)
            else -> HomeScreen(vm)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 8.dp))
        vm.busy?.let { label ->
            // Swallows taps while a photo is being opened or written.
            Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(null, null) {}, Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator()
                    Text(label, color = Chalk, fontWeight = FontWeight.Medium)
                    if (label.startsWith("Saving") || label.startsWith("Preparing")) {
                        TextButton(vm::cancelExport) { Text("Cancel", color = Chalk) }
                    }
                }
            }
        }
    }
}

private val SHOWN = listOf(
    PhotoFilter.NONE, PhotoFilter.HONEY, PhotoFilter.COAL, PhotoFilter.CASSETTE,
    PhotoFilter.MATINEE, PhotoFilter.PETAL, PhotoFilter.SEPIA, PhotoFilter.HARBOR,
    PhotoFilter.FADED, PhotoFilter.MIDNIGHT, PhotoFilter.EMBER, PhotoFilter.SILVER,
)

/** The photos in the current draft, graded the same way as the editor filmstrip. */
@Composable
private fun DraftSheet(vm: EditorViewModel, modifier: Modifier) {
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    val photos = vm.batch.photos.filter { it.photo != null }
    photos.forEach { doc ->
        val name = doc.photo ?: return@forEach
        LaunchedEffect(name, doc.look, doc.framing) { vm.renderThumb(doc)?.let { thumbs[name] = it } }
    }
    val columns = when {
        photos.size <= 1 -> 1
        photos.size <= 4 -> 2
        else -> 3
    }
    Column(modifier.clickable(onClick = vm::continueDraft), Arrangement.spacedBy(3.dp)) {
        photos.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { doc ->
                    val name = doc.photo
                    val ratio = if (photos.size == 1) doc.aspect.coerceIn(0.6f, 1.6f) else 1f
                    Box(Modifier.weight(1f).aspectRatio(ratio).background(Tray)) {
                        name?.let { thumbs[it] }?.let {
                            Image(it.asImageBitmap(), "Photo being edited", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One scene printed many ways by the real filters, like a sheet of darkroom test prints. */
@Composable
private fun ContactSheet(modifier: Modifier) {
    val prints = remember { mutableStateMapOf<PhotoFilter, Bitmap>() }
    LaunchedEffect(Unit) {
        val w = 240
        val h = 300
        val scene = withContext(Dispatchers.Default) { sampleScene(w, h) }
        for (f in SHOWN) prints[f] = withContext(Dispatchers.Default) {
            Bitmap.createBitmap(PhotoEngine.apply(scene, w, h, Look(filter = f))!!, w, h, Bitmap.Config.ARGB_8888)
        }
    }
    Column(modifier, Arrangement.spacedBy(3.dp)) {
        SHOWN.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { f ->
                    Box(Modifier.weight(1f).aspectRatio(.8f).background(Tray)) {
                        prints[f]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(vm: EditorViewModel) {
    var confirmNew by remember { mutableStateOf<(() -> Unit)?>(null) }
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(BATCH_LIMIT)) { if (it.isNotEmpty()) vm.open(it) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok -> if (ok) cameraUri?.let { vm.open(it) } }

    fun start(action: () -> Unit) { if (vm.hasDraft) confirmNew = action else action() }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (vm.hasDraft && vm.batch.photos.any { it.photo != null }) {
            DraftSheet(vm, Modifier.widthIn(max = 520.dp).fillMaxWidth())
        } else {
            ContactSheet(Modifier.widthIn(max = 520.dp).fillMaxWidth())
        }
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp)) {
            Text("Kapalens", color = Chalk, fontSize = 44.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
            Text(
                "Filters, colour and effects for your photos. Everything stays on this phone.",
                Modifier.padding(top = 4.dp, bottom = 26.dp), color = Dim, fontSize = 16.sp, lineHeight = 23.sp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val shape = RoundedCornerShape(6.dp)
                val big = Modifier.fillMaxWidth().heightIn(min = 54.dp)
                val choose = { start { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } }
                if (vm.hasDraft) {
                    Button(vm::continueDraft, big, shape = shape) { Text("Continue editing", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(choose, big, shape = shape, border = BorderStroke(1.dp, Edge)) { Text("Choose other photos", color = Chalk, fontSize = 16.sp) }
                } else Button(choose, big, shape = shape) { Text("Choose photos", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    {
                        start {
                            val uri = vm.newCameraUri()
                            cameraUri = uri
                            try { camera.launch(uri) } catch (_: ActivityNotFoundException) { vm.message = "No camera app found." }
                        }
                    },
                    big, shape = shape, border = BorderStroke(1.dp, Edge),
                ) { Text("Take a photo", color = Chalk, fontSize = 16.sp) }
            }
        }
    }
    confirmNew?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmNew = null },
            title = { Text("Start with a new photo?") },
            text = { Text("It replaces the photos you're working on. Photos saved to your gallery are kept.") },
            confirmButton = { TextButton({ confirmNew = null; action() }) { Text("Start new") } },
            dismissButton = { TextButton({ confirmNew = null }) { Text("Cancel") } },
        )
    }
}
