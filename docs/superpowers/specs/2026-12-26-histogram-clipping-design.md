# Histogram and clipping: design spec

_Status: approved for planning. 26 December 2026. First of four professional tools, in this order: histogram and clipping, saved looks, local adjustments, RAW / DNG._

## Goal

A photographer grading on a phone sees exposure and lost detail in the same glance as the photo.

**Success looks like:** while editing, the open photo shows a live RGB histogram and clipping marks; hold-to-compare switches both to the original; saved and shared files contain neither the graph nor the marks.

## Scope

**In this version**

1. A compact RGB histogram overlaid on the photo.
2. Clipping marks painted on the photo: blue for lost shadows, red for lost highlights.
3. Live updates while a slider, curve, filter, crop, undo, or redo changes the preview.
4. Hold-to-compare switches the graph and the marks to the original, then back on release.
5. The reading follows the open photo only.

**Not in this version:** a hide toggle, a luminance-only graph, saved looks, local adjustments, RAW / DNG, histogram on filmstrip thumbnails, and any change to Auto or filter recommendations.

## How it works for the user

- The graph sits on the photo. Red, green, and blue traces share one plot. The plot is 96 × 56 dp, on a dark translucent backing so the traces stay readable.
- Each channel is scaled against the tallest bin among red, green, and blue, so the three traces stay comparable.
- On a normal edit the graph sits in the top-right of the photo. While the Crop tool is open, it moves to the top centre so the corner handles stay free.
- Shadow clipping is blue. Highlight clipping is red. Marks are drawn at half opacity so the photo underneath stays visible. A pixel is clipped when any of its red, green, or blue channels is at the end of the range.
- The graph and the marks follow the open photo only. Other selected photos in a batch are not measured.
- The reading uses the same graded preview on screen. After crop, that is the cropped picture. While Crop is open, that is the full frame being cut.
- Hold the photo to compare. The graph and the marks switch to the original. Release, and they return to the edit.
- Save and share write the graded photo only. The graph and the marks never enter the file.

## Rules

**Clipping.** A pixel is a shadow clip when red, green, or blue is 0. It is a highlight clip when red, green, or blue is 255. If both are true, highlight wins.

**What is measured.** The histogram reads the preview bitmap: the framed original for `before`, and the `PhotoEngine` result for `after`. That result includes filter, adjust, HSL, curves, effects, and double exposure. It does not include text drawn on the canvas. White lettering is not a blown highlight.

**Preview size.** Measurement uses the editor preview, at most 1200 px on the long edge. Export stays full resolution and is not measured for the graph.

**Always on.** This version has no control to hide the graph or the marks.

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
- A newer preview replaces both readings. A slow read never blocks the next preview.

### Canvas (`PhotoCanvas.kt`)

- Draws the photo, then the clipping marks, then the crop frame or text, then the RGB graph.
- Marks sit under the crop frame and the text so those tools stay usable.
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

- If the preview is missing or a measurement fails, the photo still edits. The graph and the marks stay hidden until the next good preview.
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

- Open a photo and confirm the RGB graph and clipping marks appear.
- Move Exposure and confirm the graph and marks update while the slider moves.
- Hold to compare and confirm both switch to the original, then return on release.
- Crop a photo and confirm the graph moves to the top centre, then reads the cropped result after leaving Crop.
- Save the photo and confirm the file has no graph and no clipping colours.
- Check the graph and marks with TalkBack and 200% text. TalkBack reads the graph as “Histogram” and, when clipping is present, adds “Shadows clipped” or “Highlights clipped”.

## Build order

Each step leaves a working app.

1. `Histogram.read` and unit tests.
2. Measure preview bitmaps in `EditorViewModel`.
3. Draw the RGB graph and clipping marks on `PhotoCanvas`, including crop placement and hold-to-compare.
4. Device check: live sliders, compare, crop, export cleanliness, TalkBack.

## Decisions

**Decided 26 December 2026**

- Show both the RGB graph and the clipping marks.
- Keep the graph on the photo.
- Judge clipping per channel, not by overall brightness.
- Measure the open photo only.
- Leave Auto and `PhotoAnalyzer` unchanged.
- Ship histogram and clipping before saved looks, local adjustments, and RAW.
