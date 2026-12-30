# Kapalens Play Store listing draft

Owner approval is required before any of this copy or these assets are uploaded. Do not publish from this draft alone.

## Store listing

| Field | Draft |
|---|---|
| Title | Kapalens |
| Short description | Filters, colour and AI effects for professional photographers and passerby. |
| Category | Photography |
| Tags | photo editor, colour grading, filters |
| Contact | Owner fills the Play Console email and website |
| Privacy policy URL | Host `docs/privacy-policy.html` at a public HTTPS page, for example `https://kapalens.com/privacy` |

### Full description

Filters, colour and AI effects for professional photographers and passerby.

Kapalens is a photo editor for colour grading, film-inspired filters, crop, and tonal control.

Choose up to 30 photos, grade them together, and move through the batch from the filmstrip. Hold the photo to compare with the original. Optional histogram and clipping marks stay hidden until you turn them on in Settings.

Filters include everyday, film, moody, retro, and monochrome looks, with adjustable strength. Auto grading and recommendations run on the phone.

Adjust exposure, contrast, highlights, shadows, warmth, tint, saturation, fade, sharpness, grain, and vignette. Use 8-band HSL and RGB or per-channel tone curves. Draw a rectangle or oval to grade only that area.

Crop with freeform or locked ratios, then rotate or flip. Add text, double exposure, and subtle optical effects.

Edits stay non-destructive. Drafts save on the phone. Save writes the full-resolution picture to your gallery.

Colour grading stays on the phone. There is no account, ad, or subscription. Superhero cartoon can send one chosen photo to a free public model, then draws the look on the phone if that model is busy.

## Data safety draft

These answers match the current app. Owner must confirm them in Play Console.

| Question | Answer |
|---|---|
| Collects or shares user data | Yes, only if the user starts Superhero cartoon |
| Photos | Collected and shared with Hugging Face Spaces / the public model hosts, optional, for app functionality |
| Other editing photos | Processed on the phone only |
| Location | Not collected |
| Personal info, contacts, financial, health, messages, audio, files, calendar, contacts | Not collected |
| Device or other IDs | Not collected |
| Ads | No |
| Encrypted in transit | Yes, HTTPS |
| Users can request deletion | Drafts and private copies can be removed in the app or by uninstalling. Kapalens has no account and no Kapalens server copy |
| Account creation | No |

On-device photo access through the Android photo picker is not declared as collection.

## App content drafts

| Declaration | Draft answer |
|---|---|
| Ads | No, the app does not contain ads |
| Sign-in | All functionality is available without an account |
| Target audience | 18 and over, unless the owner chooses otherwise |
| News app | No |
| COVID-19 contact tracing | No |
| Data safety | Complete from the table above |
| Government app | No |
| Financial features | No |
| Health | No |
| Content rating | Complete the IARC questionnaire. User photos stay in the editor. Superhero cartoon sends one photo to a public model |

## Graphics

Draft files live in `docs/store/`:

- `icon-512.png` — 512×512 Play icon
- `feature-1024x500.png` — feature graphic
- Phone screenshots, once captured from a device or emulator

Play needs at least two phone screenshots. Use owned photography. Owner approves every asset before upload. Draft screenshots were not taken from the current emulator draft, because that photo is already on the device.

## Release build

1. Owner creates the upload keystore and local `android/keystore.properties` from `android/keystore.properties.example`.
2. From `android/`, run `./gradlew bundleRelease`
3. Upload the signed bundle to a closed testing track first.

`applicationId` stays `com.kapalens.app`.
