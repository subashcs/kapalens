import { emptyAdjust, emptyLook, type Look, type Pt } from "./look.ts";

export type MaskKind = "oval" | "rect" | "free";

export type Mask = {
  id: number;
  kind: MaskKind;
  left: number;
  top: number;
  right: number;
  bottom: number;
  feather: number;
  invert: boolean;
  look: Look;
  points: Pt[];
};

export const MASK_MIN = 0.04;
export const MASK_LIMIT = 8;
export const PATH_STEP = 0.008;
export const PATH_MAX = 96;
const TONAL = new Set(["exposure", "contrast", "highlights", "shadows", "warmth", "tint", "saturation", "fade"]);

export function emptyMask(id: number, kind: MaskKind = "oval"): Mask {
  return {
    id, kind, left: 0.3, top: 0.3, right: 0.7, bottom: 0.7,
    feather: 0.2, invert: false, look: emptyLook(), points: [],
  };
}

export function localLook(mask: Mask): Look {
  const adjust = emptyAdjust();
  for (const key of TONAL) adjust[key as keyof typeof adjust] = mask.look.adjust[key as keyof typeof adjust];
  return { ...emptyLook(), filter: mask.look.filter, strength: mask.look.strength, adjust };
}

export function hasLocalGrade(mask: Mask): boolean {
  const look = localLook(mask);
  return (look.filter !== "none" && look.strength > 0) || Object.values(look.adjust).some((v) => v !== 0);
}

function clamp01(v: number) {
  return v < 0 ? 0 : v > 1 ? 1 : v;
}

function smooth(t: number) {
  const x = clamp01(t);
  return x * x * (3 - 2 * x);
}

function featherWidth(mask: Mask) {
  return clamp01(mask.feather) * Math.min(mask.right - mask.left, mask.bottom - mask.top) * 0.5;
}

function inside(points: Pt[], u: number, v: number) {
  let hit = false;
  let j = points.length - 1;
  for (let i = 0; i < points.length; i++) {
    const a = points[i];
    const b = points[j];
    if ((a.y > v) !== (b.y > v) && u < ((b.x - a.x) * (v - a.y)) / (b.y - a.y + 1e-12) + a.x) hit = !hit;
    j = i;
  }
  return hit;
}

function segmentDistance(u: number, v: number, a: Pt, b: Pt) {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  const len = dx * dx + dy * dy;
  const t = len <= 1e-12 ? 0 : clamp01(((u - a.x) * dx + (v - a.y) * dy) / len);
  return Math.hypot(u - (a.x + t * dx), v - (a.y + t * dy));
}

export function coverage(mask: Mask, u: number, v: number): number {
  let insideAmt = 0;
  if (mask.kind === "rect") {
    const dx = Math.min(u - mask.left, mask.right - u);
    const dy = Math.min(v - mask.top, mask.bottom - v);
    const d = Math.min(dx, dy);
    if (d > 0) {
      const f = featherWidth(mask);
      insideAmt = f <= 1e-5 ? 1 : smooth(d / f);
    }
  } else if (mask.kind === "oval") {
    const hw = Math.max((mask.right - mask.left) / 2, 1e-4);
    const hh = Math.max((mask.bottom - mask.top) / 2, 1e-4);
    const nx = (u - (mask.left + mask.right) / 2) / hw;
    const ny = (v - (mask.top + mask.bottom) / 2) / hh;
    const r = Math.hypot(nx, ny);
    if (r < 1) {
      const f = clamp01(mask.feather);
      insideAmt = f <= 1e-5 || r <= 1 - f ? 1 : smooth((1 - r) / f);
    }
  } else if (mask.points.length >= 3 && u >= mask.left && u <= mask.right && v >= mask.top && v <= mask.bottom && inside(mask.points, u, v)) {
    const f = featherWidth(mask);
    if (f <= 1e-5) insideAmt = 1;
    else {
      let best = Infinity;
      let j = mask.points.length - 1;
      for (let i = 0; i < mask.points.length; i++) {
        best = Math.min(best, segmentDistance(u, v, mask.points[j], mask.points[i]));
        j = i;
      }
      insideAmt = smooth(best / f);
    }
  }
  return mask.invert ? 1 - insideAmt : insideAmt;
}

export function drawnMask(id: number, kind: MaskKind, x0: number, y0: number, x1: number, y1: number): Mask | null {
  if (kind === "free") return null;
  const left = clamp01(Math.min(x0, x1));
  const top = clamp01(Math.min(y0, y1));
  const right = clamp01(Math.max(x0, x1));
  const bottom = clamp01(Math.max(y0, y1));
  if (right - left < MASK_MIN || bottom - top < MASK_MIN) return null;
  return { ...emptyMask(id, kind), left, top, right, bottom };
}

export function simplify(path: Pt[]): Pt[] {
  if (!path.length) return [];
  const out: Pt[] = [{ x: clamp01(path[0].x), y: clamp01(path[0].y) }];
  for (const p of path.slice(1)) {
    const c = { x: clamp01(p.x), y: clamp01(p.y) };
    const last = out[out.length - 1];
    if (Math.hypot(c.x - last.x, c.y - last.y) >= PATH_STEP) out.push(c);
  }
  const end = { x: clamp01(path[path.length - 1].x), y: clamp01(path[path.length - 1].y) };
  if (out[out.length - 1].x !== end.x || out[out.length - 1].y !== end.y) out.push(end);
  while (out.length > PATH_MAX) {
    const slim = [out[0]];
    for (let i = 1; i < out.length - 1; i++) if (i % 2 === 0) slim.push(out[i]);
    slim.push(out[out.length - 1]);
    if (slim.length === out.length) break;
    out.length = 0;
    out.push(...slim);
  }
  return out;
}

export function drawnFree(id: number, path: Pt[]): Mask | null {
  const pts = simplify(path);
  if (pts.length < 3) return null;
  const left = Math.min(...pts.map((p) => p.x));
  const top = Math.min(...pts.map((p) => p.y));
  const right = Math.max(...pts.map((p) => p.x));
  const bottom = Math.max(...pts.map((p) => p.y));
  if (right - left < MASK_MIN || bottom - top < MASK_MIN) return null;
  return { ...emptyMask(id, "free"), left, top, right, bottom, points: pts };
}

export function movedMask(mask: Mask, dx: number, dy: number): Mask {
  const width = mask.right - mask.left;
  const height = mask.bottom - mask.top;
  const x = Math.min(Math.max(mask.left + dx, 0), Math.max(1 - width, 0));
  const y = Math.min(Math.max(mask.top + dy, 0), Math.max(1 - height, 0));
  const mx = x - mask.left;
  const my = y - mask.top;
  return {
    ...mask,
    left: x, top: y, right: Math.min(x + width, 1), bottom: Math.min(y + height, 1),
    points: mask.kind === "free" ? mask.points.map((p) => ({ x: p.x + mx, y: p.y + my })) : mask.points,
  };
}

export function resizedMask(mask: Mask, onLeft: boolean, onTop: boolean, x: number, y: number): Mask {
  const ax = onLeft ? mask.right : mask.left;
  const ay = onTop ? mask.bottom : mask.top;
  const roomX = onLeft ? ax : 1 - ax;
  const roomY = onTop ? ay : 1 - ay;
  const w = Math.min(Math.max(onLeft ? ax - x : x - ax, Math.min(MASK_MIN, roomX)), roomX);
  const h = Math.min(Math.max(onTop ? ay - y : y - ay, Math.min(MASK_MIN, roomY)), roomY);
  const next: Mask = {
    ...mask,
    left: onLeft ? ax - w : ax,
    top: onTop ? ay - h : ay,
    right: onLeft ? ax : ax + w,
    bottom: onTop ? ay : ay + h,
  };
  if (mask.kind !== "free" || !mask.points.length) return next;
  const width = mask.right - mask.left;
  const height = mask.bottom - mask.top;
  const sx = width > 1e-5 ? (next.right - next.left) / width : 1;
  const sy = height > 1e-5 ? (next.bottom - next.top) / height : 1;
  return {
    ...next,
    points: mask.points.map((p) => ({ x: next.left + (p.x - mask.left) * sx, y: next.top + (p.y - mask.top) * sy })),
  };
}

export function mapPoint(
  u: number, v: number, fromTurns: number, fromFlip: boolean, toTurns: number, toFlip: boolean,
): Pt {
  let x = u;
  let y = v;
  if (fromFlip) x = 1 - x;
  for (let i = 0; i < ((fromTurns % 4) + 4) % 4; i++) {
    const nx = y;
    const ny = 1 - x;
    x = nx;
    y = ny;
  }
  for (let i = 0; i < ((toTurns % 4) + 4) % 4; i++) {
    const nx = 1 - y;
    const ny = x;
    x = nx;
    y = ny;
  }
  if (toFlip) x = 1 - x;
  return { x, y };
}

export function mappedMask(mask: Mask, fromTurns: number, fromFlip: boolean, toTurns: number, toFlip: boolean): Mask {
  if (((fromTurns % 4) + 4) % 4 === ((toTurns % 4) + 4) % 4 && fromFlip === toFlip) return mask;
  if (mask.kind === "free" && mask.points.length) {
    const points = mask.points.map((p) => mapPoint(p.x, p.y, fromTurns, fromFlip, toTurns, toFlip));
    return {
      ...mask,
      left: Math.min(...points.map((p) => p.x)),
      top: Math.min(...points.map((p) => p.y)),
      right: Math.max(...points.map((p) => p.x)),
      bottom: Math.max(...points.map((p) => p.y)),
      points,
    };
  }
  const corners = [
    mapPoint(mask.left, mask.top, fromTurns, fromFlip, toTurns, toFlip),
    mapPoint(mask.right, mask.top, fromTurns, fromFlip, toTurns, toFlip),
    mapPoint(mask.left, mask.bottom, fromTurns, fromFlip, toTurns, toFlip),
    mapPoint(mask.right, mask.bottom, fromTurns, fromFlip, toTurns, toFlip),
  ];
  return {
    ...mask,
    left: Math.min(...corners.map((p) => p.x)),
    top: Math.min(...corners.map((p) => p.y)),
    right: Math.max(...corners.map((p) => p.x)),
    bottom: Math.max(...corners.map((p) => p.y)),
  };
}

export function inPicture(mask: Mask, cropLeft: number, cropTop: number, cropWidth: number, cropHeight: number): Mask {
  const w = Math.max(cropWidth, 1e-4);
  const h = Math.max(cropHeight, 1e-4);
  return {
    ...mask,
    left: (mask.left - cropLeft) / w,
    top: (mask.top - cropTop) / h,
    right: (mask.right - cropLeft) / w,
    bottom: (mask.bottom - cropTop) / h,
    points: mask.kind === "free" ? mask.points.map((p) => ({ x: (p.x - cropLeft) / w, y: (p.y - cropTop) / h })) : mask.points,
  };
}

export function hitMask(mask: Mask, u: number, v: number, slack: number) {
  return u >= mask.left - slack && u <= mask.right + slack && v >= mask.top - slack && v <= mask.bottom + slack;
}
