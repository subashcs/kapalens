# AGENTS.md

## Product Purpose

**Kapalens** — Filters, colour and AI effects for professional photographers and passerby. It is a lightweight, offline-first photo editor for intelligent colour grading, built for professional photographers. It focuses on fast, predictable colour grading, film-inspired filters, cropping, and essential tonal controls — without bloat, accounts, cloud uploads, or subscriptions.

The shared product spec is in [docs/PRODUCT.md](docs/PRODUCT.md). Android lives in `android/`, the browser app in `web/`, and the iOS app in `ios/`.

## Core Principles

1. **Lightweight & offline-first**: No accounts or ads. Colour grading stays on the device. Superhero cartoon may use the network to try free public models, then falls back on the device. On Android, Scan document uses the approved Google ML Kit Document Scanner SDK (`play-services-mlkit-document-scanner`). Do not add other network use or external SDKs without explicit owner approval.
2. **Preview equals export**: Preview and full-resolution export must always run through the same rendering pipeline. Never introduce a second drawing/grading path. Never lower a photo's resolution on import, save or share; only previews and thumbnails may be reduced.
3. **Pure image engine**: Keep grading math free of UI framework imports so it stays testable. Android’s reference engine is `android/app/src/main/java/com/kapalens/app/engine/`.
4. **Non-destructive editing**: All edits live in the document (`Framing`, `Look`, overlay, texts, masks). Framing, text, and mask coordinates are normalized fractions (`0..1`), never raw pixels.
5. **Undo hygiene**: Checkpoint once before a discrete edit or once at the start of a continuous drag.
6. **Protect secrets**: Never commit `keystore.properties`, keystores, `local.properties`, or `.env`. Never change `applicationId` or publish builds without explicit owner approval.

## Codebase Map

- `android/` — Kotlin / Jetpack Compose app. Sources under `android/app/src/main/java/com/kapalens/app/`.
- `web/` — Browser editor. Engine in `web/src/engine/`, UI in `web/src/`.
- `ios/` — SwiftUI app. Engine in `ios/Kapalens/Engine/`, UI in `ios/Kapalens/`.
- `docs/` — Status, product spec, design notes, privacy policy, Play listing.

## Build & Verification Commands

Android, from `android/`, requires JDK 17 and Android SDK 36 (`sdk.dir` in `android/local.properties`):

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew installDebug
./gradlew lintDebug
```

Web, from `web/`:

```bash
npm install
npm test
npm run build
```

iOS, from `ios/`:

```bash
xcodebuild -scheme Kapalens -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

## Working Guidelines

- Keep the UI uncluttered and responsive — prefer direct manipulation and tactile controls over nested menus.
- Add or update Android unit tests in `android/app/src/test/java/com/kapalens/app/EditorTest.kt` whenever changing the Android `engine/` or `model/`.
- Run the platform’s tests and a build before considering a task complete.
- If a grading change lands on one platform, record any intentional difference in [suggested-improvements.md](suggested-improvements.md) or bring the other engines in line.
