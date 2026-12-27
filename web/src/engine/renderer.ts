import { apply } from "./photoEngine.ts";
import { inPicture } from "./mask.ts";
import type { EditDoc, Framing, Photo, TextItem } from "./doc.ts";
import { cropHeight, cropWidth } from "./doc.ts";

export function framedSize(photo: Photo, framing: Framing) {
  const turnedW = framing.turns % 2 === 0 ? photo.width : photo.height;
  const turnedH = framing.turns % 2 === 0 ? photo.height : photo.width;
  const left = Math.min(turnedW - 1, Math.max(0, Math.round(framing.crop.left * turnedW)));
  const top = Math.min(turnedH - 1, Math.max(0, Math.round(framing.crop.top * turnedH)));
  const width = Math.min(turnedW - left, Math.max(1, Math.round(cropWidth(framing.crop) * turnedW)));
  const height = Math.min(turnedH - top, Math.max(1, Math.round(cropHeight(framing.crop) * turnedH)));
  return { left, top, width, height, turnedW, turnedH };
}

function source(photo: Photo, framing: Framing, left: number, top: number, turnedW: number, x: number, y: number) {
  const tx = framing.flip ? turnedW - 1 - (left + x) : left + x;
  const ty = top + y;
  switch (framing.turns % 4) {
    case 0: return [tx, ty] as const;
    case 1: return [ty, photo.height - 1 - tx] as const;
    case 2: return [photo.width - 1 - tx, photo.height - 1 - ty] as const;
    default: return [photo.width - 1 - ty, tx] as const;
  }
}

export function framePixels(photo: Photo, framing: Framing, maxSide = 0): { pixels: Uint32Array; width: number; height: number } {
  const size = framedSize(photo, framing);
  let width = size.width;
  let height = size.height;
  if (maxSide > 0 && Math.max(width, height) > maxSide) {
    const k = maxSide / Math.max(width, height);
    width = Math.max(1, Math.round(width * k));
    height = Math.max(1, Math.round(height * k));
  }
  const pixels = new Uint32Array(width * height);
  for (let y = 0; y < height; y++) {
    const sy = height === size.height ? y : Math.min(size.height - 1, Math.round((y + 0.5) * size.height / height - 0.5));
    for (let x = 0; x < width; x++) {
      const sx = width === size.width ? x : Math.min(size.width - 1, Math.round((x + 0.5) * size.width / width - 0.5));
      const [px, py] = source(photo, framing, size.left, size.top, size.turnedW, sx, sy);
      pixels[y * width + x] = photo.pixels[py * photo.width + px];
    }
  }
  return { pixels, width, height };
}

export function coverPixels(photo: Photo, w: number, h: number) {
  const k = Math.max(w / photo.width, h / photo.height);
  const dw = photo.width * k;
  const dh = photo.height * k;
  const ox = (w - dw) / 2;
  const oy = (h - dh) / 2;
  const out = new Uint32Array(w * h);
  for (let y = 0; y < h; y++) {
    const sy = Math.min(photo.height - 1, Math.max(0, Math.floor((y + 0.5 - oy) / k)));
    for (let x = 0; x < w; x++) {
      const sx = Math.min(photo.width - 1, Math.max(0, Math.floor((x + 0.5 - ox) / k)));
      out[y * w + x] = photo.pixels[sy * photo.width + sx];
    }
  }
  return out;
}

export function finishPixels(photo: Photo, overlay: Photo | null, doc: EditDoc, maxSide = 0) {
  const framed = framePixels(photo, doc.framing, maxSide);
  const over = overlay ? coverPixels(overlay, framed.width, framed.height) : null;
  const masks = doc.masks.map((m) => inPicture(m, doc.framing.crop.left, doc.framing.crop.top, cropWidth(doc.framing.crop), cropHeight(doc.framing.crop)));
  return { pixels: apply(framed.pixels, framed.width, framed.height, doc.look, over, masks), width: framed.width, height: framed.height };
}

export function drawTexts(ctx: CanvasRenderingContext2D, w: number, h: number, texts: TextItem[]) {
  for (const t of texts) {
    const em = Math.max(t.size * w, 1);
    const family = t.font === "serif" ? "Palatino, 'Palatino Linotype', serif"
      : t.font === "heavy" ? "Arial Black, Impact, sans-serif"
        : t.font === "narrow" ? "'Arial Narrow', 'Roboto Condensed', sans-serif"
          : t.font === "script" ? "'Snell Roundhand', 'Apple Chancery', cursive"
            : t.font === "typed" ? "ui-monospace, Menlo, monospace"
              : "Avenir Next, 'Segoe UI', sans-serif";
    ctx.save();
    ctx.translate(t.x * w, t.y * h);
    ctx.rotate((t.angle * Math.PI) / 180);
    ctx.font = `${em}px ${family}`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    const lines = t.text.split("\n");
    const lineH = em * 1.15;
    const total = lineH * lines.length;
    const lum = luminance(t.color);
    const back = lum > 0.35 ? "#000000" : "#ffffff";
    if (t.finish === "label") {
      const width = Math.max(...lines.map((line) => ctx.measureText(line).width)) + em * 0.6;
      ctx.fillStyle = back;
      ctx.fillRect(-width / 2, -total / 2 - em * 0.18, width, total + em * 0.36);
    }
    lines.forEach((line, i) => {
      const y = -total / 2 + lineH * (i + 0.5);
      if (t.finish === "shadow") {
        ctx.shadowColor = lum > 0.35 ? "rgba(0,0,0,.7)" : "rgba(255,255,255,.7)";
        ctx.shadowBlur = em * 0.14;
        ctx.shadowOffsetY = em * 0.04;
      }
      if (t.finish === "outline") {
        ctx.lineJoin = "round";
        ctx.lineWidth = em * 0.13;
        ctx.strokeStyle = back;
        ctx.strokeText(line, 0, y);
      }
      ctx.fillStyle = t.color;
      ctx.fillText(line, 0, y);
      ctx.shadowColor = "transparent";
    });
    ctx.restore();
  }
}

function luminance(hex: string) {
  const n = hex.replace("#", "");
  const r = parseInt(n.slice(0, 2), 16) / 255;
  const g = parseInt(n.slice(2, 4), 16) / 255;
  const b = parseInt(n.slice(4, 6), 16) / 255;
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}
