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
        val warmth = (-metrics.warmthBias * 0.65f).coerceIn(-0.35f, 0.35f).let { if (metrics.warmthBias > 0.08f) max(it, 0f) else it }
        val tint = (metrics.tintBias * 0.55f).coerceIn(-0.25f, 0.25f)
        val saturation = ((0.32f - meanSat) * 0.35f).coerceIn(-0.15f, 0.20f)
        val exposureForScene = if (metrics.meanLuma < 0.32f) exposure.coerceAtMost(0.12f) else exposure

        val autoAdjust = Adjust()
            .with(Adj.EXPOSURE, snapZero(exposureForScene))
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
