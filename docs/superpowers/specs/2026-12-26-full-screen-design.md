# Full screen: design spec

_Status: implemented. 26 December 2026._

## Goal

A photographer checking a grade can put the photo on the whole screen, with the tools out of the way.

**Success looks like:** a control on the photo opens full screen; the picture fills the window; hold-to-compare, swipe between photos, crop handles, and any histogram or clipping overlays still work; Close or Back returns to the editor; saved and shared files are unchanged.

## Scope

**In this version**

1. A Full screen control on the editor canvas.
2. Full screen hides the top bar, tool panels, filmstrip, and system bars.
3. The same `PhotoCanvas` preview stays on screen, with no extra padding.
4. Hold-to-compare, swipe to the next or previous photo, crop handles, and text gestures keep working.
5. Histogram and clipping overlays still follow Settings.
6. Close, or Back, leaves full screen and restores the editor and the system bars.

**Not in this version:** pinch-to-zoom, a Settings switch, a change to export, or storing full screen in the draft.

## How it works for the user

- In the editor, a dark control sits at the bottom centre of the photo. TalkBack reads it as **Full screen**.
- Tap it. The editor chrome leaves. The photo uses the whole window, including the space the tools used.
- System bars hide. A swipe from the edge can show them for a moment.
- A close control sits at the top left. TalkBack reads it as **Exit full screen**.
- Hold the photo to see the original. Release, and the edit returns. If Histogram or Clipping is on, those overlays follow the compare, as they do in the editor.
- In a batch, a sideways swipe still opens the photo to the left or right.
- While Crop is open, the crop frame stays on the photo, and the handles still move.
- While Text is open, words on the photo can still be selected and moved.
- Close, or Back, returns to the editor with the same tool, photo, and edits.
- If a text item is selected, Back first clears that selection. A second Back then leaves full screen.
- Save and share stay in the editor. Full screen does not write a file.

## Rules

**View only.** Full screen is editor view state. It is not stored in `EditDoc`, the draft, or Settings. Leaving the editor ends it.

**Same preview.** Full screen draws the current `PhotoCanvas` preview. It does not add a second grading path. Preview size stays at most 1200 px on the long edge. Export stays full resolution.

**Overlays stay optional.** Histogram and Clipping still start from Settings. Full screen does not turn them on.

**Back order.** Back clears a selected text item first, then leaves full screen, then leaves the editor.

**System bars.** Entering full screen hides the status and navigation bars. Leaving full screen, or leaving the editor, shows them again.

## Architecture

Full screen lives in `ui/EditorScreen.kt`. It does not grade pixels, and it does not change `EditDoc`.

- `fullscreen` is remembered editor state.
- The Full screen control sits on the photo stage, in both the upright and the wide editor layouts.
- While full screen is on, `EditorScreen` draws only the photo and the close control.
- `PhotoCanvas` is the same canvas used by the editor. Full screen only removes the canvas padding.
- `HideSystemBars` hides or shows the system bars with the window insets controller.
- `PhotoRenderer` and export are unchanged.

## Testing

**On a device or emulator**

- Open a photo and confirm the Full screen control sits on the photo.
- Tap Full screen. Confirm the top bar, tools, and filmstrip hide, the photo grows, and the system bars hide.
- Hold the photo and confirm the original appears, then returns on release.
- In a batch, swipe and confirm the next photo opens, still in full screen.
- Open Crop, enter full screen, and confirm the crop frame and handles stay usable.
- If Histogram or Clipping is on, confirm those overlays still appear in full screen.
- Tap Close and confirm the editor and system bars return.
- Enter full screen again, press Back, and confirm the editor returns without leaving the photo.
- Save the photo and confirm the file matches the editor preview, with no full-screen chrome in the picture.
- Check TalkBack: the control reads “Full screen”, and the close control reads “Exit full screen”.

## Decisions

**Decided 26 December 2026**

- Put a Full screen control on the photo, so the top bar stays free for Undo, Redo, Settings, Share, and Save.
- Hide the editor chrome and the system bars.
- Keep the same canvas, compare, swipe, crop, and overlays.
- Leave full screen with Close or Back.
- Keep full screen out of `EditDoc` and the draft.
