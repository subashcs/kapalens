# Bulk Photo Editing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a photographer choose up to 30 photos, grade the selection together in the VSCO Studio Pro loop, isolate exceptions, and export every photo at full resolution.

**Architecture:** A `Batch` of `EditDoc`s is the document. One photo is a batch of one, so today’s editor stays the same path. Look changes write only the field that moved onto every selected photo. Grid, filmstrip, isolation, copy/paste and batch export sit on top of the existing `PhotoEngine` + `PhotoRenderer` pipeline.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, Android photo picker (`PickMultipleVisualMedia`), JUnit 4 JVM tests.

## Global Constraints

- Offline-first: zero network access, accounts, ads, analytics, or runtime permissions.
- Preview equals export: all pixel changes flow through `PhotoEngine` + `PhotoRenderer`. Never lower a photo’s resolution on import, save or share.
- Pure-Kotlin `engine/` and `model/`: no `android.*` imports.
- Undo hygiene: call `vm.checkpoint()` once before a discrete edit or once at the start of a continuous drag.
- A batch holds at most 30 photos. Export runs only while the app is open.
- Crop, text and double exposure write to the open photo only. Copy, paste and Apply to batch copy colour and effect only.
- Do not commit unless the owner asks.
- Every task must pass `./gradlew testDebugUnitTest assembleDebug`. Run Gradle with full permissions if the sandbox fails with a wildcard IP error.

## File map

| File | Responsibility |
|---|---|
| `model/Batch.kt` | `Batch`, `LookField`, look-field writes, colour/effect copy, selection helpers |
| `model/BatchHistory.kt` | Undo/redo of whole batches |
| `model/Draft.kt` | Version 2 draft encode/decode; version 1 loads as a batch of one |
| `export/BatchExporter.kt` | One-at-a-time export with progress, cancel, skip and retry lists |
| `data/PhotoStore.kt` | Persist version 2 drafts; keep original import |
| `EditorViewModel.kt` | Batch state, live writes, isolation, copy/paste, multi-import, batch save |
| `ui/BatchGrid.kt` | Grid, selection, Select all, Edit |
| `ui/AppRoot.kt` | Choose photos, Continue to grid |
| `ui/EditorScreen.kt` | Filmstrip, Editing N photos, isolation, copy/paste, Save N |
| `ui/Tools.kt` | Pass the look field that changed |
| `engine/PhotoAnalyzer.kt` | Auto agrees with recommendations on warm and dark photos |
| `EditorTest.kt` | JVM tests for every model, history, draft, exporter and Auto rule |

---

### Task 1: Batch model and look-field writes

**Files:**
- Create: `app/src/main/java/com/kapalens/app/model/Batch.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`

**Interfaces:**
- Consumes: `EditDoc`, `Look`, `Adj`, `Band`, `Channel`, `Framing`, `TextItem`
- Produces:
  - `data class Batch(val photos: List<EditDoc> = emptyList())`
  - `enum class LookField { FILTER, STRENGTH, ADJUST, HSL, CURVE, EFFECT, EFFECT_AMOUNT }`
  - `fun EditDoc.withLookField(from: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null): EditDoc`
  - `fun EditDoc.withColourAndEffectFrom(source: EditDoc): EditDoc`
  - `fun Batch.replace(next: EditDoc): Batch`
  - `fun Batch.applyLookField(selected: Set<String>, from: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null): Batch`
  - `fun Batch.applyColourAndEffect(selected: Set<String>, source: EditDoc): Batch`
  - `const val BATCH_LIMIT = 30`

- [ ] **Step 1: Write the failing tests**

Add to `EditorTest.kt`:

```kotlin
@Test fun lookFieldReplacesOnlyThatField() {
    val target = EditDoc(
        photo = "a.photo",
        framing = Framing(turns = 1),
        look = Look(filter = PhotoFilter.NONE, strength = 1f, adjust = Adjust().with(Adj.EXPOSURE, .1f)),
        overlay = "over.photo",
        texts = listOf(com.kapalens.app.model.TextItem(1, "Hi")),
    )
    val from = Look(filter = PhotoFilter.HONEY, strength = .4f, adjust = Adjust().with(Adj.EXPOSURE, .8f).with(Adj.CONTRAST, .3f), effect = Effect.VHS, effectAmount = .9f)
    val filtered = target.withLookField(from, LookField.FILTER)
    assertEquals(PhotoFilter.HONEY, filtered.look.filter)
    assertEquals(.1f, filtered.look.adjust[Adj.EXPOSURE], 0f)
    assertEquals(1, filtered.framing.turns)
    assertEquals("over.photo", filtered.overlay)
    val exposed = target.withLookField(from, LookField.ADJUST, adjust = Adj.EXPOSURE)
    assertEquals(.8f, exposed.look.adjust[Adj.EXPOSURE], 0f)
    assertEquals(0f, exposed.look.adjust[Adj.CONTRAST], 0f)
}

@Test fun colourAndEffectCopyLeavesCropTextOverlayAndBlend() {
    val source = EditDoc(photo = "s.photo", look = Look(filter = PhotoFilter.COAL, effect = Effect.VHS, blend = Blend.MULTIPLY, blendAmount = 1f))
    val target = EditDoc(photo = "t.photo", framing = Framing(turns = 2), overlay = "o.photo", look = Look(blend = Blend.SCREEN), texts = listOf(com.kapalens.app.model.TextItem(2, "Keep")))
    val out = target.withColourAndEffectFrom(source)
    assertEquals(PhotoFilter.COAL, out.look.filter)
    assertEquals(Effect.VHS, out.look.effect)
    assertEquals(Blend.SCREEN, out.look.blend)
    assertEquals(2, out.framing.turns)
    assertEquals("o.photo", out.overlay)
    assertEquals("Keep", out.texts.single().text)
}

@Test fun batchLookChangeTouchesOnlyTheSelection() {
    val a = EditDoc(photo = "a.photo")
    val b = EditDoc(photo = "b.photo", look = Look(adjust = Adjust().with(Adj.WARMTH, .2f)))
    val batch = Batch(listOf(a, b)).applyLookField(setOf("a.photo"), Look(filter = PhotoFilter.HONEY), LookField.FILTER)
    assertEquals(PhotoFilter.HONEY, batch.photos[0].look.filter)
    assertEquals(PhotoFilter.NONE, batch.photos[1].look.filter)
    assertEquals(.2f, batch.photos[1].look.adjust[Adj.WARMTH], 0f)
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests com.kapalens.app.EditorTest.lookFieldReplacesOnlyThatField`
Expected: FAIL, `Batch` / `withLookField` not defined.

- [ ] **Step 3: Write `Batch.kt`**

```kotlin
package com.kapalens.app.model

import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Channel
import com.kapalens.app.engine.Look

const val BATCH_LIMIT = 30

data class Batch(val photos: List<EditDoc> = emptyList()) {
    fun replace(next: EditDoc) = copy(photos = photos.map { if (it.photo == next.photo) next else it })
    fun applyLookField(selected: Set<String>, from: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null) =
        copy(photos = photos.map { if (it.photo in selected) it.withLookField(from, field, adjust, band, channel) else it })
    fun applyColourAndEffect(selected: Set<String>, source: EditDoc) =
        copy(photos = photos.map { if (it.photo in selected) it.withColourAndEffectFrom(source) else it })
}

enum class LookField { FILTER, STRENGTH, ADJUST, HSL, CURVE, EFFECT, EFFECT_AMOUNT }

fun EditDoc.withLookField(from: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null): EditDoc {
    val look = when (field) {
        LookField.FILTER -> look.copy(filter = from.filter)
        LookField.STRENGTH -> look.copy(strength = from.strength)
        LookField.ADJUST -> look.copy(adjust = look.adjust.with(adjust!!, from.adjust[adjust]))
        LookField.HSL -> look.copy(hsl = look.hsl.toMutableList().also { it[band!!.ordinal] = from.hsl[band.ordinal] })
        LookField.CURVE -> look.copy(curves = look.curves.toMutableList().also { it[channel!!.ordinal] = from.curves[channel.ordinal] })
        LookField.EFFECT -> look.copy(effect = from.effect)
        LookField.EFFECT_AMOUNT -> look.copy(effectAmount = from.effectAmount)
    }
    return copy(look = look)
}

fun EditDoc.withColourAndEffectFrom(source: EditDoc) = copy(
    look = look.copy(
        filter = source.look.filter,
        strength = source.look.strength,
        adjust = source.look.adjust,
        hsl = source.look.hsl,
        curves = source.look.curves,
        effect = source.look.effect,
        effectAmount = source.look.effectAmount,
    ),
)
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: PASS

---

### Task 2: Batch history and draft version 2

**Files:**
- Create: `app/src/main/java/com/kapalens/app/model/BatchHistory.kt`
- Create: `app/src/main/java/com/kapalens/app/model/Draft.kt`
- Modify: `app/src/main/java/com/kapalens/app/data/PhotoStore.kt`
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`

**Interfaces:**
- Consumes: `Batch`, `EditDoc`
- Produces:
  - `class BatchHistory { fun checkpoint(current: Batch); fun undo(current: Batch): Batch?; fun redo(current: Batch): Batch?; fun clear(); val canUndo: Boolean; val canRedo: Boolean }`
  - `data class Draft(val batch: Batch, val open: String?, val selected: List<String>)`
  - `fun encodeDraft(draft: Draft): String`
  - `fun decodeDraft(text: String, exists: (String) -> Boolean): Draft?`
  - `PhotoStore.saveDraft(draft: Draft)` / `PhotoStore.loadDraft(): Draft?`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun undoRestoresEveryPhotoInTheBatch() {
    val start = Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo")))
    val history = BatchHistory()
    history.checkpoint(start)
    val edited = start.applyLookField(setOf("a.photo", "b.photo"), Look(filter = PhotoFilter.HONEY), LookField.FILTER)
    val undone = history.undo(edited)!!
    assertEquals(PhotoFilter.NONE, undone.photos[0].look.filter)
    assertEquals(PhotoFilter.NONE, undone.photos[1].look.filter)
    val redone = history.redo(undone)!!
    assertEquals(PhotoFilter.HONEY, redone.photos[0].look.filter)
}

@Test fun draftVersion2RoundTripsAndVersion1LoadsAsOnePhoto() {
    val batch = Batch(listOf(
        EditDoc(photo = "a.photo", aspect = 1.5f, look = Look(filter = PhotoFilter.HONEY)),
        EditDoc(photo = "b.photo", aspect = .8f),
    ))
    val encoded = encodeDraft(Draft(batch, "b.photo", listOf("a.photo", "b.photo")))
    val loaded = decodeDraft(encoded) { true }!!
    assertEquals("b.photo", loaded.open)
    assertEquals(listOf("a.photo", "b.photo"), loaded.selected)
    assertEquals(PhotoFilter.HONEY, loaded.batch.photos[0].look.filter)
    val v1 = """{"photo":"old.photo","aspect":1.2,"overlay":"","turns":0,"flip":false,"crop":[0,0,1,1],"filter":"NONE","strength":1,"adjust":{},"hsl":[[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]],"curves":[[[0,0],[1,1]],[[0,0],[1,1]],[[0,0],[1,1]],[[0,0],[1,1]]],"effect":"NONE","effectAmount":0.6,"blend":"SCREEN","blendAmount":0.6,"texts":[]}"""
    val migrated = decodeDraft(v1) { it == "old.photo" }!!
    assertEquals(1, migrated.batch.photos.size)
    assertEquals("old.photo", migrated.open)
}

@Test fun draftDropsOnlyTheMissingPhoto() {
    val text = encodeDraft(Draft(Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"))), "a.photo", listOf("a.photo", "b.photo")))
    val loaded = decodeDraft(text) { it == "b.photo" }!!
    assertEquals(listOf("b.photo"), loaded.batch.photos.map { it.photo })
    assertEquals("b.photo", loaded.open)
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests com.kapalens.app.EditorTest.undoRestoresEveryPhotoInTheBatch`
Expected: FAIL, `BatchHistory` not defined.

- [ ] **Step 3: Implement history, draft codec, PhotoStore and ViewModel wiring for one photo**

`BatchHistory.kt`: keep `past`/`future` of `Batch`, skip identical checkpoints, cap at 50.

`Draft.kt`: write `{"version":2,"open":"...","selected":[...],"photos":[...]}`. Each photo object uses the current `EditDoc` keys from `PhotoStore.saveDraft`. If `version` is absent, decode the root object as one `EditDoc`. Drop a photo whose file is missing. If `open` is gone, use the first remaining photo. If none remain, return null.

`PhotoStore.saveDraft(draft: Draft)` writes `encodeDraft`. `loadDraft(): Draft?` reads the file and calls `decodeDraft(text) { File(folder, it).exists() }`. Keep `saveDraft(doc: EditDoc)` as a wrapper that writes a batch of one, or replace call sites.

`EditorViewModel`: hold `batch`, `open`, `selected`. `doc` is the open `EditDoc`. History stores `Batch`. Opening one photo still works. `prune` keeps every file in the batch.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: PASS. Single-photo open, undo and draft still work.

---

### Task 3: Multi-photo import, grid and selection

**Files:**
- Create: `app/src/main/java/com/kapalens/app/ui/BatchGrid.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/AppRoot.kt`
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`

**Interfaces:**
- Consumes: `BATCH_LIMIT`, `Batch`, `Draft`
- Produces:
  - `fun EditorViewModel.open(uris: List<Uri>)`
  - `var showingGrid: Boolean`
  - `fun toggle(name: String)`, `fun selectAll()`, `fun editSelection()`
  - Home launches `PickMultipleVisualMedia(BATCH_LIMIT)`

- [ ] **Step 1: Change Home to Choose photos**

Replace the single picker with:

```kotlin
val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(BATCH_LIMIT)) { uris ->
    if (uris.isNotEmpty()) vm.open(uris)
}
```

Button labels: **Choose photos** / **Choose other photos**. Camera still calls `vm.open(uri)` which wraps `open(listOf(uri))`.

- [ ] **Step 2: Import many photos**

`open(uris: List<Uri>)` takes at most `BATCH_LIMIT` URIs. If the picker ever returns more, keep the first 30 and set `message` to `Only the first 30 photos were opened.` Import one at a time with `busy = "Opening $i of $n"`. Skip failures. If none succeed, leave the previous draft and say `Couldn't open those photos. Try others.` One photo goes straight to the editor. Two or more set `showingGrid = true` and select every imported photo.

- [ ] **Step 3: Build `BatchGrid.kt`**

Grid of square thumbnails loaded at `THUMB * 2` through `PhotoStore.load` and `PhotoRenderer` + `PhotoEngine` with that photo’s look. Selected cells have a Safelight border. Tap toggles selection. Drag across cells selects. Top bar: count `12 selected`, **Select all**, **Edit**, **Save**, **Share**, **Remove**. **Edit** is enabled when at least one photo is selected and opens the earliest selected photo in batch order. Continue from Home opens the grid when the draft has two or more photos.

- [ ] **Step 4: Verify**

Run: `./gradlew testDebugUnitTest assembleDebug`
Then `./gradlew installDebug` and on the emulator pick 1 photo (today’s editor) and 2 photos (grid, count, Edit).

---

### Task 4: Live batch editing, filmstrip, isolation, copy and paste

**Files:**
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/EditorScreen.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/Tools.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`

**Interfaces:**
- Consumes: `Batch.applyLookField`, `Batch.applyColourAndEffect`, `LookField`
- Produces:
  - `fun setLook(look: Look, field: LookField, adjust: Adj? = null, band: Band? = null, channel: Channel? = null)`
  - `var isolated: Boolean`
  - `fun keepOnThisPhoto()`, `fun applyToBatch()`, `fun copyEdits()`, `fun pasteEdits()`
  - `fun openPhoto(name: String)`, `fun toggleFilmstrip(name: String)`

- [ ] **Step 1: Write the failing isolation test**

```kotlin
@Test fun isolationKeepsALookChangeOnTheOpenPhoto() {
    val batch = Batch(listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo")))
    val selected = setOf("a.photo", "b.photo")
    val isolated = batch.replace(batch.photos[0].withLookField(Look(filter = PhotoFilter.HONEY), LookField.FILTER))
    assertEquals(PhotoFilter.HONEY, isolated.photos[0].look.filter)
    assertEquals(PhotoFilter.NONE, isolated.photos[1].look.filter)
    val applied = isolated.applyColourAndEffect(selected, isolated.photos[0])
    assertEquals(PhotoFilter.HONEY, applied.photos[1].look.filter)
}
```

- [ ] **Step 2: Run the test**

Run: `./gradlew testDebugUnitTest --tests com.kapalens.app.EditorTest.isolationKeepsALookChangeOnTheOpenPhoto`
Expected: PASS after Task 1 if the helpers exist; if it fails, fix `replace` / `applyColourAndEffect`.

- [ ] **Step 3: Wire live writes**

Change `setLook` so that when `selected.size > 1` and `isolated` is false, it calls `batch.applyLookField(selected, look, field, ...)`. Otherwise it replaces only the open photo. Crop, text, overlay and blend always replace only the open photo. Blend stays a single-photo look field: `setLook` for blend writes only the open photo.

Update every `Tools.kt` call:

- Filter: `vm.setLook(look.copy(filter = f, strength = 1f), LookField.FILTER)`
- Strength: `LookField.STRENGTH`
- Adjust dial: `LookField.ADJUST, adjust = chosen`
- Reset all: write each `Adj` or copy the whole adjust onto the selection as seven? Spec says only the control that moved. Reset all writes every Adjust slider: loop `Adj.entries` or add `LookField` handling that copies `from.adjust` entirely when resetting. Add `LookField.ADJUST_ALL` if needed so Reset all is one undo step.
- Effect / amount: `EFFECT` / `EFFECT_AMOUNT`
- HSL: `HSL` + band
- Curves: `CURVE` + channel

- [ ] **Step 4: Filmstrip and batch bar**

When `batch.photos.size > 1`, put a horizontal filmstrip between the photo and the tools. Tap opens that photo. Long-press toggles selection. When `selected.size > 1`, show **Editing N photos**. Add **Isolate**, **Keep on this photo**, **Apply to batch**, **Copy edits**, **Paste edits**. Isolation starts off. Copy stores `doc.look` colour and effect. Paste applies `withColourAndEffectFrom` to the selection. Undo of a change to a photo that is not open also opens that photo.

- [ ] **Step 5: Verify**

Run: `./gradlew testDebugUnitTest assembleDebug`
On the emulator: select 2 photos, move Exposure, confirm both thumbnails change; isolate one, change filter, confirm the other stays; copy/paste.

---

### Task 5: Batch export

**Files:**
- Create: `app/src/main/java/com/kapalens/app/export/BatchExporter.kt`
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`
- Modify: `app/src/main/java/com/kapalens/app/data/PhotoStore.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/EditorScreen.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/BatchGrid.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`

**Interfaces:**
- Consumes: `EditDoc`, existing full-res `PhotoRenderer.finish`
- Produces:
  - `data class ExportReport(val saved: List<String>, val failed: List<String>, val cancelled: Boolean)`
  - `fun <T> exportBatch(docs: List<EditDoc>, cancelled: () -> Boolean, render: (EditDoc) -> T, write: (EditDoc, Int, T) -> Unit, progress: (Int, Int) -> Unit): ExportReport`
  - `PhotoStore.saveToGallery(picture: Bitmap, name: String, index: Int)` uses `Kapalens_<time>_<index>.jpg`
  - `PhotoStore.shareFiles(...)` for `ACTION_SEND_MULTIPLE`

- [ ] **Step 1: Write the failing exporter tests**

```kotlin
@Test fun exporterSkipsAFailedPhotoAndKeepsGoing() {
    val docs = listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"), EditDoc(photo = "c.photo"))
    val written = mutableListOf<String>()
    val report = exportBatch(docs, { false }, { it.photo!! }, { doc, _, _ ->
        if (doc.photo == "b.photo") error("fail")
        written += doc.photo!!
    }, { _, _ -> })
    assertEquals(listOf("a.photo", "c.photo"), report.saved)
    assertEquals(listOf("b.photo"), report.failed)
    assertEquals(listOf("a.photo", "c.photo"), written)
}

@Test fun exporterCancelKeepsFinishedPhotos() {
    val docs = listOf(EditDoc(photo = "a.photo"), EditDoc(photo = "b.photo"))
    var n = 0
    val report = exportBatch(docs, { n >= 1 }, { it.photo!! }, { _, _, _ -> n++ }, { _, _ -> })
    assertEquals(listOf("a.photo"), report.saved)
    assertTrue(report.cancelled)
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests com.kapalens.app.EditorTest.exporterSkipsAFailedPhotoAndKeepsGoing`
Expected: FAIL, `exportBatch` not defined.

- [ ] **Step 3: Implement exporter and wire Save/Share**

`exportBatch` walks docs in order, calls `progress(i+1, size)`, stops when `cancelled()`, catches failures per photo. ViewModel `save`/`share` export the selection, or the open photo when the selection is empty. Progress text `Saving 4 of 12`. Summary `11 saved, 1 failed`. Retry exports only `failed`. Keep the screen on with `FLAG_KEEP_SCREEN_ON` while busy. Share one photo with `ACTION_SEND`; several with `ACTION_SEND_MULTIPLE`. Clear previous shared files before a new share. Too-large uses the existing message. Other failures use `That didn't work. Check your free storage and try again.`

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest assembleDebug`
On the emulator: save 2 photos, confirm two gallery files at original pixel size.

---

### Task 6: Auto tuning, then bulk Auto

**Files:**
- Modify: `app/src/main/java/com/kapalens/app/engine/PhotoAnalyzer.kt`
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`
- Modify: `docs/STATUS.md`

**Interfaces:**
- Consumes: `PhotoAnalyzer.analyze`, `Batch`
- Produces: Auto on a warm photo does not cool it; Auto on a dark photo does not fight Midnight; `fun applyAutoEnhance()` runs on every selected photo with that photo’s own analysis

- [ ] **Step 1: Write the failing Auto tests**

```kotlin
@Test fun autoDoesNotCoolAWarmPhoto() {
    val warm = IntArray(64 * 64) { 0xFFC07040.toInt() }
    val result = PhotoAnalyzer.analyze(warm)
    assertTrue(result.metrics.warmthBias > 0.08f)
    assertTrue(result.autoAdjust[Adj.WARMTH] >= 0f)
    assertTrue(PhotoFilter.HONEY in result.recommendedFilters)
}

@Test fun autoDoesNotBrightenADarkPhotoIntoAFightWithMidnight() {
    val dark = IntArray(64 * 64) { 0xFF202020.toInt() }
    val result = PhotoAnalyzer.analyze(dark)
    assertTrue(result.metrics.meanLuma < 0.32f)
    assertTrue(PhotoFilter.MIDNIGHT in result.recommendedFilters)
    assertTrue(result.autoAdjust[Adj.EXPOSURE] <= 0.12f)
}
```

Keep the existing underexposed test only if it still matches the new rule; otherwise change it to a mid-dark photo that is not in the Midnight band, or assert a smaller lift.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests com.kapalens.app.EditorTest.autoDoesNotCoolAWarmPhoto`
Expected: FAIL, warmth is negative today.

- [ ] **Step 3: Tune Auto**

In `PhotoAnalyzer.analyze`:
- If `warmthBias > 0.08f`, clamp `warmth` to `>= 0`.
- If `meanLuma < 0.32f`, clamp `exposure` to `<= 0.12f` so Auto does not flatten a low-key photo.
- Leave other scenes as they are.

`applyAutoEnhance`: checkpoint once. For each selected photo, load a small preview (`THUMB * 2`), analyze, replace that photo’s `look.adjust` only. Isolation does not block Auto: Auto is per photo by design. If isolation is on, Auto still runs only on the open photo.

- [ ] **Step 4: Update STATUS.md and run the full check**

Mark B2 built, B3 done, B1 done. Leave device checks that were not run as remaining.

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: PASS

---

## Spec coverage

| Spec item | Task |
|---|---|
| Choose up to 30, grid, selection | 3 |
| Live batch look writes | 1, 4 |
| Isolation, copy, paste | 1, 4 |
| Auto per photo | 6 |
| Save/share selection, cancel, retry | 5 |
| Undo batch | 2 |
| Reopen batch, draft v2 | 2, 3 |
| Full resolution, camera details | already built; 5 keeps that path |
| Auto/recommendation conflict | 6 |
