package com.pagetoon.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pagetoon.app.data.PhotoStore
import com.pagetoon.app.engine.Adjust
import com.pagetoon.app.engine.ComicFilter
import com.pagetoon.app.engine.ComicStyle
import com.pagetoon.app.model.Bubble
import com.pagetoon.app.model.BubbleType
import com.pagetoon.app.model.ComicDoc
import com.pagetoon.app.model.MAX_PANELS
import com.pagetoon.app.model.PAGE_WIDTH
import com.pagetoon.app.model.PageLayout
import com.pagetoon.app.model.Panel
import com.pagetoon.app.render.PageRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val store: PhotoStore = (app as PagetoonApp).store

    var doc by mutableStateOf(ComicDoc()); private set
    var editing by mutableStateOf(false); private set
    var hasDraft by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf<String?>(null); private set
    var rendering by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var selectedBubble by mutableStateOf<Long?>(null)
    var canUndo by mutableStateOf(false); private set

    /** Preview-size photos by file name: untouched, and in the current style. */
    val originals = mutableStateMapOf<String, Bitmap>()
    val filtered = mutableStateMapOf<String, Bitmap>()
    val thumbs = mutableStateMapOf<ComicStyle, Bitmap>()

    private val history = ArrayDeque<ComicDoc>()
    private var renderedWith: Pair<ComicStyle, Adjust>? = null
    private var thumbPhoto: String? = null
    private var renderJob: Job? = null
    private var thumbJob: Job? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { store.loadDraft() }
            if (saved != null) { doc = saved; hasDraft = true }
            withContext(Dispatchers.IO) { store.prune(saved?.photos().orEmpty()) }
            ready = true
        }
    }

    private fun ComicDoc.photos() = panels.mapNotNull { it.photo }.toSet()

    // ---- Changing the page ----

    /** Call once before a change, or once at the start of a drag, so undo steps back over all of it. */
    fun checkpoint() {
        if (history.lastOrNull() == doc) return
        history.addLast(doc)
        if (history.size > 40) history.removeFirst()
        canUndo = true
    }

    fun undo() {
        while (history.isNotEmpty()) {
            val previous = history.removeLast()
            if (previous != doc) { set(previous); break }
        }
        canUndo = history.isNotEmpty()
        if (doc.bubbles.none { it.id == selectedBubble }) selectedBubble = null
    }

    private fun set(next: ComicDoc) {
        val old = doc
        doc = next
        if (next.style != old.style || next.adjust != old.adjust || next.photos() != old.photos()) render()
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            persist()
        }
    }

    private suspend fun persist() {
        val now = doc
        if (!now.hasPhotos) return
        withContext(Dispatchers.IO) { runCatching { store.saveDraft(now) } }
            .onSuccess { hasDraft = true }
            .onFailure { Log.w(TAG, "Draft not saved", it) }
    }

    /** The app may be killed in the background, so do not wait for the usual delay. */
    fun saveNow() {
        saveJob?.cancel()
        if (editing && doc.hasPhotos) runCatching { store.saveDraft(doc) }
    }

    fun setStyle(s: ComicStyle) { if (s != doc.style) { checkpoint(); set(doc.copy(style = s, adjust = s.defaults)) } }
    fun setAdjust(a: Adjust) = set(doc.copy(adjust = a))
    fun setLayout(l: PageLayout) {
        if (l == doc.layout) return
        checkpoint()
        val height = doc.copy(layout = l).pageHeight
        val k = height / doc.pageHeight
        // Reframe photos for the new shapes and keep lettering at the same relative height.
        set(doc.copy(
            layout = l,
            panels = doc.panels.map { it.copy(zoom = 1f, dx = 0f, dy = 0f) },
            bubbles = doc.bubbles.map { it.copy(y = it.y * k, tailY = it.tailY * k) },
        ))
    }
    fun setPanel(i: Int, p: Panel) = set(doc.copy(panels = doc.panels.toMutableList().also { it[i] = p }))
    fun setBubble(b: Bubble) = set(doc.copy(bubbles = doc.bubbles.map { if (it.id == b.id) b else it }))

    fun addBubble(type: BubbleType) {
        checkpoint()
        val h = doc.pageHeight
        val step = (doc.bubbles.size % 4) * 45f
        val id = (doc.bubbles.maxOfOrNull { it.id } ?: 0L) + 1
        val y = h * .2f + step
        set(doc.copy(bubbles = doc.bubbles + Bubble(id, type, type.sample, 330f + step, y, 1.15f, 480f + step, y + 170f)))
        selectedBubble = id
    }

    fun deleteBubble(id: Long) {
        checkpoint()
        set(doc.copy(bubbles = doc.bubbles.filter { it.id != id }))
        selectedBubble = null
    }

    // ---- Photos ----

    fun startWith(uris: List<Uri>) = importing(uris) { photos ->
        history.clear(); canUndo = false; selectedBubble = null
        val panels = List(MAX_PANELS) { i -> photos.getOrNull(i)?.let { Panel(it.first, it.second) } ?: Panel() }
        set(ComicDoc(PageLayout.forPhotos(photos.size), panels))
        editing = true
    }

    /** Fills [index] first, then any other empty panels on the page. */
    fun addPhotos(index: Int, uris: List<Uri>) = importing(uris) { photos ->
        checkpoint()
        val panels = doc.panels.toMutableList()
        val slots = listOf(index) + doc.layout.cells.indices.filter { it != index && panels[it].photo == null }
        photos.zip(slots).forEach { (p, slot) -> panels[slot] = Panel(p.first, p.second) }
        set(doc.copy(panels = panels))
    }

    private fun importing(uris: List<Uri>, done: (List<Pair<String, Float>>) -> Unit) {
        if (uris.isEmpty() || busy != null) return
        busy = "Opening photos"
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { uris.take(MAX_PANELS).map { runCatching { store.import(it) } } }
            val good = results.mapNotNull { it.getOrNull() }
            results.mapNotNull { it.exceptionOrNull() }.forEach { Log.w(TAG, "Import failed", it) }
            busy = null
            if (good.isNotEmpty()) done(good)
            if (good.size < results.size) message =
                if (good.isEmpty()) "Couldn't open that photo. Try another one." else "Some photos couldn't be opened."
        }
    }

    fun continueDraft() { editing = true; render() }

    fun goHome() {
        saveNow()
        hasDraft = doc.hasPhotos
        selectedBubble = null
        editing = false
    }

    fun newCameraUri(): Uri = store.newCameraUri()

    // ---- Rendering ----

    private fun render() {
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            rendering = true
            try {
                delay(60) // Lets a moving slider settle.
                val now = doc
                val look = now.style to now.adjust
                val names = now.photos()
                originals.keys.filter { it !in names }.forEach { originals.remove(it); filtered.remove(it) }
                for (name in names) {
                    val photo = originals[name] ?: withContext(Dispatchers.IO) { store.load(name, PREVIEW_EDGE) }
                        .also { originals[name] = it }
                    if (renderedWith == look && filtered[name] != null) continue
                    filtered[name] = comic(photo, now.style, now.adjust)
                }
                renderedWith = look
                now.panels.firstNotNullOfOrNull { it.photo }?.let { makeThumbs(it) }
            } catch (e: CancellationException) {
                renderedWith = null
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Render failed", e)
                message = "Couldn't draw that photo. Try replacing it."
            } finally {
                if (isActive) rendering = false
            }
        }
    }

    private fun makeThumbs(name: String) {
        if (name == thumbPhoto) return
        thumbPhoto = name
        val photo = originals[name] ?: return
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch {
            val side = minOf(photo.width, photo.height)
            val small = withContext(Dispatchers.Default) {
                val square = Bitmap.createBitmap(photo, (photo.width - side) / 2, (photo.height - side) / 2, side, side)
                Bitmap.createScaledBitmap(square, 200, 200, true)
            }
            // Larger marks than true scale, so each look is recognisable at this size.
            for (s in ComicStyle.entries) thumbs[s] = comic(small, s, s.defaults, .38f)
        }
    }

    private suspend fun comic(photo: Bitmap, style: ComicStyle, adj: Adjust, unit: Float? = null): Bitmap =
        withContext(Dispatchers.Default) {
            val w = photo.width
            val h = photo.height
            val pixels = IntArray(w * h)
            photo.getPixels(pixels, 0, w, 0, 0, w, h)
            val out = ComicFilter.apply(pixels, w, h, style, adj, unit ?: (minOf(w, h) / 1080f)) { isActive }
                ?: throw CancellationException("Replaced by a newer look")
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }

    // ---- Export ----

    fun save(done: (Uri) -> Unit) = export("Saving", done) { store.saveToGallery(it) }
    fun share(done: (Uri) -> Unit) = export("Preparing to share", done) { store.shareFile(it) }

    private fun export(label: String, done: (Uri) -> Unit, write: (Bitmap) -> Uri) {
        if (busy != null) return
        busy = label
        val now = doc
        viewModelScope.launch {
            try {
                val uri = withContext(Dispatchers.Default) {
                    val width = EXPORT_WIDTH
                    val page = Bitmap.createBitmap(width, (width * now.pageHeight / PAGE_WIDTH).roundToInt(), Bitmap.Config.ARGB_8888)
                    val art = arrayOfNulls<Bitmap>(MAX_PANELS)
                    now.layout.cells.indices.forEach { i ->
                        now.panels[i].photo?.let { art[i] = comic(store.load(it, PhotoStore.EXPORT_EDGE), now.style, now.adjust) }
                    }
                    PageRenderer.draw(Canvas(page), width.toFloat(), now) { art[it] }
                    withContext(Dispatchers.IO) { write(page) }
                }
                done(uri)
            } catch (e: CancellationException) {
                throw e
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
        const val TAG = "Pagetoon"
        const val PREVIEW_EDGE = 1200
        const val EXPORT_WIDTH = 2160
    }
}
