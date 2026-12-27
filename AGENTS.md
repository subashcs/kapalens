# AGENTS.md

## Product Purpose

**Kapalens** is a lightweight, offline-first Android app for intelligent photo filtering built for professional photographers. It focuses on fast, predictable colour grading, film-inspired filters, cropping, and essential tonal controls (in the spirit of Snapseed, VSCO, and Lightroom) — without bloat, accounts, cloud uploads, or subscriptions.

## Core Principles

1. **Lightweight & offline-first**: No accounts, ads, analytics, or runtime permissions. Colour grading stays on the phone. Superhero cartoon may use `INTERNET` to try free public models, then falls back on the phone. Do not add other network use or external SDKs without explicit owner approval.
2. **Preview equals export**: Preview and full-resolution export must always run through the same rendering pipeline (`PhotoEngine` + `PhotoRenderer`). Never introduce a second drawing/grading path. Never lower a photo's resolution on import, save or share; only previews and thumbnails may be reduced.
3. **Pure Kotlin image engine**: Keep `engine/` (`PhotoEngine`, `PhotoAnalyzer`, `PhotoFilter`, `Look`, `Histogram`, `Mask`, `SuperheroCartoon`) free of Android framework imports so grading math stays fast and testable in plain JVM unit tests.
4. **Non-destructive editing**: All edits live in `EditDoc` (`Framing`, `Look`, `overlay`, `texts`, `masks`). Framing, text, and mask coordinates are normalized fractions (`0f..1f`), never raw pixels.
5. **Undo hygiene**: Call `vm.checkpoint()` once before a discrete edit or once at the start of a continuous drag (slider, curve point, crop handle, text gesture) so undo/redo stays clean.
6. **Protect secrets**: Never commit `keystore.properties`, keystores, `local.properties`, or `.env`. Never change `applicationId` or publish builds without explicit owner approval.

## Codebase Map

All Kotlin sources live under `app/src/main/java/com/kapalens/app/`:

- `engine/` — Pure-Kotlin pixel grading (`PhotoEngine.kt`), filter recipes (`PhotoFilter.kt`), grading state (`Look.kt`: adjustments, 8-band HSL, RGB/per-channel tone curves, effects, blend modes), preview histogram/clipping (`Histogram.kt`), local shape masks (`Mask.kt`), and the on-device superhero cartoon fallback (`SuperheroCartoon.kt`).
- `model/` — Non-destructive document model (`EditDoc.kt`: `Crop`, `Framing`, `TextItem`, `EditDoc` with local `masks`).
- `render/` — Single bitmap rendering pipeline (`PhotoRenderer.kt`) shared by preview and export.
- `data/` — Local draft persistence, gallery import/export, sharing (`PhotoStore.kt`), and the free cartoon-model fallback chain (`CartoonClient.kt`).
- `ui/` — Jetpack Compose darkroom-style UI (`AppRoot.kt`, `EditorScreen.kt`, `PhotoCanvas.kt`, `HistogramOverlay.kt`, `Tools.kt`, `Theme.kt`, `SampleScene.kt`). Home fits the icon, wordmark, contact sheet or draft photos, and actions on one screen. While a draft is open, Continue editing sits on the draft photos. Superhero cartoon shows the finished picture with Save or Discard, and does not open the editor. The photo uses the full canvas width. Histogram and clipping overlays stay hidden until they are turned on in Settings. Full screen hides the editor chrome so the photo fills the window. It is a view control, not part of `EditDoc`. In a batch, sliding left or right on the photo opens the next or previous photo. Hold still shows the original. Crop, Text, and Local keep their own drags. Local draws rectangle, oval, or freehand masks and grades only that area.
- `EditorViewModel.kt` — Editor state, undo stack, thumbnail generation, and export orchestration.

## Build & Verification Commands

Requires JDK 17 and Android SDK 36 (`sdk.dir` in `local.properties`).

```bash
./gradlew testDebugUnitTest   # Run JVM unit tests (EditorTest)
./gradlew assembleDebug       # Build debug APK
./gradlew installDebug        # Install on connected device/emulator
./gradlew lintDebug           # Run Android lint
```

## Working Guidelines

- Keep the UI uncluttered and responsive — prefer direct manipulation and tactile controls over nested menus.
- Add or update unit tests in `app/src/test/java/com/kapalens/app/EditorTest.kt` whenever changing `engine/` or `model/`.
- Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` before considering a task complete.
