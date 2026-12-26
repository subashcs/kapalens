# Bulk photo editing: design spec

_Status: draft, awaiting owner review. 26 December 2026. Step 1 (full resolution and camera details) is built; the rest is not._

## Goal

A photographer opens a set of photos from one shoot, grades one, applies that grade to the rest, fixes the exceptions, and exports them all in one go.

**Success looks like:** 30 photos can be opened, graded alike, individually corrected and saved without repeating an edit, losing work, losing resolution or running out of memory.

## Scope

**In version 1**

1. Choose up to 30 photos at once.
2. Move between them in a filmstrip, editing each with the existing tools.
3. Apply the open photo's edits to all or selected photos.
4. Run Auto on all or selected photos, calculated separately for each.
5. Save or share all or selected photos, with progress, cancel and retry.
6. Undo any bulk change in one step.
7. Reopen the whole batch after closing the app.
8. Save and share at each photo's full original resolution, for single photos too.
9. Choose whether saved and shared photos keep their camera details.

**Not in version 1:** saved presets, several named projects, ratings and culling, RAW files, copying double exposure between photos, bulk rename, and export that continues reliably in the background.

## How it works for the user

- **Opening:** "Choose photos" replaces "Choose a photo". Picking one photo gives today's editor, with no filmstrip. The camera still opens a single photo.
- **Filmstrip:** with two or more photos, a strip of thumbnails sits between the photo and the tools. Tapping one opens it. An edited photo shows a dot. Long-pressing starts selection.
- **Batch actions:** a "Batch" button offers Apply edits, Auto, Save, Share and Remove. Each acts on the selected photos, or on all of them if none are selected, and its label states the count, such as "Save 12 photos".
- **Apply edits:** the user ticks what to copy. The open photo is the source and is never changed.

| Group | Contains | Ticked at first |
|---|---|---|
| Colour | Filter, strength, sliders, HSL, curves | Yes |
| Effect | Effect and amount | Yes |
| Crop and rotation | Turns, flip, crop | No |
| Text | All text items | No |

Copying a group replaces that group on the target and leaves the other groups alone. Double exposure is never copied or altered.

## Rules

**Resolution.** Saved and shared photos keep every pixel of the original, less anything the user crops away. The app never shrinks a photo to save memory or storage. If a photo is too large for the phone to export, that photo fails with a clear message; it is never saved smaller. Only on-screen previews and thumbnails are reduced.

**Camera details.** The user chooses, in the save and share options, for one photo or a batch. The app remembers the choice.

| Option | Covers | At first |
|---|---|---|
| Keep camera details | Date taken, camera, lens, exposure settings, author and copyright | On |

With the option off, none of these details are written. Location is never included (see Camera details under Architecture). When details are kept, orientation is reset to upright and the recorded dimensions match the exported photo, so other apps don't rotate it twice. The original's embedded thumbnail is never copied, because it would show the unedited photo. If a photo has no details, it saves normally.

**Crop.** Turns and flip are copied first. Then:
- A full-frame source gives a full-frame target.
- If the turned photos have the same shape (within 1%), the crop is copied exactly.
- Otherwise the target gets the largest centred crop with the same final width-to-height ratio.

**Auto.** Each photo gets its own `PhotoAnalyzer` result, replacing its slider values only. This corrects photos individually; it does not match them to each other.

**Undo.** There is one history for the batch. A bulk change is one step. Undoing a change to a photo that isn't open also opens that photo, so nothing changes out of sight. Selecting photos and moving between them are not undo steps.

**Removing photos.** This removes them from the batch, never from the gallery. It can be undone. Removing the last photo returns to Home, keeping no draft.

## Architecture

### Model (`model/`, no Android imports)

```kotlin
data class Batch(val photos: List<EditDoc> = emptyList())

enum class EditGroup { COLOUR, EFFECT, FRAMING, TEXT }

fun EditDoc.withEditsFrom(source: EditDoc, groups: Set<EditGroup>): EditDoc
```

`EditDoc.photo` is already a unique file name, so it identifies each photo. A single photo is a batch of one, which avoids a second editing path.

### Editor state (`EditorViewModel.kt`)

- Holds the `Batch` and the open photo's name. `doc` becomes the open photo's `EditDoc`, so existing tools keep working.
- `past` and `future` store `Batch` instead of `EditDoc`. Unchanged photos are shared between steps, so this stays small.
- Only the open photo has preview bitmaps in memory. Filmstrip thumbnails are small and rendered one at a time through `PhotoEngine`.

### Export (`BatchExporter.kt`, new)

The existing single-photo export code moves here, so one photo and thirty use the same path.

- Photos are processed **one at a time**, releasing each before loading the next.
- Each photo is exported at full resolution, in strips (next section).
- Progress reads "Saving 4 of 12". Cancel stops the current photo and keeps those already saved.
- A failed photo is skipped, not fatal. The summary reads "11 saved, 1 failed" and offers Retry for the failed ones only.
- File names include the position in the batch, so photos saved together can't clash.
- Sharing several photos uses `ACTION_SEND_MULTIPLE`. Previous shared files are cleared before each new share.

**The app must stay open while exporting.** The screen is kept on. Android may stop the export if the user leaves the app, because running it reliably in the background needs a foreground-service permission, which breaks the no-permissions rule.

### Full-resolution processing

The app used to shrink photos to 4096 px on the long edge, both when opening and exporting them. Both limits are gone.

Removing the limits alone would crash on large photos. A 50 MP photo takes about 200 MB per copy, and the engine used to hold several whole copies. Instead:

- `PhotoEngine` gains a way to process a strip of rows, given the strip's position and the full image size. Vignette, grain, light leaks and other effects then land exactly where they would in a whole-image render.
- Sharpening and RGB shift read rows above and below, so each strip includes enough extra rows for both. All other steps need only their own row.
- The preview uses the same code with one strip covering the whole image, so there is still a single grading path.
- The full photo is held as a bitmap, outside the app's limited Java memory. Only the current strip is unpacked into arrays. Rotating, cropping and double exposure must avoid keeping needless full-size copies.

### Camera details

`PhotoStore` copies the chosen fields from the stored original to the finished JPEG using `androidx.exifinterface`, which is already a dependency.

**Location can't be offered.** Tested on Android 17 (API 37): the system photo picker blanks GPS data before the app receives the photo, and copying it would write a false position of 0, 0. Offering it would need a media-location permission, which breaks the no-permissions rule.

### Storage (`PhotoStore.kt`)

- Opening a photo copies the **original file** as Android provides it (with GPS blanked), with no resizing or recompression. `aspect` is taken from its upright size.
- Drafts made before this change hold copies already reduced to 4096 px. They still open, but the user must choose the photo again to get full resolution.
- The draft becomes `{"version": 2, "open": "<file>", "photos": [...]}`. Each entry uses today's `EditDoc` format.
- A draft without `version` loads as a batch of one, so existing work survives the update.
- If one photo's file is missing or its entry is damaged, only that photo is dropped.
- `prune` keeps files used by any photo in the batch.
- Photos are imported one at a time with progress. Unreadable ones are skipped and counted. If none can be read, the previous draft is untouched.

## Fix first: Auto and recommendations disagree

This exists today, and bulk Auto would repeat it across a whole shoot:

- For a warm photo such as a sunset, Auto cools it while the recommended filters include Honey, which warms it.
- For a dark photo, Auto brightens it while the first recommendation is Midnight, which darkens it.

Auto also pulls every photo towards mid-brightness, so deliberately dark or bright shots lose their mood. Its tests use only flat, single-colour images. Before bulk Auto ships, tune it on varied real photos (V2 in `docs/STATUS.md`) and add tests for balanced, warm and low-key images.

## Testing

**Unit tests**
- Strip processing gives exactly the same pixels as whole-image processing, for every effect, with sharpening, grain, vignette and double exposure, and at strip edges.
- Each edit group copies its own fields and leaves the rest alone, including double exposure.
- Crop copying: same shape, portrait to landscape, rotated source, full frame.
- Undo and redo of a bulk change restores every photo.
- A failed export is skipped and reported; cancel keeps finished photos. The exporter takes its load and write steps as parameters so this runs without a device.

**On a device or emulator**
- Draft: version 1 migration, one missing file, reopening after a forced stop.
- Camera details with the option on and off, for JPEG and HEIC originals, including a rotated photo and one with no details. Location is never present.
- Uncropped exports match the original's pixel dimensions, tested with 12, 50 and 108 MP photos, including rotated ones. Any that can't be exported fail clearly and are never reduced.
- Open, grade, apply, correct and save 30 large photos on a low-memory device without a crash.
- Filmstrip and batch actions with TalkBack and 200% text.

## Build order

Each step leaves a working app.

1. Full-resolution import and export for single photos, then the camera details option. **Built.**
2. `Batch`, edit groups and crop rules, with unit tests.
3. Batch history and draft version 2, still opening one photo.
4. Multi-photo import and filmstrip.
5. Apply edits.
6. `BatchExporter`, with bulk save and share.
7. Auto tuning, then bulk Auto.

## Decisions for the owner

**Decided 26 December 2026:** never lower the resolution, and let the user choose whether exports keep camera details.

**Still open:**

| Question | Proposed | Why |
|---|---|---|
| Photo limit | 30 | Every original is copied into the app, so the limit bounds storage. Raise it after measuring |
| Export only while the app is open | Yes | Keeps the no-permissions promise |
