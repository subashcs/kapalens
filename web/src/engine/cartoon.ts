function pack(r: number, g: number, b: number) {
  const cr = Math.min(255, Math.max(0, r | 0));
  const cg = Math.min(255, Math.max(0, g | 0));
  const cb = Math.min(255, Math.max(0, b | 0));
  return ((255 << 24) | (cr << 16) | (cg << 8) | cb) >>> 0;
}
function packf(r: number, g: number, b: number) {
  return pack((Math.min(1, Math.max(0, r)) * 255 + 0.5) | 0, (Math.min(1, Math.max(0, g)) * 255 + 0.5) | 0, (Math.min(1, Math.max(0, b)) * 255 + 0.5) | 0);
}
function lumaP(p: number) {
  return (((p >>> 16) & 255) * 0.299 + ((p >>> 8) & 255) * 0.587 + (p & 255) * 0.114) / 255;
}
function luma(r: number, g: number, b: number) {
  return 0.299 * r + 0.587 * g + 0.114 * b;
}
function level(v: number) {
  const x = Math.min(1, Math.max(0, v));
  return ((Math.min((x * 6) | 0, 5) * (255 / 5) + 0.5) | 0);
}

export function cartoonize(src: Uint32Array, w: number, h: number): Uint32Array {
  const radius = Math.max(1, Math.min(w, h) / 180 | 0);
  const tmp = new Uint32Array(w * h);
  const blurred = new Uint32Array(w * h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let r = 0, g = 0, b = 0, n = 0;
      const x0 = Math.max(0, x - radius);
      const x1 = Math.min(w - 1, x + radius);
      for (let i = x0; i <= x1; i++) {
        const p = src[y * w + i];
        r += (p >>> 16) & 255;
        g += (p >>> 8) & 255;
        b += p & 255;
        n++;
      }
      tmp[y * w + x] = pack((r / n) | 0, (g / n) | 0, (b / n) | 0);
    }
  }
  for (let y = 0; y < h; y++) {
    const y0 = Math.max(0, y - radius);
    const y1 = Math.min(h - 1, y + radius);
    for (let x = 0; x < w; x++) {
      let r = 0, g = 0, b = 0, n = 0;
      for (let j = y0; j <= y1; j++) {
        const p = tmp[j * w + x];
        r += (p >>> 16) & 255;
        g += (p >>> 8) & 255;
        b += p & 255;
        n++;
      }
      blurred[y * w + x] = pack((r / n) | 0, (g / n) | 0, (b / n) | 0);
    }
  }
  const painted = new Uint32Array(w * h);
  for (let i = 0; i < painted.length; i++) {
    const p = blurred[i];
    let r = ((p >>> 16) & 255) / 255;
    let g = ((p >>> 8) & 255) / 255;
    let b = (p & 255) / 255;
    const l = luma(r, g, b);
    r = l + (r - l) * 1.28;
    g = l + (g - l) * 1.28;
    b = l + (b - l) * 1.28;
    r = (r - 0.5) * 1.18 + 0.5;
    g = (g - 0.5) * 1.18 + 0.5;
    b = (b - 0.5) * 1.18 + 0.5;
    r += l < 0.45 ? -0.04 : 0.05;
    b += l < 0.45 ? 0.06 : -0.03;
    painted[i] = pack(level(r), level(g), level(b));
  }
  const lum = new Float32Array(w * h);
  for (let i = 0; i < lum.length; i++) lum[i] = lumaP(src[i]);
  const out = painted.slice();
  const threshold = 0.12;
  const at = (x: number, y: number) => lum[Math.min(h - 1, Math.max(0, y)) * w + Math.min(w - 1, Math.max(0, x))];
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const gx = at(x + 1, y) - at(x - 1, y);
      const gy = at(x, y + 1) - at(x, y - 1);
      const edge = Math.abs(gx) + Math.abs(gy);
      if (edge > threshold) {
        const p = out[y * w + x];
        const k = 1 - Math.min((edge - threshold) * 3.2, 0.9);
        out[y * w + x] = pack(((p >>> 16) & 255) * k, ((p >>> 8) & 255) * k, (p & 255) * k);
      }
    }
  }
  return out;
}
