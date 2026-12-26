package com.kapalens.app.data

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.AtomicFile
import android.util.Size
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
import kotlin.math.min
import kotlin.math.roundToInt

/** The phone has too little free memory for this photo at full size. */
class PhotoTooLarge : IOException("Photo too large")

/** Private copies of the chosen photos, the saved draft, and exported pictures. */
class PhotoStore(private val context: Context) {
    private val folder = File(context.filesDir, "draft").apply { mkdirs() }
    private val draft = AtomicFile(File(folder, "edit.json"))
    private val shared get() = File(context.cacheDir, "shared").apply { mkdirs() }

    /** Keeps the original file as Android provides it, without resizing or recompressing. Returns its file name and upright aspect ratio. */
    fun import(uri: Uri): Pair<String, Float> {
        val name = "${UUID.randomUUID()}.photo"
        val file = File(folder, name)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not read photo")
            input.use { from -> file.outputStream().use { from.copyTo(it) } }
            // A small decode proves the file is a readable photo before anything replaces the current draft.
            var aspect = 1f
            decode(name) { size -> aspect = size.width.toFloat() / size.height; 256f / max(size.width, size.height) }.recycle()
            return name to aspect
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** A reduced copy, for the screen only. */
    fun load(name: String, edge: Int): Bitmap = decode(name) { edge.toFloat() / max(it.width, it.height) }

    /** Every pixel of the photo. */
    fun loadFull(name: String): Bitmap = decode(name) { checkRoom(it.width.toLong() * it.height * 2); 1f }

    /** No smaller than is needed to cover a [w] x [h] picture. */
    fun loadToCover(name: String, w: Int, h: Int): Bitmap = decode(name) { size ->
        max(w.toFloat() / size.width, h.toFloat() / size.height).also { k ->
            val used = min(k, 1f)
            checkRoom((size.width * used).toLong() * (size.height * used).toLong())
        }
    }

    /** Android kills an app that uses too much memory, so stop first and say why. */
    private fun checkRoom(pixels: Long) {
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        if (pixels * 4 > memory.availMem) throw PhotoTooLarge()
    }

    /** ImageDecoder already applies the camera's rotation. [scale] is only used to make a photo smaller. */
    private fun decode(name: String, scale: (Size) -> Float): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(folder, name))) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = scale(info.size)
            if (k < 1f) d.setTargetSize(
                (info.size.width * k).roundToInt().coerceAtLeast(1),
                (info.size.height * k).roundToInt().coerceAtLeast(1),
            )
        }

    fun newCameraUri(): Uri = uriFor(File(shared, "camera.jpg"))

    private fun uriFor(f: File) = FileProvider.getUriForFile(context, "${context.packageName}.files", f)

    private val settings = context.getSharedPreferences("export", Context.MODE_PRIVATE)

    var keepDetails: Boolean
        get() = settings.getBoolean("details", true)
        set(on) = settings.edit().putBoolean("details", on).apply()

    /** Writes the JPEG, with the camera details of the photo called [name] if the user keeps them. */
    private fun write(picture: Bitmap, name: String, to: File) {
        to.outputStream().use { if (!picture.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Could not write image") }
        if (keepDetails) CameraDetails.copy(File(folder, name), to, picture.width, picture.height)
    }

    fun shareFile(picture: Bitmap, name: String): Uri = uriFor(File(shared, "photo.jpg").also { write(picture, name, it) })

    fun saveToGallery(picture: Bitmap, name: String): Uri {
        val resolver = context.contentResolver
        val finished = File(context.cacheDir, "saving.jpg")
        try {
            write(picture, name, finished)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Kapalens_${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Kapalens")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Gallery unavailable")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("Could not write image")
                out.use { to -> finished.inputStream().use { it.copyTo(to) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                return uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } finally {
            finished.delete()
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
        folder.listFiles()?.filter { !it.name.startsWith("edit.json") && it.name !in keep }?.forEach { it.delete() }
    }

    private fun floats(vararg v: Float) = JSONArray(v.map { it.toDouble() })
    private fun JSONArray.f(i: Int) = getDouble(i).toFloat()
}
