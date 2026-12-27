function lerp(a: number, b: number, t: number) {
  return a + (b - a) * t;
}
function mix(c0: number, c1: number, t: number) {
  const r = lerp((c0 >> 16) & 255, (c1 >> 16) & 255, t);
  const g = lerp((c0 >> 8) & 255, (c1 >> 8) & 255, t);
  const b = lerp(c0 & 255, c1 & 255, t);
  return ((255 << 24) | ((r + 0.5) << 16) | ((g + 0.5) << 8) | ((b + 0.5) | 0)) >>> 0;
}
function wash(y: number, y0: number, y1: number, colors: number[]) {
  const t = Math.min(1, Math.max(0, (y - y0) / Math.max(1e-6, y1 - y0)));
  const span = colors.length - 1;
  const i = Math.min(span - 1, Math.floor(t * span));
  return mix(colors[i], colors[i + 1], t * span - i);
}

/** A painted lake at sunrise, matching the Android contact sheet scene. */
export function sampleScene(w: number, h: number): Uint32Array {
  const out = new Uint32Array(w * h);
  const sky = [0xff3f7fb5, 0xff9cc3d6, 0xfff6cfa0];
  const water = [0xffe3be98, 0xff5d93ab, 0xff1f4c68];
  for (let y = 0; y < h; y++) {
    const v = y / h;
    const color = v < 0.62 ? wash(y, 0, 0.6 * h, sky) : wash(y, 0.62 * h, h, water);
    for (let x = 0; x < w; x++) out[y * w + x] = color;
  }
  const sunX = w * 0.66;
  const sunY = h * 0.4;
  const sunR = w * 0.085;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      if ((x - sunX) ** 2 + (y - sunY) ** 2 <= sunR * sunR) out[y * w + x] = 0xfffff0c9;
    }
  }
  const ridge = (base: number, tall: number, a: number, b: number, colors: number[]) => {
    for (let x = 0; x < w; x++) {
      const u = x / w;
      const top = h * (base - tall * (0.55 * Math.sin(u * a + b) + 0.3 * Math.sin(u * a * 2.3 + b * 2) + 0.12 * Math.sin(u * a * 6)));
      for (let y = Math.max(0, Math.floor(top)); y < h * 0.64; y++) {
        out[y * w + x] = wash(y, (base - tall) * h, 0.64 * h, colors);
      }
    }
  };
  ridge(0.45, 0.12, 5, 0.4, [0xff7b93ae, 0xffb9b6b4]);
  ridge(0.53, 0.08, 7, 2.2, [0xff3e6a63, 0xff6c8d74]);
  for (let i = 0; i < 9; i++) {
    const half = w * (0.1 - i * 0.007) * (i % 2 === 0 ? 1 : 0.6);
    const y0 = Math.floor(h * (0.645 + i * 0.033));
    const y1 = Math.min(h, Math.ceil(y0 + h * 0.008));
    for (let y = y0; y < y1; y++) {
      for (let x = Math.floor(w * 0.66 - half); x < w * 0.66 + half; x++) {
        if (x >= 0 && x < w && y >= 0 && y < h) {
          const p = out[y * w + x];
          const a = 0x90 / 255;
          const r = ((p >>> 16) & 255) * (1 - a) + 0xff * a;
          const g = ((p >>> 8) & 255) * (1 - a) + 0xeb * a;
          const b = (p & 255) * (1 - a) + 0xc2 * a;
          out[y * w + x] = ((255 << 24) | ((r + 0.5) << 16) | ((g + 0.5) << 8) | ((b + 0.5) | 0)) >>> 0;
        }
      }
    }
  }
  const fill = (pts: [number, number][], color: number) => {
    const xs = pts.map((p) => p[0]);
    const ys = pts.map((p) => p[1]);
    const minX = Math.max(0, Math.floor(Math.min(...xs)));
    const maxX = Math.min(w - 1, Math.ceil(Math.max(...xs)));
    const minY = Math.max(0, Math.floor(Math.min(...ys)));
    const maxY = Math.min(h - 1, Math.ceil(Math.max(...ys)));
    for (let y = minY; y <= maxY; y++) {
      for (let x = minX; x <= maxX; x++) {
        let hit = false;
        let j = pts.length - 1;
        for (let i = 0; i < pts.length; i++) {
          const [xi, yi] = pts[i];
          const [xj, yj] = pts[j];
          if ((yi > y) !== (yj > y) && x < ((xj - xi) * (y - yi)) / (yj - yi + 1e-12) + xi) hit = !hit;
          j = i;
        }
        if (hit) out[y * w + x] = color;
      }
    }
  };
  fill([[w * 0.16, h * 0.765], [w * 0.44, h * 0.765], [w * 0.39, h * 0.82], [w * 0.21, h * 0.82]], 0xffc83a2c);
  fill([[w * 0.3, h * 0.5], [w * 0.3, h * 0.745], [w * 0.42, h * 0.745]], 0xfff7f1e4);
  return out;
}
