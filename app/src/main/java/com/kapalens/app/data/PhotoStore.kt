package com.kapalens.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.AtomicFile
import androidx.core.content.FileProvider
import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Adjust
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Blend
import com.kapalens.app.engine.Channel
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Hsl
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.engine.Pt
import com.kapalens.app.model.Crop
import com.kapalens.app.model.EditDoc
import com.kapalens.app.model.Framing
import com.kapalens.app.model.TextFinish
import com.kapalens.app.model.TextFont
import com.kapalens.app.model.TextItem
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
    private val draft = AtomicFile(File(folder, "edit.json"))
    private val shared get() = File(context.cacheDir, "shared").apply { mkdirs() }

    /** Copies a photo in, upright and at export size. Returns its file name and aspect ratio. */
    fun import(uri: Uri): Pair<String, Float> {
        val bmp = decode(ImageDecoder.createSource(context.contentResolver, uri), EXPORT_EDGE)
        val name = "${UUID.randomUUID()}.jpg"
        File(folder, name).outputStream().use {
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 97, it)) throw IOException("Could not store photo")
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

    fun shareFile(picture: Bitmap): Uri {
        val f = File(shared, "photo.jpg")
        f.outputStream().use { if (!picture.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Could not write image") }
        return uriFor(f)
    }

    fun saveToGallery(picture: Bitmap): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Kapalens_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Kapalens")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Gallery unavailable")
        try {
            val ok = resolver.openOutputStream(uri)?.use { picture.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (ok != true) throw IOException("Could not write image")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Synchronized fun saveDraft(doc: EditDoc) {
        val k = doc.look
        val f = doc.framing
        val json = JSONObject()
            .put("photo", doc.photo ?: "").put("aspect", doc.aspect.toDouble()).put("overlay", doc.overlay ?: "")
            .put("turns", f.turns).put("flip", f.flip).put("crop", floats(f.crop.left, f.crop.top, f.crop.right, f.crop.bottom))
            .put("filter", k.filter.name).put("strength", k.strength.toDouble())
            .put("adjust", JSONObject().apply { Adj.entries.forEach { put(it.name, k.adjust[it].toDouble()) } })
            .put("hsl", JSONArray(k.hsl.map { floats(it.hue, it.sat, it.lum) }))
            .put("curves", JSONArray(k.curves.map { c -> JSONArray(c.map { floats(it.x, it.y) }) }))
            .put("effect", k.effect.name).put("effectAmount", k.effectAmount.toDouble())
            .put("blend", k.blend.name).put("blendAmount", k.blendAmount.toDouble())
            .put("texts", JSONArray(doc.texts.map {
                JSONObject().put("id", it.id).put("text", it.text).put("at", floats(it.x, it.y, it.size, it.angle))
                    .put("color", it.color).put("font", it.font.name).put("finish", it.finish.name)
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
    @Synchronized fun loadDraft(): EditDoc? = runCatching {
        val j = JSONObject(String(draft.readFully()))
        fun JSONObject.f(k: String) = getDouble(k).toFloat()
        fun file(k: String) = j.getString(k).takeIf { it.isNotEmpty() && File(folder, it).exists() }
        val crop = j.getJSONArray("crop")
        val adjust = j.getJSONObject("adjust")
        val hsl = j.getJSONArray("hsl")
        val curves = j.getJSONArray("curves")
        val texts = j.getJSONArray("texts")
        EditDoc(
            photo = file("photo"), aspect = j.f("aspect"), overlay = file("overlay"),
            framing = Framing(j.getInt("turns"), j.getBoolean("flip"), Crop(crop.f(0), crop.f(1), crop.f(2), crop.f(3))),
            look = Look(
                filter = PhotoFilter.valueOf(j.getString("filter")), strength = j.f("strength"),
                adjust = Adjust(Adj.entries.map { adjust.optDouble(it.name, 0.0).toFloat() }),
                hsl = List(Band.entries.size) { i -> hsl.getJSONArray(i).let { Hsl(it.f(0), it.f(1), it.f(2)) } },
                curves = List(Channel.entries.size) { i ->
                    curves.getJSONArray(i).let { c -> List(c.length()) { p -> c.getJSONArray(p).let { Pt(it.f(0), it.f(1)) } } }
                },
                effect = Effect.valueOf(j.getString("effect")), effectAmount = j.f("effectAmount"),
                blend = Blend.valueOf(j.getString("blend")), blendAmount = j.f("blendAmount"),
            ),
            texts = List(texts.length()) { i ->
                val t = texts.getJSONObject(i)
                val at = t.getJSONArray("at")
                TextItem(
                    t.getLong("id"), t.getString("text"), at.f(0), at.f(1), at.f(2), at.f(3),
                    t.getInt("color"), TextFont.valueOf(t.getString("font")), TextFinish.valueOf(t.getString("finish")),
                )
            },
        ).takeIf { it.photo != null }
    }.getOrNull()

    /** Deletes photo copies that nothing refers to any more. */
    @Synchronized fun prune(keep: Set<String>) {
        folder.listFiles()?.filter { it.extension == "jpg" && it.name !in keep }?.forEach { it.delete() }
    }

    private fun floats(vararg v: Float) = JSONArray(v.map { it.toDouble() })
    private fun JSONArray.f(i: Int) = getDouble(i).toFloat()

    companion object { const val EXPORT_EDGE = 4096 }
}
