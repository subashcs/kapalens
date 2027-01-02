# Kapalens

Photo Filter, Document Scanner, Superhero Cartoon and more.

A lightweight, offline-first photo editor for intelligent colour grading, built for professional photographers.

Kapalens focuses on fast, non-destructive colour grading, cropping, and essential tonal tools — inspired by the speed of **VSCO**, the tactile precision of **Snapseed**, and the colour controls of **Lightroom**, without accounts, cloud sync, ads, or bloat.

The same product spec is implemented on three platforms:

| Platform | Folder | Status |
|---|---|---|
| Android | [`android/`](android/) | Full editor, Play release prep in progress |
| Web | [`web/`](web/) | Same editor spec in the browser |
| iOS | [`ios/`](ios/) | Same editor spec in SwiftUI |

## Features

- **Home** — One screen with the contact sheet or the draft photos, plus Edit photos, Take a photo, Scan document, Sign PDF, and Superhero cartoon. While a draft is open, Continue editing sits on the photos, and Remove clears them.
- **Sign PDF** — Open a PDF on the device, draw or reuse a signature stamp, place multiple marks with optional name and date, and export a signed PDF locally.
- **Superhero cartoon** — One photo becomes a cinematic comic still. Free public models are tried first, then the look is drawn on the device if those models are busy. The result is a preview with Save or Discard. It does not open the editor.
- **Batch editing** — Choose up to 30 photos, grade the selection together, and move through the batch. Slide the photo to open the next or previous picture.
- **Curated and intelligent filters** — Everyday, film, moody, retro, and monochrome recipes with adjustable strength and hold-to-compare.
- **Core tonal adjustments** — Exposure, Contrast, Highlights, Shadows, Warmth, Tint, Saturation, Fade, Sharpness, Grain, and Vignette.
- **Local adjustments** — Draw a rectangle, oval, or freehand shape and grade only that area.
- **Histogram and clipping** — Optional RGB histogram and clipping marks. Both stay hidden until they are turned on in Settings.
- **Full screen** — Hide the editor chrome and view the picture on the whole screen.
- **Pro colour grading** — 8-band HSL and RGB plus per-channel tone curves.
- **Crop and framing** — Freeform and aspect-locked crops, plus rotate and flip.
- **Creative extras** — Optical/film effects, double-exposure blending, and text overlays.
- **Non-destructive and private** — Undo history and local drafts. Colour grading stays on the device. Superhero cartoon may send that one photo to a free public model, with an on-device fallback.

## Product rules

1. Colour grading stays on the device. Superhero cartoon may use the network, then falls back locally.
2. Preview and export use the same rendering pipeline. Import, save, and share keep the original resolution.
3. Edits are non-destructive. Framing, text, and mask coordinates are normalized fractions (`0..1`).
4. No accounts, ads, analytics, or subscriptions.

## Getting started

### Android

Requires JDK 17 and Android SDK 36.

```bash
cd android
# sdk.dir in local.properties, never committed
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew installDebug
```

Release signing stays local. Copy `android/keystore.properties.example` to `android/keystore.properties`. Never commit keystores, `local.properties`, or `.env`.

### Web

```bash
cd web
npm install
npm run dev
```

The site is hosted on Vercel (project `kapalens`) at `https://kapalens.com`, with `www` redirecting to it. DNS stays at Spaceship. To publish changes, run `vercel deploy --prod` from `web/`.

### iOS

Open `ios/Kapalens.xcodeproj` in Xcode, or:

```bash
cd ios
xcodebuild -scheme Kapalens -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

## Repository layout

```text
android/   # Kotlin / Jetpack Compose app
web/       # Browser editor
ios/       # SwiftUI app
docs/      # Status, specs, Play listing, privacy policy
```

## Notes

- [docs/STATUS.md](docs/STATUS.md) is the backlog and release checklist for all three platforms.
- [docs/PRODUCT.md](docs/PRODUCT.md) is the shared product spec.
- [suggested-improvements.md](suggested-improvements.md) lists audit findings and inconsistencies.
- [AGENTS.md](AGENTS.md) holds engineering conventions.
