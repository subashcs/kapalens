import { FILTER_BY_ID, STRAIGHT, type BlendId, type EffectId, type Hsl, type Look, type Pt } from "./look.ts";
import { coverage, hasLocalGrade, localLook, type Mask } from "./mask.ts";

const PI = 3.1415927;

function clamp(v: number) {
  return v < 0 ? 0 : v > 1 ? 1 : v;
}
function luma(r: number, g: number, b: number) {
  return 0.299 * r + 0.587 * g + 0.114 * b;
}
function lumaP(p: number) {
  return (((p >>> 16) & 255) * 0.299 + ((p >>> 8) & 255) * 0.587 + (p & 255) * 0.114) / 255;
}
function pack(r: number, g: number, b: number) {
  return ((255 << 24) | ((clamp(r) * 255 + 0.5) | 0) << 16 | ((clamp(g) * 255 + 0.5) | 0) << 8 | ((clamp(b) * 255 + 0.5) | 0)) >>> 0;
}
function join(r: number, g: number, b: number) {
  return ((255 << 24) | (r & 0xff0000) | (g & 0xff00) | (b & 0xff)) >>> 0;
}
function read(lut: Float32Array, v: number) {
  const p = clamp(v) * 255;
  const i = Math.min(p | 0, 254);
  return lut[i] + (lut[i + 1] - lut[i]) * (p - i);
}
function smoothstep(a: number, b: number, v: number) {
  const t = clamp((v - a) / (b - a));
  return t * t * (3 - 2 * t);
}
function noise(x: number, y: number) {
  let n = (Math.imul(x, 374761393) + Math.imul(y, 668265263)) | 0;
  n = Math.imul(n ^ (n >>> 13), 1274126177);
  return ((n ^ (n >>> 16)) & 0xffff) / 65535;
}
function smoothNoise(x: number, y: number) {
  const i = Math.floor(x);
  const j = Math.floor(y);
  const u = x - i;
  const v = y - j;
  const a = noise(i, j) + (noise(i + 1, j) - noise(i, j)) * u;
  const b = noise(i, j + 1) + (noise(i + 1, j + 1) - noise(i, j + 1)) * u;
  return a + (b - a) * v;
}
function glow(x: number, y: number, sx: number, sy: number) {
  return Math.exp(-(x * x / (sx * sx) + y * y / (sy * sy)));
}
function screen(a: number, b: number) {
  return 1 - (1 - a) * (1 - clamp(b));
}

function channelLut(low: number, high: number, mid: number, contrast: number) {
  const lut = new Float32Array(256);
  for (let i = 0; i < 256; i++) {
    const x = i / 255;
    const s = x * x * (3 - 2 * x);
    const v = x + (s - x) * (contrast - 1) * 2 + mid * 4 * x * (1 - x);
    lut[i] = low + clamp(v) * (high - low);
  }
  return lut;
}

export function curveLut(points: Pt[]): Float32Array {
  const p = [...points].sort((a, b) => a.x - b.x);
  const n = p.length;
  if (n === 1) return new Float32Array(256).fill(p[0].y);
  const d = new Float32Array(n - 1);
  for (let i = 0; i < n - 1; i++) d[i] = (p[i + 1].y - p[i].y) / Math.max(p[i + 1].x - p[i].x, 1e-4);
  const m = new Float32Array(n);
  for (let i = 0; i < n; i++) {
    if (i === 0) m[i] = d[0];
    else if (i === n - 1) m[i] = d[n - 2];
    else m[i] = d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2;
  }
  for (let i = 0; i < n - 1; i++) {
    if (d[i] === 0) {
      m[i] = 0;
      m[i + 1] = 0;
      continue;
    }
    const a = m[i] / d[i];
    const b = m[i + 1] / d[i];
    const s = a * a + b * b;
    if (s > 9) {
      const t = 3 / Math.sqrt(s);
      m[i] = t * a * d[i];
      m[i + 1] = t * b * d[i];
    }
  }
  const lut = new Float32Array(256);
  for (let k = 0; k < 256; k++) {
    const x = k / 255;
    if (x <= p[0].x) {
      lut[k] = p[0].y;
      continue;
    }
    if (x >= p[n - 1].x) {
      lut[k] = p[n - 1].y;
      continue;
    }
    let i = 0;
    for (let t = 0; t < n - 1; t++) if (p[t].x <= x) i = t;
    const step = Math.max(p[i + 1].x - p[i].x, 1e-4);
    const t = (x - p[i].x) / step;
    const t2 = t * t;
    const t3 = t2 * t;
    lut[k] = clamp(
      (2 * t3 - 3 * t2 + 1) * p[i].y + (t3 - 2 * t2 + t) * step * m[i] +
        (3 * t2 - 2 * t3) * p[i + 1].y + (t3 - t2) * step * m[i + 1],
    );
  }
  return lut;
}

function blend(a: number, b: number, mode: BlendId) {
  if (mode === "screen") return 1 - (1 - a) * (1 - b);
  if (mode === "lighten") return Math.max(a, b);
  if (mode === "multiply") return a * b;
  return a < 0.5 ? 2 * a * b : 1 - 2 * (1 - a) * (1 - b);
}

function shiftBands(c: Float32Array, hsl: Hsl[]) {
  const hi = Math.max(c[0], c[1], c[2]);
  const lo = Math.min(c[0], c[1], c[2]);
  const chroma = hi - lo;
  if (chroma < 0.004) return;
  let hue = hi === c[0] ? 60 * ((c[1] - c[2]) / chroma) : hi === c[1] ? 60 * ((c[2] - c[0]) / chroma + 2) : 60 * ((c[0] - c[1]) / chroma + 4);
  if (hue < 0) hue += 360;
  const bands = [0, 30, 58, 115, 178, 222, 272, 318];
  let i = bands.length - 1;
  while (bands[i] > hue) i--;
  const j = (i + 1) % bands.length;
  const end = j === 0 ? 360 : bands[j];
  const t = (hue - bands[i]) / (end - bands[i]);
  const a = hsl[i];
  const b = hsl[j];
  const dh = a.hue + (b.hue - a.hue) * t;
  const ds = a.sat + (b.sat - a.sat) * t;
  const dl = a.lum + (b.lum - a.lum) * t;
  if (dh === 0 && ds === 0 && dl === 0) return;
  let l = (hi + lo) / 2;
  const room = 1 - Math.abs(2 * l - 1);
  const s0 = room < 0.001 ? 0 : Math.min(chroma / room, 1);
  const s = clamp(s0 * (1 + ds));
  l = clamp(l + dl * 0.3 * Math.min(1, chroma * 2));
  const h = ((hue + dh * 30 + 360) % 360) / 60;
  const ch = (1 - Math.abs(2 * l - 1)) * s;
  const x = ch * (1 - Math.abs((h % 2) - 1));
  const m = l - ch / 2;
  let r = 0, g = 0, bl = 0;
  switch (h | 0) {
    case 0: r = ch; g = x; break;
    case 1: r = x; g = ch; break;
    case 2: g = ch; bl = x; break;
    case 3: g = x; bl = ch; break;
    case 4: r = x; bl = ch; break;
    default: r = ch; bl = x;
  }
  c[0] = r + m;
  c[1] = g + m;
  c[2] = bl + m;
}

function sameCurve(points: Pt[]) {
  return points.length === 2 && points[0].x === STRAIGHT[0].x && points[0].y === STRAIGHT[0].y && points[1].x === STRAIGHT[1].x && points[1].y === STRAIGHT[1].y;
}

function grade(src: Uint32Array, out: Uint32Array, w: number, h: number, look: Look, overlay: Uint32Array | null) {
  const f = FILTER_BY_ID[look.filter] ?? FILTER_BY_ID.none;
  const filterOn = f.id !== "none" && look.strength > 0;
  const fr = channelLut(f.low.r, f.high.r, f.mid.r, f.contrast);
  const fg = channelLut(f.low.g, f.high.g, f.mid.g, f.contrast);
  const fb = channelLut(f.low.b, f.high.b, f.mid.b, f.contrast);
  const a = look.adjust;
  const adjustOn = Object.values(a).some((v) => v !== 0);
  const gain = 2 ** (a.exposure * 1.5);
  const con = 1 + a.contrast * (a.contrast > 0 ? 0.8 : 0.6);
  const hi = a.highlights * (a.highlights > 0 ? 0.14 : 0.3);
  const sh = a.shadows * (a.shadows > 0 ? 0.3 : 0.14);
  const warm = a.warmth * 0.18;
  const tint = a.tint;
  const sat = 1 + a.saturation;
  const fade = a.fade;
  const hslOn = look.hsl.some((x) => x.hue !== 0 || x.sat !== 0 || x.lum !== 0);
  const curvesOn = look.curves.some((c) => !sameCurve(c));
  const all = curveLut(look.curves[0]);
  const cr = curveLut(look.curves[1]);
  const cg = curveLut(look.curves[2]);
  const cb = curveLut(look.curves[3]);
  const mix = overlay ? look.blendAmount : 0;
  const c = new Float32Array(3);
  for (let i = 0; i < w * h; i++) {
    const p = src[i];
    let r = ((p >>> 16) & 255) / 255;
    let g = ((p >>> 8) & 255) / 255;
    let b = (p & 255) / 255;
    if (filterOn) {
      const l = luma(r, g, b);
      const dark = (1 - l) * (1 - l);
      const lit = l * l;
      const nr = read(fr, l + (r - l) * f.sat) + f.shade.r * dark + f.light.r * lit;
      const ng = read(fg, l + (g - l) * f.sat) + f.shade.g * dark + f.light.g * lit;
      const nb = read(fb, l + (b - l) * f.sat) + f.shade.b * dark + f.light.b * lit;
      r = clamp(r + (nr - r) * look.strength);
      g = clamp(g + (ng - g) * look.strength);
      b = clamp(b + (nb - b) * look.strength);
    }
    if (adjustOn) {
      r *= gain * (1 + warm + tint * 0.05);
      g *= gain * (1 - tint * 0.12);
      b *= gain * (1 - warm + tint * 0.05);
      const l0 = clamp(luma(r, g, b));
      if (l0 > 0.001 && (hi !== 0 || sh !== 0)) {
        const d = sh * 6.75 * l0 * (1 - l0) * (1 - l0) + hi * 6.75 * l0 * l0 * (1 - l0);
        const k = (l0 + d) / l0;
        r *= k; g *= k; b *= k;
      }
      r = (r - 0.5) * con + 0.5;
      g = (g - 0.5) * con + 0.5;
      b = (b - 0.5) * con + 0.5;
      const l = luma(r, g, b);
      r = l + (r - l) * sat;
      g = l + (g - l) * sat;
      b = l + (b - l) * sat;
      const scale = 1 - 0.28 * fade;
      const lift = 0.16 * fade;
      r = clamp(r * scale + lift);
      g = clamp(g * scale + lift);
      b = clamp(b * scale + lift);
    }
    if (hslOn) {
      c[0] = r; c[1] = g; c[2] = b;
      shiftBands(c, look.hsl);
      r = c[0]; g = c[1]; b = c[2];
    }
    if (curvesOn) {
      r = read(cr, read(all, r));
      g = read(cg, read(all, g));
      b = read(cb, read(all, b));
    }
    if (overlay && mix > 0) {
      const o = overlay[i];
      r += (blend(r, ((o >>> 16) & 255) / 255, look.blend) - r) * mix;
      g += (blend(g, ((o >>> 8) & 255) / 255, look.blend) - g) * mix;
      b += (blend(b, (o & 255) / 255, look.blend) - b) * mix;
    }
    out[i] = pack(r, g, b);
  }
}

function mixPx(from: number, to: number, a: number) {
  if (a >= 1) return to;
  const r = ((from >>> 16) & 255) + ((((to >>> 16) & 255) - ((from >>> 16) & 255)) * a);
  const g = ((from >>> 8) & 255) + ((((to >>> 8) & 255) - ((from >>> 8) & 255)) * a);
  const b = (from & 255) + (((to & 255) - (from & 255)) * a);
  return pack(r / 255, g / 255, b / 255);
}

function mixMasks(px: Uint32Array, w: number, h: number, first: number, held: number, masks: Mask[]) {
  const live = masks.filter(hasLocalGrade);
  if (!live.length) return;
  const local = new Uint32Array(px.length);
  for (const mask of live) {
    grade(px, local, w, held, localLook(mask), null);
    for (let row = 0; row < held; row++) {
      const v = (first + row + 0.5) / h;
      for (let x = 0; x < w; x++) {
        const a = coverage(mask, (x + 0.5) / w, v);
        if (a <= 0) continue;
        const i = row * w + x;
        px[i] = mixPx(px[i], local[i], a);
      }
    }
  }
}

function sharpenReach(unit: number) {
  return Math.max(1, Math.round(unit * 1.2));
}
function splitRows(amount: number, h: number) {
  return Math.round(0.005 * amount * h);
}

export function reach(w: number, h: number, look: Look) {
  const unit = Math.min(w, h) / 1080;
  const sharp = look.adjust.sharpness > 0 ? sharpenReach(unit) : 0;
  return sharp + (look.effect === "split" ? splitRows(look.effectAmount, h) : 0);
}

function sharpen(src: Uint32Array, out: Uint32Array, w: number, h: number, amount: number, unit: number) {
  const d = sharpenReach(unit);
  for (let row = 0; row < h; row++) {
    const up = Math.max(row - d, 0) * w;
    const down = Math.min(row + d, h - 1) * w;
    const o = row * w;
    for (let x = 0; x < w; x++) {
      const p = src[o + x];
      const near = lumaP(src[up + x]) + lumaP(src[down + x]) + lumaP(src[o + Math.max(x - d, 0)]) + lumaP(src[o + Math.min(x + d, w - 1)]);
      const add = (lumaP(p) - near / 4) * amount;
      out[o + x] = pack(((p >>> 16) & 255) / 255 + add, ((p >>> 8) & 255) / 255 + add, (p & 255) / 255 + add);
    }
  }
}

function effect(src: Uint32Array, out: Uint32Array, w: number, h: number, first: number, held: number, kind: EffectId, amount: number, unit: number) {
  for (let row = 0; row < held; row++) {
    const o = row * w;
    const v = (first + row + 0.5) / h;
    const at = (x: number) => src[o + Math.min(Math.max(x, 0), w - 1)];
    if (kind === "none") {
      out.set(src.subarray(o, o + w), o);
    } else if (kind === "glitch") {
      const big = Math.floor(v * 13);
      const small = Math.floor(v * 61);
      let shift = 0;
      if (noise(big, 3) > 0.6) shift += (noise(big, 7) - 0.5) * 0.16;
      if (noise(small, 11) > 0.8) shift += (noise(small, 17) - 0.5) * 0.12;
      const s = Math.round(shift * amount * w);
      const split = Math.round((0.004 + Math.abs(shift) * 0.12) * 2 * amount * w);
      for (let x = 0; x < w; x++) out[o + x] = join(at(x + s - split), at(x + s), at(x + s + split));
    } else if (kind === "split") {
      const dx = Math.round(0.018 * amount * w);
      const dy = splitRows(amount, h);
      const up = Math.max(row - dy, 0) * w;
      const down = Math.min(row + dy, held - 1) * w;
      for (let x = 0; x < w; x++) out[o + x] = join(src[up + Math.max(x - dx, 0)], src[o + x], src[down + Math.min(x + dx, w - 1)]);
    } else if (kind === "vhs") {
      const line = Math.floor(v * 240);
      const tear = v > 0.93 ? (v - 0.93) * 1.1 : 0;
      const shift = Math.round((Math.sin(v * 46) * 0.0022 + (noise(line, 5) - 0.5) * 0.004 + tear) * amount * w);
      const smear = Math.max(Math.round(0.006 * amount * w), 1);
      const scan = 1 - 0.2 * amount * (0.5 + 0.5 * Math.sin(v * 240 * 2 * PI));
      const snow = noise(line, 23) > 0.985 ? 0.3 * amount : 0.05 * amount;
      for (let x = 0; x < w; x++) {
        const l = lumaP(at(x + shift));
        let r = 0, g = 0, b = 0;
        for (let k = 1; k <= 4; k++) {
          const q = at(x + shift - k * smear);
          r += (q >>> 16) & 255;
          g += (q >>> 8) & 255;
          b += q & 255;
        }
        r /= 1020; g /= 1020; b /= 1020;
        const soft = luma(r, g, b);
        const n = (noise(Math.floor(x / (3 * Math.max(unit, 0.34))), line) - 0.5) * 2 * snow;
        const lift = 0.05 * amount;
        const k = 1 + 0.25 * amount;
        const p = at(x + shift);
        const mix = (sharp: number, blurred: number) => sharp / 255 * (1 - amount) + (l + (blurred - soft) * k) * amount;
        out[o + x] = pack((mix((p >>> 16) & 255, r) + n) * scan + lift, (mix((p >>> 8) & 255, g) + n) * scan + lift * 0.7, (mix(p & 255, b) + n) * scan + lift * 1.4);
      }
    } else {
      const warm = kind === "leakWarm";
      for (let x = 0; x < w; x++) {
        const u = (x + 0.5) / w;
        const p = src[o + x];
        let a: number, b: number;
        if (warm) {
          a = glow(u - 1.02, v - 0.3, 0.3, 0.55);
          b = glow(u - 0.96, v - 0.85, 0.5, 0.28) * 0.7;
        } else {
          a = glow(u + 0.02, v - 0.15, 0.42, 0.4);
          b = glow(u - 0.3, v - 1.04, 0.6, 0.22) * 0.8;
        }
        const lr = (a + b) * amount;
        const lg = (warm ? a * 0.5 + b * 0.22 : a * 0.22 + b * 0.3) * amount;
        const lb = (warm ? a * 0.1 + b * 0.12 : a * 0.5 + b * 0.85) * amount;
        out[o + x] = pack(screen(((p >>> 16) & 255) / 255, lr), screen(((p >>> 8) & 255) / 255, lg), screen((p & 255) / 255, lb));
      }
    }
  }
}

function finish(px: Uint32Array, w: number, h: number, first: number, count: number, vignette: number, grain: number, unit: number) {
  if (vignette <= 0 && grain <= 0) return;
  const cell = Math.max(1.5 * unit, 0.5);
  for (let row = 0; row < count; row++) {
    const y = first + row;
    const dy = ((y + 0.5) / h) * 2 - 1;
    for (let x = 0; x < w; x++) {
      const p = px[row * w + x];
      const dx = ((x + 0.5) / w) * 2 - 1;
      const edge = smoothstep(0.25, 1.9, dx * dx + dy * dy);
      const k = 1 - vignette * 0.85 * edge;
      const r = ((p >>> 16) & 255) / 255 * k;
      const g = ((p >>> 8) & 255) / 255 * k;
      const b = (p & 255) / 255 * k;
      const l = luma(r, g, b);
      const n = grain > 0 ? (smoothNoise(x / cell, y / cell) - 0.5) * grain * 0.5 * (0.35 + 2.6 * l * (1 - l)) : 0;
      px[row * w + x] = pack(r + n, g + n, b + n);
    }
  }
}

export function apply(
  src: Uint32Array, w: number, h: number, look: Look, overlay: Uint32Array | null = null, masks: Mask[] = [],
): Uint32Array {
  return strip(src, w, h, 0, 0, h, look, overlay, masks);
}

export function strip(
  src: Uint32Array, w: number, h: number, first: number, from: number, to: number, look: Look,
  overlay: Uint32Array | null = null, masks: Mask[] = [],
): Uint32Array {
  const held = Math.min((src.length / w) | 0, h - first);
  const unit = Math.min(w, h) / 1080;
  let now = new Uint32Array(w * held);
  grade(src, now, w, held, look, overlay);
  mixMasks(now, w, h, first, held, masks);
  const sharp = look.adjust.sharpness;
  const effectOn = look.effect !== "none" && look.effectAmount > 0;
  if (sharp > 0 || effectOn) {
    let spare = new Uint32Array(w * held);
    if (sharp > 0) {
      sharpen(now, spare, w, held, sharp * 1.6, unit);
      const t = now; now = spare; spare = t;
    }
    if (effectOn) {
      effect(now, spare, w, h, first, held, look.effect, look.effectAmount, unit);
      now = spare;
    }
  }
  if (from !== first || to !== first + held) now = now.slice((from - first) * w, (to - first) * w);
  finish(now, w, h, from, to - from, look.adjust.vignette, look.adjust.grain, unit);
  return now;
}

export function packRgba(data: Uint8ClampedArray, w: number, h: number) {
  const out = new Uint32Array(w * h);
  for (let i = 0; i < out.length; i++) {
    const o = i * 4;
    out[i] = ((255 << 24) | (data[o] << 16) | (data[o + 1] << 8) | data[o + 2]) >>> 0;
  }
  return out;
}

export function unpackRgba(px: Uint32Array, data: Uint8ClampedArray) {
  for (let i = 0; i < px.length; i++) {
    const p = px[i];
    const o = i * 4;
    data[o] = (p >>> 16) & 255;
    data[o + 1] = (p >>> 8) & 255;
    data[o + 2] = p & 255;
    data[o + 3] = 255;
  }
}
