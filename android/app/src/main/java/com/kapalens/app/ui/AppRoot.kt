package com.kapalens.app.ui

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kapalens.app.EditorViewModel
import com.kapalens.app.R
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
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    var showScanner by rememberSaveable { mutableStateOf(false) }
    var showSigner by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Bench)) {
        when {
            !vm.ready -> Unit
            showPrivacy -> PrivacyScreen { showPrivacy = false }
            showScanner -> ScanScreen(onMessage = { vm.message = it }, onClose = { showScanner = false })
            showSigner -> SignScreen(onMessage = { vm.message = it }, onClose = { showSigner = false })
            vm.cartoon != null -> CartoonScreen(vm)
            vm.editing -> EditorScreen(vm, snackbar) { showPrivacy = true }
            else -> HomeScreen(
                vm,
                scan = { showScanner = true },
                sign = { showSigner = true },
            ) { showPrivacy = true }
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
                    if (label.startsWith("Making") || label.startsWith("Trying") || label.startsWith("Drawing")) {
                        TextButton(vm::cancelCartoon) { Text("Cancel", color = Chalk) }
                    }
                }
            }
        }
    }
}

private val SHOWN = listOf(
    PhotoFilter.NONE, PhotoFilter.GOLDEN, PhotoFilter.NEWS, PhotoFilter.CASSETTE,
    PhotoFilter.SLIDE, PhotoFilter.PORTRAIT, PhotoFilter.INSTANT, PhotoFilter.HARBOR,
    PhotoFilter.FOG, PhotoFilter.MIDNIGHT, PhotoFilter.EMBER, PhotoFilter.PAPER,
)

/** The photos in the current draft, graded the same way as the editor filmstrip. */
@Composable
private fun DraftSheet(vm: EditorViewModel, modifier: Modifier, remove: () -> Unit) {
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    val photos = vm.batch.photos.filter { it.photo != null }
    photos.forEach { doc ->
        val name = doc.photo ?: return@forEach
        LaunchedEffect(name, doc.look, doc.framing, doc.masks) { vm.renderThumb(doc)?.let { thumbs[name] = it } }
    }
    Box(modifier) {
        if (photos.size == 1) {
            val doc = photos.first()
            val name = doc.photo
            BoxWithConstraints(Modifier.fillMaxSize().clickable(onClick = vm::continueDraft), Alignment.Center) {
                val aspect = doc.frameAspect.coerceAtLeast(0.2f)
                val width = minOf(maxWidth, maxHeight * aspect)
                val height = width / aspect
                Box(Modifier.size(width, height).background(Tray).padding(6.dp)) {
                    name?.let { thumbs[it] }?.let {
                        Image(it.asImageBitmap(), "Photo being edited", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        } else {
            val columns = if (photos.size <= 4) 2 else 3
            Column(
                Modifier.fillMaxSize().background(Tray).padding(6.dp).clickable(onClick = vm::continueDraft),
                Arrangement.spacedBy(4.dp),
            ) {
                photos.chunked(columns).forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                        row.forEach { doc ->
                            val name = doc.photo
                            Box(Modifier.weight(1f).fillMaxHeight().background(Bench), Alignment.Center) {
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
        IconButton(
            remove,
            Modifier.align(Alignment.TopEnd).padding(8.dp)
                .background(Color(0xB3000000), RoundedCornerShape(6.dp)),
        ) { Icon(Icons.Filled.Close, "Remove photos", tint = Chalk) }
        Button(
            vm::continueDraft,
            Modifier.align(Alignment.BottomCenter).padding(16.dp).heightIn(min = 54.dp),
            shape = RoundedCornerShape(6.dp),
        ) { ActionLabel(Icons.Filled.Edit, "Continue editing", bold = true) }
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
    Column(modifier.background(Tray).padding(6.dp), Arrangement.spacedBy(4.dp)) {
        SHOWN.chunked(4).forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                row.forEach { f ->
                    Box(Modifier.weight(1f).fillMaxHeight().background(Bench)) {
                        prints[f]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(vm: EditorViewModel, scan: () -> Unit, sign: () -> Unit, privacy: () -> Unit) {
    var confirmNew by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmCartoon by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(BATCH_LIMIT)) { if (it.isNotEmpty()) vm.open(it) }
    val pickOne = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(vm::openCartoon) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok -> if (ok) cameraUri?.let { vm.open(it) } }

    fun start(action: () -> Unit) { if (vm.hasDraft) confirmNew = action else action() }

    val choose = { start { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } }
    val cartoon = { confirmCartoon = true }
    val cameraTap = {
        start {
            val uri = vm.newCameraUri()
            cameraUri = uri
            try { camera.launch(uri) } catch (_: ActivityNotFoundException) { vm.message = "No camera app found." }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
        val wide = maxWidth > maxHeight
        val sheet: @Composable (Modifier) -> Unit = { m ->
            if (vm.hasDraft && vm.batch.photos.any { it.photo != null }) DraftSheet(vm, m) { confirmRemove = true }
            else ContactSheet(m)
        }
        if (wide) Row(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp)) {
            sheet(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(320.dp).fillMaxHeight(), Arrangement.SpaceBetween) {
                HomeHeader()
                HomeActions(vm.hasDraft, choose, cameraTap, scan, sign, cartoon, privacy)
            }
        } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            HomeHeader(Modifier.widthIn(max = 520.dp).fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            sheet(Modifier.weight(1f).widthIn(max = 520.dp).fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            HomeActions(vm.hasDraft, choose, cameraTap, scan, sign, cartoon, privacy, Modifier.widthIn(max = 520.dp).fillMaxWidth())
        }
    }
    if (confirmRemove) {
        val count = vm.batch.photos.count { it.photo != null }
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(if (count == 1) "Remove this photo?" else "Remove these photos?") },
            text = { Text("This clears the photos you're working on. Photos saved to your gallery are kept.") },
            confirmButton = { TextButton({ confirmRemove = false; vm.discardDraft() }) { Text("Remove") } },
            dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel") } },
        )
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
    if (confirmCartoon) {
        AlertDialog(
            onDismissRequest = { confirmCartoon = false },
            title = { Text("Superhero cartoon") },
            text = { Text("Kapalens sends this one photo over HTTPS to free public cartoon models on Hugging Face so they can return a cartoon. If those models are busy, Kapalens draws the look on this phone. Colour grading never leaves the phone.") },
            confirmButton = {
                TextButton({
                    confirmCartoon = false
                    pickOne.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                }) { Text("Choose one photo") }
            },
            dismissButton = { TextButton({ confirmCartoon = false }) { Text("Cancel") } },
        )
    }
}

/** The finished cartoon, with only Save or Discard. */
@Composable
private fun CartoonScreen(vm: EditorViewModel) {
    val picture = vm.cartoon ?: return
    BackHandler(onBack = vm::discardCartoon)
    Column(
        Modifier.fillMaxSize().background(Bench).systemBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Superhero cartoon", color = Chalk, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(16.dp))
        Image(
            picture.asImageBitmap(),
            "Cartoon result",
            Modifier.weight(1f).fillMaxWidth(),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().widthIn(max = 520.dp), Arrangement.spacedBy(10.dp)) {
            val shape = RoundedCornerShape(6.dp)
            val big = Modifier.weight(1f).heightIn(min = 54.dp)
            OutlinedButton(vm::discardCartoon, big, shape = shape, border = BorderStroke(1.dp, Edge)) {
                Text("Discard", color = Chalk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            Button(vm::saveCartoon, big, shape = shape) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HomeHeader(modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.ic_kapalens),
                contentDescription = null,
                Modifier.size(44.dp).clip(CircleShape),
            )
            Spacer(Modifier.width(12.dp))
            Text("Kapalens", color = Chalk, fontSize = 40.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
        }
        Box(Modifier.padding(top = 8.dp).width(36.dp).height(3.dp).background(Safelight))
        Text(
            "Photo Filter, Document Scanner, Superhero Cartoon and more.",
            Modifier.padding(top = 10.dp), color = Dim, fontSize = 16.sp, lineHeight = 22.sp,
        )
    }
}

@Composable
private fun HomeActions(
    hasDraft: Boolean,
    choose: () -> Unit,
    camera: () -> Unit,
    scan: () -> Unit,
    sign: () -> Unit,
    cartoon: () -> Unit,
    privacy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, Arrangement.spacedBy(10.dp)) {
        val shape = RoundedCornerShape(6.dp)
        val big = Modifier.fillMaxWidth().heightIn(min = 54.dp)
        if (hasDraft) {
            OutlinedButton(choose, big, shape = shape, border = BorderStroke(1.dp, Edge)) {
                ActionLabel(painterResource(R.drawable.ic_photo_library), "Edit other photos", color = Chalk)
            }
        } else Button(choose, big, shape = shape) {
            ActionLabel(painterResource(R.drawable.ic_photo_library), "Edit photos", bold = true)
        }
        OutlinedButton(camera, big, shape = shape, border = BorderStroke(1.dp, Edge)) {
            ActionLabel(painterResource(R.drawable.ic_photo_camera), "Take a photo", color = Chalk)
        }
        OutlinedButton(scan, big, shape = shape, border = BorderStroke(1.dp, Edge)) {
            ActionLabel(painterResource(R.drawable.ic_photo_library), "Scan document", color = Chalk)
        }
        OutlinedButton(sign, big, shape = shape, border = BorderStroke(1.dp, Edge)) {
            ActionLabel(painterResource(R.drawable.ic_photo_library), "Sign PDF", color = Chalk)
        }
        OutlinedButton(cartoon, big, shape = shape, border = BorderStroke(1.dp, Safelight)) {
            ActionLabel(painterResource(R.drawable.ic_superhero), "Superhero cartoon", color = Safelight)
        }
        TextButton(privacy, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Privacy", color = Dim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ActionLabel(icon: ImageVector, text: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    val tint = if (color == Color.Unspecified) LocalContentColor.current else color
    Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = tint)
    Spacer(Modifier.width(8.dp))
    Text(text, color = color, fontSize = 16.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
}

@Composable
private fun ActionLabel(icon: Painter, text: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    val tint = if (color == Color.Unspecified) LocalContentColor.current else color
    Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = tint)
    Spacer(Modifier.width(8.dp))
    Text(text, color = color, fontSize = 16.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
}
