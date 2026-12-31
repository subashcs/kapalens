# Document Scanner Design

_Date: 31 December 2026_

## Goal

Add a CamScanner-style document scanner to Kapalens on **web**, **Android**, and **iOS**. Users can capture or import pages, straighten them with automatic edge detection and manual corner adjustment, apply clean-up modes, reorder/rotate/delete pages, and export as a single multi-page PDF or individual JPEGs.

The scanner is a standalone flow launched from Home. It does not touch or replace the user's open colour-grading draft.

### In scope (v1)

- **Scan document** action on Home on all three platforms.
- Automatic page edge detection and perspective straightening.
- Manual 4-corner adjustment when needed.
- Multi-page session (up to 30 pages): add pages, reorder, rotate 90°, delete.
- Clean-up modes: **Original**, **Colour**, **Greyscale**, **Black & white** — one default mode for all pages with per-page override.
- Export as **PDF** (one multi-page file) or **Images** (one JPEG per page), at the full resolution provided by the scanner, with location metadata never included.

### Out of scope (v1)

- Saved in-app scan library / history.
- OCR / text recognition.
- Signatures, annotations, or cloud sync.

---

## Architecture & Platform Capture

Each platform uses the best-fit capture and edge-detection layer, feeding into a **shared review and clean-up pipeline** so output looks consistent across platforms.

| Platform | Live capture & corners | Existing photo import | Clean-up & export |
|---|---|---|---|
| **Android** | ML Kit Document Scanner (`play-services-mlkit-document-scanner`) in `SCANNER_MODE_BASE` (edge detection, corner crop, rotation; no ML Kit filters) | ML Kit's built-in gallery import (`setGalleryImportAllowed(true)`) | Kapalens `ScanEngine` + `PdfWriter` |
| **iOS** | Apple VisionKit (`VNDocumentCameraViewController`) | `PhotosPicker` → Apple Vision (`VNDetectDocumentSegmentationRequest` / `VNDetectRectanglesRequest`) + Kapalens corner-drag UI + perspective warp | Kapalens `ScanEngine` + `PdfWriter` |
| **Web** | File picker / camera capture (`<input accept="image/*" capture="environment">` and optional `getUserMedia`) → Kapalens edge detector + corner-drag UI + perspective warp | Same | Kapalens `ScanEngine` + `PdfWriter` |

### Why `SCANNER_MODE_BASE` on Android

Using ML Kit's base mode keeps ML Kit responsible only for live capture, edge detection, perspective crop, and gallery import. All tonal clean-up happens in Kapalens's own engine so **preview equals export** and **Colour / Greyscale / Black & white** match web and iOS.

---

## Data Model

Pure, platform-independent model (mirrored in TypeScript, Kotlin, and Swift):

- `ScanMode`: `ORIGINAL`, `COLOR`, `GRAYSCALE`, `BW`
- `Quad`: four normalized corner points (`0..1` in source image coordinates), ordered `topLeft`, `topRight`, `bottomRight`, `bottomLeft`.
- `ScanPage`:
  - `id`: unique identifier
  - `turns`: `0..3` (90° clockwise steps)
  - `modeOverride`: `ScanMode?` (null means inherit session default)
  - platform handle to the straightened full-resolution bitmap/blob (plus cached preview/thumbnail)
- `ScanSession`:
  - `pages`: ordered list of `ScanPage` (max 30)
  - `selectedIndex`: active page in review
  - `defaultMode`: `ScanMode` (defaults to `COLOR`)

---

## Engine Design (Pure, Testable)

### 1. Edge detection & perspective warp (Web, plus iOS photo-picker import)

- **Edge detection (`detectDocumentQuad`):**
  1. Downscale to a working size (~480 px longest side) and convert to luma.
  2. Smooth with a separable Gaussian blur (radius 2).
  3. Compute Sobel gradient magnitude and adaptive threshold.
  4. Find the largest convex 4-vertex contour covering at least 15% of the image area, ordered clockwise from top-left.
  5. If no valid quad is found, fall back to a default inset quad (`0.05..0.95`) so the user can drag corners immediately.
- **Perspective warp (`warpPerspective`):**
  1. Compute output dimensions from the average of opposite edge lengths in full-resolution source pixels (preserving the page's natural aspect ratio at full resolution).
  2. Solve the 3×3 homography mapping destination rectangle corners to source quad corners.
  3. Sample the full-resolution source with bilinear interpolation.

### 2. Clean-up modes (`ScanEngine`)

Implemented identically in `web/src/engine/scan.ts`, `android/.../engine/ScanEngine.kt`, and `ios/Kapalens/Engine/ScanEngine.swift` with no UI framework imports:

- **Original:** no tonal change.
- **Colour:** estimate local paper background (wide box blur on luma), normalize illumination (`pixel / background`), apply mild S-curve contrast and gentle saturation lift so ink pops and paper turns clean white without clipping coloured stamps or highlights.
- **Greyscale:** perceptual luma (`0.2126 R + 0.7152 G + 0.0722 B`) with illumination normalization and contrast stretch.
- **Black & white:** illumination-normalized luma followed by adaptive local thresholding (Sauvola-style local mean/variance) with subtle anti-aliased transition so text stays crisp without harsh speckles.

Preview and export both call the same `ScanEngine` function — only preview resolution may be reduced.

### 3. Minimal PDF writer (`PdfWriter`)

A small, dependency-free PDF 1.4 writer on each platform:
- Accepts an ordered list of JPEG byte buffers with pixel dimensions `(width, height)`.
- Embeds each JPEG directly as a `/DCTDecode` image XObject (no re-encoding, fast, small files).
- Sizes each PDF page to match the image's aspect ratio at 150 DPI (or fits within A4 proportions while preserving exact aspect ratio), with zero margins so the scanned page fills the PDF page cleanly.
- Writes valid xref table and trailer.

---

## User Flow & UI

Matches Kapalens's darkroom visual identity (`#242628` bench, `#313437` tray, `#F1F2F2` chalk, `#E09A4F` copper safelight).

1. **Home:** Add **Scan document** button alongside existing Home actions.
2. **Capture / Corner adjust:**
   - Android launches ML Kit's scanner; returned pages enter the review screen.
   - iOS launches VisionKit for camera scan, or PhotosPicker + corner-adjust sheet for existing photos.
   - Web opens a capture/import prompt (camera or files); each image opens the corner-adjust view with draggable handles and a loupe/magnifier, then appends to the session.
3. **Review screen (all platforms):**
   - Top bar: **Close** (confirms if pages are unsaved), page counter (`2 / 5`), **Export** (PDF or Images; Save / Share).
   - Main canvas: active page rendered through `ScanEngine` at preview resolution.
   - Mode strip: `Original`, `Colour`, `Greyscale`, `B&W`, plus a toggle/action **Apply to all** vs **This page only**.
   - Page actions: **Rotate 90°**, **Delete page**, **Add page** (up to 30).
   - Bottom filmstrip: page thumbnails with tap to select and drag (or move-left / move-right controls) to reorder.

---

## Privacy & Policy Updates

Approving ML Kit on Android introduces a Google Play services SDK:
- ML Kit's document scanner module is downloaded on demand via Google Play services on first use.
- ML Kit collects usage and performance metrics (diagnostics) for Google; scanned images remain on the device.

Before shipping Android with ML Kit, update:
- `docs/privacy-policy.html` and in-app privacy screens (Android, Web, iOS) to disclose ML Kit's on-device scanner download and Google diagnostics on Android.
- `docs/PRODUCT.md` and `AGENTS.md` to document the scanner feature and the approved ML Kit SDK exception on Android.
- `docs/play-store-listing.md` (and Play Data safety notes) to stay consistent with the privacy policy.

Location EXIF is never written into exported JPEGs or PDFs.

---

## Error Handling & Edge Cases

- **No edges detected (web / iOS photo import):** default to a full-frame inset quad so the user can drag corners manually.
- **ML Kit unavailable on Android** (missing/outdated Play services or unsupported device): show a clear message that document scanning isn't available on this device and return cleanly to Home.
- **Camera unavailable / permission denied:** fall back to photo/file import with a clear message.
- **30-page limit:** disable **Add page** at 30 pages and inform the user if an import batch is trimmed to 30.
- **Unsaved session:** tapping Close or Back with ≥1 page asks to discard or stay.

---

## Testing & Delivery Order

1. **Web first** (builds and validates the full pure engine: edge detection, perspective warp, `ScanEngine`, `PdfWriter`, and review UI):
   - Unit tests for `detectDocumentQuad`, `warpPerspective`, all 4 `ScanMode` outputs, and `PdfWriter` structure (valid `%PDF-1.4`, page count, `/DCTDecode`, `%%EOF`).
   - `npm test` and `npm run build`.
2. **Android second** (ML Kit capture + Kotlin `ScanEngine` + `PdfWriter` + Compose review screen + privacy updates):
   - Unit tests in `EditorTest.kt` (or `ScanEngineTest.kt`) for `ScanEngine` and `PdfWriter`.
   - `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, `./gradlew lintDebug`.
3. **iOS third** (VisionKit + PhotosPicker/Vision corner adjust + Swift `ScanEngine` + `PdfWriter` + SwiftUI review screen):
   - Build with `xcodebuild -scheme Kapalens -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build`.
4. **Live device check:** camera capture and multi-page PDF export verified on real Android and iOS devices.
