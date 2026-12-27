import { cloneLook, emptyLook, type Look } from "./look.ts";
import { mappedMask, type Mask } from "./mask.ts";

export type Crop = { left: number; top: number; right: number; bottom: number };
export const CROP_MIN = 0.1;
export const FULL_CROP: Crop = { left: 0, top: 0, right: 1, bottom: 1 };

export function cropWidth(c: Crop) { return c.right - c.left; }
export function cropHeight(c: Crop) { return c.bottom - c.top; }

export function movedCrop(c: Crop, dx: number, dy: number): Crop {
  const w = cropWidth(c);
  const h = cropHeight(c);
  const x = Math.min(Math.max(c.left + dx, 0), Math.max(1 - w, 0));
  const y = Math.min(Math.max(c.top + dy, 0), Math.max(1 - h, 0));
  return { left: x, top: y, right: Math.min(x + w, 1), bottom: Math.min(y + h, 1) };
}

export function resizedCrop(c: Crop, onLeft: boolean, onTop: boolean, x: number, y: number, shape: number | null): Crop {
  const ax = onLeft ? c.right : c.left;
  const ay = onTop ? c.bottom : c.top;
  const roomX = onLeft ? ax : 1 - ax;
  const roomY = onTop ? ay : 1 - ay;
  let w = Math.min(Math.max(onLeft ? ax - x : x - ax, Math.min(CROP_MIN, roomX)), roomX);
  let h = Math.min(Math.max(onTop ? ay - y : y - ay, Math.min(CROP_MIN, roomY)), roomY);
  if (shape != null) {
    w = Math.max(w, h * shape);
    h = w / shape;
    const fit = Math.min(1, roomX / w, roomY / h);
    w *= fit;
    h *= fit;
  }
  return {
    left: onLeft ? ax - w : ax,
    top: onTop ? ay - h : ay,
    right: onLeft ? ax : ax + w,
    bottom: onTop ? ay : ay + h,
  };
}

export function centredCrop(shape: number): Crop {
  const w = Math.min(1, shape);
  const h = Math.min(1, 1 / shape);
  return { left: (1 - w) / 2, top: (1 - h) / 2, right: (1 + w) / 2, bottom: (1 + h) / 2 };
}

export type Framing = { turns: number; flip: boolean; crop: Crop };
export function emptyFraming(): Framing {
  return { turns: 0, flip: false, crop: { ...FULL_CROP } };
}
export function turned(f: Framing): Framing {
  const c = f.crop;
  return { turns: (f.turns + (f.flip ? 3 : 1)) % 4, flip: f.flip, crop: { left: 1 - c.bottom, top: c.left, right: 1 - c.top, bottom: c.right } };
}
export function flippedAcross(f: Framing): Framing {
  const c = f.crop;
  return { turns: f.turns, flip: !f.flip, crop: { left: 1 - c.right, top: c.top, right: 1 - c.left, bottom: c.bottom } };
}
export function flippedDown(f: Framing): Framing {
  const c = f.crop;
  return { turns: (f.turns + 2) % 4, flip: !f.flip, crop: { left: c.left, top: 1 - c.bottom, right: c.right, bottom: 1 - c.top } };
}

export type TextFont = "sans" | "serif" | "heavy" | "narrow" | "script" | "typed";
export type TextFinish = "plain" | "shadow" | "outline" | "label";
export type TextItem = {
  id: number;
  text: string;
  x: number;
  y: number;
  size: number;
  angle: number;
  color: string;
  font: TextFont;
  finish: TextFinish;
};

export type Photo = { id: string; width: number; height: number; pixels: Uint32Array };

export type EditDoc = {
  photo: string | null;
  aspect: number;
  framing: Framing;
  look: Look;
  overlay: string | null;
  texts: TextItem[];
  masks: Mask[];
};

export function emptyDoc(): EditDoc {
  return { photo: null, aspect: 1, framing: emptyFraming(), look: emptyLook(), overlay: null, texts: [], masks: [] };
}

export function cloneDoc(doc: EditDoc): EditDoc {
  return {
    ...doc,
    framing: { ...doc.framing, crop: { ...doc.framing.crop } },
    look: cloneLook(doc.look),
    texts: doc.texts.map((t) => ({ ...t })),
    masks: doc.masks.map((m) => ({ ...m, look: cloneLook(m.look), points: m.points.map((p) => ({ ...p })) })),
  };
}

export function frameAspect(doc: EditDoc) {
  return doc.framing.turns % 2 === 0 ? doc.aspect : 1 / doc.aspect;
}

export function withFraming(doc: EditDoc, next: Framing): EditDoc {
  return {
    ...doc,
    framing: next,
    masks: doc.masks.map((m) => mappedMask(m, doc.framing.turns, doc.framing.flip, next.turns, next.flip)),
  };
}

export const BATCH_LIMIT = 30;
export const CONTACT = ["none", "golden", "news", "cassette", "slide", "portrait", "instant", "harbor", "fog", "midnight", "ember", "paper"];
export const RATIOS: { label: string; shape: number | null }[] = [
  { label: "Free", shape: null },
  { label: "1:1", shape: 1 },
  { label: "4:5", shape: 4 / 5 },
  { label: "3:2", shape: 3 / 2 },
  { label: "16:9", shape: 16 / 9 },
];
