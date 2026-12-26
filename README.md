# Kapalens

A lightweight, offline-first Android app for intelligent photo filtering, built for professional photographers.

Kapalens focuses on fast, non-destructive colour grading, cropping, and essential tonal tools — inspired by the speed of **VSCO**, the tactile precision of **Snapseed**, and the colour controls of **Lightroom**, without accounts, cloud sync, ads, or bloat.

## Features

- **Curated & Intelligent Filters** — Film, everyday, moody, and monochrome colour recipes with adjustable strength and hold-to-compare original.
- **Core Tonal Adjustments** — Exposure, Contrast, Highlights, Shadows, Warmth, Tint, Saturation, Fade, Sharpness, Grain, and Vignette.
- **Histogram & Clipping** — Optional RGB histogram and clipping marks over the photo. Both stay hidden until they are turned on in Settings.
- **Pro Colour Grading** — 8-band HSL (Hue, Saturation, Luminance per colour family) and interactive RGB + per-channel Tone Curves.
- **Crop & Framing** — Freeform and aspect-locked crops (`Original`, `1:1`, `4:5`, `3:4`, `9:16`, `16:9`, `3:2`), plus rotate and flip.
- **Creative Extras** — Subtle optical/film effects (RGB shift, light leaks, VHS, glitch), double-exposure blending (`Screen`, `Lighten`, `Multiply`, `Overlay`), and clean text overlays.
- **Non-Destructive & Private** — Full undo history, auto-saved drafts, and 100% on-device processing with zero network access or permissions required (Android 10+).

## Tech Stack

- **Language & UI**: Kotlin, Jetpack Compose (Material 3)
- **Image Pipeline**: Pure-Kotlin CPU grading engine (`PhotoEngine`) shared identically between live preview and high-resolution export (`PhotoRenderer`)
- **Platform**: Android 10+ (`minSdk 29`, `targetSdk 36`, JDK 17)

## Getting Started

1. Ensure **JDK 17** and **Android SDK 36** are installed.
2. Create `local.properties` in the project root with your SDK path:
   ```properties
   sdk.dir=/path/to/Android/sdk
   ```
3. Build and run:
   ```bash
   ./gradlew testDebugUnitTest   # Run unit tests
   ./gradlew assembleDebug       # Build debug APK
   ./gradlew installDebug        # Install on a connected device or emulator
   ```

## Project Structure

```text
app/src/main/java/com/kapalens/app/
├── engine/   # Pure-Kotlin colour engine, filter recipes, HSL, curves, effects
├── model/    # Non-destructive EditDoc, Crop, Framing, TextItem
├── render/   # Unified preview & export renderer
├── data/     # Local draft storage, gallery save, sharing
└── ui/       # Compose editor, canvas, and tool panels
```

## Notes

- `PLAN.md` and `docs/STATUS.md` contain earlier project notes; see `AGENTS.md` for current engineering conventions and product direction.
