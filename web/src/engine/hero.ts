import type { Photo } from "./doc.ts";

export type Pixels = Pick<Photo, "width" | "height" | "pixels">;
export type Point = [number, number];

/**
 * Where a face sits in a picture. `x` and `y` are the midpoint between the eyes as fractions of
 * width and height. `span` is the distance between the eyes as a fraction of the shorter side.
 * `angle` is the tilt of the eye line in degrees.
 */
export type FaceFit = { x: number; y: number; span: number; angle: number };

export type Pose = {
  id: string;
  label: string;
  art: string;
  face: FaceFit;
  /** Outline of the opening the face shows through, in fractions of the artwork. */
  opening: Point[];
};

export type Hero = { id: string; name: string; poses: Pose[] };

const W = 768, H = 1024;
// The drawn eyes sit close to the hood, so the photo's eyes are placed a little lower and wider.
function pose(art: string, id: string, label: string, left: Point, right: Point, outline: Point[]): Pose {
  return {
    id, label, art: `/heroes/${art}`,
    face: {
      x: (left[0] + right[0]) / 2 / W,
      y: ((left[1] + right[1]) / 2 + (right[0] - left[0]) * 0.12) / H,
      span: (Math.hypot(right[0] - left[0], right[1] - left[1]) * 1.08) / W,
      angle: 0,
    },
    opening: outline.map(([x, y]) => [x / W, y / H]),
  };
}

export const HEROES: Hero[] = [
  {
    id: "galecrest",
    name: "Galecrest",
    poses: [
      pose("galecrest-stance.webp", "stance", "Stance", [352, 230], [414, 230], [
        [328, 205], [360, 200], [384, 203], [408, 200], [440, 205], [446, 228], [441, 256], [436, 284],
        [420, 306], [400, 322], [384, 326], [368, 322], [348, 306], [332, 284], [327, 256], [322, 228],
      ]),
      pose("galecrest-fly.webp", "fly", "Flying", [342, 313], [428, 313], [
        [306, 290], [345, 280], [384, 264], [423, 280], [463, 290], [467, 330], [462, 362], [458, 404],
        [430, 428], [408, 448], [384, 452], [360, 448], [338, 428], [310, 404], [306, 362], [300, 330],
      ]),
      pose("galecrest-land.webp", "land", "Landing", [351, 225], [410, 225], [
        [328, 206], [358, 202], [381, 205], [404, 202], [434, 206], [438, 226], [432, 250], [429, 280],
        [414, 298], [396, 312], [381, 315], [366, 312], [348, 298], [333, 280], [329, 250], [323, 226],
      ]),
    ],
  },
  {
    id: "cinderhold",
    name: "Cinderhold",
    poses: [
      pose("cinderhold.webp", "stance", "Stance", [356, 199], [416, 198], [
        [326, 202], [348, 176], [369, 173], [390, 171], [411, 173], [432, 176], [454, 182], [453, 218], [450, 235], [446, 253], [441, 270], [432, 285], [420, 298], [406, 308], [389, 312], [373, 308], [360, 297], [349, 284], [341, 269], [335, 253], [331, 236], [327, 219], [326, 202],
      ]),
    ],
  },
  {
    id: "stormwake",
    name: "Stormwake",
    poses: [
      pose("stormwake.webp", "stance", "Stance", [355, 222], [415, 221], [
        [323, 223], [344, 199], [365, 195], [385, 193], [406, 195], [426, 199], [447, 204], [446, 239], [443, 256], [439, 272], [434, 288], [426, 303], [416, 316], [403, 327], [387, 331], [371, 327], [358, 317], [347, 304], [338, 289], [332, 274], [328, 257], [324, 240], [323, 223],
      ]),
    ],
  },
  {
    id: "tidewren",
    name: "Tidewren",
    poses: [
      pose("tidewren.webp", "stance", "Stance", [375, 243], [436, 242], [
        [340, 243], [362, 217], [384, 213], [407, 212], [429, 213], [451, 217], [474, 223], [473, 261], [470, 279], [466, 297], [461, 314], [452, 330], [440, 343], [426, 354], [408, 358], [391, 354], [376, 343], [364, 329], [354, 314], [348, 297], [343, 279], [341, 261], [340, 243],
      ]),
    ],
  },
  {
    id: "cogwarden",
    name: "Cogwarden",
    poses: [
      pose("cogwarden.webp", "stance", "Stance", [354, 216], [415, 216], [
        [324, 217], [345, 186], [366, 182], [387, 181], [408, 182], [429, 186], [451, 191], [450, 233], [447, 251], [444, 268], [438, 286], [429, 301], [418, 315], [403, 325], [386, 328], [369, 324], [356, 314], [345, 300], [337, 285], [331, 268], [327, 251], [325, 234], [324, 217],
      ]),
    ],
  },
  {
    id: "briarveil",
    name: "Briarveil",
    poses: [
      pose("briarveil.webp", "stance", "Stance", [350, 240], [421, 239], [
        [310, 240], [336, 209], [361, 205], [387, 204], [412, 205], [438, 209], [464, 214], [462, 261], [459, 281], [454, 301], [447, 321], [437, 338], [424, 354], [408, 366], [388, 371], [368, 366], [352, 354], [338, 339], [327, 321], [320, 301], [315, 281], [311, 260], [310, 240],
      ]),
    ],
  },
  {
    id: "rimeguard",
    name: "Rimeguard",
    poses: [
      pose("rimeguard.webp", "stance", "Stance", [356, 265], [421, 264], [
        [320, 267], [344, 239], [367, 235], [391, 233], [415, 235], [438, 239], [462, 244], [461, 285], [458, 304], [455, 323], [449, 342], [439, 358], [426, 372], [410, 383], [392, 387], [373, 383], [357, 373], [344, 359], [334, 343], [328, 324], [324, 306], [321, 286], [320, 267],
      ]),
    ],
  },
  {
    id: "duskward",
    name: "Duskward",
    poses: [
      pose("duskward.webp", "stance", "Stance", [356, 232], [405, 232], [
        [328, 232], [346, 213], [363, 209], [381, 208], [398, 209], [416, 213], [433, 219], [433, 246], [431, 260], [428, 274], [423, 288], [416, 300], [407, 311], [396, 320], [383, 324], [369, 320], [357, 312], [347, 301], [340, 289], [335, 276], [331, 261], [329, 247], [328, 232],
      ]),
    ],
  },
  {
    id: "orbitine",
    name: "Orbitine",
    poses: [
      pose("orbitine.webp", "stance", "Stance", [361, 189], [409, 189], [
        [335, 193], [352, 168], [369, 165], [387, 163], [404, 165], [421, 168], [438, 174], [437, 205], [435, 219], [432, 233], [428, 247], [421, 259], [412, 269], [400, 276], [386, 279], [373, 276], [362, 269], [353, 259], [346, 247], [341, 234], [338, 220], [336, 206], [335, 193],
      ]),
    ],
  },
  {
    id: "ziptrail",
    name: "Ziptrail",
    poses: [
      pose("ziptrail.webp", "stance", "Stance", [351, 247], [423, 246], [
        [314, 245], [339, 218], [364, 214], [389, 213], [414, 214], [439, 218], [464, 223], [463, 265], [460, 286], [455, 306], [448, 325], [438, 344], [426, 360], [410, 373], [390, 378], [370, 374], [354, 361], [341, 345], [330, 326], [323, 307], [318, 286], [315, 265], [314, 245],
      ]),
    ],
  },
  {
    id: "cragmoor",
    name: "Cragmoor",
    poses: [
      pose("cragmoor.webp", "stance", "Stance", [358, 216], [414, 215], [
        [329, 216], [349, 193], [369, 189], [389, 188], [409, 189], [429, 193], [449, 198], [448, 230], [445, 247], [442, 263], [436, 278], [428, 293], [417, 305], [405, 315], [389, 320], [374, 315], [361, 305], [351, 293], [343, 279], [337, 264], [333, 248], [330, 232], [329, 216],
      ]),
    ],
  },
  {
    id: "sunmarrow",
    name: "Sunmarrow",
    poses: [
      pose("sunmarrow.webp", "stance", "Stance", [357, 278], [423, 277], [
        [318, 279], [342, 253], [366, 249], [390, 247], [414, 249], [438, 253], [461, 258], [460, 298], [457, 317], [452, 336], [446, 355], [437, 372], [426, 387], [411, 399], [393, 404], [374, 400], [358, 388], [345, 373], [335, 356], [328, 337], [323, 318], [319, 298], [318, 279],
      ]),
    ],
  },
  {
    id: "mothlune",
    name: "Mothlune",
    poses: [
      pose("mothlune.webp", "stance", "Stance", [355, 277], [417, 277], [
        [322, 280], [344, 252], [366, 248], [388, 246], [410, 248], [432, 252], [454, 257], [453, 297], [450, 315], [446, 333], [440, 350], [431, 366], [419, 379], [405, 390], [387, 394], [370, 390], [356, 379], [345, 366], [336, 350], [330, 333], [326, 316], [323, 298], [322, 280],
      ]),
    ],
  },
  {
    id: "runekeeper",
    name: "Runekeeper",
    poses: [
      pose("runekeeper.webp", "stance", "Stance", [355, 230], [415, 229], [
        [322, 230], [344, 207], [365, 203], [387, 201], [408, 203], [430, 207], [451, 212], [450, 246], [448, 264], [444, 281], [438, 297], [429, 312], [417, 325], [403, 335], [386, 339], [370, 335], [356, 325], [345, 312], [336, 297], [330, 281], [326, 264], [323, 247], [322, 230],
      ]),
    ],
  },
  {
    id: "dunestride",
    name: "Dunestride",
    poses: [
      pose("dunestride.webp", "stance", "Stance", [358, 201], [416, 200], [
        [326, 204], [347, 178], [369, 174], [390, 173], [411, 174], [433, 178], [454, 184], [454, 220], [451, 237], [448, 255], [442, 271], [433, 286], [420, 299], [406, 308], [389, 312], [373, 308], [359, 298], [347, 286], [338, 271], [332, 255], [329, 238], [326, 221], [326, 204],
      ]),
    ],
  },
  {
    id: "echowell",
    name: "Echowell",
    poses: [
      pose("echowell.webp", "stance", "Stance", [349, 264], [420, 261], [
        [311, 267], [337, 235], [362, 231], [387, 229], [413, 231], [438, 235], [463, 240], [463, 281], [460, 302], [456, 323], [450, 343], [440, 362], [427, 378], [410, 391], [390, 396], [370, 392], [354, 380], [340, 365], [329, 348], [322, 328], [317, 308], [313, 288], [311, 267],
      ]),
    ],
  },
  {
    id: "ironvale",
    name: "Ironvale",
    poses: [
      pose("ironvale.webp", "stance", "Stance", [361, 273], [420, 272], [
        [333, 275], [353, 243], [374, 239], [394, 238], [415, 239], [435, 243], [455, 249], [454, 289], [451, 306], [446, 322], [441, 338], [432, 353], [422, 366], [409, 376], [393, 380], [378, 376], [365, 366], [355, 353], [347, 339], [342, 323], [337, 307], [334, 291], [333, 275],
      ]),
    ],
  },
  {
    id: "prismara",
    name: "Prismara",
    poses: [
      pose("prismara.webp", "stance", "Stance", [360, 304], [431, 303], [
        [324, 306], [349, 275], [374, 271], [400, 270], [425, 271], [450, 275], [475, 281], [474, 325], [470, 345], [465, 365], [458, 384], [448, 402], [435, 417], [419, 430], [400, 435], [381, 430], [366, 417], [353, 401], [343, 384], [335, 365], [330, 346], [326, 326], [324, 306],
      ]),
    ],
  },
  {
    id: "gearlark",
    name: "Gearlark",
    poses: [
      pose("gearlark.webp", "stance", "Stance", [356, 240], [421, 238], [
        [319, 244], [342, 212], [365, 208], [389, 207], [412, 208], [435, 212], [458, 217], [458, 260], [455, 280], [451, 298], [446, 317], [437, 334], [424, 349], [409, 360], [391, 364], [372, 360], [357, 350], [344, 336], [334, 319], [328, 301], [324, 282], [320, 263], [319, 244],
      ]),
    ],
  },
  {
    id: "deepmere",
    name: "Deepmere",
    poses: [
      pose("deepmere.webp", "stance", "Stance", [349, 308], [442, 307], [
        [301, 309], [334, 266], [366, 262], [399, 261], [432, 262], [464, 266], [497, 272], [495, 335], [491, 362], [484, 388], [476, 414], [462, 437], [445, 458], [424, 474], [398, 480], [373, 474], [353, 457], [336, 437], [323, 414], [314, 388], [307, 362], [303, 336], [301, 309],
      ]),
    ],
  },
  {
    id: "thor",
    name: "Thor",
    poses: [
      pose("thor.webp", "stance", "Stance", [342, 335], [414, 335], [
        [304, 335], [325, 306], [350, 300], [378, 298], [406, 300], [431, 306], [451, 314], [450, 360], [447, 388], [442, 416], [434, 444], [422, 468], [406, 488], [392, 500], [378, 505], [364, 500], [350, 488], [334, 468], [322, 444], [314, 416], [309, 388], [306, 360], [304, 335],
      ]),
    ],
  },
  {
    id: "doomsday",
    name: "Doomsday",
    poses: [
      pose("doomsday.webp", "stance", "Stance", [345, 330], [430, 330], [
        [299, 330], [324, 292], [355, 286], [387, 284], [419, 286], [450, 292], [475, 302], [474, 355], [470, 382], [463, 408], [453, 434], [439, 454], [421, 469], [404, 476], [387, 478], [370, 476], [353, 469], [335, 454], [321, 434], [311, 408], [304, 382], [300, 355], [299, 330],
      ]),
    ],
  },
  {
    id: "captain-america",
    name: "Captain America",
    poses: [
      pose("captain-america.webp", "stance", "Stance", [355, 300], [438, 300], [
        [308, 300], [332, 282], [364, 279], [396, 278], [428, 279], [460, 282], [485, 290], [484, 332], [479, 358], [472, 382], [461, 404], [446, 422], [429, 435], [412, 442], [396, 444], [380, 442], [363, 435], [346, 422], [331, 404], [320, 382], [313, 358], [309, 332], [308, 300],
      ]),
    ],
  },
];

export const SPAN_MIN = 0.04;
export const SPAN_MAX = 0.6;
const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));

/** Starting guess for a typical portrait when no face was found. */
export function defaultFit(): FaceFit {
  return { x: 0.5, y: 0.36, span: 0.16, angle: 0 };
}

export function clampFit(fit: FaceFit): FaceFit {
  return { x: clamp(fit.x, 0, 1), y: clamp(fit.y, 0, 1), span: clamp(fit.span, SPAN_MIN, SPAN_MAX), angle: clamp(fit.angle, -30, 30) };
}

/** Moves the photo under the opening by a drag measured in artwork pixels. */
export function draggedFit(fit: FaceFit, slot: FaceFit, dx: number, dy: number, art: Pixels, photo: Pixels): FaceFit {
  const scale = (fit.span * Math.min(photo.width, photo.height)) / (slot.span * Math.min(art.width, art.height));
  const a = ((fit.angle - slot.angle) * Math.PI) / 180;
  const mx = (dx * Math.cos(a) - dy * Math.sin(a)) * scale;
  const my = (dx * Math.sin(a) + dy * Math.cos(a)) * scale;
  return clampFit({ ...fit, x: fit.x - mx / photo.width, y: fit.y - my / photo.height });
}

/** Square region around the head, in photo pixels, used as the reference sent to the AI model. */
export function headCrop(fit: FaceFit, w: number, h: number) {
  const span = fit.span * Math.min(w, h);
  const side = Math.min(w, h, span * 4.2);
  const left = clamp(fit.x * w - side / 2, 0, w - side);
  const top = clamp(fit.y * h + span * 0.4 - side / 2, 0, h - side);
  return { left, top, side };
}

function inside(poly: Point[], x: number, y: number) {
  let hit = false;
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const [xi, yi] = poly[i], [xj, yj] = poly[j];
    if (yi > y !== yj > y && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) hit = !hit;
  }
  return hit;
}

function boxBlur(src: Float32Array, w: number, h: number, r: number) {
  const tmp = new Float32Array(src.length), out = new Float32Array(src.length);
  const n = 2 * r + 1;
  for (let y = 0; y < h; y++) {
    let s = 0;
    for (let k = -r; k <= r; k++) s += src[y * w + clamp(k, 0, w - 1)];
    for (let x = 0; x < w; x++) {
      tmp[y * w + x] = s / n;
      s += src[y * w + Math.min(w - 1, x + r + 1)] - src[y * w + Math.max(0, x - r)];
    }
  }
  for (let x = 0; x < w; x++) {
    let s = 0;
    for (let k = -r; k <= r; k++) s += tmp[clamp(k, 0, h - 1) * w + x];
    for (let y = 0; y < h; y++) {
      out[y * w + x] = s / n;
      s += tmp[Math.min(h - 1, y + r + 1) * w + x] - tmp[Math.max(0, y - r) * w + x];
    }
  }
  return out;
}

const smooth = (a: number, b: number, v: number) => { const t = clamp((v - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); };
const luma = (r: number, g: number, b: number) => 0.299 * r + 0.587 * g + 0.114 * b;

/**
 * Draws the user's face into the pose's opening with a comic finish:
 * flattened tones, ink lines along features, and halftone dots in the shadows.
 */
export function composeHero(art: Pixels, photo: Pixels, slot: Pose, fit: FaceFit): Uint32Array {
  const out = art.pixels.slice();
  const poly: Point[] = slot.opening.map(([x, y]) => [x * art.width, y * art.height]);
  const artSpan = slot.face.span * Math.min(art.width, art.height);
  const pad = Math.ceil(artSpan * 0.3);
  const x0 = Math.max(0, Math.floor(Math.min(...poly.map((p) => p[0]))) - pad);
  const y0 = Math.max(0, Math.floor(Math.min(...poly.map((p) => p[1]))) - pad);
  const w = Math.min(art.width, Math.ceil(Math.max(...poly.map((p) => p[0]))) + pad) - x0;
  const h = Math.min(art.height, Math.ceil(Math.max(...poly.map((p) => p[1]))) + pad) - y0;
  const n = w * h;

  const photoSpan = fit.span * Math.min(photo.width, photo.height);
  const scale = photoSpan / artSpan;
  const a = ((fit.angle - slot.face.angle) * Math.PI) / 180;
  const cos = Math.cos(a), sin = Math.sin(a);
  const ax = slot.face.x * art.width, ay = slot.face.y * art.height;
  const px = fit.x * photo.width, py = fit.y * photo.height;

  const ch = [new Float32Array(n), new Float32Array(n), new Float32Array(n)];
  const mask = new Float32Array(n);
  const taps = clamp(Math.ceil(scale), 1, 4);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      mask[i] = inside(poly, x0 + x + 0.5, y0 + y + 0.5) ? 1 : 0;
      for (let t = 0; t < taps * taps; t++) {
        const dx = x0 + x + ((t % taps) + 0.5) / taps - ax;
        const dy = y0 + y + (Math.floor(t / taps) + 0.5) / taps - ay;
        const sx = clamp(px + (dx * cos - dy * sin) * scale - 0.5, 0, photo.width - 1);
        const sy = clamp(py + (dx * sin + dy * cos) * scale - 0.5, 0, photo.height - 1);
        const ix = Math.floor(sx), iy = Math.floor(sy);
        const jx = Math.min(photo.width - 1, ix + 1), jy = Math.min(photo.height - 1, iy + 1);
        const fx = sx - ix, fy = sy - iy;
        const p00 = photo.pixels[iy * photo.width + ix], p10 = photo.pixels[iy * photo.width + jx];
        const p01 = photo.pixels[jy * photo.width + ix], p11 = photo.pixels[jy * photo.width + jx];
        for (let c = 0; c < 3; c++) {
          const s = 16 - c * 8;
          const top = ((p00 >>> s) & 255) * (1 - fx) + ((p10 >>> s) & 255) * fx;
          const bot = ((p01 >>> s) & 255) * (1 - fx) + ((p11 >>> s) & 255) * fx;
          ch[c][i] += (top * (1 - fy) + bot * fy) / (taps * taps);
        }
      }
    }
  }

  // Measure the face and the artwork's own face so lighting can be evened out.
  const mean = [0, 0, 0], artMean = [0, 0, 0];
  let count = 0, artCount = 0;
  const hist = new Float32Array(256);
  for (let i = 0; i < n; i++) {
    if (!mask[i]) continue;
    count++;
    for (let c = 0; c < 3; c++) mean[c] += ch[c][i];
    hist[Math.round(luma(ch[0][i], ch[1][i], ch[2][i]))]++;
    const p = art.pixels[(y0 + Math.floor(i / w)) * art.width + x0 + (i % w)];
    const r = (p >>> 16) & 255, g = (p >>> 8) & 255, b = p & 255;
    if (luma(r, g, b) > 110) { artMean[0] += r; artMean[1] += g; artMean[2] += b; artCount++; }
  }
  if (!count) return out;
  for (let c = 0; c < 3; c++) { mean[c] /= count; artMean[c] = artCount ? artMean[c] / artCount : mean[c]; }
  const pct = (q: number) => { let s = 0; for (let v = 0; v < 256; v++) { s += hist[v]; if (s >= q * count) return v; } return 255; };
  const lo = pct(0.03), mid = Math.max(8, pct(0.6)), hi = Math.max(mid + 8, pct(0.98));

  // Keep the person's skin tone, lifting only very dark or very bright exposures part of the way.
  const target = mid + (clamp(mid, 120, 200) - mid) * 0.8 + (165 - clamp(mid, 120, 200)) * 0.25;
  const gain = target / mid;
  const meanL = Math.max(1, luma(mean[0], mean[1], mean[2]));
  const artL = Math.max(1, luma(artMean[0], artMean[1], artMean[2]));
  const tint = mean.map((m, c) => 1 + (clamp((artMean[c] / artL) / Math.max(0.2, m / meanL), 0.8, 1.25) - 1) * 0.35);

  const r1 = Math.max(1, Math.round(artSpan / 60));
  const soft = ch.map((c) => boxBlur(c, w, h, r1));
  const L = new Float32Array(n);
  for (let i = 0; i < n; i++) L[i] = luma(soft[0][i], soft[1][i], soft[2][i]);
  const wide = boxBlur(boxBlur(L, w, h, Math.round(artSpan / 14) || 1), w, h, Math.round(artSpan / 14) || 1);
  const edge = boxBlur(mask, w, h, r1);
  const inner = boxBlur(boxBlur(mask, w, h, Math.max(2, Math.round(artSpan / 10))), w, h, Math.max(2, Math.round(artSpan / 10)));
  const range = Math.max(40, hi - lo);
  const cell = Math.max(3, artSpan / 14);

  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      const alpha = edge[i];
      if (alpha <= 0.001) continue;
      const l = L[i];
      // Relative tone: 0 at the darkest features, 0.6 at typical skin, 1 at highlights.
      const t = l < mid ? 0.6 * clamp((l - lo) / Math.max(8, mid - lo), 0, 1) : 0.6 + 0.4 * clamp((l - mid) / (hi - mid), 0, 1);
      // Soft cel bands.
      const bands = t * 5;
      const band = (Math.floor(bands) + smooth(0.35, 0.65, bands - Math.floor(bands))) / 5;
      const shaped = t + (band - t) * 0.6;
      const level = shaped < 0.6 ? (lo + (shaped / 0.6) * (mid - lo)) : mid + ((shaped - 0.6) / 0.4) * (hi - mid);
      const k = (gain * (level + 4)) / (l + 4);
      const base = l * k;
      const rgb = [0, 1, 2].map((c) => {
        const v = soft[c][i] * k;
        return (base + (v - base) * 1.35) * tint[c];
      });
      // Ink where a feature is darker than its surroundings.
      const dip = (wide[i] - l) / range;
      let ink = smooth(0.07, 0.17, dip) * 0.85;
      ink = Math.max(ink, (1 - smooth(0.0, 0.1, t)) * 0.55);
      // Halftone dots in the mid shadows.
      const shade = 1 - smooth(0.15, 0.4, t);
      if (shade > 0) {
        const u = ((x + y) * 0.7071) / cell, v = ((x - y) * 0.7071) / cell;
        const d = Math.hypot(u - Math.round(u), v - Math.round(v));
        ink = Math.max(ink, (1 - smooth(shade * 0.4 - 0.08, shade * 0.4 + 0.08, d)) * 0.25 * shade);
      }
      const rim = 0.82 + 0.18 * smooth(0.5, 0.95, inner[i]);
      const o = (y0 + y) * art.width + x0 + x;
      const p = art.pixels[o];
      let packed = 255 << 24;
      for (let c = 0; c < 3; c++) {
        const s = 16 - c * 8;
        const v = clamp(rgb[c] * rim, 0, 255) * (1 - ink) + (c === 2 ? 22 : 16) * ink;
        const under = (p >>> s) & 255;
        packed |= Math.round(under + (v - under) * alpha) << s;
      }
      out[o] = packed >>> 0;
    }
  }
  return out;
}
