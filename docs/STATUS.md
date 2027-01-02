# Kapalens: status and backlog

_Last updated: 2 January 2027. Product overview is in [README.md](../README.md); the shared spec is in [PRODUCT.md](PRODUCT.md); engineering rules are in [AGENTS.md](../AGENTS.md)._

**Kapalens** — Photo Filter, Document Scanner, Superhero Cartoon and more. It is a lightweight, offline-first photo editor for intelligent colour grading. The same product spec is implemented on Android, web, and iOS.

**Where it stands:** Android remains the reference editor and Play release candidate. The Android project now lives in `android/`. Web and iOS apps follow [PRODUCT.md](PRODUCT.md). Sign PDF is on all three platforms (local visual signing; Android flattens; web/iOS try annotate then flatten). Release signing, a live privacy URL, owner approval, device verification, and publishing remain.

## Working on this project

| Platform | Task | Command |
|---|---|---|
| Android | Unit tests | `cd android && ./gradlew testDebugUnitTest` |
| Android | Debug build | `cd android && ./gradlew assembleDebug` |
| Android | Install | `cd android && ./gradlew installDebug` |
| Android | Lint | `cd android && ./gradlew lintDebug` |
| Web | Tests | `cd web && npm test` |
| Web | Production build | `cd web && npm run build` |
| Web | Dev server | `cd web && npm run dev` |
| iOS | Simulator build | `cd ios && xcodebuild -scheme Kapalens -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build` |

Android requires JDK 17 and Android SDK 36, with `sdk.dir` set in `android/local.properties` (never committed).

**Rules every change must keep**
1. **Lightweight & offline-first**: No accounts, ads, analytics, or extra runtime permissions. Colour grading stays on the device. Superhero cartoon may use the network to try free public models, then falls back on the device.
2. **Preview equals export**: Preview and full-resolution export must always run through the same rendering pipeline. Never lower a photo's resolution on import, save or share; only previews and thumbnails may be reduced.
3. **Pure image engine**: Keep grading math free of UI framework imports. Android’s reference engine is `android/app/src/main/java/com/kapalens/app/engine/`.
4. **Non-destructive editing**: All edits live in the document (`Framing`, `Look`, overlay, texts, masks). Coordinates are normalized fractions (`0..1`).
5. **Undo hygiene**: Checkpoint once before a discrete edit or once at the start of a continuous drag.
6. **Protect secrets**: Never commit `keystore.properties`, keystores, `local.properties`, or `.env`. Never change `applicationId` / bundle ID or publish builds without explicit owner approval.

## Implemented

### Android

Paths are under `android/app/src/main/java/com/kapalens/app/`, except Identity.

| Area | What is built | Where |
|---|---|---|
| Grading engine | Tonal adjustments, 8-band HSL, RGB and per-channel curves, effects, blend modes | `engine/PhotoEngine.kt`, `engine/Look.kt` |
| Analysis | Auto grading and filter recommendations | `engine/PhotoAnalyzer.kt` |
| Filters | Everyday, film, moody, retro, and monochrome recipes | `engine/PhotoFilter.kt` |
| Document | Non-destructive `EditDoc` with crop, framing, look, overlay, text, and masks | `model/EditDoc.kt` |
| Local adjustments | Oval, rectangle, and freehand masks | `engine/Mask.kt` |
| Histogram | Optional RGB histogram and clipping marks | `engine/Histogram.kt` |
| Cartoon | Seven curl-checked public models, then on-device fallback | `data/CartoonClient.kt`, `engine/SuperheroCartoon.kt` |
| UI | Home, editor, privacy, full screen, batch filmstrip | `ui/` |
| Privacy and release prep | In-app policy, Play listing draft, unsigned release builds | `ui/PrivacyScreen.kt`, `docs/` |

### Web

| Area | What is built | Where |
|---|---|---|
| Engine | TypeScript port of filters, grading, masks, analyzer, histogram, cartoon | `web/src/engine/` |
| UI | Home contact sheet, editor tools, privacy, settings, cartoon Save/Discard, Guide link | `web/src/main.ts` |
| Guide and GEO | Static homepage summary, crawlable user guide with facts and FAQ, public privacy page, structured data, icons, social image, robots, sitemap | `web/index.html`, `web/guide.html`, `web/privacy.html`, `web/public/` |
| Storage | IndexedDB drafts and local settings | `web/src/store.ts` |

### iOS

| Area | What is built | Where |
|---|---|---|
| Engine | Swift port of the shared grading pipeline | `ios/Kapalens/Engine/` |
| UI | SwiftUI Home, editor, privacy, settings, cartoon | `ios/Kapalens/` |
| Project | Bundle ID `com.kapalens.app`, iOS 17+ | `ios/Kapalens.xcodeproj` |

## Remaining backlog

**Owner** means a person must perform or approve the step.

### 1. Device verification

| ID | Task | Done when |
|---|---|---|
| V1 | End-to-end Android device test of the editor, batch, cartoon, save, and share | Every flow passes on a physical device or emulator |
| V2 | Visual review of filter recipes and Auto grading. **Owner** approves | Before/after set approved |
| V3 | Web editor pass: choose photos, grade, crop, local mask, save download | Core web flows work in a current browser |
| V4 | iOS simulator or device pass of Home, editor, save, and cartoon | Core iOS flows work |

### 2. Quality and performance

| ID | Task | Done when |
|---|---|---|
| Q1 | Profile Android preview and export on mid-range devices | Smooth scrubbing and reliable high-res export |
| Q2 | Audit draft persistence and cache hygiene | Clean recovery and bounded cache usage |
| Q3 | Accessibility pass on Android, web, and iOS | Core flows usable with TalkBack, keyboard, VoiceOver, and large text |
| Q4 | Add CI for Android tests/lint, web tests/build, and iOS build | Failing checks block merging |
| Q5 | Bring web and iOS editors up to the Android interaction set where they still lag | Local drawing, curves, double exposure, and histogram match PRODUCT.md |

### 3. Bulk photo editing

| ID | Task | Done when |
|---|---|---|
| B1 | **Built on Android:** 30-photo limit | Spec approved |
| B4 | Remaining: check 108 MP Android export | Original dimensions kept |
| B5 | Remaining: check a HEIC original on Android | Camera details kept or dropped as chosen; location never included |
| B2 | Remaining: 30-photo Android save on device | Batch save succeeds without a crash |

### 4. Play Store release checklist

| ID | Task | Done when |
|---|---|---|
| R1 | **Owner:** trademark check, confirm `com.kapalens.app`, decide on `kapalens.com` | Name and app ID confirmed |
| R2 | **Owner:** Play Console account and closed-test cohort | Account verified and testers ready |
| R3 | **Owner:** upload keystore and local `android/keystore.properties` | Signed release bundle builds cleanly |
| R4 | **Partial:** unsigned `bundleRelease` succeeds from `android/` | Signed release installs and passes V1 |
| R5 | **Partial:** in-app policy and `docs/privacy-policy.html` match current behaviour | Policy live at a public HTTPS URL |
| R6 | **Partial:** listing copy and draft graphics | Owner-approved screenshots uploaded |
| R7 | **Owner:** closed test and production rollout | Live on Google Play |

## Where the owner must approve

- **Before release**: trademark/domain confirmation, signing keys, release bundle, store listing, and privacy policy.
- **Policy boundaries**: agents must never publish builds, create or handle signing keys, add permissions or network access beyond Superhero cartoon, or change `applicationId`.
