# PDF Signature Design

_Date: 2 January 2027_

## Goal

Add a local **Sign PDF** flow to Kapalens on **web**, **Android**, and **iOS**. Users open an existing PDF from the device, place one or more visual ink signatures (drawn or saved stamp) with optional printed name and date, and export a signed PDF. No accounts, uploads, or cryptographic certificates in v1.

The flow is launched from Home. It does not touch the colour-grading draft or the Scan document session.

### In scope (v1)

- **Sign PDF** action on Home on all three platforms.
- Open any PDF from the platform file picker / share entry where available.
- Page preview via platform PDF renderers; complex or hostile files may be handled by flattening.
- Draw a signature (finger / stylus / pointer) or reuse one on-device saved stamp image.
- Multiple stamp placements across pages: move, scale, delete.
- Optional printed name and/or date beside a placement.
- **Hybrid export:**
  1. Try native PDF annotation / stamp injection when the platform and file allow it.
  2. Fall back to rasterize pages → composite stamps → rewrite with existing `PdfWriter`.
- Toast which export path was used: kept text vs flattened.
- Persist one reusable drawn/imported stamp on device (replaceable).

### Out of scope (v1)

- Cryptographic / certificate digital signatures (future).
- Full PDF annotation tools (highlight, freehand markup, form fill, text boxes unrelated to signature).
- Cloud sync, accounts, OCR.
- Reordering, deleting, or rewriting page content beyond stamps.
- Android third-party PDF edit SDKs (see platform note below).

---

## Approach

**Hybrid (annotate → flatten).** Editing always happens on rendered page previews. Export prefers preserving original page content; flatten is the compatibility path.

| Platform | Preview | Annotate path | Flatten path |
|---|---|---|---|
| **Android** | `PdfRenderer` | Not in v1 (no approved edit SDK; platform cannot rewrite arbitrary PDFs) — export uses flatten | Render pages → composite → `PdfWriter` |
| **iOS** | PDFKit | PDFKit stamp / image annotations + write | Same flatten via `PdfWriter` if annotate/write fails |
| **Web** | pdf.js (local) | pdf-lib stamp embedding (local bundle) | Same flatten via existing `buildPdf` |

Android still ships the feature end-to-end; its toast is always the flattened path until an owner-approved local PDF edit library exists. Web and iOS attempt annotate first.

---

## Data model

Pure, platform-independent shapes (mirrored in Kotlin, TypeScript, Swift):

- `NormalizedRect`: `{ x, y, w, h }` in `0..1` of the page (top-left origin in UI; convert for PDF bottom-left when annotating).
- `SignatureAsset`:
  - `id`
  - `kind`: `DRAWN` | `IMAGE`
  - opaque PNG bytes (drawn strokes rasterized at save time for stamp reuse) plus optional stroke polyline for re-edit of the current draw pad only
- `StampPlacement`:
  - `id`
  - `pageIndex` (0-based)
  - `rect`: `NormalizedRect`
  - `rotationDegrees` (0 in v1 UI; field reserved)
  - `assetId`
  - `printedName`: `String?`
  - `includeDate`: `Boolean` (when true, bake today’s local date at export)
- `SignSession`:
  - `pageCount`
  - `selectedPage`
  - `placements: StampPlacement[]`
  - `savedAsset: SignatureAsset?` (the one reusable stamp)
  - `activeAsset: SignatureAsset?` (current ink for new placements)

Coordinates for stamps stay normalized fractions (`0..1`), never raw pixels — same rule as framing/text/masks in the editor.

Max placements: **40**. Max pages opened for signing: **50** (reject or warn above that).

---

## Engine design

### 1. Placement math (`SignEngine`, pure / testable)

- `rectToPagePixels(rect, pageWidthPx, pageHeightPx)` → pixel rect for composite.
- `compositeStamp(pageRgba, stampRgba, rect, printedName?, date?)` → page with stamp + optional caption under/ beside the mark (caption uses a simple sans bitmap draw; caption height ~12% of stamp height).
- Caption layout: name and/or `yyyy-MM-dd` centered under the stamp within the placement’s horizontal span; if both, name then date on one line separated by ` · `.

Preview and flatten export call the same composite helper. Only preview resolution may be reduced.

### 2. Flatten export

1. Render each page at export scale (target longest side ≥ 1650 px, or native renderer size if larger).
2. For each placement on that page, decode stamp PNG and `compositeStamp`.
3. JPEG-encode each page (quality ~0.85, no location metadata).
4. `PdfWriter` / `buildPdf` multi-page write (same as Scan document).

### 3. Annotate export (iOS / web)

1. Copy source PDF bytes.
2. For each placement, embed stamp image (and caption as text or small image) at the PDF page’s MediaBox using converted coordinates.
3. Save. On any failure → flatten path.

### 4. Saved stamp store

- One slot: latest drawn or imported signature PNG.
- Android: app-private file. iOS: Application Support. Web: IndexedDB / localStorage blob key.
- “Clear saved signature” removes the slot.

---

## User flow & UI

Darkroom identity: bench `#242628`, tray `#313437`, chalk `#F1F2F2`, copper `#E09A4F`.

1. **Home:** **Sign PDF** beside Scan document / Superhero cartoon.
2. **Open:** system PDF file picker. On failure, toast and return Home.
3. **Sign screen:**
   - Top: Close (confirm if placements exist), page `n / N`, **Export**.
   - Canvas: current page preview; placed stamps are draggable with corner scale handle; tap to select; delete control on selection.
   - Filmstrip: page thumbs; tap to change page.
   - Bottom tools: **Draw**, **Use saved**, **Import image**, **Add name/date** (toggles for the next placement or selected placement), **Place** (drops active stamp at a default mid-lower rect ~30% width).
4. **Draw pad** (sheet): canvas, Clear, Use — rasterizes to PNG, sets `activeAsset` and updates saved stamp.
5. **Export:** busy overlay → annotate attempt (iOS/web) or flatten (Android) → Save/Share/Download → toast path used.

Undo: checkpoint once before placing, deleting, or starting a drag/scale.

---

## Privacy & docs

- Sign PDF runs entirely on device. Source PDF and stamps never leave the device.
- Update `docs/PRODUCT.md`, Home copy, privacy screen / `docs/privacy-policy.html` only to mention local PDF signing (no new network).
- Cryptographic signing remains explicitly future / out of scope in PRODUCT.

---

## Testing

- Unit: normalized rect mapping, caption string formatting, composite does not write outside page bounds, empty session refuses export, placement limit.
- Android: JVM tests in `EditorTest.kt` or `SignEngineTest.kt`; `assembleDebug`.
- Web: `sign.test.ts` + existing pdf writer tests; `npm test` / `npm run build`.
- iOS: engine-level tests where practical; `xcodebuild` simulator build.

## Success criteria

- User can open a multi-page PDF, place drawn and saved stamps with optional name/date, and get a signed PDF offline on all three platforms.
- Web/iOS prefer annotate and fall back cleanly; Android flattens reliably.
- Preview placements match export positions within rounding tolerance.
