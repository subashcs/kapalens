package com.kapalens.app.engine

enum class Clip { NONE, SHADOW, HIGHLIGHT }

class HistogramReading(
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
    val clips: ByteArray,
    val width: Int,
    val height: Int,
)

/** RGB histogram and per-pixel clipping for the editor preview. */
object Histogram {

    fun read(pixels: IntArray, width: Int, height: Int): HistogramReading {
        require(width > 0 && height > 0 && pixels.size == width * height) { "Bad histogram size" }
        val red = IntArray(256)
        val green = IntArray(256)
        val blue = IntArray(256)
        val clips = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = p shr 16 and 255
            val g = p shr 8 and 255
            val b = p and 255
            red[r]++
            green[g]++
            blue[b]++
            clips[i] = when {
                r == 255 || g == 255 || b == 255 -> Clip.HIGHLIGHT.ordinal.toByte()
                r == 0 || g == 0 || b == 0 -> Clip.SHADOW.ordinal.toByte()
                else -> Clip.NONE.ordinal.toByte()
            }
        }
        return HistogramReading(red, green, blue, clips, width, height)
    }

    fun label(reading: HistogramReading): String {
        var shadow = false
        var highlight = false
        for (c in reading.clips) {
            if (c == Clip.SHADOW.ordinal.toByte()) shadow = true
            if (c == Clip.HIGHLIGHT.ordinal.toByte()) highlight = true
            if (shadow && highlight) break
        }
        return buildString {
            append("Histogram")
            if (shadow) append(". Shadows clipped")
            if (highlight) append(". Highlights clipped")
        }
    }
}
