export const CLIP_NONE = 0;
export const CLIP_SHADOW = 1;
export const CLIP_HIGHLIGHT = 2;

export type HistogramReading = {
  red: Int32Array;
  green: Int32Array;
  blue: Int32Array;
  clips: Uint8Array;
  width: number;
  height: number;
};

export function readHistogram(pixels: Uint32Array, width: number, height: number): HistogramReading {
  const red = new Int32Array(256);
  const green = new Int32Array(256);
  const blue = new Int32Array(256);
  const clips = new Uint8Array(pixels.length);
  for (let i = 0; i < pixels.length; i++) {
    const p = pixels[i];
    const r = (p >>> 16) & 255;
    const g = (p >>> 8) & 255;
    const b = p & 255;
    red[r]++;
    green[g]++;
    blue[b]++;
    clips[i] = r === 255 || g === 255 || b === 255 ? CLIP_HIGHLIGHT : r === 0 || g === 0 || b === 0 ? CLIP_SHADOW : CLIP_NONE;
  }
  return { red, green, blue, clips, width, height };
}

export function histogramLabel(reading: HistogramReading) {
  let shadow = false;
  let highlight = false;
  for (const c of reading.clips) {
    if (c === CLIP_SHADOW) shadow = true;
    if (c === CLIP_HIGHLIGHT) highlight = true;
    if (shadow && highlight) break;
  }
  let label = "Histogram";
  if (shadow) label += ". Shadows clipped";
  if (highlight) label += ". Highlights clipped";
  return label;
}
