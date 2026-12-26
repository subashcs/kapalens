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
import com.kapalens.app.engine.AnalysisResult
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.PhotoAnalyzer
import com.kapalens.app.engine.PhotoEngine
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.model.Crop
import com.kapalens.app.model.EditDoc
import com.kapalens.app.model.Framing
import com.kapalens.app.model.TextItem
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

    var doc by mutableStateOf(EditDoc()); private set
    var editing by mutableStateOf(false); private set
    var hasDraft by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)
    var selectedText by mutableStateOf<Long?>(null)
    var cropping by mutableStateOf(false)
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var preview by mutableStateOf<Preview?>(null); private set

    /** Suggestions for the open photo, or null until it has been analyzed. */
    var analysis by mutableStateOf<AnalysisResult?>(null); private set

    val filterThumbs = mutableStateMapOf<PhotoFilter, Bitmap>()
    val effectThumbs = mutableStateMapOf<Effect, Bitmap>()

    private val past = ArrayDeque<EditDoc>()
    private val future = ArrayDeque<EditDoc>()
    private var saveJob: Job? = null
    private var thumbJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { store.loadDraft() }
            if (saved != null) { doc = saved; hasDraft = true }
            withContext(Dispatchers.IO) { store.prune(saved?.files.orEmpty()) }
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
        if (past.lastOrNull() != doc) past.addLast(doc)
        if (past.size > 50) past.removeFirst()
        future.clear()
        flags()
    }

    fun undo() = step(past, future)
    fun redo() = step(future, past)

    private fun step(from: ArrayDeque<EditDoc>, to: ArrayDeque<EditDoc>) {
        while (from.isNotEmpty()) {
            val next = from.removeLast()
            if (next != doc) { to.addLast(doc); set(next); break }
        }
        flags()
        if (doc.texts.none { it.id == selectedText }) selectedText = null
    }

    private fun flags() { canUndo = past.isNotEmpty(); canRedo = future.isNotEmpty() }

    private fun set(next: EditDoc) {
        doc = next
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            val now = doc
            if (now.photo == null) return@launch
            withContext(Dispatchers.IO) { runCatching { store.saveDraft(now) } }
                .onSuccess { hasDraft = true }
                .onFailure { Log.w(TAG, "Draft not saved", it) }
        }
    }

    /** The app may be killed in the background, so do not wait for the usual delay. */
    fun saveNow() {
        saveJob?.cancel()
        if (editing && doc.photo != null) runCatching { store.saveDraft(doc) }
    }

    fun setLook(look: Look) = set(doc.copy(look = look))

    fun applyAutoEnhance() {
        val result = analysis ?: return
        checkpoint()
        setLook(doc.look.copy(adjust = result.autoAdjust))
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

    fun open(uri: Uri) = importing(uri) { (name, aspect) ->
        past.clear(); future.clear(); flags()
        selectedText = null; preview = null; cropping = false
        set(EditDoc(name, aspect))
        begin()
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
        // Stopped so a late result cannot bring the analysis back; begin() starts it again.
        thumbJob?.cancel()
        analysis = null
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
            preview = withContext(Dispatchers.Default) {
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Render failed", e)
            message = "Couldn't draw that photo. Try opening it again."
        }
    }

    private fun analyzeAndMakeThumbs(name: String) {
        thumbJob?.cancel()
        analysis = null
        filterThumbs.clear(); effectThumbs.clear()
        thumbJob = viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) {
                runCatching { store.load(name, THUMB * 2) }.getOrNull()
            } ?: return@launch
            analysis = withContext(Dispatchers.Default) { PhotoAnalyzer.analyze(photo.pixels()) }
            val px = withContext(Dispatchers.Default) { PhotoRenderer.cover(photo, THUMB, THUMB) }
            suspend fun thumb(look: Look) = withContext(Dispatchers.Default) {
                Bitmap.createBitmap(PhotoEngine.apply(px, THUMB, THUMB, look)!!, THUMB, THUMB, Bitmap.Config.ARGB_8888)
            }
            for (f in PhotoFilter.entries) filterThumbs[f] = thumb(Look(filter = f))
            for (e in Effect.entries) effectThumbs[e] = thumb(Look(effect = e, effectAmount = .8f))
        }
    }

    // ---- Export ----

    var keepDetails by mutableStateOf(store.keepDetails); private set
    fun chooseDetails(on: Boolean) { keepDetails = on; store.keepDetails = on }

    fun save(done: (Uri) -> Unit) = export("Saving", done, store::saveToGallery)
    fun share(done: (Uri) -> Unit) = export("Preparing to share", done, store::shareFile)

    private fun export(label: String, done: (Uri) -> Unit, write: (Bitmap, String) -> Uri) {
        if (busy != null) return
        val now = doc
        val name = now.photo ?: return
        busy = label
        viewModelScope.launch {
            try {
                val uri = withContext(Dispatchers.Default) {
                    val photo = store.loadFull(name)
                    var overlay: Bitmap? = null
                    val out = try {
                        overlay = now.overlay?.let { PhotoRenderer.size(photo, now.framing).let { (w, h) -> store.loadToCover(it, w, h) } }
                        PhotoRenderer.finish(photo, overlay, now) { isActive } ?: throw CancellationException()
                    } finally {
                        photo.recycle()
                        overlay?.recycle()
                    }
                    try { withContext(Dispatchers.IO) { write(out, name) } } finally { out.recycle() }
                }
                done(uri)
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
