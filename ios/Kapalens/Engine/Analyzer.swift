import Foundation

struct PhotoMetrics {
    var meanLuma: Float
    var contrastSpan: Float
    var shadowClip: Float
    var highlightClip: Float
    var warmthBias: Float
    var tintBias: Float
    var meanSat: Float
}

struct AnalysisResult {
    var metrics: PhotoMetrics
    var autoAdjust: Adjust
    var recommendedFilters: [String]
}

enum PhotoAnalyzer {
    static func analyze(_ pixels: [UInt32]) -> AnalysisResult {
        var hist = [Int](repeating: 0, count: 256)
        var sumR: Float = 0, sumG: Float = 0, sumB: Float = 0, sumL: Float = 0, sumSat: Float = 0
        var shadowClip = 0, highlightClip = 0
        let step = max(1, pixels.count / 16_384)
        var count = 0
        var i = 0
        while i < pixels.count {
            let p = pixels[i]
            let r = Float((p >> 16) & 255) / 255
            let g = Float((p >> 8) & 255) / 255
            let b = Float(p & 255) / 255
            let l = 0.2126 * r + 0.7152 * g + 0.0722 * b
            let bin = min(255, max(0, Int(l * 255)))
            hist[bin] += 1
            if bin <= 10 { shadowClip += 1 }
            if bin >= 245 { highlightClip += 1 }
            let mx = max(r, g, b)
            let mn = min(r, g, b)
            sumSat += mx > 0.001 ? (mx - mn) / mx : 0
            sumR += r; sumG += g; sumB += b; sumL += l
            count += 1
            i += step
        }
        let n = Float(count)
        let meanR = sumR / n, meanG = sumG / n, meanB = sumB / n, meanL = sumL / n, meanSat = sumSat / n
        let span = min(1, max(0, percentile(hist, count, 0.95) - percentile(hist, count, 0.05)))
        let metrics = PhotoMetrics(
            meanLuma: meanL, contrastSpan: span, shadowClip: Float(shadowClip) / n, highlightClip: Float(highlightClip) / n,
            warmthBias: meanR - meanB, tintBias: meanG - (meanR + meanB) * 0.5, meanSat: meanSat
        )
        let exposure = min(0.45, max(-0.45, (0.48 - meanL) * 1.15))
        let contrast = min(0.3, max(-0.2, (0.68 - span) * 0.55))
        let highlights = min(0, max(-0.45, -metrics.highlightClip * 0.9))
        let shadows = min(0.4, max(0, metrics.shadowClip * 0.8))
        var warmth = min(0.35, max(-0.35, -metrics.warmthBias * 0.65))
        if metrics.warmthBias > 0.08 { warmth = max(warmth, 0) }
        let tint = min(0.25, max(-0.25, metrics.tintBias * 0.55))
        let saturation = min(0.2, max(-0.15, (0.32 - meanSat) * 0.35))
        let exposureForScene = metrics.meanLuma < 0.32 ? min(exposure, 0.12) : exposure
        var auto = Adjust()
        auto[.exposure] = snap(exposureForScene)
        auto[.contrast] = snap(contrast)
        auto[.highlights] = snap(highlights)
        auto[.shadows] = snap(shadows)
        auto[.warmth] = snap(warmth)
        auto[.tint] = snap(tint)
        auto[.saturation] = snap(saturation)
        let picks: [String]
        if metrics.meanLuma < 0.32 { picks = ["midnight", "storm", "harbor"] }
        else if metrics.warmthBias > 0.08 { picks = ["honey", "golden", "matinee"] }
        else if metrics.contrastSpan < 0.42 { picks = ["crisp", "vivid", "daylight"] }
        else if metrics.meanSat < 0.16 { picks = ["faded", "fog", "daylight"] }
        else { picks = ["daylight", "slide", "crisp"] }
        return AnalysisResult(metrics: metrics, autoAdjust: auto, recommendedFilters: picks)
    }

    private static func percentile(_ hist: [Int], _ total: Int, _ p: Float) -> Float {
        let target = Int(Float(total) * p)
        var acc = 0
        for i in hist.indices {
            acc += hist[i]
            if acc >= target { return Float(i) / 255 }
        }
        return 1
    }

    private static func snap(_ v: Float) -> Float { abs(v) < 0.03 ? 0 : v }
}
