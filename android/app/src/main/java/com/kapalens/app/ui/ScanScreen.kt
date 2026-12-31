package com.kapalens.app.ui

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.kapalens.app.engine.PdfPage
import com.kapalens.app.engine.PdfWriter
import com.kapalens.app.engine.ScanEngine
import com.kapalens.app.engine.ScanMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_SCAN_PAGES = 30

private data class ScannedPage(
    val uri: Uri,
    val turns: Int = 0,
    val modeOverride: ScanMode? = null,
)

@Composable
fun ScanScreen(
    onMessage: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<ScannedPage>() }
    var selected by remember { mutableIntStateOf(0) }
    var defaultMode by remember { mutableStateOf(ScanMode.COLOR) }
    var applyToAll by remember { mutableStateOf(true) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var launchedOnce by remember { mutableStateOf(false) }

    val scanLauncher = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val added = scanResult?.pages?.map { ScannedPage(it.imageUri) }.orEmpty()
            if (added.isNotEmpty()) {
                val room = (MAX_SCAN_PAGES - pages.size).coerceAtLeast(0)
                val keep = added.take(room)
                pages.addAll(keep)
                if (added.size > room) onMessage("Kept first $room pages (max $MAX_SCAN_PAGES).")
                selected = pages.lastIndex.coerceAtLeast(0)
            } else if (pages.isEmpty()) {
                onClose()
            }
        } else if (pages.isEmpty()) {
            onClose()
        }
    }

    fun launchScanner() {
        val activity = context as? Activity
        if (activity == null) {
            onMessage("Document scanning is not available here.")
            if (pages.isEmpty()) onClose()
            return
        }
        val limit = (MAX_SCAN_PAGES - pages.size).coerceAtLeast(1)
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(limit)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .build()
        val scanner = GmsDocumentScanning.getClient(options)
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                scanLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                onMessage("Document scanning isn't available on this device.")
                if (pages.isEmpty()) onClose()
            }
    }

    LaunchedEffect(Unit) {
        if (!launchedOnce) {
            launchedOnce = true
            launchScanner()
        }
    }

    val currentPage = pages.getOrNull(selected)
    val effectiveMode = currentPage?.modeOverride ?: defaultMode

    LaunchedEffect(currentPage, effectiveMode) {
        if (currentPage == null) {
            previewBitmap = null
            return@LaunchedEffect
        }
        previewBitmap = withContext(Dispatchers.Default) {
            renderPageBitmap(context, currentPage.uri, currentPage.turns, effectiveMode, maxSide = 1400)
        }
    }

    fun requestClose() {
        if (pages.isNotEmpty()) confirmDiscard = true else onClose()
    }

    BackHandler { requestClose() }

    Box(Modifier.fillMaxSize().background(Bench).systemBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(::requestClose) { Text("Close", color = Chalk) }
                Text(
                    if (pages.isEmpty()) "Document scanner" else "Page ${selected + 1} / ${pages.size}",
                    color = Chalk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                if (pages.isNotEmpty()) {
                    TextButton(onClick = {
                        scope.launch {
                            busy = "Saving JPEGs…"
                            val ok = withContext(Dispatchers.IO) {
                                saveJpegs(context, pages.toList(), defaultMode)
                            }
                            busy = null
                            onMessage(if (ok) "Saved ${pages.size} JPEG(s) to Pictures." else "Could not save images.")
                        }
                    }) { Text("JPEGs", color = Chalk) }
                    Button(
                        onClick = {
                            scope.launch {
                                busy = "Building PDF…"
                                val ok = withContext(Dispatchers.IO) {
                                    savePdf(context, pages.toList(), defaultMode)
                                }
                                busy = null
                                onMessage(if (ok) "Saved ${pages.size}-page PDF to Downloads." else "Could not save PDF.")
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                    ) { Text("Save PDF", fontWeight = FontWeight.Bold) }
                }
            }

            // Main preview
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Scanned page ${selected + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text("Preparing scanner…", color = Dim, fontSize = 14.sp)
                }
            }

            if (pages.isNotEmpty()) {
                // Clean-up modes & page controls
                Column(
                    Modifier.fillMaxWidth().background(Tray).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (mode in ScanMode.entries) {
                            val active = effectiveMode == mode
                            OutlinedButton(
                                onClick = {
                                    if (applyToAll) {
                                        defaultMode = mode
                                        for (i in pages.indices) pages[i] = pages[i].copy(modeOverride = null)
                                    } else {
                                        pages[selected] = pages[selected].copy(modeOverride = mode)
                                    }
                                },
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, if (active) Safelight else Edge),
                            ) {
                                Text(mode.label, color = if (active) Safelight else Chalk, fontSize = 13.sp)
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { applyToAll = !applyToAll },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (applyToAll) Safelight else Edge),
                        ) {
                            Text(if (applyToAll) "All pages" else "This page", color = if (applyToAll) Safelight else Chalk, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            pages[selected] = pages[selected].copy(turns = (pages[selected].turns + 1) % 4)
                        }) { Text("Rotate", color = Chalk, fontSize = 13.sp) }
                        TextButton(
                            enabled = selected > 0,
                            onClick = {
                                val item = pages.removeAt(selected)
                                pages.add(selected - 1, item)
                                selected -= 1
                            },
                        ) { Text("←", color = if (selected > 0) Chalk else Dim) }
                        TextButton(
                            enabled = selected < pages.lastIndex,
                            onClick = {
                                val item = pages.removeAt(selected)
                                pages.add(selected + 1, item)
                                selected += 1
                            },
                        ) { Text("→", color = if (selected < pages.lastIndex) Chalk else Dim) }
                        TextButton(onClick = {
                            pages.removeAt(selected)
                            selected = selected.coerceAtMost(pages.lastIndex).coerceAtLeast(0)
                            if (pages.isEmpty()) onClose()
                        }) { Text("Delete", color = Chalk, fontSize = 13.sp) }
                    }

                    // Page strip
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (pages.size < MAX_SCAN_PAGES) {
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, Edge, RoundedCornerShape(6.dp))
                                    .clickable { launchScanner() },
                                contentAlignment = Alignment.Center,
                            ) { Text("+", color = Chalk, fontSize = 20.sp) }
                        }
                        pages.forEachIndexed { idx, _ ->
                            val isSel = idx == selected
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Bench)
                                    .border(if (isSel) 2.dp else 1.dp, if (isSel) Safelight else Edge, RoundedCornerShape(6.dp))
                                    .clickable { selected = idx },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${idx + 1}", color = if (isSel) Safelight else Chalk, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        busy?.let { label ->
            Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(null, null) {}, Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text(label, color = Chalk, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (confirmDiscard) {
            AlertDialog(
                onDismissRequest = { confirmDiscard = false },
                title = { Text("Discard scanned pages?") },
                text = { Text("Unsaved pages in this scan will be lost.") },
                confirmButton = { TextButton(onClick = { confirmDiscard = false; onClose() }) { Text("Discard") } },
                dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } },
            )
        }
    }
}

private fun renderPageBitmap(
    context: Context,
    uri: Uri,
    turns: Int,
    mode: ScanMode,
    maxSide: Int?,
): Bitmap? {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        if (maxSide != null) {
            val w = info.size.width
            val h = info.size.height
            val longest = maxOf(w, h)
            if (longest > maxSide) {
                val scale = maxSide.toFloat() / longest
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            }
        }
    }
    val w = decoded.width
    val h = decoded.height
    val pixels = IntArray(w * h)
    decoded.getPixels(pixels, 0, w, 0, 0, w, h)
    val rotated = ScanEngine.rotateArgb(pixels, w, h, turns)
    val cleaned = ScanEngine.applyScanMode(rotated.pixels, rotated.width, rotated.height, mode)
    return Bitmap.createBitmap(cleaned, rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
}

private fun savePdf(context: Context, pages: List<ScannedPage>, defaultMode: ScanMode): Boolean {
    return try {
        val pdfPages = pages.mapNotNull { page ->
            val bmp = renderPageBitmap(context, page.uri, page.turns, page.modeOverride ?: defaultMode, maxSide = null)
                ?: return@mapNotNull null
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            PdfPage(baos.toByteArray(), bmp.width, bmp.height)
        }
        if (pdfPages.isEmpty()) return false
        val bytes = PdfWriter.build(pdfPages)
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "kapalens-scan-$stamp.pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
        true
    } catch (_: Exception) {
        false
    }
}

private fun saveJpegs(context: Context, pages: List<ScannedPage>, defaultMode: ScanMode): Boolean {
    return try {
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
        pages.forEachIndexed { idx, page ->
            val bmp = renderPageBitmap(context, page.uri, page.turns, page.modeOverride ?: defaultMode, maxSide = null)
                ?: return false
            val num = String.format(Locale.US, "%02d", idx + 1)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "kapalens-scan-$stamp-$num.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kapalens")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            } ?: return false
        }
        true
    } catch (_: Exception) {
        false
    }
}
