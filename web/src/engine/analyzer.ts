import { emptyAdjust, type Adjust } from "./look.ts";

export type PhotoMetrics = {
  meanLuma: number;
  contrastSpan: number;
  shadowClip: number;
  highlightClip: number;
  warmthBias: number;
  tintBias: number;
  meanSat: number;
};

export type AnalysisResult = {
  metrics: PhotoMetrics;
  autoAdjust: Adjust;
  recommendedFilters: string[];
};

function percentile(hist: Int32Array, total: number, p: number) {
  const target = (total * p) | 0;
  let acc = 0;
  for (let i = 0; i < hist.length; i++) {
    acc += hist[i];
    if (acc >= target) return i / 255;
  }
  return 1;
}

function snapZero(v: number) {
  return Math.abs(v) < 0.03 ? 0 : v;
}

function clamp(v: number, a: number, b: number) {
  return Math.min(b, Math.max(a, v));
}

export function analyze(pixels: Uint32Array): AnalysisResult {
  const hist = new Int32Array(256);
  let sumR = 0, sumG = 0, sumB = 0, sumL = 0, sumSat = 0, shadowClip = 0, highlightClip = 0;
  const step = Math.max(1, (pixels.length / 16384) | 0);
  let count = 0;
  for (let i = 0; i < pixels.length; i += step) {
    const p = pixels[i];
    const r = ((p >>> 16) & 255) / 255;
    const g = ((p >>> 8) & 255) / 255;
    const b = (p & 255) / 255;
    const l = 0.2126 * r + 0.7152 * g + 0.0722 * b;
    const bin = Math.min(255, Math.max(0, (l * 255) | 0));
    hist[bin]++;
    if (bin <= 10) shadowClip++;
    if (bin >= 245) highlightClip++;
    const mx = Math.max(r, g, b);
    const mn = Math.min(r, g, b);
    sumSat += mx > 0.001 ? (mx - mn) / mx : 0;
    sumR += r; sumG += g; sumB += b; sumL += l;
    count++;
  }
  const n = count;
  const meanR = sumR / n;
  const meanG = sumG / n;
  const meanB = sumB / n;
  const meanL = sumL / n;
  const meanSat = sumSat / n;
  const span = clamp(percentile(hist, count, 0.95) - percentile(hist, count, 0.05), 0, 1);
  const metrics: PhotoMetrics = {
    meanLuma: meanL,
    contrastSpan: span,
    shadowClip: shadowClip / n,
    highlightClip: highlightClip / n,
    warmthBias: meanR - meanB,
    tintBias: meanG - (meanR + meanB) * 0.5,
    meanSat,
  };
  const exposure = clamp((0.48 - meanL) * 1.15, -0.45, 0.45);
  const contrast = clamp((0.68 - span) * 0.55, -0.2, 0.3);
  const highlights = clamp(-metrics.highlightClip * 0.9, -0.45, 0);
  const shadows = clamp(metrics.shadowClip * 0.8, 0, 0.4);
  let warmth = clamp(-metrics.warmthBias * 0.65, -0.35, 0.35);
  if (metrics.warmthBias > 0.08) warmth = Math.max(warmth, 0);
  const tint = clamp(metrics.tintBias * 0.55, -0.25, 0.25);
  const saturation = clamp((0.32 - meanSat) * 0.35, -0.15, 0.2);
  const exposureForScene = metrics.meanLuma < 0.32 ? Math.min(exposure, 0.12) : exposure;
  const autoAdjust = emptyAdjust();
  autoAdjust.exposure = snapZero(exposureForScene);
  autoAdjust.contrast = snapZero(contrast);
  autoAdjust.highlights = snapZero(highlights);
  autoAdjust.shadows = snapZero(shadows);
  autoAdjust.warmth = snapZero(warmth);
  autoAdjust.tint = snapZero(tint);
  autoAdjust.saturation = snapZero(saturation);
  const recommendedFilters =
    metrics.meanLuma < 0.32 ? ["midnight", "storm", "harbor"]
      : metrics.warmthBias > 0.08 ? ["honey", "golden", "matinee"]
        : metrics.contrastSpan < 0.42 ? ["crisp", "vivid", "daylight"]
          : metrics.meanSat < 0.16 ? ["faded", "fog", "daylight"]
            : ["daylight", "slide", "crisp"];
  return { metrics, autoAdjust, recommendedFilters };
}
