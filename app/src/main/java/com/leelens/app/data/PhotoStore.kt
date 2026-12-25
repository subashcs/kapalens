package com.pagetoon.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.AtomicFile
import androidx.core.content.FileProvider
import com.pagetoon.app.engine.Adjust
import com.pagetoon.app.engine.ComicStyle
import com.pagetoon.app.model.Bubble
import com.pagetoon.app.model.BubbleType
import com.pagetoon.app.model.ComicDoc
import com.pagetoon.app.model.PageLayout
import com.pagetoon.app.model.Panel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Private copies of the chosen photos, the saved draft, and exported pictures. */
class PhotoStore(private val context: Context) {
    private val folder = File(context.filesDir, "draft").apply { mkdirs() }
    private val draft = AtomicFile(File(folder, "draft.json"))
    private val shared get() = File(context.cacheDir, "shared").apply { mkdirs() }

    /** Copies a photo in, upright and at export size. Returns its file name and aspect ratio. */
    fun import(uri: Uri): Pair<String, Float> {
        val bmp = decode(ImageDecoder.createSource(context.contentResolver, uri), EXPORT_EDGE)
        val name = "${UUID.randomUUID()}.jpg"
        File(folder, name).outputStream().use {
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Could not store photo")
        }
        return name to bmp.width.toFloat() / bmp.height
    }

    fun load(name: String, edge: Int): Bitmap = decode(ImageDecoder.createSource(File(folder, name)), edge)

    /** ImageDecoder already applies the camera's rotation. */
    private fun decode(source: ImageDecoder.Source, edge: Int): Bitmap =
        ImageDecoder.decodeBitmap(source) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = edge.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1f) d.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1),
            )
        }

    fun newCameraUri(): Uri = uriFor(File(shared, "camera.jpg"))

    private fun uriFor(f: File) = FileProvider.getUriForFile(context, "${context.packageName}.files", f)

    fun shareFile(page: Bitmap): Uri {
        val f = File(shared, "comic.jpg")
        f.outputStream().use { if (!page.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Could not write image") }
        return uriFor(f)
    }

    fun saveToGallery(page: Bitmap): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Pagetoon_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Pagetoon")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Gallery unavailable")
        try {
            val ok = resolver.openOutputStream(uri)?.use { page.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (ok != true) throw IOException("Could not write image")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Synchronized fun saveDraft(doc: ComicDoc) {
        val json = JSONObject()
            .put("layout", doc.layout.name).put("style", doc.style.name)
            .put("adjust", JSONArray(doc.adjust.run { listOf(ink, detail, dots, color).map { it.toDouble() } }))
            .put("panels", JSONArray(doc.panels.map {
                JSONObject().put("photo", it.photo ?: "").put("aspect", it.photoAspect.toDouble())
                    .put("zoom", it.zoom.toDouble()).put("dx", it.dx.toDouble()).put("dy", it.dy.toDouble())
            }))
            .put("bubbles", JSONArray(doc.bubbles.map {
                JSONObject().put("id", it.id).put("type", it.type.name).put("text", it.text)
                    .put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("size", it.size.toDouble())
                    .put("tailX", it.tailX.toDouble()).put("tailY", it.tailY.toDouble())
            }))
        val out = draft.startWrite()
        try {
            out.write(json.toString().toByteArray())
            draft.finishWrite(out)
        } catch (e: IOException) {
            draft.failWrite(out)
            throw e
        }
    }

    /** Null when there is no usable draft; a damaged one is treated the same way. */
    @Synchronized fun loadDraft(): ComicDoc? = runCatching {
        val j = JSONObject(String(draft.readFully()))
        fun JSONObject.f(k: String) = getDouble(k).toFloat()
        val a = j.getJSONArray("adjust")
        val doc = ComicDoc(
            layout = PageLayout.valueOf(j.getString("layout")),
            style = ComicStyle.valueOf(j.getString("style")),
            adjust = Adjust(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat()),
            panels = j.getJSONArray("panels").objects().map { p ->
                val name = p.getString("photo").takeIf { it.isNotEmpty() && File(folder, it).exists() }
                Panel(name, p.f("aspect"), p.f("zoom"), p.f("dx"), p.f("dy"))
            },
            bubbles = j.getJSONArray("bubbles").objects().map { b ->
                Bubble(b.getLong("id"), BubbleType.valueOf(b.getString("type")), b.getString("text"),
                    b.f("x"), b.f("y"), b.f("size"), b.f("tailX"), b.f("tailY"))
            },
        )
        doc.takeIf { it.hasPhotos }
    }.getOrNull()

    /** Deletes photo copies that nothing refers to any more. */
    @Synchronized fun prune(keep: Set<String>) {
        folder.listFiles()?.filter { it.extension == "jpg" && it.name !in keep }?.forEach { it.delete() }
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    companion object { const val EXPORT_EDGE = 2048 }
}
