# Kapalens

A lightweight, offline-first Android app for intelligent photo filtering, built for professional photographers.

Kapalens focuses on fast, non-destructive colour grading, cropping, and essential tonal tools — inspired by the speed of **VSCO**, the tactile precision of **Snapseed**, and the colour controls of **Lightroom**, without accounts, cloud sync, ads, or bloat.

## Features

- **Home** — One screen with the contact sheet or the draft photos, plus Choose photos, Take a photo, and Superhero cartoon. While a draft is open, Continue editing sits on the photos, and Remove clears them. Nothing on Home needs a scroll.
- **Superhero cartoon** — A Home button that takes one photo and turns it into a cinematic comic still. Kapalens tries free public models first, then draws the look on the phone if those models are busy. The result is a preview with Save or Discard. It does not open the editor.
- **Batch editing** — Choose up to 30 photos, grade the selection together, and move through the batch from the filmstrip. Tap a photo’s check to select or deselect it. Remove takes the selected photos out of the edit. Slide left on the photo to open the next photo, or slide right to open the previous photo. The first and last photos stay put.
- **Curated & Intelligent Filters** — Everyday, film, moody, retro, and monochrome colour recipes with adjustable strength and hold-to-compare original. Includes Vivid, Airy, Golden, Slide, Portrait, Instant, Fog, Storm, Booth, News, and Paper.
- **Core Tonal Adjustments** — Exposure, Contrast, Highlights, Shadows, Warmth, Tint, Saturation, Fade, Sharpness, Grain, and Vignette.
- **Local adjustments** — Draw a rectangle, oval, or freehand shape on the photo and apply a filter or tonal Adjust only inside that shape. Move, resize, feather, invert, or delete the shape. Local edits stay on the open photo.
- **Histogram & Clipping** — Optional RGB histogram and clipping marks over the photo. Both stay hidden until they are turned on in Settings.
- **Full screen** — Tap the control on the photo to hide the editor chrome and view the picture on the whole screen. Hold to compare still works. In a batch, sliding still opens the next or previous photo. Close or Back returns to the editor.
- **Pro Colour Grading** — 8-band HSL (Hue, Saturation, Luminance per colour family) and interactive RGB + per-channel Tone Curves.
- **Crop & Framing** — Freeform and aspect-locked crops (`Original`, `1:1`, `4:5`, `3:4`, `9:16`, `16:9`, `3:2`), plus rotate and flip.
- **Creative Extras** — Subtle optical/film effects (RGB shift, light leaks, VHS, glitch), double-exposure blending (`Screen`, `Lighten`, `Multiply`, `Overlay`), and clean text overlays.
- **Non-Destructive & Private** — Full undo history and auto-saved drafts. Colour grading stays on the phone. Superhero cartoon may send that one photo to a free public model, with an on-device fallback (Android 10+).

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
3. For local Superhero cartoon tries, copy `.env.example` to `.env` and put a Hugging Face token there. `.env` is never committed. Release builds do not ship that token.
   ```properties
   HF_TOKEN=hf_your_token
   ```
4. Build and run:
   ```bash
   ./gradlew testDebugUnitTest   # Run unit tests
   ./gradlew assembleDebug       # Build debug APK
   ./gradlew installDebug        # Install on a connected device or emulator
   ./gradlew assembleRelease     # Build a shrunk release APK
   ./gradlew bundleRelease       # Build the Play upload bundle, after keystore.properties exists
   ```

Release signing stays local. Copy `keystore.properties.example` to `keystore.properties` and point it at the upload keystore. Never commit either file.

## Project Structure

```text
app/src/main/java/com/kapalens/app/
├── engine/   # Pure-Kotlin colour engine, filter recipes, HSL, curves, effects, masks, cartoon fallback
├── model/    # Non-destructive EditDoc, Crop, Framing, TextItem, masks
├── render/   # Unified preview & export renderer
├── data/     # Local draft storage, gallery save, sharing, cartoon model fallbacks
└── ui/       # Compose home, editor, canvas, and tool panels
```

## Notes

- `PLAN.md` and `docs/STATUS.md` contain earlier project notes; see `AGENTS.md` for current engineering conventions and product direction.
