# Kapalens: status and backlog

_Last updated: 27 December 2026. Product overview is in [README.md](../README.md); engineering rules are in [AGENTS.md](../AGENTS.md)._

**Kapalens** is a lightweight, offline-first Android app for intelligent photo filtering built for professional photographers. It provides fast, non-destructive colour grading, film-inspired filters, cropping, and essential tonal controls without accounts, cloud uploads, ads, or subscriptions.

**Where it stands:** the core photo-filtering engine, intelligent auto-grading and filter recommendations, non-destructive editor, and Compose UI are implemented. Release shrinking builds. Play listing drafts, an in-app privacy policy, and store graphics are prepared. Signing, a live privacy URL, owner approval, device verification, and publishing remain.

## Working on this project

| Task | Command |
|---|---|
| Unit tests | `./gradlew testDebugUnitTest` |
| Build the debug app | `./gradlew assembleDebug` |
| Install on a connected device | `./gradlew installDebug` |
| Lint | `./gradlew lintDebug` |

Requires JDK 17 and Android SDK 36, with `sdk.dir` set in `local.properties` (never committed).

**Rules every change must keep**
1. **Lightweight & offline-first**: No accounts, ads, analytics, or runtime permissions. Colour grading stays on the phone. Superhero cartoon may use `INTERNET` to try free public models, then falls back on the phone. Do not add other network use or external SDKs without explicit owner approval.
2. **Preview equals export**: Preview and full-resolution export must always run through the same rendering pipeline (`PhotoEngine` + `PhotoRenderer`). Never introduce a second drawing/grading path. Never lower a photo's resolution on import, save or share; only previews and thumbnails may be reduced.
3. **Pure Kotlin image engine**: Keep `engine/` (`PhotoEngine`, `PhotoAnalyzer`, `PhotoFilter`, `Look`, `Mask`) free of Android framework imports so grading math stays fast and testable in plain JVM unit tests.
4. **Non-destructive editing**: All edits live in `EditDoc` (`Framing`, `Look`, `overlay`, `texts`, `masks`). Framing, text, and mask coordinates are normalized fractions (`0f..1f`), never raw pixels.
5. **Undo hygiene**: Call `vm.checkpoint()` once before a discrete edit or once at the start of a continuous drag (slider, curve point, crop handle, text gesture) so undo/redo stays clean.
6. **Protect secrets**: Never commit `keystore.properties`, keystores, `local.properties`, or `.env`. Never change `applicationId` or publish builds without explicit owner approval.

**A task is done when** its acceptance criteria are met, `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` pass, any visible change has been verified on a device or emulator, and this file is updated.

## Implemented

Paths are under `app/src/main/java/com/kapalens/app/`, except Identity.

| Area | What is built | Where | Verification |
|---|---|---|---|
| Grading engine | Pure-Kotlin pixel pipeline: tonal adjustments, 8-band HSL, RGB & per-channel tone curves, optical/film effects, blend modes | `engine/PhotoEngine.kt`, `engine/Look.kt` | JVM unit tests (`EditorTest`) |
| Intelligent analysis | On-device histogram, clipping, colour-cast & saturation analysis for one-tap Auto grading and scene-aware filter recommendations | `engine/PhotoAnalyzer.kt` | JVM unit tests (`EditorTest`) |
| Filter recipes | Curated everyday, film, moody, retro, and monochrome looks with adjustable strength. Added Vivid, Airy, Golden, Slide, Portrait, Instant, Fog, Storm, Booth, News, and Paper. Recommendations can pick Golden, Vivid, Slide, Fog, and Storm | `engine/PhotoFilter.kt`, `engine/PhotoAnalyzer.kt` | JVM unit tests (`EditorTest`); emulator check passed for the longer Filters strip and for News on the open photo |
| Document model | Non-destructive `EditDoc` with normalized `Crop`, `Framing`, `Look`, `overlay`, `TextItem`, and local `masks` | `model/EditDoc.kt` | JVM unit tests (`EditorTest`) |
| Local adjustments | Rectangle, oval, and freehand masks with move, resize, feather, invert, and delete. A local filter or tonal Adjust grades only that area. Masks stay on the subject through crop, rotate, and flip. Preview, thumbnails, save, and share use the same pipeline. Local edits stay on the open photo. The Local panel uses filter thumbs and stays the same height as the other tools. Design: [local adjustments spec](superpowers/specs/2026-12-26-local-adjustments-design.md) | `engine/Mask.kt`, `engine/PhotoEngine.kt`, `model/EditDoc.kt`, `model/Draft.kt`, `ui/Tools.kt`, `ui/PhotoCanvas.kt`, `ui/EditorScreen.kt`, `EditorViewModel.kt` | JVM unit tests (`EditorTest`); emulator check passed for the Local tool, drawing an oval and a freehand shape, filter thumbs, Adjust, Feather, handles and wash, and reopening a draft with the mask |
| Renderer | Unified bitmap rendering pipeline shared between live preview and full-resolution export | `render/PhotoRenderer.kt` | Compiles; needs device visual check |
| Storage & sharing | Gallery import, auto-saved local drafts, MediaStore export, and share sheet | `data/PhotoStore.kt` | Compiles; needs device check |
| Editor state | Undo/redo stack, thumbnail generation, analysis wiring, and export orchestration | `EditorViewModel.kt` | Compiles; needs device check |
| Compose UI | Darkroom-style Material 3 screens, interactive canvas, hold-to-compare, Auto button, and tool panels. Home fits the icon, wordmark, contact sheet or draft photos, and actions on one screen, upright or sideways. While a draft is open, Continue editing sits on the draft photos, and Remove clears them. In the editor, each filmstrip photo has a check to select or deselect it, and Remove takes the selected photos out of the edit, including a single photo. In a batch, sliding left or right on the photo opens the next or previous photo. Design: [home screen spec](superpowers/specs/2026-12-26-home-screen-design.md) | `ui/AppRoot.kt`, `ui/EditorScreen.kt`, `ui/PhotoCanvas.kt` | Compiles; emulator check passed for home with no draft, one draft photo, and three draft photos, with no scrolling. Emulator check passed for sliding between three photos, stopping at the ends, hold-to-compare, and crop handles. Emulator check passed for the icon before the Kapalens title on Home, upright and sideways. Emulator check passed for Continue editing on a three-photo draft, upright and sideways, and for opening the editor from that button |
| Histogram and clipping | Optional RGB histogram and blue/red clipping marks over the photo. Both stay hidden until they are turned on in Settings. The photo uses the full canvas width. Hold-to-compare switches the graph, and the marks when they are on, to the original. Export is unchanged | `engine/Histogram.kt`, `ui/HistogramOverlay.kt`, `ui/PhotoCanvas.kt`, `ui/EditorScreen.kt`, `EditorViewModel.kt`, `data/PhotoStore.kt` | JVM unit tests (`EditorTest`); emulator check passed for Settings toggles, overlays over the photo, full-width landscape preview, crop graph at top centre, and hiding both overlays. Exposure lag still present during rapid slider drags |
| Full screen | A control on the photo hides the editor chrome and system bars so the picture fills the screen. The same preview pipeline stays in use. Hold-to-compare, swipe between photos, and crop handles still work. Close or Back returns to the editor. Design: [full screen spec](superpowers/specs/2026-12-26-full-screen-design.md) | `ui/EditorScreen.kt` | Emulator check passed for entering full screen, hiding chrome and system bars, crop handles in full screen, Close, and Back |
| Superhero cartoon | Home button takes one photo and turns it into a cinematic comic still. Free public models are tried in order: FLUX.1 Kontext, Qwen Image Edit, Paprika AnimeGAN, AnimeGANv2, then a second anime converter. Debug builds may send the Hugging Face token from `.env`. Release builds do not ship that token. If those fail, `SuperheroCartoon` draws ink, posterized colour, and a movie-poster grade on the phone. The finished cartoon is a preview with Save or Discard. It does not open the editor, and Save writes the original pixel size | `ui/AppRoot.kt`, `EditorViewModel.kt`, `data/CartoonClient.kt`, `engine/SuperheroCartoon.kt` | JVM unit tests (`EditorTest`); emulator check passed for the result preview, Discard leaving the open draft alone, and Save writing a 1600×1600 cartoon to the gallery. Emulator check passed for the cartoon disclosure before a photo is chosen |
| Identity | App name Kapalens, application ID `com.kapalens.app`, launcher icon: a two-colour mark, a copper lens and tone curve on a dark field. The same copper is the primary accent in the editor | `app/build.gradle.kts`, `res/`, `ui/Theme.kt` | Confirmed in debug build; emulator check passed for the copper launcher icon, Home mark, Save, selected filter, and Crop handles |
| Privacy and release prep | In-app privacy policy on Home and in Settings. HTTPS only. Backup and device transfer stay off. Draft Play listing, privacy HTML, 512 px icon, and feature graphic. Release shrinking is on. Release builds do not embed the Hugging Face token | `ui/PrivacyScreen.kt`, `ui/AppRoot.kt`, `ui/EditorScreen.kt`, `AndroidManifest.xml`, `docs/privacy-policy.html`, `docs/play-store-listing.md`, `docs/store/` | `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleRelease`, and `bundleRelease` passed. Release APK and bundle are unsigned until the owner adds a keystore. Emulator check passed for Home Privacy, Settings Privacy, and the cartoon disclosure. Home still fits on one screen with a draft open |

## Remaining backlog

**Owner** means a person must perform or approve the step.

### 1. Device verification

| ID | Task | Done when |
|---|---|---|
| V1 | End-to-end device test: import photos, apply filters & recommendations, tap Auto, adjust sliders/HSL/curves, crop/rotate/flip, add text & double exposure, draw a local mask and grade inside it, slide between photos in a batch, view full screen, undo/redo, reopen draft, export & share | Every flow passes on a physical device or emulator with screenshots and any bugs logged |
| V2 | Visual review of filter recipes and Auto grading across varied scenes (portraits/skin tones, low light, landscapes, high-contrast daylight). **Owner** approves | Before/after set approved and defaults tuned if needed |

### 2. Quality & performance

| ID | Task | Done when |
|---|---|---|
| Q1 | Profile preview responsiveness and full-resolution export memory/latency on mid-range and low-memory devices | Smooth slider/curve scrubbing and reliable high-res export without OOM |
| Q2 | Audit draft persistence and cache hygiene (background I/O, process-death recovery during photo picking, cleaning stale temp files) | No main-thread disk writes, clean recovery, and bounded cache usage |
| Q3 | Accessibility pass: TalkBack labels for canvas/tool controls, hold-to-compare alternative, and large-font (`200%`) layout check | Core editing and export flows usable with TalkBack and large text |
| Q4 | Add CI workflow to run `./gradlew testDebugUnitTest lintDebug assembleDebug` on every pull request | Failing tests or lint block merging |

### 3. Bulk photo editing

Design: [bulk photo editing spec](superpowers/specs/2026-12-26-bulk-photo-editing-design.md). Plan: [bulk photo editing plan](superpowers/plans/2026-12-26-bulk-photo-editing.md).

| ID | Task | Done when |
|---|---|---|
| B1 | **Built:** owner approved the spec, 30-photo limit, and export only while the app is open | Spec approved |
| B4 | **Built:** full-resolution import and export in strips. Remaining: check 108 MP on a phone with more memory | 12, 50 and 108 MP exports match the original's dimensions; photos too large for the phone fail clearly and are never reduced |
| B5 | **Built:** switch to keep or drop camera details. Remaining: check a HEIC original | Details are kept or dropped as chosen. Location is never included, because Android withholds it without a permission |
| B2 | **Built:** choose up to 30 photos, open the editor immediately, add more from the filmstrip, slide the photo to move through the batch, live batch grade, isolate, copy/paste, save the selection. Remaining: 30-photo run and full-size batch save on device | 30 photos can be opened, graded alike, corrected and saved on a low-memory device without a crash |
| B3 | **Built:** Auto no longer cools warm photos or flattens dark ones; bulk Auto runs per photo. Remaining: V2 visual review | Auto and recommendations agree on warm and dark photos, with tests |

### 4. Play Store release checklist

| ID | Task | Done when |
|---|---|---|
| R1 | **Owner:** complete trademark check for "Kapalens", confirm `com.kapalens.app` application ID, and confirm ownership of `kapalens.com` | Name, app ID, and `kapalens.com` domain confirmed |
| R2 | **Owner:** verify Google Play Console account and recruit closed-test cohort (personal accounts require 12 testers for 14 consecutive days) | Account verified and testers ready |
| R3 | **Owner:** generate upload keystore and local `keystore.properties`, and store encrypted backups | Signed release bundle builds cleanly |
| R4 | **Partial:** `bundleRelease` and `assembleRelease` succeed with code shrinking. Remaining: owner keystore, then install the signed release build and pass V1 | Release bundle installs and passes V1 flows |
| R5 | **Partial:** in-app policy and `docs/privacy-policy.html` match current behaviour, including Superhero cartoon photo upload. Remaining: **Owner** hosts the policy on a public HTTPS URL and completes the Play Data safety form | Policy live at public URL and matches app behaviour |
| R6 | **Partial:** listing copy, 512 px icon, and 1024x500 feature graphic are drafted in `docs/play-store-listing.md` and `docs/store/`. Remaining: phone screenshots using owned photography. **Owner** approves | Assets uploaded and approved |
| R7 | **Owner:** complete closed test, resolve any blocking issues, and roll out version 1.0.0 to production | Live on Google Play |

## Where the owner must approve

- **Before release**: trademark/domain confirmation (`kapalens.com`), signing keys, release bundle, store listing, and privacy policy.
- **Policy boundaries**: agents must never publish builds, create or handle signing keys, add permissions or network access beyond the owner-approved Superhero cartoon fallback, or change `applicationId`.
