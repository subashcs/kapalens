# Local adjustments: design spec

_Status: implemented. 27 December 2026. Rectangle, oval, and freehand masks, with filter and tonal Adjust only inside the shape._

## Goal

A photographer draws a shape on the photo and grades only that area. The rest of the picture keeps the global look.

**Success looks like:** a rectangle, oval, or freehand shape can be drawn, moved, resized, feathered, inverted, and deleted; a filter or tonal Adjust inside it changes only that area in preview and in the saved file; drafts reopen with the masks; photos without masks look the same as today.

## Scope

**In this version**

1. Rectangle, oval, and freehand masks. Oval is the starting shape. A freehand drag closes into a shape when the finger lifts.
2. Move, resize, feather, invert, and delete. Up to 8 masks on one photo.
3. Local filter, filter strength, and tonal Adjust: Exposure, Contrast, Highlights, Shadows, Warmth, Tint, Saturation, Fade.
4. Masks stay on the subject through crop, rotate, and flip.
5. Local edits stay on the open photo. They are not copied across a batch.
6. Preview, filmstrip thumbnails, save, and share all use the same pipeline.

**Not in this version:** brush painting, polygon tap-to-place, local Sharpness, Grain, Vignette, HSL, Curves, Effects, double exposure, saved mask presets, and copying masks between photos.

Stay global: Sharpness, Grain, Vignette, HSL, Curves, Effects, and double exposure.

## How it works for the user

- A **Local** tool sits with the other editor tools.
- Opening Local with no masks shows **Drag on the photo to draw a shape.**
- Choose Oval, Rectangle, or Freehand, then drag on the photo. The shape draws live. A freehand drag closes when the finger lifts. A drag smaller than the minimum size is ignored.
- The new mask is selected. Safelight handles match Crop. Drag the middle to move. Drag a corner to resize. Other masks stay as thin chalk outlines.
- While Local is open, a faint safelight wash marks the selected mask. The wash hides during hold-to-compare.
- With a mask selected, the panel stays the same height as the other tools. Filter looks use the same picture thumbs as Filters. The selected row is Filter, Adjust, Feather, Invert, and Delete. Extra shapes appear as numbered chips. Tap outside the shape to draw another.
- Invert grades everything outside the shape. The outline stays on the drawn shape.
- Hold the photo to see the original. A hold with no drag compares. A drag edits the mask.
- Leaving Local hides outlines and the wash. The graded result stays. Save and share write the graded photo only.
- Undo covers draw, move, resize, feather, invert, delete, and local slider drags.

## Rules

**Coordinates.** Mask boxes are fractions of the turned and flipped photo, the same space as Crop. Cropping does not rewrite the stored box. The renderer maps the box into the current picture.

**Local look.** A mask stores a `Look`. Only filter, strength, and the tonal Adjust sliders are applied. Other Look fields are ignored.

**Order.** Global grade, then each mask in list order, then global sharpen, effect, vignette, and grain. Text is drawn after that, as today.

**Coverage.** Each pixel gets `0f..1f`. Feather is a fraction of the shape’s smaller side. Invert returns `1 - coverage`.

**Batch.** Global Filter and Adjust still write every selected photo. Local masks and local looks stay on the open photo.

**View only.** Outlines and the wash are editor overlays. They are not stored in the draft and never enter a saved or shared file.

## Architecture

Masks live on `EditDoc`. Coverage math lives in `engine/Mask.kt`, with no Android imports.

```kotlin
enum class MaskKind { RECT, OVAL, FREE }

data class Mask(
    val id: Long,
    val kind: MaskKind,
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val feather: Float = .2f,
    val invert: Boolean = false,
    val look: Look = Look(),
    val points: List<Pt> = emptyList(),
)
```

`PhotoEngine` keeps one pipeline. Local colour is per-pixel, so export strip `reach` stays the same. Drafts move to version 3. Version 2 drafts load with an empty mask list.

## Testing

Unit tests cover hard-edge rectangle, oval, and freehand, feather, invert, local exposure leaving the outside unchanged, two masks stacking, strip export matching the whole image, draft round-trip, and rotate keeping the mask on the same subject.

On a device or emulator: draw, grade, crop, undo, draft reopen, hold-to-compare, and export with no outlines.
