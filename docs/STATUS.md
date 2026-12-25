# Pagetoon: status and backlog

_Last checked: 25 December 2026. Product scope is in [PLAN.md](../PLAN.md)._

Pagetoon is an Android app that turns 1-4 photos into a finished comic page, entirely on the phone.

**Where it stands:** all version 1 features are coded and the debug app builds. It has never been run on a phone or emulator, 1 of 7 unit tests fails, and nothing has been prepared for the Play Store. Treat every feature as unverified until task T3 is done.

## Working on this project

| Task | Command |
|---|---|
| Unit tests | `./gradlew testDebugUnitTest` |
| Build the debug app | `./gradlew assembleDebug` |
| Install on a connected device | `./gradlew installDebug` |
| Lint | `./gradlew lintDebug` |

Needs JDK 17 and Android SDK 36, with `sdk.dir` set in `local.properties` (not committed).

**Rules every change must keep**
1. No network access, accounts, ads, analytics or runtime permissions. Changing this is a product decision for the owner.
2. The preview and the export both draw through `PageRenderer`. Never add a second drawing path.
3. `ComicFilter` stays free of Android imports, so it can run in plain unit tests.
4. Page positions use page units (1000 wide), never pixels.
5. Call `checkpoint()` once before an edit, or once at the start of a drag, so undo works.
6. Never commit `keystore.properties` or key files. They are already in `.gitignore`.

**A task is done when** its "Done when" is met, all unit tests pass, the debug app builds, any visible change has been checked on a device or emulator, and this file is updated.

## Done

"Built" means the code is written and compiles, not that it has been seen working.

| Area | What was built | Where | Checked by |
|---|---|---|---|
| Filter engine | 8 styles; ink, detail, dots and colour controls | `engine/` | Unit tests, 1 failing (T2) |
| Page model | 6 layouts, photo framing, 5 lettering types | `model/ComicDoc.kt` | Unit tests for layouts and framing |
| Drawing | One renderer for preview and export | `render/PageRenderer.kt` | Compiles only |
| Storage | Photo import, auto-saved draft, gallery save, sharing | `data/PhotoStore.kt` | Compiles only |
| Editor logic | Undo (40 steps), rendering, export at 2160 px wide | `EditorViewModel.kt` | Compiles only |
| Screens | Home and editor, with a side-by-side view for wide screens | `ui/` | Compiles only |
| Identity | Name, app ID `com.pagetoon.app`, launcher icon | `app/build.gradle.kts`, `res/` | Name and ID confirmed in the built app; icon not viewed |

Paths are under `app/src/main/java/com/pagetoon/app/`, except the Identity row.

**Decisions made**

| Decision | Reason |
|---|---|
| Native Kotlin and Compose | Small app with direct access to image handling |
| Filters run on the processor, not the graphics chip | Preview and export match, and the engine is testable without a device |
| Android 10 (API 29) and up | Saving to the gallery needs no permission from this version |
| Targets API 36 | [Google requires it for new apps](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en) |
| No AI restyling in version 1 | Needs a server and costs money per image |

## To do

**Owner** means a person has to do or approve it. Everything else can go to an agent. Sizes: S = under half a day, M = about a day, L = several days, for a person.

### 1. Foundation

| ID | Task | Done when | Size | Needs |
|---|---|---|---|---|
| T1 | Put the project in Git with a remote. **Owner** picks the host and whether it is private | First commit pushed, with no secrets or `local.properties` in it | S | - |
| T2 | Fix the failing test `inkDrawsALineAtAnEdge` (`ComicTest.kt:40`). Likely a bad test: contrast stretching makes its dark side almost black, leaving no room for darker ink | All 7 tests pass, and the test still fails if ink is turned off in the engine | S | - |
| T3 | Run the whole app on a device: pick photos, all styles, sliders, layouts, lettering, undo, save, share, camera, rotate, reopen a draft | Every flow has a pass or a logged bug, with screenshots | M | - |
| T4 | Run tests, lint and a debug build automatically on every pull request | A failing test blocks merging | S | T1, T2 |

### 2. Quality before release

Q1-Q4 come from reading the code. Confirm each one before fixing it.

| ID | Task | Done when | Size | Needs |
|---|---|---|---|---|
| Q1 | On the Single layout, swapping in a photo of a different shape changes the page height but does not move the lettering, so words can end up off the page | Lettering stays on the page after a swap, with a test | S | T3 |
| Q2 | If Android closes the app while the editor's photo picker is open, the app reopens on Home and the picked photo is lost | The photo lands in the right panel, tested with "Don't keep activities" and a forced process kill | M | T3 |
| Q3 | `saveNow()` writes the draft on the main thread when the app goes to the background | No main-thread disk writes, and drafts still survive the app being closed | S | T3 |
| Q4 | The last camera photo and last shared comic stay in the app's cache | Old files are cleared without breaking a share in progress | S | T3 |
| Q5 | Judge the look of all 8 styles on varied photos: faces and skin tones, low light, pets, landscapes. **Owner** approves | Approved before/after set, with defaults tuned | M | T3 |
| Q6 | Measure speed and memory, including a 4-photo export on a low-memory phone | Targets agreed and met; no crash on export | M | T3 |
| Q7 | Accessibility: the page and "Hold to see the photo" rely on touch gestures | Words can be added, edited and moved with TalkBack; usable at 200% text size | L | T3 |
| Q8 | Add device tests for the main path, draft save and restore, and export | They run automatically and pass | M | T3, T4 |
| Q9 | Bundle a comic font with an open licence. Lettering now uses a system font that can differ by phone. **Owner** approves the font | Same lettering on every device; licence included | S | - |
| Q10 | Update the build tools and libraries, which are pinned behind the current releases | Current stable versions, tests pass, main flows rechecked | M | T4 |

### 3. Release

| ID | Task | Done when | Size | Needs |
|---|---|---|---|---|
| R1 | **Owner:** search trademarks for "Pagetoon" and confirm the app ID. It cannot change after publishing | Name and ID confirmed | S | - |
| R2 | **Owner:** open a Play developer account. Personal accounts created after 13 November 2023 need [12 testers for 14 days in a row](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en) | Account verified and testers recruited | M | - |
| R3 | **Owner:** create the upload key and `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), and back both up | A signed release builds | S | R1 |
| R4 | Test the release build. It strips unused code and has never been built | `./gradlew bundleRelease` works and T3's flows pass on the release version | S | T3, R3 |
| R5 | Write the privacy policy and draft the Data safety answers. **Owner** approves and hosts the policy | Policy is live at a public address and matches what the app does | S | - |
| R6 | Prepare the store listing: text, 512 px icon, 1024x500 banner, phone screenshots using photos you own | Uploaded and approved by **Owner** | M | Q5, R1 |
| R7 | **Owner:** run the closed test, then apply for production access | 14 days complete, serious bugs fixed, application sent | L | R2-R6 |
| R8 | **Owner:** release version 1.0.0 | Live on Google Play | S | R7 |

### 4. After launch

Multi-page or PDF comics, more fonts, translations (on-screen text must first move into `strings.xml`), and a one-time "Pro" unlock.

## Suggested order

1. **Start now, in parallel:** T1, T2, R1 and R2. The 14-day test makes R2 the longest wait.
2. **Next:** T3, because it decides which quality tasks matter, and T4.
3. **Before the closed test:** Q1, Q2, Q5 and Q6, plus any serious bug from T3.
4. **Then:** R3-R8. The other Q tasks can happen during the closed test.

## Where the owner must approve

| Point | What to approve |
|---|---|
| Before building | Scope and "Done when" for the task |
| Before merging | The change, passing tests, and screenshots for visible changes |
| Before release | Signed build, store listing and privacy policy |

Agents must not publish, create or handle signing keys, add permissions or network access, or change the app ID.

## Open questions

- Is version 1 free with no payments?
- Which countries and languages at launch?
- Will the Play account be personal or an organisation?
