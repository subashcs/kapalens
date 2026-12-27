# Bulk photo editing: design spec

_Status: implemented. 26 December 2026. Workflow follows VSCO Studio Pro’s batch edit. Choosing photos opens the editor directly; the filmstrip is the batch selection._

## Goal

A photographer opens a set of photos from one shoot, selects them, grades them together, isolates any photo that needs a fix, and exports the set.

**Success looks like:** 30 photos can be opened, graded alike, individually corrected and saved without repeating an edit, losing work, losing resolution or running out of memory.

## Scope

**In version 1**

1. Choose up to 30 photos at once.
2. Open them in the editor, select any subset on the filmstrip, and edit the selection together.
3. Apply filters, Adjust, HSL, Curves and Effects live to every selected photo. Only the control that moved is replaced.
4. Isolate one photo, correct it, then keep that change on the photo or apply colour and effect back to the batch.
5. Copy edits from one photo and paste them onto a selection.
6. Run Auto on the selection, calculated separately for each photo.
7. Save or share the selection, with progress, cancel and retry.
8. Undo any bulk change in one step.
9. Reopen the whole batch after closing the app.
10. Save and share at each photo’s full original resolution, for single photos too.
11. Choose whether saved and shared photos keep their camera details.

**Not in version 1:** VSCO membership, cloud, Style Match, VSCO presets, saved Kapalens presets, several named projects, ratings and culling, RAW files, copying crop, text or double exposure between photos, bulk rename, export size choices that shrink a photo, and export that continues reliably in the background.

## How it works for the user

This is the Studio Pro loop, kept inside Kapalens.

- **Opening:** **Choose photos** replaces **Choose a photo**. The picker allows up to 30 images. If more are chosen, the first 30 are kept and the app says so. The camera still opens a single photo.
- **One photo:** picking one photo opens today’s editor. The filmstrip still shows **Add photos** and the open photo. **Remove** takes that photo out and returns to Home.
- **Several photos:** picking two or more photos opens the editor on the first photo, with every imported photo selected. A filmstrip of the batch sits between the photo and the tools. The first tile is **Add photos**. Tap a thumbnail to open that photo. Tap its check, or long-press the thumbnail, to add or remove it from the selection. **Select all** selects the set. **Deselect** clears the selection. **Remove** takes the selected photos out of the batch. Slide left on the photo to open the next photo, or slide right to open the previous photo. **Continue editing** from Home opens the editor on the draft.
- **Add photos:** the editor filmstrip starts with **Add photos**, including when only one photo is open. New photos join the current batch, keep existing edits, and join the selection. The batch still holds at most 30 photos.
- **Back:** leaving the editor returns to Home. The draft keeps the batch.
- **Live batch edit:** while two or more photos are selected, the bar reads **Editing 12 photos**. Filters, Adjust, HSL, Curves and Effects update every selected photo. Only the control that moved is written; other existing edits stay. The open photo’s preview updates first. Other selected photos refresh as small thumbnails, one at a time.
- **Isolated editing:** from the batch editor, open one photo and turn isolation on. Further colour changes stay on that photo. **Keep on this photo** leaves the others as they were. **Apply to batch** copies that photo’s colour and effect onto the current selection.
- **Copy and paste:** **Copy edits** stores the open photo’s colour and effect. **Paste edits** writes that look onto the current selection.
- **Crop, text and double exposure** always write to the open photo only.
- **Auto** runs on each selected photo separately. It replaces that photo’s slider values only.
- **Save and Share** act on the selection. Labels state the count, such as **Save 12 photos**.
- **Remove** takes photos out of the batch, never out of the gallery. Home also has **Remove** on the draft photos.

## Rules

**Resolution.** Saved and shared photos keep every pixel of the original, less anything the user crops away. The app never shrinks a photo to save memory or storage. If a photo is too large for the phone to export, that photo fails with a clear message; it is never saved smaller. Only on-screen previews and thumbnails are reduced.

**Camera details.** The user chooses, in the save and share options, for one photo or a batch. The app remembers the choice.

| Option | Covers | At first |
|---|---|---|
| Keep camera details | Date taken, camera, lens, exposure settings, author and copyright | On |

With the option off, none of these details are written. Location is never included. When details are kept, orientation is reset to upright and the recorded dimensions match the exported photo, so other apps don’t rotate it twice. The original’s embedded thumbnail is never copied, because it would show the unedited photo. If a photo has no details, it saves normally.

**Live batch writes.** A batch change replaces only the field that changed:

| Control | Written to each selected photo |
|---|---|
| Filter or strength | `look.filter`, `look.strength` |
| One Adjust slider | that slider only |
| One HSL band | that band only |
| One curve channel | that channel only |
| Effect or amount | `look.effect`, `look.effectAmount` |

Crop, framing, text, overlay and blend stay on each photo as they were.

**Copy, paste and Apply to batch.** These copy colour and effect only: filter, strength, all Adjust sliders, HSL, curves, effect and effect amount. They do not copy crop, text, overlay or blend.

**Auto.** Each photo gets its own `PhotoAnalyzer` result, replacing its slider values only. This corrects photos individually; it does not match them to each other.

**Moving between photos.** Tap a filmstrip thumbnail, or slide the open photo. Slide left opens the next photo in batch order. Slide right opens the previous photo. The first and last photos stay put. Sliding opens a photo and leaves the selection as it was. Hold still shows the original. While Crop or Text is open, those tools keep their own drags. Full screen uses the same slide.

**Undo.** There is one history for the batch. A live slider drag across the selection is one step. Undoing a change to a photo that isn’t open also opens that photo, so nothing changes out of sight. Selecting photos and moving between them are not undo steps.

**Removing photos.** This can be undone. Removing the last photo returns to Home, keeping no draft.

## Architecture

### Model (`model/`, no Android imports)

```kotlin
data class Batch(val photos: List<EditDoc> = emptyList())

enum class LookField { FILTER, STRENGTH, ADJUST, HSL, CURVE, EFFECT, EFFECT_AMOUNT }

fun EditDoc.withLookField(from: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null): EditDoc

fun EditDoc.withColourAndEffectFrom(source: EditDoc): EditDoc

fun Batch.photoAfter(open: String?, step: Int): String?
```

`EditDoc.photo` is already a unique file name, so it identifies each photo. A single photo is a batch of one, which avoids a second editing path.

### Screens

- **Home** keeps Choose photos and Take a photo. While a draft is open, Home shows the photos being edited in place of the sample contact sheet, with Continue editing on those photos so the gallery keeps the height of that button row. Home fits on one screen, with no scroll. Layout details are in the [home screen spec](2026-12-26-home-screen-design.md).
- **Editor** keeps today’s tools. With two or more photos it adds the filmstrip, the **Editing N photos** bar, isolation, Copy edits, Paste edits, Select all and Remove. Sliding left or right on the photo opens the next or previous photo.

### Editor state (`EditorViewModel.kt`)

- Holds the `Batch`, the open photo’s name, the selected photo names, the copied look, and whether isolation is on.
- `doc` is the open photo’s `EditDoc`, so existing tools keep working.
- `openNeighbour` opens the photo `photoAfter` the current one. Moving between photos is not an undo step.
- A look change writes `withLookField` to every selected photo, unless isolation is on.
- `past` and `future` store `Batch` instead of `EditDoc`. Unchanged photos are shared between steps, so this stays small.
- Only the open photo has preview bitmaps in memory. Filmstrip thumbnails are small and rendered one at a time through `PhotoEngine`.

### Export (`BatchExporter.kt`, new)

The existing single-photo export code moves here, so one photo and thirty use the same path.

- Photos are processed **one at a time**, releasing each before loading the next.
- Each photo is exported at full resolution, in strips.
- Progress reads **Saving 4 of 12**. Cancel stops the current photo and keeps those already saved.
- A failed photo is skipped, not fatal. The summary reads **11 saved, 1 failed** and offers Retry for the failed ones only.
- File names include the position in the batch, so photos saved together can’t clash.
- Sharing several photos uses `ACTION_SEND_MULTIPLE`. Previous shared files are cleared before each new share.

**The app must stay open while exporting.** The screen is kept on. Android may stop the export if the user leaves the app, because running it reliably in the background needs a foreground-service permission, which breaks the no-permissions rule.

### Full-resolution processing

Already built. Import keeps the original file. Export runs `PhotoEngine` in strips through `PhotoRenderer`. Preview uses the same path. A photo that does not fit in memory fails with: “This photo is too large for the free memory at full size. Close other apps and try again.”

### Camera details

Already built. `PhotoStore` copies the chosen fields from the stored original to the finished JPEG. Location is never written: the system photo picker blanks GPS, and copying it would store 0, 0.

### Storage (`PhotoStore.kt`)

- Opening a photo copies the **original file** as Android provides it (with GPS blanked), with no resizing or recompression. `aspect` is taken from its upright size.
- Drafts made before full-resolution import hold copies already reduced to 4096 px. They still open, but the user must choose the photo again to get full resolution.
- The draft becomes `{"version": 2, "open": "<file>", "selected": ["<file>", ...], "photos": [...]}`. Each entry uses today’s `EditDoc` format.
- A draft without `version` loads as a batch of one, so existing work survives the update.
- If one photo’s file is missing or its entry is damaged, only that photo is dropped.
- `prune` keeps files used by any photo in the batch.
- Photos are imported one at a time with progress such as **Opening 3 of 12**. Unreadable ones are skipped and counted. If none can be read, the previous draft is untouched.

## Errors

- Import failure of some photos: skip them, keep the rest, and say how many could not be opened.
- Import failure of every photo: leave the previous draft as it was.
- More than 30 photos: keep the first 30 and say so.
- Batch preview: if a thumbnail fails, that cell stays empty; the open photo still edits.
- Export: a too-large photo uses the existing full-size message. Other failures use “That didn’t work. Check your free storage and try again.” Finished files stay in the gallery.
- Leaving the app during export: remaining photos stop. Finished files stay.

## Fix first: Auto and recommendations disagree

This exists today, and bulk Auto would repeat it across a whole shoot:

- For a warm photo such as a sunset, Auto cools it while the recommended filters include Honey, which warms it.
- For a dark photo, Auto brightens it while the first recommendation is Midnight, which darkens it.

Auto also pulls every photo towards mid-brightness, so deliberately dark or bright shots lose their mood. Its tests use only flat, single-colour images. Before bulk Auto ships, tune it on varied real photos (V2 in `docs/STATUS.md`) and add tests for balanced, warm and low-key images.

## Testing

**Unit tests**

- `withLookField` replaces only the named field on the target look.
- `photoAfter` returns the photo one step away in batch order, and returns nothing at either end.
- A batch look change updates every selected photo and leaves unselected photos alone.
- Isolation keeps a later look change on the open photo only.
- Copy, paste and Apply to batch copy colour and effect, and leave crop, text, overlay and blend alone.
- Undo and redo of a bulk change restores every photo.
- Draft version 2 round-trips; a draft without `version` loads as a batch of one.
- A failed export is skipped and reported; cancel keeps finished photos. The exporter takes its load and write steps as parameters so this runs without a device.
- Strip processing still matches whole-image processing.

**On a device or emulator**

- Pick 2 photos and 30 photos. Confirm the editor opens immediately, the filmstrip selection, live sliders and isolated correction.
- Slide left and right on the photo. Confirm the next or previous photo opens, the ends stay put, hold-to-compare still works, and Crop still uses its own drags.
- Copy edits from one photo and paste onto others.
- Save the selection and confirm each file matches that photo’s full pixel size, less any crop.
- Close the app and reopen the batch.
- Draft: version 1 migration, one missing file, reopening after a forced stop.
- Camera details with the option on and off. Location is never present.
- Filmstrip and batch actions with TalkBack and 200% text.

## Build order

Each step leaves a working app.

1. Full-resolution import and export for single photos, then the camera details option. **Built.**
2. `Batch`, look-field writes and colour/effect copy, with unit tests.
3. Batch history and draft version 2, still opening one photo.
4. Multi-photo import, editor filmstrip and selection.
5. Live batch editing, filmstrip, isolation, copy and paste.
6. `BatchExporter`, with bulk save and share.
7. Auto tuning, then bulk Auto.

## Decisions for the owner

**Decided 26 December 2026**

- Never lower the resolution.
- The user chooses whether exports keep camera details.
- A batch holds at most 30 photos.
- Export runs only while the app is open.
- Bulk editing follows VSCO Studio Pro: select, edit the selection live, isolate exceptions, copy and paste, then export.
