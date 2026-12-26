# Histogram and clipping: design spec

_Status: implemented, with follow-up layout and settings changes. 26 December 2026. First of four professional tools, in this order: histogram and clipping, saved looks, local adjustments, RAW / DNG._

## Goal

A photographer grading on a phone sees exposure and lost detail in the same glance as the photo.

**Success looks like:** the open photo uses the full canvas width; Histogram and Clipping can be turned on from Settings and then appear over the photo; hold-to-compare switches the graph, and the marks when they are on, to the original; saved and shared files contain neither the graph nor the marks.

## Scope

**In this version**

1. A compact RGB histogram over the photo, shown only when Histogram is on in Settings.
2. Clipping marks painted on the photo only when Clipping is on in Settings: blue for lost shadows, red for lost highlights.
3. Live updates while a slider, curve, filter, crop, undo, or redo changes the preview.
4. Hold-to-compare switches the graph, and the marks when they are on, to the original, then back on release.
5. The reading follows the open photo only.
6. The photo uses the maximum width the canvas allows.

**Not in this version:** a luminance-only graph, saved looks, local adjustments, RAW / DNG, histogram on filmstrip thumbnails, and any change to Auto or filter recommendations.

## How it works for the user

- The photo uses the full canvas width. Histogram and Clipping start off, so the preview is the graded photo alone.
- Settings holds two switches: **Histogram** and **Clipping**. Turn either one on, and that overlay appears over the photo. Turn it off, and the overlay hides.
- When Histogram is on, the graph sits on the photo. Red, green, and blue traces share one plot. The plot is 96 × 56 dp, on a dark translucent backing so the traces stay readable.
- Each channel is scaled against the tallest bin among red, green, and blue, so the three traces stay comparable.
- On a normal edit the graph sits in the top-right of the photo. While the Crop tool is open, it moves to the top centre so the corner handles stay free.
- Shadow clipping is blue. Highlight clipping is red. Marks are drawn at half opacity so the photo underneath stays visible. A pixel is clipped when any of its red, green, or blue channels is at the end of the range.
- The graph and the marks follow the open photo only. Other selected photos in a batch are not measured.
- The reading uses the same graded preview on screen. After crop, that is the cropped picture. While Crop is open, that is the full frame being cut.
- Hold the photo to compare. If Histogram is on, the graph switches to the original. If Clipping is on, the marks switch too. Release, and they return to the edit.
- Save and share write the graded photo only. The graph and the marks never enter the file.

## Rules

**Clipping.** A pixel is a shadow clip when red, green, or blue is 0. It is a highlight clip when red, green, or blue is 255. If both are true, highlight wins.

**What is measured.** The histogram reads the preview bitmap: the framed original for `before`, and the `PhotoEngine` result for `after`. That result includes filter, adjust, HSL, curves, effects, and double exposure. It does not include text drawn on the canvas. White lettering is not a blown highlight.

**Preview size.** Measurement uses the editor preview, at most 1200 px on the long edge. Export stays full resolution and is not measured for the graph.

**Overlays on request.** Histogram and Clipping start off. Both choices live in Settings and persist on the phone. They are view controls. They are not stored in `EditDoc` or the draft.

**PhotoAnalyzer stays as it is.** Auto and filter recommendations still read the small source thumbnail and still use their own luma clip thresholds. Those thresholds are not the clipping marks.

## Architecture

The histogram is a reading of the preview. It never enters `EditDoc`, never grades pixels, and never appears in a saved or shared file.

### Engine (`engine/Histogram.kt`, no Android imports)

```kotlin
enum class Clip { NONE, SHADOW, HIGHLIGHT }

data class HistogramReading(
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
    val clips: ByteArray,
    val width: Int,
    val height: Int,
)

object Histogram {
    fun read(pixels: IntArray, width: Int, height: Int): HistogramReading
}
```

`red`, `green`, and `blue` each hold 256 bins. `clips` holds one `Clip` ordinal per pixel, in row order.

### Preview readings (`EditorViewModel.kt`)

- `Preview` stays `before`, `after`, and `whole`.
- After each successful preview render, the view model reads both bitmaps on a background thread and stores `originalReading` and `editReading`.
- Hold-to-compare is canvas state. The canvas chooses which reading to draw.
- `showHistogram` and `showClipMarks` are editor view settings. They start from the saved Settings values, and the canvas draws each overlay only while its setting is true.
- A newer preview replaces both readings. A slow read never blocks the next preview.

### Canvas (`PhotoCanvas.kt`, `HistogramOverlay.kt`)

- Draws the photo at the maximum width the canvas allows, then the clipping marks when Clipping is on, then the RGB graph when Histogram is on, then the crop frame or text.
- Marks and the graph sit under the crop frame and the text so those tools stay usable.
- Crop mode moves the graph to the top centre.

### Export

`PhotoRenderer.finish` is unchanged. Save and share never receive histogram pixels or clipping colours.

## Data flow

1. The editor renders a preview as it does today: frame the photo, run `PhotoEngine`, keep `before` and `after`.
2. `Histogram.read` measures both bitmaps off the main thread.
3. The canvas draws the edit reading by default. Hold-to-compare draws the original reading.
4. A slider, curve, filter, crop, undo, or redo produces a new preview, then a new reading.
5. Save and share export through `PhotoRenderer.finish`.

In a batch, only the open photo is measured.

## Errors

- If the preview is missing or a measurement fails, the photo still edits. The graph stays hidden until Histogram is on and the next good preview is ready. Marks stay hidden unless Clipping is on and a reading is ready.
- An empty pixel buffer, or a buffer whose size does not match `width * height`, is a failed measurement. The editor does not crash.
- While Crop is open, clipping is judged on the full frame. After Crop, it is judged on the cropped picture that will be saved.
- Hold-to-compare never leaves the original’s marks on the edited photo.
- A slow measurement never blocks a slider. The photo may update first; the graph catches up with the latest preview.

## Testing

**Unit tests** in `app/src/test/java/com/kapalens/app/EditorTest.kt`

- A mid-grey photo has no clipping, and each channel’s histogram peaks in the middle.
- Pure black marks every pixel as a shadow clip. Pure white marks every pixel as a highlight clip.
- A pixel with red at 255 and green and blue in range is a highlight clip.
- A pixel with one channel at 0 is a shadow clip.
- Raising exposure on a dark photo moves the histogram to the right.
- An empty pixel array, or a size mismatch, fails cleanly.

**On a device or emulator**

- Open a photo and confirm it uses the full canvas width, with no histogram and no clipping marks.
- Open Settings, turn Histogram on, and confirm the RGB graph appears over the photo. Turn it off and confirm the graph hides.
- Turn Clipping on and confirm the blue and red marks appear. Turn it off and confirm they hide.
- Move Exposure and confirm the graph updates when Histogram is on, and that the marks update when Clipping is on.
- Hold to compare and confirm the graph, and the marks when they are on, switch to the original, then return on release.
- Crop a photo and confirm the graph moves to the top centre, then reads the cropped result after leaving Crop.
- Save the photo and confirm the file has no graph and no clipping colours.
- Check the graph and marks with TalkBack and 200% text. TalkBack reads the graph as “Histogram” and, when clipping is present, adds “Shadows clipped” or “Highlights clipped”. Histogram and Clipping are switches in Settings.

## Build order

Each step leaves a working app.

1. `Histogram.read` and unit tests.
2. Measure preview bitmaps in `EditorViewModel`.
3. Draw the RGB graph and clipping marks on `PhotoCanvas`, including crop placement and hold-to-compare.
4. Device check: live sliders, compare, crop, export cleanliness, TalkBack.
5. Follow-up: move the graph off the photo onto the right of the canvas.
6. Follow-up: hide clipping marks until Clip is turned on.
7. Follow-up: put Histogram and Clipping in Settings, overlay them on the photo, and give the photo the full canvas width.

## Decisions

**Decided 26 December 2026**

- Show both the RGB graph and the clipping marks.
- Judge clipping per channel, not by overall brightness.
- Measure the open photo only.
- Leave Auto and `PhotoAnalyzer` unchanged.
- Ship histogram and clipping before saved looks, local adjustments, and RAW.

**Follow-up, same day**

- Keep the graph on the right of the canvas, off the photo, so grading stays visible.
- Show clipping marks only when Clip is on. Always-on marks covered too much of the picture, especially on near-white areas, and made Exposure and the other sliders hard to judge.
- Leave the histogram itself always on. There is still no control to hide the graph.

**Follow-up, later the same day**

- Toggle Histogram and Clipping from Settings.
- Draw both overlays over the photo when they are on.
- Give the photo the maximum canvas width, with no reserved strip beside it.
