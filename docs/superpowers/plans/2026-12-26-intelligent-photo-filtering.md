# Kapalens Intelligent Photo Filtering Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** All three tasks are implemented; the changes are not committed yet. Bulk editing is separate work: see the [bulk photo editing spec](../specs/2026-12-26-bulk-photo-editing-design.md).

**Goal:** Add on-device intelligent photo analysis (auto tonal/white-balance grading + scene-aware filter recommendations) to Kapalens and align `docs/STATUS.md` with the pro photo-filtering product.

**Architecture:** Introduce a pure-Kotlin `PhotoAnalyzer` in `engine/` that inspects ARGB pixels (luminance histogram, dynamic range, shadow/highlight clipping, RGB colour cast, and saturation) to compute a conservative `Adjust` preset and rank matching `PhotoFilter` recipes. Wire the analysis into `EditorViewModel` on photo load and expose one-tap **Auto** grading plus recommended-filter indicators in `Tools.kt`, keeping preview and export unified through `PhotoEngine` + `PhotoRenderer`.

**Tech Stack:** Kotlin 2.x, Jetpack Compose (Material 3), Android SDK 36 (`minSdk 29`), JUnit 4.

## Global Constraints

- Offline-first: zero network access, accounts, ads, analytics, or runtime permissions.
- Preview equals export: all pixel changes flow through `PhotoEngine` + `PhotoRenderer`.
- Pure-Kotlin `engine/`: no `android.*` imports in `app/src/main/java/com/kapalens/app/engine/`.
- Undo hygiene: call `vm.checkpoint()` once before any discrete edit (including Auto).
- Every task must pass `./gradlew testDebugUnitTest assembleDebug`.

---

### Task 1: Pure-Kotlin `PhotoAnalyzer` for Auto Grading & Filter Recommendations

**Files:**
- Create: `app/src/main/java/com/kapalens/app/engine/PhotoAnalyzer.kt`
- Modify: `app/src/test/java/com/kapalens/app/EditorTest.kt`

**Interfaces:**
- Consumes: `PhotoFilter`, `Adjust`, `Adj` from `com.kapalens.app.engine`
- Produces:
  - `data class PhotoMetrics(val meanLuma: Float, val contrastSpan: Float, val shadowClip: Float, val highlightClip: Float, val warmthBias: Float, val tintBias: Float, val meanSat: Float)`
  - `data class AnalysisResult(val metrics: PhotoMetrics, val autoAdjust: Adjust, val recommendedFilters: List<PhotoFilter>)`
  - `object PhotoAnalyzer { fun analyze(pixels: IntArray): AnalysisResult }`

- [ ] **Step 1: Write failing unit tests in `EditorTest.kt`**

Add these tests to `app/src/test/java/com/kapalens/app/EditorTest.kt`:

```kotlin
    @Test
    fun analyzerLiftsUnderexposedImage() {
        val dark = IntArray(64 * 64) { 0xFF202020.toInt() }
        val result = com.kapalens.app.engine.PhotoAnalyzer.analyze(dark)
        assertTrue("Expected positive exposure lift", result.autoAdjust[Adj.EXPOSURE] > 0.1f)
        assertTrue("Expected non-empty recommendations", result.recommendedFilters.isNotEmpty())
    }

    @Test
    fun analyzerRecoversOverexposedImage() {
        val bright = IntArray(64 * 64) { 0xFFF2F2F2.toInt() }
        val result = com.kapalens.app.engine.PhotoAnalyzer.analyze(bright)
        assertTrue("Expected negative exposure or highlight recovery",
            result.autoAdjust[Adj.EXPOSURE] < -0.1f || result.autoAdjust[Adj.HIGHLIGHTS] < -0.1f)
    }

    @Test
    fun analyzerNeutralizesCoolBlueCast() {
        val cool = IntArray(64 * 64) { 0xFF6070A0.toInt() }
        val result = com.kapalens.app.engine.PhotoAnalyzer.analyze(cool)
        assertTrue("Expected positive warmth correction for blue cast", result.autoAdjust[Adj.WARMTH] > 0.05f)
    }
```

- [ ] **Step 2: Run unit tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL with unresolved reference `PhotoAnalyzer`.

- [ ] **Step 3: Implement `PhotoAnalyzer.kt`**

Create `app/src/main/java/com/kapalens/app/engine/PhotoAnalyzer.kt`:

```kotlin
package com.kapalens.app.engine

import kotlin.math.max
import kotlin.math.min

data class PhotoMetrics(
    val meanLuma: Float,
    val contrastSpan: Float,
    val shadowClip: Float,
    val highlightClip: Float,
    val warmthBias: Float,
    val tintBias: Float,
    val meanSat: Float,
)

data class AnalysisResult(
    val metrics: PhotoMetrics,
    val autoAdjust: Adjust,
    val recommendedFilters: List<PhotoFilter>,
)

/**
 * Pure-Kotlin image analyzer for on-device auto-grading and filter recommendations.
 * Conservative bounds keep adjustments natural for professional photography workflows.
 */
object PhotoAnalyzer {

    fun analyze(pixels: IntArray): AnalysisResult {
        require(pixels.isNotEmpty()) { "Empty pixel array" }
        val hist = IntArray(256)
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumL = 0.0
        var sumSat = 0.0
        var shadowClip = 0
        var highlightClip = 0

        val step = max(1, pixels.size / 16_384)
        var count = 0
        var i = 0
        while (i < pixels.size) {
            val p = pixels[i]
            val r = (p shr 16 and 255) / 255f
            val g = (p shr 8 and 255) / 255f
            val b = (p and 255) / 255f
            val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val bin = (l * 255f).toInt().coerceIn(0, 255)
            hist[bin]++
            if (bin <= 10) shadowClip++
            if (bin >= 245) highlightClip++
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            sumSat += if (mx > 0.001f) (mx - mn) / mx else 0f
            sumR += r; sumG += g; sumB += b; sumL += l
            count++
            i += step
        }

        val n = count.toFloat()
        val meanR = (sumR / n).toFloat()
        val meanG = (sumG / n).toFloat()
        val meanB = (sumB / n).toFloat()
        val meanL = (sumL / n).toFloat()
        val meanSat = (sumSat / n).toFloat()
        val p05 = percentile(hist, count, 0.05f)
        val p95 = percentile(hist, count, 0.95f)
        val span = (p95 - p05).coerceIn(0f, 1f)

        val metrics = PhotoMetrics(
            meanLuma = meanL,
            contrastSpan = span,
            shadowClip = shadowClip / n,
            highlightClip = highlightClip / n,
            warmthBias = meanR - meanB,
            tintBias = meanG - (meanR + meanB) * 0.5f,
            meanSat = meanSat,
        )

        val exposure = ((0.48f - meanL) * 1.15f).coerceIn(-0.45f, 0.45f)
        val contrast = ((0.68f - span) * 0.55f).coerceIn(-0.20f, 0.30f)
        val highlights = (-metrics.highlightClip * 0.9f).coerceIn(-0.45f, 0f)
        val shadows = (metrics.shadowClip * 0.8f).coerceIn(0f, 0.40f)
        val warmth = (-metrics.warmthBias * 0.65f).coerceIn(-0.35f, 0.35f)
        val tint = (metrics.tintBias * 0.55f).coerceIn(-0.25f, 0.25f)
        val saturation = ((0.32f - meanSat) * 0.35f).coerceIn(-0.15f, 0.20f)

        val autoAdjust = Adjust()
            .with(Adj.EXPOSURE, snapZero(exposure))
            .with(Adj.CONTRAST, snapZero(contrast))
            .with(Adj.HIGHLIGHTS, snapZero(highlights))
            .with(Adj.SHADOWS, snapZero(shadows))
            .with(Adj.WARMTH, snapZero(warmth))
            .with(Adj.TINT, snapZero(tint))
            .with(Adj.SATURATION, snapZero(saturation))

        val picks = recommendFilters(metrics)
        return AnalysisResult(metrics, autoAdjust, picks)
    }

    private fun recommendFilters(m: PhotoMetrics): List<PhotoFilter> = when {
        m.meanLuma < 0.32f -> listOf(PhotoFilter.MIDNIGHT, PhotoFilter.HARBOR, PhotoFilter.REEL_400)
        m.warmthBias > 0.08f -> listOf(PhotoFilter.HONEY, PhotoFilter.REEL_100, PhotoFilter.MATINEE)
        m.contrastSpan < 0.42f -> listOf(PhotoFilter.CRISP, PhotoFilter.DAYLIGHT, PhotoFilter.REEL_100)
        m.meanSat < 0.16f -> listOf(PhotoFilter.FADED, PhotoFilter.HARBOR, PhotoFilter.DAYLIGHT)
        else -> listOf(PhotoFilter.DAYLIGHT, PhotoFilter.REEL_100, PhotoFilter.CRISP)
    }

    private fun percentile(hist: IntArray, total: Int, p: Float): Float {
        val target = (total * p).toInt()
        var acc = 0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= target) return i / 255f
        }
        return 1f
    }

    private fun snapZero(v: Float): Float = if (kotlin.math.abs(v) < 0.03f) 0f else v
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (all `EditorTest` tests including the 3 new analyzer tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/kapalens/app/engine/PhotoAnalyzer.kt app/src/test/java/com/kapalens/app/EditorTest.kt
git commit -m "feat: add pure-Kotlin PhotoAnalyzer for auto grading and filter recommendations"
```

---

### Task 2: Wire Intelligent Auto-Enhance & Recommended Filters into `EditorViewModel` and `Tools`

**Files:**
- Modify: `app/src/main/java/com/kapalens/app/EditorViewModel.kt`
- Modify: `app/src/main/java/com/kapalens/app/ui/Tools.kt`

**Interfaces:**
- Consumes: `PhotoAnalyzer.analyze(pixels: IntArray): AnalysisResult`
- Produces:
  - `EditorViewModel.analysis: AnalysisResult?`
  - `EditorViewModel.applyAutoEnhance()`
  - `FilterTools` & `AdjustTools` UI controls for one-tap Auto and recommended-filter markers.

- [ ] **Step 1: Add `analysis` state and `applyAutoEnhance()` to `EditorViewModel.kt`**

In `EditorViewModel.kt`:
- Add `var analysis by mutableStateOf<AnalysisResult?>(null) private set`
- When the preview bitmap is loaded/updated, run `PhotoAnalyzer.analyze(pixels)` on `Dispatchers.Default` and store in `analysis`.
- Add:
```kotlin
    fun applyAutoEnhance() {
        val result = analysis ?: return
        checkpoint()
        setLook(doc.look.copy(adjust = result.autoAdjust))
    }
```

- [ ] **Step 2: Surface Auto-Enhance and Recommended Filter indicators in `Tools.kt`**

In `FilterTools(vm)`:
- Highlight filters present in `vm.analysis?.recommendedFilters.orEmpty()` with a subtle indicator dot on `Thumb`.
- Add an **Auto** `TextButton` in `AdjustTools(vm)` next to **Reset all** that calls `vm.applyAutoEnhance()` (enabled when `vm.analysis != null`).

- [ ] **Step 3: Verify build and unit tests**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/kapalens/app/EditorViewModel.kt app/src/main/java/com/kapalens/app/ui/Tools.kt
git commit -m "feat: wire intelligent auto-enhance and filter recommendations into editor UI"
```

---

### Task 3: Rewrite `docs/STATUS.md` for Kapalens

**Files:**
- Modify: `docs/STATUS.md`

- [ ] **Step 1: Replace stale comic-app backlog with current Kapalens status**

Update `docs/STATUS.md` so it accurately reflects:
- Product purpose: lightweight, offline-first intelligent photo filtering for professional photographers (`README.md`, `AGENTS.md`).
- Current implemented areas: `PhotoEngine`, `PhotoAnalyzer`, `PhotoFilter`, `EditDoc`, `PhotoRenderer`, `PhotoStore`, `EditorViewModel`, Compose `ui/`.
- Updated verification, quality, and Play Store release checklist (including owning `kapalens.com` and R1 trademark check for Kapalens).

- [ ] **Step 2: Verify no stale comic references remain in `docs/STATUS.md`**

Run: `rg -i "comic|pagetoon|leelens" docs/STATUS.md || echo CLEAN`
Expected: `CLEAN`.

- [ ] **Step 3: Commit**

```bash
git add docs/STATUS.md
git commit -m "docs: rewrite STATUS.md for Kapalens photo-filtering app"
```
