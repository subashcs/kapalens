package com.kapalens.app.data

import android.util.Base64
import com.kapalens.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Tries free public cartoon models, then gives up so the caller can draw the look on the phone.
 * Hugging Face calls send the token from `.env` when one is present.
 */
class CartoonClient {

    fun cartoonize(jpeg: ByteArray, cancelled: () -> Boolean, progress: (String) -> Unit): ByteArray? {
        for ((i, source) in SOURCES.withIndex()) {
            if (cancelled()) return null
            progress("Trying cartoon model ${i + 1} of ${SOURCES.size}")
            val result = runCatching { source.run(jpeg, cancelled) }.getOrNull()
            if (result != null && looksLikeImage(result)) return result
        }
        return null
    }

    private fun interface Source {
        fun run(jpeg: ByteArray, cancelled: () -> Boolean): ByteArray?
    }

    private companion object {
        val SOURCES = listOf(
            Source { jpeg, cancelled ->
                GradioSpace(
                    root = "https://tandrima16-anime-style-converter.hf.space",
                    endpoint = "animegan_convert",
                    payload = { file -> JSONArray().put(file).put("🎭 Paprika (Satoshi Kon)") },
                ).run(jpeg, cancelled)
            },
            Source { jpeg, cancelled ->
                GradioSpace(
                    root = "https://yangyyyy-cartoonize.hf.space",
                    api = "",
                    endpoint = "transfer",
                    payload = { file -> JSONArray().put(file).put("Kon Satoshi") },
                ).run(jpeg, cancelled)
            },
            Source { jpeg, cancelled ->
                GradioSpace(
                    root = "https://tandrima16-anime-style-converter.hf.space",
                    endpoint = "animegan_convert",
                    payload = { file -> JSONArray().put(file).put("🌸 Shinkai (Your Name)") },
                ).run(jpeg, cancelled)
            },
            Source { jpeg, cancelled ->
                GradioSpace(
                    root = "https://tandrima16-anime-style-converter.hf.space",
                    endpoint = "animegan_convert",
                    payload = { file -> JSONArray().put(file).put("🍃 Hayao (Ghibli)") },
                ).run(jpeg, cancelled)
            },
            Source { jpeg, cancelled ->
                GradioSpace(
                    root = "https://yangyyyy-cartoonize.hf.space",
                    api = "",
                    endpoint = "transfer",
                    payload = { file -> JSONArray().put(file).put("Hayao") },
                ).run(jpeg, cancelled)
            },
            Source { jpeg, cancelled ->
                PredictSpace("https://thankgod-anime-gan.hf.space").run(jpeg, cancelled)
            },
            Source { jpeg, cancelled ->
                GradioSpace(
                    root = "https://sfxuchk-cartoonizer.hf.space",
                    endpoint = "cartoonize_process",
                    payload = { file -> JSONArray().put(file).put(8) },
                ).run(jpeg, cancelled)
            },
        )
    }
}

private class GradioSpace(
    private val root: String,
    private val endpoint: String,
    private val payload: (JSONObject) -> JSONArray,
    private val api: String = "/gradio_api",
) {
    fun run(jpeg: ByteArray, cancelled: () -> Boolean): ByteArray? {
        if (cancelled()) return null
        val path = upload(jpeg) ?: return null
        if (cancelled()) return null
        val file = JSONObject()
            .put("path", path)
            .put("orig_name", "photo.jpg")
            .put("meta", JSONObject().put("_type", "gradio.FileData"))
        val event = postJson("$root$api/call/$endpoint", JSONObject().put("data", payload(file)).toString())
            ?.let { JSONObject(it).optString("event_id") }
            ?.takeIf { it.isNotEmpty() } ?: return null
        if (cancelled()) return null
        val sse = readSse("$root$api/call/$endpoint/$event") ?: return null
        val data = completeData(sse) ?: return null
        return firstImage(data)
    }

    private fun upload(jpeg: ByteArray): String? {
        val boundary = "Kapalens${UUID.randomUUID()}"
        val body = ByteArrayOutputStream()
        body.write("--$boundary\r\n".toByteArray())
        body.write("Content-Disposition: form-data; name=\"files\"; filename=\"photo.jpg\"\r\n".toByteArray())
        body.write("Content-Type: image/jpeg\r\n\r\n".toByteArray())
        body.write(jpeg)
        body.write("\r\n--$boundary--\r\n".toByteArray())
        val response = request(
            "$root$api/upload",
            "POST",
            body.toByteArray(),
            "multipart/form-data; boundary=$boundary",
            readTimeout = 40_000,
        ) ?: return null
        val parsed = JSONArray(response.decodeToString())
        return parsed.optString(0).takeIf { it.isNotEmpty() }
    }

    private fun firstImage(node: Any?): ByteArray? {
        when (node) {
            null, JSONObject.NULL -> return null
            is JSONArray -> {
                for (i in 0 until node.length()) firstImage(node.opt(i))?.let { return it }
            }
            is JSONObject -> {
                node.optString("image_data").takeIf { it.startsWith("data:image") }?.let { decodeDataUrl(it) }?.let { if (looksLikeImage(it)) return it }
                node.optString("url").takeIf { it.startsWith("https://") }?.let { url -> getBytes(url) }?.let { if (looksLikeImage(it)) return it }
                val path = node.optString("path")
                if (path.startsWith("/")) fileBytes(path)?.let { return it }
                val keys = node.keys()
                while (keys.hasNext()) firstImage(node.opt(keys.next()))?.let { return it }
            }
            is String -> {
                if (node.startsWith("data:image")) decodeDataUrl(node)?.let { if (looksLikeImage(it)) return it }
                if (node.startsWith("https://")) getBytes(node)?.let { if (looksLikeImage(it)) return it }
                if (node.startsWith("/tmp/") || node.startsWith("/gradio")) fileBytes(node)?.let { return it }
            }
        }
        return null
    }

    private fun fileBytes(path: String): ByteArray? {
        for (prefix in listOf("$root/gradio_api/file=", "$root/file=", "$root/ca/file=", "$root$api/file=")) {
            getBytes(prefix + path)?.let { if (looksLikeImage(it)) return it }
        }
        return null
    }

    private fun decodeDataUrl(url: String): ByteArray? {
        val comma = url.indexOf(',')
        if (comma < 0) return null
        return runCatching { Base64.decode(url.substring(comma + 1), Base64.DEFAULT) }.getOrNull()
    }

    private fun completeData(sse: String): Any? {
        var event = ""
        val data = StringBuilder()
        for (raw in sse.lineSequence()) {
            val line = raw.trimEnd()
            when {
                line.startsWith("event:") -> event = line.substring(6).trim()
                line.startsWith("data:") -> {
                    if (data.isNotEmpty()) data.append('\n')
                    data.append(line.substring(5).trim())
                }
                line.isEmpty() -> {
                    if (event == "complete" && data.isNotEmpty() && data.toString() != "null") {
                        val text = data.toString()
                        return runCatching { JSONArray(text) }.getOrElse { runCatching { JSONObject(text) }.getOrNull() }
                    }
                    if (event == "error") return null
                    event = ""
                    data.clear()
                }
            }
        }
        if (event == "complete" && data.isNotEmpty() && data.toString() != "null") {
            val text = data.toString()
            return runCatching { JSONArray(text) }.getOrElse { runCatching { JSONObject(text) }.getOrNull() }
        }
        return null
    }

    private fun postJson(url: String, json: String) =
        request(url, "POST", json.toByteArray(), "application/json", readTimeout = 40_000)?.decodeToString()

    private fun getBytes(url: String) = request(url, "GET", null, null, readTimeout = 40_000)

    /** Gradio keeps the event stream open, so stop as soon as the job finishes or fails. */
    private fun readSse(url: String): String? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 120_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Kapalens/1.0")
            setRequestProperty("Accept", "text/event-stream")
            authorize()
        }
        return try {
            if (connection.responseCode !in 200..299) return null
            val out = StringBuilder()
            connection.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    out.append(line).append('\n')
                    if (line.startsWith("event: complete") || line.startsWith("event: error")) {
                        // Keep the following data line, then stop.
                        reader.readLine()?.let { out.append(it).append('\n') }
                        reader.readLine()?.let { out.append(it).append('\n') }
                        break
                    }
                }
            }
            out.toString()
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun request(url: String, method: String, body: ByteArray?, contentType: String?, readTimeout: Int): ByteArray? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            this.readTimeout = readTimeout
            instanceFollowRedirects = true
            doInput = true
            setRequestProperty("User-Agent", "Kapalens/1.0")
            authorize()
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
            }
        }
        return try {
            if (body != null) connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: return null
            if (code in 200..299) bytes else null
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.authorize() {
        val token = BuildConfig.HF_TOKEN
        if (token.isNotEmpty()) setRequestProperty("Authorization", "Bearer $token")
    }
}

/** Older Gradio Spaces that still answer `/api/predict` with a base64 image. */
private class PredictSpace(private val root: String) {
    fun run(jpeg: ByteArray, cancelled: () -> Boolean): ByteArray? {
        if (cancelled()) return null
        val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val body = JSONObject()
            .put("data", JSONArray().put(dataUrl))
            .put("fn_index", 0)
            .toString()
        val response = request("$root/api/predict", body) ?: return null
        val image = JSONObject(response).optJSONArray("data")?.optString(0).orEmpty()
        if (!image.startsWith("data:image")) return null
        val comma = image.indexOf(',')
        if (comma < 0) return null
        return runCatching { Base64.decode(image.substring(comma + 1), Base64.DEFAULT) }.getOrNull()
            ?.takeIf { looksLikeImage(it) }
    }

    private fun request(url: String, json: String): String? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            instanceFollowRedirects = true
            doInput = true
            doOutput = true
            setRequestProperty("User-Agent", "Kapalens/1.0")
            setRequestProperty("Content-Type", "application/json")
            val token = BuildConfig.HF_TOKEN
            if (token.isNotEmpty()) setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            connection.outputStream.use { it.write(json.toByteArray()) }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { it.readBytes() }.decodeToString()
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }
}

private fun looksLikeImage(bytes: ByteArray): Boolean {
    if (bytes.size < 32) return false
    val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
    val png = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
    val webp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
    val gif = bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()
    return jpeg || png || webp || gif
}
