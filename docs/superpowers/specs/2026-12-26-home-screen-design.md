# Home screen: design spec

_Status: implemented. 26 December 2026. Follow-up 27 December 2026: Continue editing sits on the draft photos._

## Goal

A photographer opening Kapalens sees the whole home page at once: the name, the prints, and the actions. Nothing on Home needs a scroll.

**Success looks like:** on a phone held upright or sideways, Home shows the icon, the wordmark, the contact sheet or the draft photos, and every action without scrolling. The page stays in the darkroom palette already used by the editor.

## Scope

**In this version**

1. Home fits in the visible window. The page does not scroll.
2. With no draft, Home shows a 12-print contact sheet of the sample scene.
3. With a draft, Home shows the photos being edited in place of the contact sheet.
4. Choose photos or Choose other photos, Take a photo, and Superhero cartoon stay on screen. While a draft is open, Continue editing sits on the draft photos.
5. On a wide window, the prints sit beside the title and the actions.

**Not in this version:** a scrolling gallery, a settings entry on Home, or a change to the editor.

## How it works for the user

- Home opens on a dark bench. The Kapalens icon sits before **Kapalens** at the top, with a short safelight rule under the name and one line of copy: filters, colour and effects for your photos, and that Superhero cartoon may use a free online model.
- With no draft, a contact sheet fills the middle. Twelve prints of the same lake scene show Original, Golden, News, Cassette, Slide, Portrait, Instant, Harbor, Fog, Midnight, Ember, and Paper. The prints share the leftover height, so the sheet shrinks to fit.
- With a draft of one photo, that photo sits in the middle as a framed print, kept to its own proportions.
- With a draft of two to four photos, Home shows a two-column sheet. Five or more photos use three columns. The cells share the leftover height.
- Tap the draft photos, or **Continue editing** on those photos, to return to the editor.
- **Remove** on the draft photos asks first, then clears the draft. Photos saved to the gallery are kept. The button sits on the gallery so Home does not spend a separate action row on it.
- **Choose photos** opens the picker. If a draft is already open, the button reads **Choose other photos**, and Home asks before replacing the draft.
- **Take a photo** opens the camera. If a draft is open, Home asks first.
- **Superhero cartoon** asks for one photo only. Home explains that a free cartoon model may be tried, then opens a single-photo picker. The finished cartoon is a preview with Save or Discard. It does not open the editor, and it leaves any draft already on Home as it is.
- On a window wider than it is tall, the prints stay on the left. The name and the actions sit on the right.

## Rules

**No scroll.** Home uses the full window inside the system bars. The contact sheet and the draft sheet take the height left after the title and the actions. They do not grow past that space.

**Draft replaces the sample sheet.** While a draft is open, Home shows the graded draft photos. The sample contact sheet returns only when there is no draft.

**Actions stay put.** Choose photos, Choose other photos, Take a photo, and Superhero cartoon remain visible. While a draft is open, Continue editing sits on the draft photos. That keeps the named action on screen and gives the button-row height back to the gallery. A draft does not push the actions below the fold.

**Wide layout.** When the window is wider than it is tall, Home uses a row: prints on the left, title and actions on the right.

## Architecture

Home lives in `ui/AppRoot.kt`. It does not grade photos for export, and it does not change `EditDoc`.

- `HomeScreen` chooses the upright column or the wide row.
- `ContactSheet` renders the twelve sample prints through `PhotoEngine`.
- `DraftSheet` renders the current draft through `EditorViewModel.renderThumb`, and overlays **Continue editing** on those photos.
- `HomeHeader` holds the icon, the name, and the copy.
- `HomeActions` holds Choose photos or Choose other photos, Take a photo, and Superhero cartoon.

## Testing

**On a device or emulator**

- Open Home with no draft. Confirm the contact sheet, Choose photos, Take a photo, and Superhero cartoon are all on screen, and that the page does not scroll.
- Tap Superhero cartoon, confirm the one-photo explanation, and confirm the picker allows only one photo. After the cartoon finishes, confirm the preview shows Save and Discard, and that Discard returns Home without opening the editor.
- Open a one-photo draft, leave the editor, and confirm the framed print, Continue editing on the print, Choose other photos, Take a photo, and Superhero cartoon are all on screen.
- Open a draft of three photos and confirm the sheet, Continue editing on the photos, and the actions still fit without scrolling.
- Turn the phone sideways and confirm the prints stay visible beside the actions.
- Tap Continue editing and confirm the editor opens on the draft.

## Decisions

**Decided 26 December 2026**

- Keep Home to one screen.
- Keep the contact sheet as the empty state, and the draft photos as the in-progress state.
- Keep Continue, Choose photos, and Take a photo.
- Fit the prints into the leftover height, including a batch of many photos.

**Follow-up, 27 December 2026**

- Move **Continue editing** onto the draft gallery while a draft is open. The button used to sit in the action stack under the photos. That extra row took height from the gallery, and Home has to keep every action on one screen. Overlaying the button on the photos saves that space, leaves the action visible, and gives the leftover height back to the draft sheet.
- Keep tapping the photos as a second way back to the editor.
