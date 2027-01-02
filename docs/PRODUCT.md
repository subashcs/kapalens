# Kapalens product spec

_Shared by the Android, web, and iOS apps. Last updated 27 December 2026._

Photo Filter, Document Scanner, Superhero Cartoon and more.

Kapalens is a photo editor for professional colour grading. It stays local, quiet, and non-destructive.

## Platforms

| Platform | Runtime | Storage | Camera / photos |
|---|---|---|---|
| Android 10+ | Kotlin, Jetpack Compose | App-private drafts, MediaStore export | Photo picker, system camera |
| Web | TypeScript, Canvas | IndexedDB / local download | File picker, optional camera capture |
| iOS 17+ | SwiftUI | App documents, Photos export | Photo picker, camera |

`applicationId` / bundle ID: `com.kapalens.app`.

## Home

One screen: mark, wordmark, contact sheet or draft photos, Edit photos, Take a photo, Scan document, Sign PDF, Superhero cartoon, Privacy. On the web, Home also links to Guide.

While a draft is open, Continue editing sits on the photos and Remove clears them.

## Editor

Tools: Filters, Adjust, Local, Crop, Effects, Text, HSL, Curves, Double exposure.

- Hold the photo to compare with the original.
- Undo / redo. Checkpoint once before a discrete edit or at the start of a drag.
- Batch: up to 30 photos, shared grade, per-photo isolate, filmstrip, swipe between photos.
- Full screen hides chrome. It is a view control, not part of the document.
- Histogram and clipping stay hidden until Settings turns them on.
- Save writes the full-resolution picture. Share uses the platform share sheet.

## Document

`EditDoc`: photo, framing (`turns`, `flip`, normalized `crop`), `Look`, overlay, texts, local masks.

Look: filter + strength, 11 adjustments, 8-band HSL, RGB and per-channel curves, effect, blend.

Masks: oval, rectangle, or freehand. Move, resize, feather, invert, delete. Up to 8. Local filter and tonal Adjust only. Masks stay on the subject through crop, rotate, and flip. Local edits stay on the open photo.

## Pipeline

Order: filter → sliders → HSL → curves → double exposure → local masks → sharpen → effect → vignette and grain → text.

Preview and export must use this same pipeline. Only previews and thumbnails may be reduced.

## Superhero cartoon

1. Disclose that one photo may be sent over HTTPS to free public models.
2. Try the public models.
3. If they fail, draw ink, posterized colour, and a movie-poster grade on the device.
4. Show Save or Discard. Do not open the editor.
5. Save at the original pixel size.

### Web prototype

The web app is trying a replacement. Android and iOS keep the flow above until it is approved.

1. Choose one photo and fit a frame over the face.
2. Choose an original hero and a pose. The face is drawn into the artwork on the device.
3. Generate with AI is optional. After consent it sends the on-device result and a face crop to a free public model. On failure the on-device result stays.
4. Save writes the result at the artwork's size.

## Document scanner

Standalone flow launched from Home (does not touch the open grading draft). Up to 30 pages per scan, with reorder, rotate, delete, and four on-device clean-up modes (Original, Colour, Greyscale, Black & white) applied through one shared preview/export path. Exports as a single multi-page PDF or individual JPEGs at full resolution, with location never included.

- **Android:** Google ML Kit Document Scanner (`SCANNER_MODE_BASE`) for live capture, edge detection, and gallery import.
- **iOS:** Apple VisionKit for live capture, plus PhotosPicker + Apple Vision edge detection and corner handles for existing photos.
- **Web:** Camera or file import with on-device edge detection, corner handles, and perspective warp.

## Sign PDF

Standalone local flow from Home. Open any PDF, draw or reuse a saved signature stamp, place multiple stamps with optional printed name and date, then export a signed PDF. Preview and flatten export share one composite path. Web and iOS try native PDF stamp injection first and fall back to flatten; Android flattens in v1 (no extra PDF edit SDK). Cryptographic certificate signatures are out of scope.

## Privacy

No accounts or ads. Colour grading stays on the device. Location is never written into exports. Superhero cartoon may upload one photo to public models; on Android, Scan document uses Google ML Kit via Play services (on-demand module download and Google diagnostics; scanned pages stay on the device).

## Visual identity

Darkroom bench `#242628`, tray `#313437`, chalk `#F1F2F2`, copper safelight `#E09A4F`. The mark is a copper lens and tone curve.
