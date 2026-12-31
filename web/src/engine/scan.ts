export type ScanMode = "original" | "color" | "grayscale" | "bw";

export interface Point {
  x: number;
  y: number;
}

/** Four corners in normalized 0..1 source coordinates: topLeft, topRight, bottomRight, bottomLeft. */
export type Quad = [Point, Point, Point, Point];

export const DEFAULT_QUAD: Quad = [
  { x: 0.05, y: 0.05 },
  { x: 0.95, y: 0.05 },
  { x: 0.95, y: 0.95 },
  { x: 0.05, y: 0.95 },
];

export const SCAN_MODES: { id: ScanMode; label: string }[] = [
  { id: "original", label: "Original" },
  { id: "color", label: "Colour" },
  { id: "grayscale", label: "Greyscale" },
  { id: "bw", label: "Black & white" },
];

function clamp(v: number, lo: number, hi: number): number {
  return v < lo ? lo : v > hi ? hi : v;
}

function clampByte(v: number): number {
  return v < 0 ? 0 : v > 255 ? 255 : Math.round(v);
}

/** Orders 4 arbitrary points clockwise starting from top-left. */
export function orderQuad(pts: readonly Point[]): Quad {
  if (pts.length !== 4) return DEFAULT_QUAD.map((p) => ({ ...p })) as Quad;
  const sumSorted = [...pts].sort((a, b) => (a.x + a.y) - (b.x + b.y));
  const diffSorted = [...pts].sort((a, b) => (a.y - a.x) - (b.y - b.x));
  const tl = sumSorted[0];
  const br = sumSorted[3];
  const tr = diffSorted[0];
  const bl = diffSorted[3];
  return [
    { x: clamp(tl.x, 0, 1), y: clamp(tl.y, 0, 1) },
    { x: clamp(tr.x, 0, 1), y: clamp(tr.y, 0, 1) },
    { x: clamp(br.x, 0, 1), y: clamp(br.y, 0, 1) },
    { x: clamp(bl.x, 0, 1), y: clamp(bl.y, 0, 1) },
  ];
}

function quadArea(q: Quad): number {
  let area = 0;
  for (let i = 0; i < 4; i++) {
    const a = q[i];
    const b = q[(i + 1) % 4];
    area += a.x * b.y - b.x * a.y;
  }
  return Math.abs(area) * 0.5;
}

function isConvex(q: Quad): boolean {
  let sign = 0;
  for (let i = 0; i < 4; i++) {
    const a = q[i];
    const b = q[(i + 1) % 4];
    const c = q[(i + 2) % 4];
    const cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x);
    if (Math.abs(cross) < 1e-6) return false;
    const s = cross > 0 ? 1 : -1;
    if (sign === 0) sign = s;
    else if (sign !== s) return false;
  }
  return true;
}

/**
 * Detects a document quadrilateral in ARGB pixels.
 * Falls back to DEFAULT_QUAD if no clear page boundary is found.
 */
export function detectDocumentQuad(pixels: Uint32Array, w: number, h: number): Quad {
  if (w < 16 || h < 16) return DEFAULT_QUAD.map((p) => ({ ...p })) as Quad;

  const maxSide = 320;
  const scale = Math.min(1, maxSide / Math.max(w, h));
  const dw = Math.max(16, Math.round(w * scale));
  const dh = Math.max(16, Math.round(h * scale));

  // Downscale to luma
  const luma = new Float32Array(dw * dh);
  for (let y = 0; y < dh; y++) {
    const sy = Math.min(h - 1, Math.floor((y + 0.5) * h / dh));
    for (let x = 0; x < dw; x++) {
      const sx = Math.min(w - 1, Math.floor((x + 0.5) * w / dw));
      const p = pixels[sy * w + sx];
      const r = (p >>> 16) & 255;
      const g = (p >>> 8) & 255;
      const b = p & 255;
      luma[y * dw + x] = 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
  }

  // Separable Gaussian blur (kernel [1, 4, 6, 4, 1] / 16)
  const tmp = new Float32Array(dw * dh);
  const blur = new Float32Array(dw * dh);
  const k = [1, 4, 6, 4, 1];
  for (let y = 0; y < dh; y++) {
    for (let x = 0; x < dw; x++) {
      let s = 0;
      for (let i = -2; i <= 2; i++) {
        s += luma[y * dw + clamp(x + i, 0, dw - 1)] * k[i + 2];
      }
      tmp[y * dw + x] = s / 16;
    }
  }
  for (let y = 0; y < dh; y++) {
    for (let x = 0; x < dw; x++) {
      let s = 0;
      for (let i = -2; i <= 2; i++) {
        s += tmp[clamp(y + i, 0, dh - 1) * dw + x] * k[i + 2];
      }
      blur[y * dw + x] = s / 16;
    }
  }

  // Sobel gradient magnitude
  const grad = new Float32Array(dw * dh);
  let sumGrad = 0;
  let maxGrad = 0;
  for (let y = 1; y < dh - 1; y++) {
    for (let x = 1; x < dw - 1; x++) {
      const gx =
        -blur[(y - 1) * dw + (x - 1)] + blur[(y - 1) * dw + (x + 1)]
        - 2 * blur[y * dw + (x - 1)] + 2 * blur[y * dw + (x + 1)]
        - blur[(y + 1) * dw + (x - 1)] + blur[(y + 1) * dw + (x + 1)];
      const gy =
        -blur[(y - 1) * dw + (x - 1)] - 2 * blur[(y - 1) * dw + x] - blur[(y - 1) * dw + (x + 1)]
        + blur[(y + 1) * dw + (x - 1)] + 2 * blur[(y + 1) * dw + x] + blur[(y + 1) * dw + (x + 1)];
      const mag = Math.hypot(gx, gy);
      grad[y * dw + x] = mag;
      sumGrad += mag;
      if (mag > maxGrad) maxGrad = mag;
    }
  }

  if (maxGrad < 25) return DEFAULT_QUAD.map((p) => ({ ...p })) as Quad;

  const meanGrad = sumGrad / ((dw - 2) * (dh - 2));
  const thresh = Math.max(meanGrad * 2.5, maxGrad * 0.28, 30);

  // Track extremal corners among strong edge pixels (ignoring 2px border)
  let minSum = Infinity, maxSum = -Infinity;
  let minDiff = Infinity, maxDiff = -Infinity;
  let tl: Point | null = null, br: Point | null = null;
  let tr: Point | null = null, bl: Point | null = null;
  let edgeCount = 0;

  for (let y = 2; y < dh - 2; y++) {
    for (let x = 2; x < dw - 2; x++) {
      if (grad[y * dw + x] < thresh) continue;
      edgeCount++;
      const s = x + y;
      const d = y - x;
      if (s < minSum) { minSum = s; tl = { x: x / dw, y: y / dh }; }
      if (s > maxSum) { maxSum = s; br = { x: x / dw, y: y / dh }; }
      if (d < minDiff) { minDiff = d; tr = { x: x / dw, y: y / dh }; }
      if (d > maxDiff) { maxDiff = d; bl = { x: x / dw, y: y / dh }; }
    }
  }

  if (edgeCount < 20 || !tl || !tr || !br || !bl) {
    return DEFAULT_QUAD.map((p) => ({ ...p })) as Quad;
  }

  const candidate = orderQuad([tl, tr, br, bl]);
  const area = quadArea(candidate);
  if (area < 0.15 || area > 0.99 || !isConvex(candidate)) {
    return DEFAULT_QUAD.map((p) => ({ ...p })) as Quad;
  }
  return candidate;
}

/**
 * Solves 8x8 linear system Ax = b via Gaussian elimination with partial pivoting.
 */
function solve8x8(A: number[][], b: number[]): number[] | null {
  const n = 8;
  const M = A.map((row, i) => [...row, b[i]]);
  for (let col = 0; col < n; col++) {
    let pivot = col;
    for (let row = col + 1; row < n; row++) {
      if (Math.abs(M[row][col]) > Math.abs(M[pivot][col])) pivot = row;
    }
    if (Math.abs(M[pivot][col]) < 1e-10) return null;
    [M[col], M[pivot]] = [M[pivot], M[col]];
    const div = M[col][col];
    for (let j = col; j <= n; j++) M[col][j] /= div;
    for (let row = 0; row < n; row++) {
      if (row === col) continue;
      const factor = M[row][col];
      for (let j = col; j <= n; j++) M[row][j] -= factor * M[col][j];
    }
  }
  return M.map((row) => row[n]);
}

/**
 * Computes 3x3 homography mapping destination (0..outW, 0..outH) to source pixel coordinates.
 */
function computeHomography(outW: number, outH: number, src: [Point, Point, Point, Point]): number[] | null {
  const dst: [Point, Point, Point, Point] = [
    { x: 0, y: 0 },
    { x: outW, y: 0 },
    { x: outW, y: outH },
    { x: 0, y: outH },
  ];
  const A: number[][] = [];
  const b: number[] = [];
  for (let i = 0; i < 4; i++) {
    const { x: u, y: v } = dst[i];
    const { x, y } = src[i];
    A.push([u, v, 1, 0, 0, 0, -x * u, -x * v]);
    b.push(x);
    A.push([0, 0, 0, u, v, 1, -y * u, -y * v]);
    b.push(y);
  }
  const h = solve8x8(A, b);
  return h ? [...h, 1] : null;
}

/**
 * Perspective-warps the quad region of ARGB pixels into an upright rectangle at full resolution.
 */
export function warpPerspective(
  pixels: Uint32Array,
  w: number,
  h: number,
  quad: Quad,
): { pixels: Uint32Array; width: number; height: number } {
  const q = orderQuad(quad);
  const src: [Point, Point, Point, Point] = [
    { x: q[0].x * (w - 1), y: q[0].y * (h - 1) },
    { x: q[1].x * (w - 1), y: q[1].y * (h - 1) },
    { x: q[2].x * (w - 1), y: q[2].y * (h - 1) },
    { x: q[3].x * (w - 1), y: q[3].y * (h - 1) },
  ];

  const topW = Math.hypot(src[1].x - src[0].x, src[1].y - src[0].y);
  const botW = Math.hypot(src[2].x - src[3].x, src[2].y - src[3].y);
  const leftH = Math.hypot(src[3].x - src[0].x, src[3].y - src[0].y);
  const rightH = Math.hypot(src[2].x - src[1].x, src[2].y - src[1].y);

  const outW = Math.max(2, Math.round((topW + botW) * 0.5));
  const outH = Math.max(2, Math.round((leftH + rightH) * 0.5));

  const H = computeHomography(outW - 1, outH - 1, src);
  if (!H) return { pixels: new Uint32Array(pixels), width: w, height: h };

  const out = new Uint32Array(outW * outH);
  for (let y = 0; y < outH; y++) {
    for (let x = 0; x < outW; x++) {
      const denom = H[6] * x + H[7] * y + H[8];
      const sx = clamp((H[0] * x + H[1] * y + H[2]) / denom, 0, w - 1);
      const sy = clamp((H[3] * x + H[4] * y + H[5]) / denom, 0, h - 1);

      const x0 = Math.floor(sx);
      const y0 = Math.floor(sy);
      const x1 = Math.min(w - 1, x0 + 1);
      const y1 = Math.min(h - 1, y0 + 1);
      const fx = sx - x0;
      const fy = sy - y0;

      const p00 = pixels[y0 * w + x0];
      const p10 = pixels[y0 * w + x1];
      const p01 = pixels[y1 * w + x0];
      const p11 = pixels[y1 * w + x1];

      const w00 = (1 - fx) * (1 - fy);
      const w10 = fx * (1 - fy);
      const w01 = (1 - fx) * fy;
      const w11 = fx * fy;

      const r = ((p00 >>> 16) & 255) * w00 + ((p10 >>> 16) & 255) * w10 + ((p01 >>> 16) & 255) * w01 + ((p11 >>> 16) & 255) * w11;
      const g = ((p00 >>> 8) & 255) * w00 + ((p10 >>> 8) & 255) * w10 + ((p01 >>> 8) & 255) * w01 + ((p11 >>> 8) & 255) * w11;
      const b = (p00 & 255) * w00 + (p10 & 255) * w10 + (p01 & 255) * w01 + (p11 & 255) * w11;

      out[y * outW + x] = ((255 << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b)) >>> 0;
    }
  }
  return { pixels: out, width: outW, height: outH };
}

/** Rotates ARGB pixels clockwise by `turns` 90-degree steps. */
export function rotatePixels(
  pixels: Uint32Array,
  w: number,
  h: number,
  turns: number,
): { pixels: Uint32Array; width: number; height: number } {
  const t = ((turns % 4) + 4) % 4;
  if (t === 0) return { pixels: new Uint32Array(pixels), width: w, height: h };
  const outW = t % 2 === 1 ? h : w;
  const outH = t % 2 === 1 ? w : h;
  const out = new Uint32Array(outW * outH);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let nx = x;
      let ny = y;
      if (t === 1) { nx = h - 1 - y; ny = x; }
      else if (t === 2) { nx = w - 1 - x; ny = h - 1 - y; }
      else if (t === 3) { nx = y; ny = w - 1 - x; }
      out[ny * outW + nx] = pixels[y * w + x];
    }
  }
  return { pixels: out, width: outW, height: outH };
}

/** Builds a 2D integral image of a Float32Array for O(1) box sums. */
function buildIntegral(src: Float32Array, w: number, h: number): Float64Array {
  const stride = w + 1;
  const int = new Float64Array(stride * (h + 1));
  for (let y = 0; y < h; y++) {
    let rowSum = 0;
    for (let x = 0; x < w; x++) {
      rowSum += src[y * w + x];
      int[(y + 1) * stride + (x + 1)] = int[y * stride + (x + 1)] + rowSum;
    }
  }
  return int;
}

function boxMean(int: Float64Array, w: number, h: number, x: number, y: number, r: number): number {
  const stride = w + 1;
  const x0 = Math.max(0, x - r);
  const y0 = Math.max(0, y - r);
  const x1 = Math.min(w - 1, x + r);
  const y1 = Math.min(h - 1, y + r);
  const area = (x1 - x0 + 1) * (y1 - y0 + 1);
  const sum =
    int[(y1 + 1) * stride + (x1 + 1)]
    - int[y0 * stride + (x1 + 1)]
    - int[(y1 + 1) * stride + x0]
    + int[y0 * stride + x0];
  return sum / area;
}

/**
 * Applies a document clean-up mode to ARGB pixels.
 * Preview and full-resolution export both run through this function.
 */
export function applyScanMode(pixels: Uint32Array, w: number, h: number, mode: ScanMode): Uint32Array {
  if (mode === "original") return new Uint32Array(pixels);

  const n = w * h;
  const luma = new Float32Array(n);
  for (let i = 0; i < n; i++) {
    const p = pixels[i];
    luma[i] = 0.2126 * ((p >>> 16) & 255) + 0.7152 * ((p >>> 8) & 255) + 0.0722 * (p & 255);
  }

  const integral = buildIntegral(luma, w, h);
  const bgRadius = Math.max(8, Math.round(Math.min(w, h) / 14));
  const out = new Uint32Array(n);

  if (mode === "color") {
    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        const i = y * w + x;
        const bg = Math.max(32, boxMean(integral, w, h, x, y, bgRadius));
        const gain = Math.min(2.4, 245 / bg);
        const p = pixels[i];
        let r = ((p >>> 16) & 255) * gain;
        let g = ((p >>> 8) & 255) * gain;
        let b = (p & 255) * gain;

        // Mild S-curve contrast around paper white
        const l = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        const c = (l - 128) * 1.18 + 132;
        const ratio = l > 1 ? c / l : 1;
        r *= ratio;
        g *= ratio;
        b *= ratio;

        // Gentle saturation lift so coloured ink/stamps pop
        const avg = (r + g + b) / 3;
        r = avg + (r - avg) * 1.15;
        g = avg + (g - avg) * 1.15;
        b = avg + (b - avg) * 1.15;

        out[i] = ((255 << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b)) >>> 0;
      }
    }
    return out;
  }

  if (mode === "grayscale") {
    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        const i = y * w + x;
        const bg = Math.max(32, boxMean(integral, w, h, x, y, bgRadius));
        const norm = (luma[i] / bg) * 245;
        const stretched = (norm - 128) * 1.32 + 136;
        const v = clampByte(stretched);
        out[i] = ((255 << 24) | (v << 16) | (v << 8) | v) >>> 0;
      }
    }
    return out;
  }

  // Black & white: adaptive local threshold with smooth anti-aliased transition
  const bwRadius = Math.max(6, Math.round(Math.min(w, h) / 24));
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      const localMean = boxMean(integral, w, h, x, y, bwRadius);
      const threshold = localMean * 0.88;
      const diff = luma[i] - threshold;
      // Smooth 14-level transition for anti-aliased crisp text
      const t = clamp((diff + 7) / 14, 0, 1);
      const v = clampByte(t * 255);
      out[i] = ((255 << 24) | (v << 16) | (v << 8) | v) >>> 0;
    }
  }
  return out;
}
