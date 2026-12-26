package com.kapalens.app

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kapalens.app.data.PhotoStore
import com.kapalens.app.data.PhotoTooLarge
import com.kapalens.app.export.exportBatch
import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.AnalysisResult
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Channel
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Histogram
import com.kapalens.app.engine.HistogramReading
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.PhotoAnalyzer
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.model.BATCH_LIMIT
import com.kapalens.app.model.Batch
import com.kapalens.app.model.BatchHistory
import com.kapalens.app.model.Crop
import com.kapalens.app.model.Draft
import com.kapalens.app.model.EditDoc
import com.kapalens.app.model.Framing
import com.kapalens.app.model.LookField
import com.kapalens.app.model.TextItem
import com.kapalens.app.model.withLookField
import com.kapalens.app.render.PhotoRenderer
import com.kapalens.app.render.PhotoRenderer.pixels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the editor shows. [whole] means the crop has not been applied, so it can be adjusted. */
class Preview(val before: Bitmap, val after: Bitmap, val whole: Boolean)

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val store: PhotoStore = (app as KapalensApp).store

    var batch by mutableStateOf(Batch()); private set
    var selected by mutableStateOf(setOf<String>()); private set
    var isolated by mutableStateOf(false); private set
    var copiedLook by mutableStateOf<Look?>(null); private set
    val doc: EditDoc get() = batch.photos.find { it.photo == open } ?: batch.photos.firstOrNull() ?: EditDoc()
    private var open by mutableStateOf<String?>(null)
    var editing by mutableStateOf(false); private set
    var hasDraft by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)
    var selectedText by mutableStateOf<Long?>(null)
    var cropping by mutableStateOf(false)
    var showHistogram by mutableStateOf(store.showHistogram); private set
    var showClipMarks by mutableStateOf(store.showClipMarks); private set
    fun chooseHistogram(on: Boolean) { showHistogram = on; store.showHistogram = on }
    fun chooseClipMarks(on: Boolean) { showClipMarks = on; store.showClipMarks = on }
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var preview by mutableStateOf<Preview?>(null); private set
    var originalReading by mutableStateOf<HistogramReading?>(null); private set
    var editReading by mutableStateOf<HistogramReading?>(null); private set

    /** Suggestions for the open photo, or null until it has been analyzed. */
    var analysis by mutableStateOf<AnalysisResult?>(null); private set

    val filterThumbs = mutableStateMapOf<PhotoFilter, Bitmap>()
    val effectThumbs = mutableStateMapOf<Effect, Bitmap>()

    private val history = BatchHistory()
    private var saveJob: Job? = null
    private var thumbJob: Job? = null
    private var histJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { store.loadDraft() }
            if (saved != null) {
                batch = saved.batch
                open = saved.open
                selected = saved.selected.toSet()
                hasDraft = true
            }
            withContext(Dispatchers.IO) { store.prune(saved?.batch?.photos?.flatMap { it.files }?.toSet().orEmpty()) }
            ready = true
        }
        // Finishes each preview before starting the newest one, so the photo keeps up with a moving slider.
        viewModelScope.launch {
            snapshotFlow {
                if (editing) doc.photo?.let {
                    Shot(it, if (cropping) doc.framing.copy(crop = Crop.FULL) else doc.framing, cropping, doc.look, doc.overlay)
                } else null
            }.conflate().collect { if (it != null) render(it) }
        }
    }

    // ---- Changing the document ----

    /** Call once before a change, or once at the start of a drag, so undo steps back over all of it. */
    fun checkpoint() {
        history.checkpoint(batch)
        flags()
    }

    fun undo() {
        history.undo(batch)?.let { restore(it) }
        flags()
        if (doc.texts.none { it.id == selectedText }) selectedText = null
    }

    fun redo() {
        history.redo(batch)?.let { restore(it) }
        flags()
        if (doc.texts.none { it.id == selectedText }) selectedText = null
    }

    private fun flags() { canUndo = history.canUndo; canRedo = history.canRedo }

    private fun restore(next: Batch) {
        val changed = next.photos.firstOrNull { photo -> batch.photos.none { it == photo } }?.photo
        batch = next
        selected = selected.filter { name -> next.photos.any { it.photo == name } }.toSet()
        if (changed != null && next.photos.any { it.photo == changed }) openPhoto(changed)
        else if (next.photos.none { it.photo == open }) {
            open = next.photos.firstOrNull()?.photo
            clearReadings()
        }
        if (selected.isEmpty()) selected = setOfNotNull(open)
        persist()
    }

    private fun set(next: EditDoc) {
        batch = if (batch.photos.isEmpty()) Batch(listOf(next)) else batch.replace(next)
        persist()
    }

    private fun replaceBatch(next: Batch) {
        batch = next
        persist()
    }

    private fun persist() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            val now = currentDraft() ?: return@launch
            withContext(Dispatchers.IO) { runCatching { store.saveDraft(now) } }
                .onSuccess { hasDraft = true }
                .onFailure { Log.w(TAG, "Draft not saved", it) }
        }
    }

    private fun currentDraft(): Draft? {
        val photos = batch.photos.filter { it.photo != null }
        if (photos.isEmpty()) return null
        return Draft(Batch(photos), open ?: photos.first().photo, selected.filter { name -> photos.any { it.photo == name } })
    }

    /** The app may be killed in the background, so do not wait for the usual delay. */
    fun saveNow() {
        saveJob?.cancel()
        currentDraft()?.let { runCatching { store.saveDraft(it) } }
    }

    fun setLook(look: Look) = set(doc.copy(look = look))

    fun setLook(look: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null) {
        if (selected.size > 1 && !isolated) replaceBatch(batch.applyLookField(selected, look, field, adjust, band, channel))
        else set(doc.withLookField(look, field, adjust, band, channel))
    }

    fun applyAutoEnhance() {
        checkpoint()
        val targets = if (isolated || selected.size <= 1) listOf(doc) else batch.photos.filter { it.photo in selected }
        viewModelScope.launch {
            var next = batch
            for (photo in targets) {
                val name = photo.photo ?: continue
                val adjust = withContext(Dispatchers.Default) {
                    runCatching { PhotoAnalyzer.analyze(store.load(name, THUMB * 2).pixels()).autoAdjust }.getOrNull()
                } ?: continue
                next = next.replace(photo.copy(look = photo.look.copy(adjust = adjust)))
            }
            replaceBatch(next)
            analysis = doc.photo?.let { name ->
                withContext(Dispatchers.Default) { runCatching { PhotoAnalyzer.analyze(store.load(name, THUMB * 2).pixels()) }.getOrNull() }
            }
        }
    }

    fun setFraming(f: Framing) = set(doc.copy(framing = f))
    fun setText(t: TextItem) = set(doc.copy(texts = doc.texts.map { if (it.id == t.id) t else it }))

    fun addText(words: String) {
        checkpoint()
        val id = (doc.texts.maxOfOrNull { it.id } ?: 0L) + 1
        set(doc.copy(texts = doc.texts + TextItem(id, words, y = .5f + (doc.texts.size % 4) * .08f)))
        selectedText = id
    }

    fun deleteText(id: Long) {
        checkpoint()
        set(doc.copy(texts = doc.texts.filter { it.id != id }))
        selectedText = null
    }

    fun removeOverlay() { checkpoint(); set(doc.copy(overlay = null)) }

    // ---- Photos ----

    fun open(uri: Uri) = open(listOf(uri))

    fun open(uris: List<Uri>) {
        if (busy != null || uris.isEmpty()) return
        val chosen = uris.take(BATCH_LIMIT)
        if (uris.size > BATCH_LIMIT) message = "Only the first 30 photos were opened."
        busy = if (chosen.size == 1) "Opening photo" else "Opening 1 of ${chosen.size}"
        viewModelScope.launch {
            val opened = mutableListOf<EditDoc>()
            var failed = 0
            chosen.forEachIndexed { i, uri ->
                busy = if (chosen.size == 1) "Opening photo" else "Opening ${i + 1} of ${chosen.size}"
                val result = withContext(Dispatchers.IO) { runCatching { store.import(uri) } }
                result.onSuccess { (name, aspect) -> opened += EditDoc(name, aspect) }.onFailure {
                    failed++
                    Log.w(TAG, "Import failed", it)
                }
            }
            busy = null
            if (opened.isEmpty()) {
                message = if (chosen.size == 1) "Couldn't open that photo. Try another one." else "Couldn't open those photos. Try others."
                return@launch
            }
            if (failed > 0) message = if (failed == 1) "1 photo couldn't be opened." else "$failed photos couldn't be opened."
            history.clear(); flags()
            selectedText = null; preview = null; clearReadings(); cropping = false; isolated = false
            batch = Batch(opened)
            open = opened.first().photo
            selected = opened.mapNotNull { it.photo }.toSet()
            persist()
            begin()
        }
    }

    fun add(uris: List<Uri>) {
        if (busy != null || uris.isEmpty()) return
        val room = batch.remaining
        if (room == 0) {
            message = "A batch holds 30 photos."
            return
        }
        val chosen = uris.take(room)
        if (uris.size > room) message = if (room == 1) "Only 1 more photo fits in this batch." else "Only $room more photos fit in this batch."
        busy = if (chosen.size == 1) "Opening photo" else "Opening 1 of ${chosen.size}"
        viewModelScope.launch {
            val opened = mutableListOf<EditDoc>()
            var failed = 0
            chosen.forEachIndexed { i, uri ->
                busy = if (chosen.size == 1) "Opening photo" else "Opening ${i + 1} of ${chosen.size}"
                val result = withContext(Dispatchers.IO) { runCatching { store.import(uri) } }
                result.onSuccess { (name, aspect) -> opened += EditDoc(name, aspect) }.onFailure {
                    failed++
                    Log.w(TAG, "Import failed", it)
                }
            }
            busy = null
            if (opened.isEmpty()) {
                message = if (chosen.size == 1) "Couldn't open that photo. Try another one." else "Couldn't open those photos. Try others."
                return@launch
            }
            if (failed > 0) message = if (failed == 1) "1 photo couldn't be opened." else "$failed photos couldn't be opened."
            checkpoint()
            batch = batch.append(opened)
            selected = selected + opened.mapNotNull { it.photo }
            persist()
        }
    }

    fun setOverlay(uri: Uri) = importing(uri) { (name, _) -> checkpoint(); set(doc.copy(overlay = name)) }

    private fun importing(uri: Uri, done: (Pair<String, Float>) -> Unit) {
        if (busy != null) return
        busy = "Opening photo"
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { store.import(uri) } }
            busy = null
            result.onSuccess(done).onFailure {
                Log.w(TAG, "Import failed", it)
                message = "Couldn't open that photo. Try another one."
            }
        }
    }

    fun continueDraft() = begin()

    fun toggle(name: String) {
        selected = if (name in selected) selected - name else selected + name
        persist()
    }

    fun selectAll() {
        selected = batch.photos.mapNotNull { it.photo }.toSet()
        persist()
    }

    fun openPhoto(name: String) {
        if (batch.photos.none { it.photo == name } || open == name) return
        open = name
        selectedText = null
        clearReadings()
        analyzeAndMakeThumbs(name)
        persist()
    }

    fun toggleFilmstrip(name: String) = toggle(name)

    fun isolate(on: Boolean) { isolated = on }

    fun keepOnThisPhoto() { isolated = false }

    fun applyToBatch() {
        checkpoint()
        replaceBatch(batch.applyColourAndEffect(selected, doc))
        isolated = false
    }

    fun copyEdits() { copiedLook = doc.look }

    fun pasteEdits() {
        val look = copiedLook ?: return
        checkpoint()
        val source = doc.copy(look = look)
        replaceBatch(batch.applyColourAndEffect(selected.ifEmpty { setOfNotNull(doc.photo) }, source))
    }

    fun removeSelected() {
        if (selected.isEmpty()) return
        checkpoint()
        val kept = batch.photos.filter { it.photo !in selected }
        if (kept.isEmpty()) {
            batch = Batch(); open = null; selected = emptySet(); editing = false; hasDraft = false
            preview = null
            clearReadings()
            return
        }
        batch = Batch(kept)
        selected = kept.mapNotNull { it.photo }.toSet()
        if (open == null || kept.none { it.photo == open }) {
            open = kept.first().photo
            clearReadings()
        }
        persist()
        open?.let { analyzeAndMakeThumbs(it) }
    }

    private fun begin() {
        editing = true
        analyzeAndMakeThumbs(doc.photo ?: return)
    }

    fun goHome() {
        saveNow()
        hasDraft = doc.photo != null
        selectedText = null
        cropping = false
        editing = false
        isolated = false
        // Stopped so a late result cannot bring the analysis back; begin() starts it again.
        thumbJob?.cancel()
        analysis = null
        clearReadings()
    }

    fun leaveEditor() = goHome()

    suspend fun renderThumb(doc: EditDoc): Bitmap? = withContext(Dispatchers.Default) {
        val name = doc.photo ?: return@withContext null
        runCatching {
            val photo = store.load(name, THUMB * 2)
            val framed = PhotoRenderer.frame(photo, doc.framing)
            val overlay = doc.overlay?.let { PhotoRenderer.cover(store.load(it, THUMB * 2), framed.width, framed.height) }
            val out = PhotoEngine.apply(framed.pixels(), framed.width, framed.height, doc.look, overlay) ?: return@runCatching null
            Bitmap.createBitmap(out, framed.width, framed.height, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    fun newCameraUri(): Uri = store.newCameraUri()

    // ---- Rendering ----

    private data class Shot(val photo: String, val framing: Framing, val whole: Boolean, val look: Look, val overlay: String?)

    // The latest framed photo and its pixels, reused while only colours change.
    private var base: Pair<String, Bitmap>? = null
    private var framed: Triple<Pair<String, Framing>, Bitmap, IntArray>? = null
    private var over: Pair<Triple<String, Int, Int>, IntArray>? = null

    private suspend fun render(s: Shot) {
        try {
            val next = withContext(Dispatchers.Default) {
                val photo = base?.takeIf { it.first == s.photo }?.second
                    ?: store.load(s.photo, PREVIEW_EDGE).also { base = s.photo to it }
                val key = s.photo to s.framing
                val f = framed?.takeIf { it.first == key }
                    ?: PhotoRenderer.frame(photo, s.framing).let { Triple(key, it, it.pixels()) }.also { framed = it }
                val w = f.second.width
                val h = f.second.height
                val overlay = s.overlay?.let { name ->
                    val wanted = Triple(name, w, h)
                    (over?.takeIf { it.first == wanted }
                        ?: (wanted to PhotoRenderer.cover(store.load(name, PREVIEW_EDGE), w, h)).also { over = it }).second
                }
                val out = PhotoEngine.apply(f.third, w, h, s.look, overlay)!!
                Preview(f.second, Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888), s.whole)
            }
            preview = next
            measure(next)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Render failed", e)
            message = "Couldn't draw that photo. Try opening it again."
            clearReadings()
        }
    }

    private fun measure(shown: Preview) {
        histJob?.cancel()
        histJob = viewModelScope.launch {
            val readings = withContext(Dispatchers.Default) {
                try {
                    val before = shown.before
                    val after = shown.after
                    Histogram.read(before.pixels(), before.width, before.height) to
                        Histogram.read(after.pixels(), after.width, after.height)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            // Cooperative cancel: withContext may already have finished when leave/clear runs.
            if (!isActive || !editing || preview !== shown) return@launch
            originalReading = readings?.first
            editReading = readings?.second
        }
    }

    private fun clearReadings() {
        histJob?.cancel()
        originalReading = null
        editReading = null
    }

    private fun analyzeAndMakeThumbs(name: String) {
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) {
                runCatching { store.load(name, THUMB * 2) }.getOrNull()
            } ?: return@launch
            val nextAnalysis = withContext(Dispatchers.Default) { PhotoAnalyzer.analyze(photo.pixels()) }
            val px = withContext(Dispatchers.Default) { PhotoRenderer.cover(photo, THUMB, THUMB) }
            suspend fun thumb(look: Look) = withContext(Dispatchers.Default) {
                Bitmap.createBitmap(PhotoEngine.apply(px, THUMB, THUMB, look)!!, THUMB, THUMB, Bitmap.Config.ARGB_8888)
            }
            val nextFilters = PhotoFilter.entries.associateWith { thumb(Look(filter = it)) }
            val nextEffects = Effect.entries.associateWith { thumb(Look(effect = it, effectAmount = .8f)) }
            if (doc.photo != name) return@launch
            analysis = nextAnalysis
            filterThumbs.clear(); filterThumbs.putAll(nextFilters)
            effectThumbs.clear(); effectThumbs.putAll(nextEffects)
        }
    }

    // ---- Export ----

    var keepDetails by mutableStateOf(store.keepDetails); private set
    fun chooseDetails(on: Boolean) { keepDetails = on; store.keepDetails = on }

    var exportFailed by mutableStateOf(listOf<String>()); private set
    private var exportJob: Job? = null
    private var cancelExport = false

    fun cancelExport() { cancelExport = true }

    fun save(done: (List<Uri>) -> Unit) = export(false, done)
    fun share(done: (List<Uri>) -> Unit) = export(true, done)
    fun retryExport(share: Boolean, done: (List<Uri>) -> Unit) = export(share, done, exportFailed)

    private fun export(share: Boolean, done: (List<Uri>) -> Unit, only: List<String>? = null) {
        if (busy != null) return
        val docs = batch.photos.filter { it.photo != null && (only?.contains(it.photo) ?: (selected.isEmpty() || it.photo in selected)) }
        if (docs.isEmpty()) return
        cancelExport = false
        exportFailed = emptyList()
        busy = if (share) "Preparing to share" else "Saving 1 of ${docs.size}"
        exportJob = viewModelScope.launch {
            val uris = mutableListOf<Uri>()
            val shared = mutableListOf<Pair<Bitmap, String>>()
            try {
                val report = withContext(Dispatchers.Default) {
                    exportBatch(
                        docs,
                        { cancelExport || !isActive },
                        { now ->
                            val name = now.photo!!
                            val photo = store.loadFull(name)
                            var overlay: Bitmap? = null
                            try {
                                overlay = now.overlay?.let { PhotoRenderer.size(photo, now.framing).let { (w, h) -> store.loadToCover(it, w, h) } }
                                PhotoRenderer.finish(photo, overlay, now) { isActive && !cancelExport } ?: throw CancellationException()
                            } finally {
                                photo.recycle()
                                overlay?.recycle()
                            }
                        },
                        { now, index, picture ->
                            try {
                                if (share) shared += picture to now.photo!!
                                else uris += store.saveToGallery(picture, now.photo!!, index)
                            } finally {
                                if (!share) picture.recycle()
                            }
                        },
                        { i, n -> busy = if (share) "Preparing $i of $n" else "Saving $i of $n" },
                    )
                }
                if (share && shared.isNotEmpty()) {
                    uris += withContext(Dispatchers.IO) {
                        if (shared.size == 1) listOf(store.shareFile(shared[0].first, shared[0].second))
                        else store.shareFiles(shared)
                    }
                    shared.forEach { it.first.recycle() }
                }
                exportFailed = report.failed
                when {
                    report.cancelled -> message = if (report.saved.isEmpty()) "Export stopped." else "${report.saved.size} saved, export stopped."
                    report.failed.isEmpty() && report.saved.size == 1 -> done(uris)
                    report.failed.isEmpty() -> {
                        message = "${report.saved.size} saved"
                        done(uris)
                    }
                    else -> message = "${report.saved.size} saved, ${report.failed.size} failed"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhotoTooLarge) {
                Log.w(TAG, "Export stopped", e)
                message = "This photo is too large for the free memory at full size. Close other apps and try again."
            } catch (e: Exception) {
                Log.e(TAG, "Export failed", e)
                message = "That didn't work. Check your free storage and try again."
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Export ran out of memory", e)
                message = "Not enough memory. Close other apps and try again."
            } finally {
                busy = null
            }
        }
    }

    private companion object {
        const val TAG = "Kapalens"
        const val PREVIEW_EDGE = 1200
        const val THUMB = 180
    }
}
