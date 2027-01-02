# PDF Signature Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a local Sign PDF Home flow on Android, web, and iOS that places drawn/saved visual signatures with optional name/date and exports via annotate-then-flatten hybrid (Android flattens in v1).

**Architecture:** Pure `SignEngine` + shared `SignSession` model for placement math and stamp compositing. Platform shells open/render PDFs, host the Sign UI, and export (iOS/web try annotate; all platforms can flatten through existing `PdfWriter` / `buildPdf`).

**Tech Stack:** Kotlin/Compose, TypeScript/Vite, SwiftUI/PDFKit; pdf.js + pdf-lib on web only; no new Android PDF SDKs.

## Global Constraints

- Offline-first: Sign PDF never uses the network; no accounts or cloud.
- No new Android external SDKs without owner approval (Android export = flatten only in v1).
- Preview equals export for stamp pixels: same `SignEngine` composite for preview and flatten.
- Stamp and caption coordinates are normalized `0..1`, never raw pixels in the document model.
- Undo: checkpoint once before place/delete or at drag/scale start.
- Do not commit unless the owner asks.
- Do not change `applicationId` / bundle ID.
- Verify with platform tests/builds from `AGENTS.md`.

## File map

| File | Responsibility |
|---|---|
| `docs/PRODUCT.md` | Sign PDF product section |
| `android/.../engine/SignEngine.kt` | Pure placement + composite + caption |
| `android/.../model/SignSession.kt` | Session, placements, limits |
| `android/.../ui/SignScreen.kt` | Sign UI, draw pad, export |
| `android/.../ui/AppRoot.kt` | Home entry + route |
| `android/.../SignEngineTest.kt` (or EditorTest) | JVM unit tests |
| `web/src/engine/sign.ts` | Pure engine + session helpers |
| `web/src/engine/sign.test.ts` | Node tests |
| `web/src/signScreen.ts` | Sign UI flow |
| `web/src/main.ts` | Home entry |
| `web/package.json` | pdfjs-dist + pdf-lib deps; test script |
| `ios/Kapalens/Engine/SignEngine.swift` | Pure engine |
| `ios/Kapalens/SignView.swift` | Sign UI + PDFKit annotate/flatten |
| `ios/Kapalens/HomeView.swift` | Home entry |
| Privacy / PRODUCT copy | Local-only signing note |

---

### Task 1: Android SignEngine + SignSession (TDD)

**Files:**
- Create: `android/app/src/main/java/com/kapalens/app/engine/SignEngine.kt`
- Create: `android/app/src/main/java/com/kapalens/app/model/SignSession.kt`
- Create: `android/app/src/test/java/com/kapalens/app/SignEngineTest.kt`

**Interfaces:**
- Produces:
  - `data class NormalizedRect(val x: Float, val y: Float, val w: Float, val h: Float)` with `fun clamped(): NormalizedRect`
  - `data class SignPlacement(val id: String, val pageIndex: Int, val rect: NormalizedRect, val assetPng: ByteArray, val printedName: String?, val includeDate: Boolean)`
  - `data class SignSession(val pageCount: Int, val selectedPage: Int = 0, val placements: List<SignPlacement> = emptyList())`
  - `const val SIGN_MAX_PAGES = 50`, `SIGN_MAX_PLACEMENTS = 40`
  - `SignEngine.caption(printedName: String?, includeDate: Boolean, isoDate: String): String?`
  - `SignEngine.pixelRect(rect: NormalizedRect, pageW: Int, pageH: Int): IntArray` → `[l,t,r,b]`
  - `SignEngine.compositeArgb(page: IntArray, pageW: Int, pageH: Int, stamp: IntArray, stampW: Int, stampH: Int, rect: NormalizedRect, caption: String?): IntArray`

- [ ] **Step 1: Write failing tests** in `SignEngineTest.kt` for caption formatting, clamped rect, pixelRect mapping, composite alpha blend inside bounds, session placement limit rejection helpers.

- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests com.kapalens.app.SignEngineTest` from `android/` — expect FAIL (missing types).

- [ ] **Step 3: Implement** `SignSession.kt` + `SignEngine.kt` minimally to pass.

- [ ] **Step 4: Re-run tests** — expect PASS.

---

### Task 2: Android SignScreen + Home entry + flatten export

**Files:**
- Create: `android/app/src/main/java/com/kapalens/app/ui/SignScreen.kt`
- Modify: `android/app/src/main/java/com/kapalens/app/ui/AppRoot.kt`
- Modify: `docs/PRODUCT.md` (Sign PDF bullet under Home / new section)
- Optional: drawable icon reuse (`ic_photo_library` or new vector)

- [ ] **Step 1:** Add Home **Sign PDF** action and `showSigner` route mirroring `showScanner`.
- [ ] **Step 2:** Implement `SignScreen`: OpenDocument PDF picker → `PdfRenderer` page bitmaps → place/move/scale stamps → draw pad → optional name/date → flatten export to Downloads via `PdfWriter` → toast `Signed (flattened for compatibility)`.
- [ ] **Step 3:** Persist one saved stamp PNG in app files dir; Clear/Use saved.
- [ ] **Step 4:** Run `./gradlew testDebugUnitTest assembleDebug` from `android/`.

---

### Task 3: Web SignEngine + tests

**Files:**
- Create: `web/src/engine/sign.ts`
- Create: `web/src/engine/sign.test.ts`
- Modify: `web/package.json` test script to include `sign.test.ts`

- [ ] **Step 1:** Port caption / pixelRect / composite / session limit tests and implementation to match Android semantics.
- [ ] **Step 2:** `npm test` — PASS.

---

### Task 4: Web Sign UI + hybrid export

**Files:**
- Create: `web/src/signScreen.ts`
- Modify: `web/src/main.ts`
- Modify: `web/package.json` — add `pdfjs-dist`, `pdf-lib`
- Modify: privacy / guide copy if Home lists features

- [ ] **Step 1:** Home **Sign PDF** button opens sign flow.
- [ ] **Step 2:** Load PDF with pdf.js for previews; edit placements; save stamp in IndexedDB.
- [ ] **Step 3:** Export: try pdf-lib embed stamps; on failure flatten via canvas JPEG + `buildPdf`; toast path.
- [ ] **Step 4:** `npm test && npm run build`.

---

### Task 5: iOS SignEngine + SignView + hybrid export

**Files:**
- Create: `ios/Kapalens/Engine/SignEngine.swift`
- Create: `ios/Kapalens/SignView.swift`
- Modify: `ios/Kapalens/HomeView.swift` (+ app navigation)
- Update Xcode project membership if required

- [ ] **Step 1:** Port SignEngine helpers.
- [ ] **Step 2:** SignView with PDFKit document view / page images, draw pad, placements, saved stamp in Application Support.
- [ ] **Step 3:** Export annotate via PDFKit; fallback flatten + `PdfWriter`; toast path.
- [ ] **Step 4:** `xcodebuild -scheme Kapalens -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build` from `ios/`.

---

### Task 6: Docs & privacy polish

**Files:**
- `docs/PRODUCT.md`, `docs/STATUS.md` (brief), privacy screens / `docs/privacy-policy.html`, README Home bullet if needed

- [ ] **Step 1:** Document Sign PDF as local visual signing; Android flatten; web/iOS hybrid; crypto out of scope.
- [ ] **Step 2:** Confirm no network claims changed incorrectly.

---

## Spec coverage check

- Home entry all platforms → Tasks 2, 4, 5
- Draw + saved stamp + import → Tasks 2, 4, 5
- Multiple placements + name/date → Tasks 1–5
- Hybrid annotate→flatten → Tasks 4–5; Android flatten Tasks 2
- Pure engine / tests → Tasks 1, 3
- PRODUCT/privacy → Tasks 2, 6
