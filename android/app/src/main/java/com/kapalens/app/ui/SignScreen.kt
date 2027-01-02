package com.kapalens.app.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.GetContent
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.kapalens.app.engine.PdfPage
import com.kapalens.app.engine.PdfWriter
import com.kapalens.app.engine.SignEngine
import com.kapalens.app.model.NormalizedRect
import com.kapalens.app.model.SIGN_MAX_PAGES
import com.kapalens.app.model.SignPlacement
import com.kapalens.app.model.SignSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private const val SAVED_STAMP_NAME = "signature-stamp.png"

@Composable
fun SignScreen(
    onMessage: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var session by remember { mutableStateOf(SignSession(pageCount = 0)) }
    var pageBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var activeStampPng by remember { mutableStateOf<ByteArray?>(loadSavedStamp(context)) }
    var selectedPlacementId by remember { mutableStateOf<String?>(null) }
    var printedName by remember { mutableStateOf("") }
    var includeDate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var showDrawPad by remember { mutableStateOf(false) }
    var launchedPicker by remember { mutableStateOf(false) }

    val openPdf = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri == null) {
            if (pdfUri == null) onClose()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busy = "Opening PDF…"
            val opened = withContext(Dispatchers.IO) { openPdfPages(context, uri) }
            busy = null
            if (opened == null) {
                onMessage("Could not open that PDF.")
                if (pdfUri == null) onClose()
                return@launch
            }
            pdfUri = uri
            pageBitmaps = opened
            session = SignSession(pageCount = opened.size)
            selectedPlacementId = null
        }
    }

    val importStamp = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { readBytes(context, uri) }
            if (bytes == null) {
                onMessage("Could not import that image.")
                return@launch
            }
            activeStampPng = bytes
            withContext(Dispatchers.IO) { saveStamp(context, bytes) }
            onMessage("Signature stamp ready.")
        }
    }

    LaunchedEffect(Unit) {
        if (!launchedPicker) {
            launchedPicker = true
            openPdf.launch(arrayOf("application/pdf"))
        }
    }

    fun requestClose() {
        if (session.placements.isNotEmpty()) confirmDiscard = true else onClose()
    }

    BackHandler { requestClose() }

    fun placeStamp() {
        val stamp = activeStampPng
        if (stamp == null) {
            onMessage("Draw or import a signature first.")
            return
        }
        if (!session.canAddPlacement()) {
            onMessage("Placement limit reached.")
            return
        }
        val placement = SignPlacement(
            id = UUID.randomUUID().toString(),
            pageIndex = session.selectedPage,
            rect = NormalizedRect(0.55f, 0.72f, 0.35f, 0.14f),
            assetPng = stamp,
            printedName = printedName.trim().ifEmpty { null },
            includeDate = includeDate,
        )
        val next = session.addPlacement(placement) ?: return
        session = next
        selectedPlacementId = placement.id
    }

    Box(Modifier.fillMaxSize().background(Bench).systemBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(::requestClose) { Text("Close", color = Chalk) }
                Text(
                    if (pageBitmaps.isEmpty()) "Sign PDF"
                    else "Page ${session.selectedPage + 1} / ${session.pageCount}",
                    color = Chalk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                if (pageBitmaps.isNotEmpty()) {
                    Button(
                        onClick = {
                            scope.launch {
                                busy = "Signing PDF…"
                                val ok = withContext(Dispatchers.IO) {
                                    exportSignedPdf(context, pageBitmaps, session.placements)
                                }
                                busy = null
                                onMessage(
                                    if (ok) "Signed (flattened for compatibility)."
                                    else "Could not save signed PDF.",
                                )
                            }
                        },
                        enabled = session.placements.isNotEmpty(),
                        shape = RoundedCornerShape(6.dp),
                    ) { Text("Export", fontWeight = FontWeight.Bold) }
                }
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val page = pageBitmaps.getOrNull(session.selectedPage)
                if (page != null) {
                    SignPageCanvas(
                        page = page,
                        placements = session.placements.filter { it.pageIndex == session.selectedPage },
                        selectedId = selectedPlacementId,
                        onSelect = { selectedPlacementId = it },
                        onMove = { id, rect ->
                            val current = session.placements.firstOrNull { it.id == id } ?: return@SignPageCanvas
                            session = session.updatePlacement(current.copy(rect = rect))
                        },
                    )
                } else {
                    Text("Choose a PDF to sign…", color = Dim, fontSize = 14.sp)
                }
            }

            if (pageBitmaps.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().background(Tray).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { showDrawPad = true },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Edge),
                        ) { Text("Draw", color = Chalk, fontSize = 13.sp) }
                        OutlinedButton(
                            onClick = {
                                val saved = loadSavedStamp(context)
                                if (saved == null) onMessage("No saved signature yet.")
                                else {
                                    activeStampPng = saved
                                    onMessage("Using saved signature.")
                                }
                            },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Edge),
                        ) { Text("Use saved", color = Chalk, fontSize = 13.sp) }
                        OutlinedButton(
                            onClick = { importStamp.launch("image/*") },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Edge),
                        ) { Text("Import", color = Chalk, fontSize = 13.sp) }
                        OutlinedButton(
                            onClick = ::placeStamp,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (activeStampPng != null) Safelight else Edge),
                        ) { Text("Place", color = if (activeStampPng != null) Safelight else Chalk, fontSize = 13.sp) }
                        TextButton(
                            enabled = selectedPlacementId != null,
                            onClick = {
                                val id = selectedPlacementId ?: return@TextButton
                                session = session.removePlacement(id)
                                selectedPlacementId = null
                            },
                        ) { Text("Delete", color = if (selectedPlacementId != null) Chalk else Dim, fontSize = 13.sp) }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = printedName,
                            onValueChange = { printedName = it.take(48) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("Printed name", color = Dim) },
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = Chalk,
                                unfocusedTextColor = Chalk,
                                focusedContainerColor = Bench,
                                unfocusedContainerColor = Bench,
                                cursorColor = Safelight,
                                focusedIndicatorColor = Safelight,
                                unfocusedIndicatorColor = Edge,
                            ),
                        )
                        OutlinedButton(
                            onClick = { includeDate = !includeDate },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (includeDate) Safelight else Edge),
                        ) {
                            Text(
                                "Date",
                                color = if (includeDate) Safelight else Chalk,
                                fontSize = 13.sp,
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pageBitmaps.indices.forEach { idx ->
                            val isSel = idx == session.selectedPage
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Bench)
                                    .border(
                                        if (isSel) 2.dp else 1.dp,
                                        if (isSel) Safelight else Edge,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clickable {
                                        session = session.withSelectedPage(idx)
                                        selectedPlacementId = null
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${idx + 1}",
                                    color = if (isSel) Safelight else Chalk,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }

        busy?.let { label ->
            Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(null, null) {}, Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(label, color = Chalk, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (showDrawPad) {
            DrawSignatureDialog(
                onDismiss = { showDrawPad = false },
                onUse = { png ->
                    activeStampPng = png
                    saveStamp(context, png)
                    showDrawPad = false
                    onMessage("Signature ready — tap Place.")
                },
            )
        }

        if (confirmDiscard) {
            AlertDialog(
                onDismissRequest = { confirmDiscard = false },
                title = { Text("Discard signed PDF?") },
                text = { Text("Unsaved signature placements will be lost.") },
                confirmButton = {
                    TextButton(onClick = { confirmDiscard = false; onClose() }) { Text("Discard") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun SignPageCanvas(
    page: Bitmap,
    placements: List<SignPlacement>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onMove: (String, NormalizedRect) -> Unit,
) {
    val density = LocalDensity.current
    val stampBitmaps = remember(placements) {
        placements.associate { placement ->
            placement.id to BitmapFactory.decodeByteArray(placement.assetPng, 0, placement.assetPng.size)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val scale = minOf(maxW / page.width, maxH / page.height)
        val drawW = page.width * scale
        val drawH = page.height * scale
        Box(
            Modifier
                .width(with(density) { drawW.toDp() })
                .height(with(density) { drawH.toDp() }),
        ) {
            Image(
                bitmap = page.asImageBitmap(),
                contentDescription = "PDF page",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().clickable { onSelect(null) },
            )
            placements.forEach { placement ->
                val rect = placement.rect.clamped()
                val stampBmp = stampBitmaps[placement.id] ?: return@forEach
                val leftPx = rect.x * drawW
                val topPx = rect.y * drawH
                val widthPx = rect.w * drawW
                val heightPx = rect.h * drawH
                val selected = placement.id == selectedId
                Box(
                    Modifier
                        .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                        .width(with(density) { widthPx.toDp() })
                        .height(with(density) { heightPx.toDp() })
                        .border(if (selected) 2.dp else 1.dp, if (selected) Safelight else Edge)
                        .pointerInput(placement.id, placement.rect, drawW, drawH) {
                            detectDragGestures(
                                onDragStart = { onSelect(placement.id) },
                                onDrag = { change, drag ->
                                    change.consume()
                                    val current = placement.rect.clamped()
                                    val nx = (current.x + drag.x / drawW).coerceIn(0f, 1f - current.w)
                                    val ny = (current.y + drag.y / drawH).coerceIn(0f, 1f - current.h)
                                    onMove(placement.id, NormalizedRect(nx, ny, current.w, current.h))
                                },
                            )
                        }
                        .clickable { onSelect(placement.id) },
                ) {
                    Image(
                        bitmap = stampBmp.asImageBitmap(),
                        contentDescription = "Signature",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(2.dp),
                    )
                    if (selected) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(18.dp)
                                .background(Safelight, RoundedCornerShape(2.dp))
                                .pointerInput(placement.id, placement.rect, drawW, drawH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        val current = placement.rect.clamped()
                                        val nw = (current.w + drag.x / drawW).coerceIn(0.08f, 1f - current.x)
                                        val nh = (current.h + drag.y / drawH).coerceIn(0.05f, 1f - current.y)
                                        onMove(placement.id, NormalizedRect(current.x, current.y, nw, nh))
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawSignatureDialog(
    onDismiss: () -> Unit,
    onUse: (ByteArray) -> Unit,
) {
    var clearTick by remember { mutableStateOf(0) }
    var pathSnapshot by remember { mutableStateOf<Path?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Tray, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Draw signature", color = Chalk, fontWeight = FontWeight.Medium, fontSize = 18.sp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White)
                    .border(1.dp, Edge, RoundedCornerShape(6.dp)),
            ) {
                AndroidView(
                    factory = { ctx ->
                        SignaturePadView(ctx).also { view ->
                            view.onPathChanged = { pathSnapshot = Path(it) }
                        }
                    },
                    update = { view ->
                        if (clearTick > 0) view.clear()
                        view.onPathChanged = { pathSnapshot = Path(it) }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { clearTick += 1; pathSnapshot = null }) {
                    Text("Clear", color = Chalk)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel", color = Dim) }
                Button(
                    onClick = {
                        val path = pathSnapshot
                        if (path == null || path.isEmpty) return@Button
                        val png = rasterizePath(path, 900, 360) ?: return@Button
                        onUse(png)
                    },
                    shape = RoundedCornerShape(6.dp),
                ) { Text("Use", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

private class SignaturePadView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    var onPathChanged: ((Path) -> Unit)? = null

    fun clear() {
        path.reset()
        invalidate()
        onPathChanged?.invoke(path)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(AndroidColor.WHITE)
        canvas.drawPath(path, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                path.moveTo(event.x, event.y)
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> path.lineTo(event.x, event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onPathChanged?.invoke(path)
        }
        invalidate()
        return true
    }
}

private fun rasterizePath(path: Path, width: Int, height: Int): ByteArray? {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(AndroidColor.TRANSPARENT, PorterDuff.Mode.CLEAR)
    val bounds = android.graphics.RectF()
    path.computeBounds(bounds, true)
    if (bounds.width() < 2f || bounds.height() < 2f) return null
    val pad = 24f
    val scale = minOf(
        (width - pad * 2) / bounds.width().coerceAtLeast(1f),
        (height - pad * 2) / bounds.height().coerceAtLeast(1f),
    )
    canvas.translate(
        pad + (width - pad * 2 - bounds.width() * scale) / 2f - bounds.left * scale,
        pad + (height - pad * 2 - bounds.height() * scale) / 2f - bounds.top * scale,
    )
    canvas.scale(scale, scale)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 5f / scale
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    canvas.drawPath(path, paint)
    val out = ByteArrayOutputStream()
    if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
    return out.toByteArray()
}

private fun stampFile(context: Context): File = File(context.filesDir, SAVED_STAMP_NAME)

private fun loadSavedStamp(context: Context): ByteArray? {
    val file = stampFile(context)
    if (!file.exists()) return null
    return runCatching { file.readBytes() }.getOrNull()
}

private fun saveStamp(context: Context, bytes: ByteArray) {
    runCatching { stampFile(context).writeBytes(bytes) }
}

private fun readBytes(context: Context, uri: Uri): ByteArray? =
    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()

private fun openPdfPages(context: Context, uri: Uri): List<Bitmap>? {
    return try {
        context.contentResolver.takePersistableUriPermission(
            uri,
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount <= 0) return null
                if (renderer.pageCount > SIGN_MAX_PAGES) return null
                buildList {
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val scale = 1650f / maxOf(page.width, page.height).coerceAtLeast(1)
                            val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                            val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(AndroidColor.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            add(bmp)
                        }
                    }
                }
            }
        }
    } catch (_: SecurityException) {
        openPdfPagesWithoutPersist(context, uri)
    } catch (_: Exception) {
        null
    }
}

private fun openPdfPagesWithoutPersist(context: Context, uri: Uri): List<Bitmap>? {
    return try {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount <= 0 || renderer.pageCount > SIGN_MAX_PAGES) return null
                buildList {
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val scale = 1650f / maxOf(page.width, page.height).coerceAtLeast(1)
                            val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                            val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(AndroidColor.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            add(bmp)
                        }
                    }
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

private fun bakeCaption(stamp: Bitmap, caption: String?): Bitmap {
    if (caption.isNullOrBlank()) return stamp
    val pad = 12
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        textSize = (stamp.height * 0.22f).coerceIn(22f, 48f)
    }
    val textW = textPaint.measureText(caption)
    val width = maxOf(stamp.width, textW.roundToInt() + pad * 2)
    val height = stamp.height + (textPaint.textSize * 1.4f).roundToInt() + pad
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(AndroidColor.TRANSPARENT, PorterDuff.Mode.CLEAR)
    val left = ((width - stamp.width) / 2f)
    canvas.drawBitmap(stamp, left, 0f, null)
    canvas.drawText(caption, (width - textW) / 2f, stamp.height + textPaint.textSize, textPaint)
    return out
}

private fun exportSignedPdf(
    context: Context,
    pages: List<Bitmap>,
    placements: List<SignPlacement>,
): Boolean {
    return try {
        val isoDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val pdfPages = pages.mapIndexed { index, pageBmp ->
            var pixels = IntArray(pageBmp.width * pageBmp.height)
            pageBmp.getPixels(pixels, 0, pageBmp.width, 0, 0, pageBmp.width, pageBmp.height)
            placements.filter { it.pageIndex == index }.forEach { placement ->
                val stampSrc = BitmapFactory.decodeByteArray(placement.assetPng, 0, placement.assetPng.size)
                    ?: return@forEach
                val caption = SignEngine.caption(placement.printedName, placement.includeDate, isoDate)
                val stamped = bakeCaption(stampSrc, caption)
                val stampPixels = IntArray(stamped.width * stamped.height)
                stamped.getPixels(stampPixels, 0, stamped.width, 0, 0, stamped.width, stamped.height)
                pixels = SignEngine.compositeArgb(
                    pixels,
                    pageBmp.width,
                    pageBmp.height,
                    stampPixels,
                    stamped.width,
                    stamped.height,
                    placement.rect,
                )
            }
            val composed = Bitmap.createBitmap(pixels, pageBmp.width, pageBmp.height, Bitmap.Config.ARGB_8888)
            val jpeg = ByteArrayOutputStream()
            composed.compress(Bitmap.CompressFormat.JPEG, 85, jpeg)
            PdfPage(jpeg.toByteArray(), pageBmp.width, pageBmp.height)
        }
        val bytes = PdfWriter.build(pdfPages)
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "kapalens-signed-$stamp.pdf")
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
