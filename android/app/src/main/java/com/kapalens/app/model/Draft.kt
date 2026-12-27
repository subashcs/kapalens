package com.kapalens.app.model

import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Adjust
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Blend
import com.kapalens.app.engine.Channel
import com.kapalens.app.engine.Effect
import com.kapalens.app.engine.Hsl
import com.kapalens.app.engine.Look
import com.kapalens.app.engine.Mask
import com.kapalens.app.engine.MaskKind
import com.kapalens.app.engine.PhotoFilter
import com.kapalens.app.engine.Pt
import com.kapalens.app.engine.STRAIGHT

data class Draft(
    val batch: Batch,
    val open: String?,
    val selected: List<String>,
)

fun encodeDraft(draft: Draft): String = buildString {
    append("{\"version\":3,\"open\":")
    append(quote(draft.open.orEmpty()))
    append(",\"selected\":[")
    draft.selected.forEachIndexed { i, name ->
        if (i > 0) append(',')
        append(quote(name))
    }
    append("],\"photos\":[")
    draft.batch.photos.forEachIndexed { i, doc ->
        if (i > 0) append(',')
        append(encodeDoc(doc))
    }
    append("]}")
}

fun decodeDraft(text: String, exists: (String) -> Boolean): Draft? = runCatching {
    val root = Json.parse(text) as Json.Obj
    val photos = if (root["version"] == null) {
        listOfNotNull(decodeDoc(root, exists))
    } else {
        (root["photos"] as Json.Arr).items.mapNotNull { decodeDoc(it as Json.Obj, exists) }
    }
    if (photos.isEmpty()) return null
    val names = photos.mapNotNull { it.photo }.toSet()
    val open = (root["open"] as? Json.Str)?.value?.takeIf { it in names } ?: photos.first().photo
    val selected = ((root["selected"] as? Json.Arr)?.items?.mapNotNull { (it as? Json.Str)?.value } ?: names.toList())
        .filter { it in names }
        .ifEmpty { listOfNotNull(open) }
    Draft(Batch(photos), open, selected)
}.getOrNull()

private fun encodeDoc(doc: EditDoc): String {
    val k = doc.look
    val f = doc.framing
    return buildString {
        append("{\"photo\":").append(quote(doc.photo.orEmpty()))
        append(",\"aspect\":").append(doc.aspect)
        append(",\"overlay\":").append(quote(doc.overlay.orEmpty()))
        append(",\"turns\":").append(f.turns)
        append(",\"flip\":").append(f.flip)
        append(",\"crop\":[").append(f.crop.left).append(',').append(f.crop.top).append(',').append(f.crop.right).append(',').append(f.crop.bottom).append(']')
        append(",\"filter\":").append(quote(k.filter.name))
        append(",\"strength\":").append(k.strength)
        append(",\"adjust\":{")
        Adj.entries.forEachIndexed { i, a ->
            if (i > 0) append(',')
            append(quote(a.name)).append(':').append(k.adjust[a])
        }
        append("},\"hsl\":[")
        k.hsl.forEachIndexed { i, h ->
            if (i > 0) append(',')
            append('[').append(h.hue).append(',').append(h.sat).append(',').append(h.lum).append(']')
        }
        append("],\"curves\":[")
        k.curves.forEachIndexed { i, c ->
            if (i > 0) append(',')
            append('[')
            c.forEachIndexed { p, pt ->
                if (p > 0) append(',')
                append('[').append(pt.x).append(',').append(pt.y).append(']')
            }
            append(']')
        }
        append("],\"effect\":").append(quote(k.effect.name))
        append(",\"effectAmount\":").append(k.effectAmount)
        append(",\"blend\":").append(quote(k.blend.name))
        append(",\"blendAmount\":").append(k.blendAmount)
        append(",\"texts\":[")
        doc.texts.forEachIndexed { i, t ->
            if (i > 0) append(',')
            append("{\"id\":").append(t.id)
            append(",\"text\":").append(quote(t.text))
            append(",\"at\":[").append(t.x).append(',').append(t.y).append(',').append(t.size).append(',').append(t.angle).append(']')
            append(",\"color\":").append(t.color)
            append(",\"font\":").append(quote(t.font.name))
            append(",\"finish\":").append(quote(t.finish.name))
            append('}')
        }
        append("],\"masks\":[")
        doc.masks.forEachIndexed { i, m ->
            if (i > 0) append(',')
            append("{\"id\":").append(m.id)
            append(",\"kind\":").append(quote(m.kind.name))
            append(",\"box\":[").append(m.left).append(',').append(m.top).append(',').append(m.right).append(',').append(m.bottom).append(']')
            append(",\"feather\":").append(m.feather)
            append(",\"invert\":").append(m.invert)
            append(",\"look\":").append(encodeLook(m.look))
            if (m.points.isNotEmpty()) {
                append(",\"path\":[")
                m.points.forEachIndexed { p, pt ->
                    if (p > 0) append(',')
                    append('[').append(pt.x).append(',').append(pt.y).append(']')
                }
                append(']')
            }
            append('}')
        }
        append("]}")
    }
}

private fun encodeLook(k: Look): String = buildString {
    append("{\"filter\":").append(quote(k.filter.name))
    append(",\"strength\":").append(k.strength)
    append(",\"adjust\":{")
    Adj.entries.forEachIndexed { i, a ->
        if (i > 0) append(',')
        append(quote(a.name)).append(':').append(k.adjust[a])
    }
    append("},\"hsl\":[")
    k.hsl.forEachIndexed { i, h ->
        if (i > 0) append(',')
        append('[').append(h.hue).append(',').append(h.sat).append(',').append(h.lum).append(']')
    }
    append("],\"curves\":[")
    k.curves.forEachIndexed { i, c ->
        if (i > 0) append(',')
        append('[')
        c.forEachIndexed { p, pt ->
            if (p > 0) append(',')
            append('[').append(pt.x).append(',').append(pt.y).append(']')
        }
        append(']')
    }
    append("],\"effect\":").append(quote(k.effect.name))
    append(",\"effectAmount\":").append(k.effectAmount)
    append(",\"blend\":").append(quote(k.blend.name))
    append(",\"blendAmount\":").append(k.blendAmount)
    append('}')
}

private fun decodeDoc(j: Json.Obj, exists: (String) -> Boolean): EditDoc? {
    fun file(k: String) = (j[k] as? Json.Str)?.value?.takeIf { it.isNotEmpty() && exists(it) }
    val photo = file("photo") ?: return null
    val crop = (j["crop"] as Json.Arr).items.map { (it as Json.Num).value }
    val adjust = j["adjust"] as Json.Obj
    val hsl = (j["hsl"] as Json.Arr).items
    val curves = (j["curves"] as Json.Arr).items
    val texts = (j["texts"] as Json.Arr).items
    return EditDoc(
        photo = photo,
        aspect = (j["aspect"] as Json.Num).value,
        overlay = file("overlay"),
        framing = Framing(
            (j["turns"] as Json.Num).value.toInt(),
            (j["flip"] as Json.Bool).value,
            Crop(crop[0], crop[1], crop[2], crop[3]),
        ),
        look = Look(
            filter = PhotoFilter.valueOf((j["filter"] as Json.Str).value),
            strength = (j["strength"] as Json.Num).value,
            adjust = Adjust(Adj.entries.map { (adjust[it.name] as? Json.Num)?.value ?: 0f }),
            hsl = List(Band.entries.size) { i ->
                val h = (hsl[i] as Json.Arr).items.map { (it as Json.Num).value }
                Hsl(h[0], h[1], h[2])
            },
            curves = List(Channel.entries.size) { i ->
                (curves[i] as Json.Arr).items.map { p ->
                    val pt = (p as Json.Arr).items.map { (it as Json.Num).value }
                    Pt(pt[0], pt[1])
                }
            },
            effect = Effect.valueOf((j["effect"] as Json.Str).value),
            effectAmount = (j["effectAmount"] as Json.Num).value,
            blend = Blend.valueOf((j["blend"] as Json.Str).value),
            blendAmount = (j["blendAmount"] as Json.Num).value,
        ),
        texts = texts.map { item ->
            val t = item as Json.Obj
            val at = (t["at"] as Json.Arr).items.map { (it as Json.Num).value }
            TextItem(
                (t["id"] as Json.Num).value.toLong(),
                (t["text"] as Json.Str).value,
                at[0], at[1], at[2], at[3],
                (t["color"] as Json.Num).value.toInt(),
                TextFont.valueOf((t["font"] as Json.Str).value),
                TextFinish.valueOf((t["finish"] as Json.Str).value),
            )
        },
        masks = ((j["masks"] as? Json.Arr)?.items ?: emptyList()).mapNotNull { decodeMask(it as? Json.Obj) },
    )
}

private fun decodeMask(j: Json.Obj?): Mask? = runCatching {
    val m = j ?: return null
    val box = (m["box"] as Json.Arr).items.map { (it as Json.Num).value }
    val kind = MaskKind.valueOf((m["kind"] as Json.Str).value)
    val path = ((m["path"] as? Json.Arr)?.items ?: emptyList()).map { p ->
        val pt = (p as Json.Arr).items.map { (it as Json.Num).value }
        Pt(pt[0], pt[1])
    }
    if (kind == MaskKind.FREE && path.size < 3) return null
    Mask(
        id = (m["id"] as Json.Num).value.toLong(),
        kind = kind,
        left = box[0], top = box[1], right = box[2], bottom = box[3],
        feather = (m["feather"] as? Json.Num)?.value ?: .2f,
        invert = (m["invert"] as? Json.Bool)?.value ?: false,
        look = decodeLook(m["look"] as? Json.Obj),
        points = path,
    )
}.getOrNull()

private fun decodeLook(j: Json.Obj?): Look {
    if (j == null) return Look()
    val adjust = j["adjust"] as? Json.Obj
    val hsl = (j["hsl"] as? Json.Arr)?.items
    val curves = (j["curves"] as? Json.Arr)?.items
    return Look(
        filter = (j["filter"] as? Json.Str)?.value?.let { runCatching { PhotoFilter.valueOf(it) }.getOrNull() } ?: PhotoFilter.NONE,
        strength = (j["strength"] as? Json.Num)?.value ?: 1f,
        adjust = Adjust(Adj.entries.map { (adjust?.get(it.name) as? Json.Num)?.value ?: 0f }),
        hsl = List(Band.entries.size) { i ->
            val h = ((hsl?.getOrNull(i) as? Json.Arr)?.items ?: listOf(Json.Num(0f), Json.Num(0f), Json.Num(0f))).map { (it as Json.Num).value }
            Hsl(h[0], h[1], h[2])
        },
        curves = List(Channel.entries.size) { i ->
            ((curves?.getOrNull(i) as? Json.Arr)?.items ?: emptyList()).map { p ->
                val pt = (p as Json.Arr).items.map { (it as Json.Num).value }
                Pt(pt[0], pt[1])
            }.ifEmpty { STRAIGHT }
        },
        effect = (j["effect"] as? Json.Str)?.value?.let { runCatching { Effect.valueOf(it) }.getOrNull() } ?: Effect.NONE,
        effectAmount = (j["effectAmount"] as? Json.Num)?.value ?: .6f,
        blend = (j["blend"] as? Json.Str)?.value?.let { runCatching { Blend.valueOf(it) }.getOrNull() } ?: Blend.SCREEN,
        blendAmount = (j["blendAmount"] as? Json.Num)?.value ?: .6f,
    )
}

private fun quote(value: String) = buildString {
    append('"')
    value.forEach { c ->
        when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            else -> append(c)
        }
    }
    append('"')
}

private sealed class Json {
    class Obj(val fields: Map<String, Json>) : Json() {
        operator fun get(key: String) = fields[key]
    }
    class Arr(val items: List<Json>) : Json()
    class Str(val value: String) : Json()
    class Num(val value: Float) : Json()
    class Bool(val value: Boolean) : Json()
    object Null : Json()

    companion object {
        fun parse(text: String): Json = Parser(text).value()
    }
}

private class Parser(private val text: String) {
    private var i = 0

    fun value(): Json {
        skip()
        return when (text[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> Json.Str(string())
            't' -> { i += 4; Json.Bool(true) }
            'f' -> { i += 5; Json.Bool(false) }
            'n' -> { i += 4; Json.Null }
            else -> num()
        }
    }

    private fun obj(): Json.Obj {
        i++
        val fields = mutableMapOf<String, Json>()
        skip()
        if (text[i] == '}') { i++; return Json.Obj(fields) }
        while (true) {
            skip()
            val key = string()
            skip()
            i++
            fields[key] = value()
            skip()
            if (text[i] == ',') { i++; continue }
            i++
            return Json.Obj(fields)
        }
    }

    private fun arr(): Json.Arr {
        i++
        val items = mutableListOf<Json>()
        skip()
        if (text[i] == ']') { i++; return Json.Arr(items) }
        while (true) {
            items += value()
            skip()
            if (text[i] == ',') { i++; continue }
            i++
            return Json.Arr(items)
        }
    }

    private fun string(): String {
        i++
        val out = StringBuilder()
        while (text[i] != '"') {
            if (text[i] == '\\') {
                i++
                out.append(
                    when (text[i]) {
                        'n' -> '\n'
                        '"' -> '"'
                        '\\' -> '\\'
                        else -> text[i]
                    },
                )
            } else out.append(text[i])
            i++
        }
        i++
        return out.toString()
    }

    private fun num(): Json.Num {
        val start = i
        if (text[i] == '-') i++
        while (i < text.length && (text[i].isDigit() || text[i] == '.' || text[i] == 'e' || text[i] == 'E' || text[i] == '+' || text[i] == '-')) i++
        return Json.Num(text.substring(start, i).toFloat())
    }

    private fun skip() {
        while (i < text.length && text[i].isWhitespace()) i++
    }
}
