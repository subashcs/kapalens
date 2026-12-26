# Histogram and Clipping Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Show a live RGB histogram beside the open photo so a photographer can judge exposure while grading. Clipping marks appear only when Clip is on.

**Follow-up after the first build:** the graph moved from the top of the photo to the right of the canvas, and clipping marks now stay hidden until Clip is turned on. A later follow-up put Histogram and Clipping in Settings, drew both overlays over the photo, and gave the photo the full canvas width. Current behaviour is in [the design spec](../specs/2026-12-26-histogram-clipping-design.md).

**Architecture:** `Histogram.read` measures preview pixels in pure Kotlin and returns RGB bins plus a per-pixel clip map. `EditorViewModel` measures `before` and `after` after each preview render. `PhotoCanvas` draws the marks and the graph. Export stays on `PhotoRenderer.finish` and never sees the overlay.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, JUnit 4 JVM tests.

## Global Constraints

- Offline-first: zero network access, accounts, ads, analytics, or runtime permissions.
- Preview equals export: all pixel changes flow through `PhotoEngine` + `PhotoRenderer`. Never lower a photo’s resolution on import, save or share.
- Pure-Kotlin `engine/`: no `android.*` imports in `app/src/main/java/com/kapalens/app/engine/`.
- The histogram never enters `EditDoc`, never grades pixels, and never appears in a saved or shared file.
- `PhotoAnalyzer` and Auto stay unchanged.
- Do not commit unless the owner asks.
- Every task must pass `./gradlew testDebugUnitTest assembleDebug`. Run Gradle with full permissions if the sandbox fails with a wildcard IP error.

## File map

| File | Responsibility |
|---|---|
| `engine/Histogram.kt` | `Clip`, `HistogramReading`, `Histogram.read`, TalkBack label |
| `EditorViewModel.kt` | Measure `before` and `after` after each preview; clear readings on leave |
| `ui/HistogramOverlay.kt` | Clip overlay bitmap, RGB graph, graph placement |
| `ui/PhotoCanvas.kt` | Draw marks under crop/text, graph on top, hold-to-compare chooses the reading |
| `EditorTest.kt` | JVM tests for clipping, bins, exposure shift, and bad input |
| `docs/STATUS.md` | Record the new editor reading |

---

### Task 1: Pure-Kotlin histogram and clipping

**Files:**
- Create: `app/src/main/java/com/kapalens/app/engine/Histogram.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`

**Interfaces:**
- Consumes: ARGB `IntArray` pixels
- Produces:
  - `enum class Clip { NONE, SHADOW, HIGHLIGHT }`
  - `class HistogramReading(val red: IntArray, val green: IntArray, val blue: IntArray, val clips: ByteArray, val width: Int, val height: Int)`
  - `object Histogram { fun read(pixels: IntArray, width: Int, height: Int): HistogramReading; fun label(reading: HistogramReading): String }`

- [ ] **Step 1: Write the failing tests**

Add these imports to `EditorTest.kt`:

```kotlin
import com.kapalens.app.engine.Clip
import com.kapalens.app.engine.Histogram
```

Add these tests at the end of `EditorTest`, before the closing brace:

```kotlin
    @Test fun midGreyHasNoClippingAndPeaksInTheMiddle() {
        val px = IntArray(32 * 32) { rgb(128, 128, 128) }
        val reading = Histogram.read(px, 32, 32)
        assertEquals(32 * 32, reading.red[128])
        assertEquals(32 * 32, reading.green[128])
        assertEquals(32 * 32, reading.blue[128])
        assertTrue(reading.clips.all { it == Clip.NONE.ordinal.toByte() })
        assertEquals("Histogram", Histogram.label(reading))
    }

    @Test fun blackIsShadowClipAndWhiteIsHighlightClip() {
        val black = Histogram.read(IntArray(16) { rgb(0, 0, 0) }, 4, 4)
        val white = Histogram.read(IntArray(16) { rgb(255, 255, 255) }, 4, 4)
        assertTrue(black.clips.all { it == Clip.SHADOW.ordinal.toByte() })
        assertTrue(white.clips.all { it == Clip.HIGHLIGHT.ordinal.toByte() })
        assertEquals("Histogram. Shadows clipped", Histogram.label(black))
        assertEquals("Histogram. Highlights clipped", Histogram.label(white))
    }

    @Test fun oneClippedChannelMarksThePixel() {
        val highlight = Histogram.read(intArrayOf(rgb(255, 40, 40)), 1, 1)
        val shadow = Histogram.read(intArrayOf(rgb(40, 0, 40)), 1, 1)
        val both = Histogram.read(intArrayOf(rgb(0, 255, 40)), 1, 1)
        assertEquals(Clip.HIGHLIGHT.ordinal.toByte(), highlight.clips[0])
        assertEquals(Clip.SHADOW.ordinal.toByte(), shadow.clips[0])
        assertEquals(Clip.HIGHLIGHT.ordinal.toByte(), both.clips[0])
    }

    @Test fun raisingExposureMovesTheHistogramRight() {
        val dark = IntArray(64 * 64) { rgb(40, 40, 40) }
        val before = Histogram.read(dark, 64, 64)
        val lifted = PhotoEngine.apply(dark, 64, 64, Look(adjust = Adjust().with(Adj.EXPOSURE, .8f)))!!
        val after = Histogram.read(lifted, 64, 64)
        fun mean(bins: IntArray): Float {
            var sum = 0L
            var n = 0L
            for (i in bins.indices) {
                sum += i.toLong() * bins[i]
                n += bins[i]
            }
            return sum.toFloat() / n
        }
        assertTrue(mean(after.red) > mean(before.red))
    }

    @Test fun badHistogramInputFailsCleanly() {
        try {
            Histogram.read(intArrayOf(), 0, 0)
            throw AssertionError("empty input should fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
        try {
            Histogram.read(intArrayOf(rgb(1, 2, 3)), 2, 2)
            throw AssertionError("size mismatch should fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL with unresolved reference `Histogram`.

- [ ] **Step 3: Write `Histogram.kt`**

Create `app/src/main/java/com/kapalens/app/engine/Histogram.kt`:

```kotlin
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
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest`
Expected: PASS, including the five new histogram tests.

---

### Task 2: Measure preview bitmaps in the editor

**Files:**
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`

**Interfaces:**
- Consumes: `Histogram.read(pixels, width, height): HistogramReading`, `Preview.before`, `Preview.after`, `Bitmap.pixels()`
- Produces:
  - `var originalReading: HistogramReading?`
  - `var editReading: HistogramReading?`

- [ ] **Step 1: Add reading state and imports**

In `EditorViewModel.kt` add:

```kotlin
import com.kapalens.app.engine.Histogram
import com.kapalens.app.engine.HistogramReading
```

Next to `var preview`:

```kotlin
    var originalReading by mutableStateOf<HistogramReading?>(null); private set
    var editReading by mutableStateOf<HistogramReading?>(null); private set
```

Add a job field next to `thumbJob`:

```kotlin
    private var histJob: Job? = null
```

- [ ] **Step 2: Measure after each successful preview**

Replace `render` with:

```kotlin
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
        }
    }

    private fun measure(shown: Preview) {
        histJob?.cancel()
        histJob = viewModelScope.launch {
            val readings = withContext(Dispatchers.Default) {
                runCatching {
                    val before = shown.before
                    val after = shown.after
                    Histogram.read(before.pixels(), before.width, before.height) to
                        Histogram.read(after.pixels(), after.width, after.height)
                }.getOrNull()
            }
            if (preview !== shown) return@launch
            originalReading = readings?.first
            editReading = readings?.second
        }
    }

    private fun clearReadings() {
        histJob?.cancel()
        originalReading = null
        editReading = null
    }
```

- [ ] **Step 3: Clear readings when the editor leaves or a photo fails to open**

In `open`, after `preview = null`, add `clearReadings()`.

In `goHome`, after `analysis = null`, add `clearReadings()`.

If `render` fails, call `clearReadings()` in the `catch` after setting `message`.

- [ ] **Step 4: Confirm the app still builds**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

---

### Task 3: Draw the graph and clipping marks

**Files:**
- Create: `app/src/main/java/com/kapalens/app/ui/HistogramOverlay.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/PhotoCanvas.kt`

**Interfaces:**
- Consumes: `HistogramReading`, `Histogram.label`, `Clip`, `vm.originalReading`, `vm.editReading`, `vm.cropping`
- Produces: `ClipMarks`, `HistogramGraph`

- [ ] **Step 1: Create `HistogramOverlay.kt`**

```kotlin
package com.kapalens.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kapalens.app.engine.Clip
import com.kapalens.app.engine.Histogram
import com.kapalens.app.engine.HistogramReading

@Composable
fun ClipMarks(reading: HistogramReading?, modifier: Modifier = Modifier) {
    val overlay = remember(reading) { reading?.let(::clipBitmap) } ?: return
    Image(overlay.asImageBitmap(), contentDescription = null, modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
}

@Composable
fun HistogramGraph(reading: HistogramReading?, cropping: Boolean, modifier: Modifier = Modifier) {
    val shown = reading ?: return
    val align = if (cropping) Alignment.TopCenter else Alignment.TopEnd
    Box(modifier.fillMaxSize().padding(6.dp), align) {
        Canvas(
            Modifier.size(96.dp, 56.dp)
                .background(Color(0xB3000000))
                .semantics { contentDescription = Histogram.label(shown) },
        ) {
            val peak = maxOf(shown.red.max(), shown.green.max(), shown.blue.max(), 1)
            fun trace(bins: IntArray, color: Color) {
                val path = Path()
                for (i in 0..255) {
                    val x = size.width * i / 255f
                    val y = size.height * (1f - bins[i].toFloat() / peak)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(1.5.dp.toPx()))
            }
            trace(shown.red, Color(0xFFFF5555))
            trace(shown.green, Color(0xFF55FF55))
            trace(shown.blue, Color(0xFF5599FF))
        }
    }
}

private fun clipBitmap(reading: HistogramReading): Bitmap {
    val pixels = IntArray(reading.clips.size) { i ->
        when (reading.clips[i]) {
            Clip.SHADOW.ordinal.toByte() -> 0x800000FF.toInt()
            Clip.HIGHLIGHT.ordinal.toByte() -> 0x80FF0000.toInt()
            else -> 0
        }
    }
    return Bitmap.createBitmap(pixels, reading.width, reading.height, Bitmap.Config.ARGB_8888)
}
```

- [ ] **Step 2: Draw the overlay on `PhotoCanvas`**

In `PhotoCanvas.kt` add:

```kotlin
import com.kapalens.app.engine.HistogramReading
```

Replace the body of `PhotoCanvas` with:

```kotlin
fun PhotoCanvas(vm: EditorViewModel, shape: Float?, textMode: Boolean, modifier: Modifier, onEditText: (Long) -> Unit) {
    val shown = vm.preview ?: return
    var comparing by remember { mutableStateOf(false) }
    val picture = if (comparing) shown.before else shown.after
    val reading: HistogramReading? = if (comparing) vm.originalReading else vm.editReading
    val image = remember(picture) { picture.asImageBitmap() }
    BoxWithConstraints(modifier, Alignment.Center) {
        val aspect = picture.width.toFloat() / picture.height
        val width = minOf(maxWidth, maxHeight * aspect)
        Box(Modifier.size(width, width / aspect)) {
            Image(image, if (comparing) "Original photo" else "Your edited photo", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            ClipMarks(reading)
            when {
                shown.whole && vm.cropping -> CropFrame(vm, shape)
                shown.whole -> Unit
                else -> TextLayer(vm, textMode, comparing, { comparing = it }, onEditText)
            }
            HistogramGraph(reading, vm.cropping)
        }
    }
}
```

Hold-to-compare still lives in `TextLayer`. Crop mode has no hold-to-compare today; leave that unchanged. While Crop is open, `reading` stays the edit reading of the full frame.

- [ ] **Step 3: Build**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

---

### Task 4: Status and device check

**Files:**
- Modify: `docs/STATUS.md`

**Interfaces:**
- Consumes: the finished histogram overlay
- Produces: an updated Implemented table

- [ ] **Step 1: Record the feature in `docs/STATUS.md`**

In the Implemented table add:

```markdown
| Histogram and clipping | Live RGB histogram and blue/red clipping marks on the open preview. Hold-to-compare switches both to the original. Export is unchanged | `engine/Histogram.kt`, `ui/HistogramOverlay.kt`, `ui/PhotoCanvas.kt`, `EditorViewModel.kt` | JVM unit tests (`EditorTest`); needs device visual check |
```

- [ ] **Step 2: Run the full verification commands**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Device or emulator check**

On a device or emulator, if one is connected:

1. Open a photo. Confirm the RGB graph and any clipping marks appear.
2. Move Exposure. Confirm the graph and marks update while the slider moves.
3. Hold to compare. Confirm both switch to the original, then return on release.
4. Open Crop. Confirm the graph moves to the top centre. Leave Crop and confirm the reading follows the cropped picture.
5. Save the photo. Confirm the file has no graph and no clipping colours.
6. Check TalkBack: the graph reads “Histogram”, plus “Shadows clipped” or “Highlights clipped” when those marks are present.

If no device is connected, leave the STATUS verification as needing a device visual check.

---

## Spec coverage

| Spec requirement | Task |
|---|---|
| RGB graph, 96 × 56 dp, shared peak scale | 3 |
| Blue shadow / red highlight at half opacity | 1, 3 |
| Per-channel clip, highlight wins | 1 |
| Live updates from preview | 2, 3 |
| Hold-to-compare | 3 |
| Open photo only | 2 |
| Crop placement and full-frame reading while cropping | 2, 3 |
| Graph and marks stay out of export | 2, 3 |
| `PhotoAnalyzer` unchanged | Global constraint |
| Failed measure hides overlay | 2 |
| Unit tests and TalkBack copy | 1, 4 |
