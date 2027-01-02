export const SIGN_MAX_PAGES = 50;
export const SIGN_MAX_PLACEMENTS = 40;

export interface NormalizedRect {
  x: number;
  y: number;
  w: number;
  h: number;
}

export interface SignPlacement {
  id: string;
  pageIndex: number;
  rect: NormalizedRect;
  assetPng: Uint8Array;
  printedName: string | null;
  includeDate: boolean;
}

export interface SignSession {
  pageCount: number;
  selectedPage: number;
  placements: SignPlacement[];
}

export function clampRect(rect: NormalizedRect): NormalizedRect {
  const x = Math.min(1, Math.max(0, rect.x));
  const y = Math.min(1, Math.max(0, rect.y));
  const w = Math.min(1 - x, Math.max(0.02, rect.w));
  const h = Math.min(1 - y, Math.max(0.02, rect.h));
  return { x, y, w, h };
}

export function caption(printedName: string | null | undefined, includeDate: boolean, isoDate: string): string | null {
  const name = (printedName ?? "").trim();
  if (name && includeDate) return `${name} · ${isoDate}`;
  if (name) return name;
  if (includeDate) return isoDate;
  return null;
}

/** Returns `[left, top, right, bottom)` in page pixel space. */
export function pixelRect(rect: NormalizedRect, pageW: number, pageH: number): [number, number, number, number] {
  const r = clampRect(rect);
  const left = Math.min(pageW, Math.max(0, Math.round(r.x * pageW)));
  const top = Math.min(pageH, Math.max(0, Math.round(r.y * pageH)));
  const right = Math.min(pageW, Math.max(left, Math.round((r.x + r.w) * pageW)));
  const bottom = Math.min(pageH, Math.max(top, Math.round((r.y + r.h) * pageH)));
  return [left, top, right, bottom];
}

export function createSession(pageCount: number): SignSession {
  return { pageCount, selectedPage: 0, placements: [] };
}

export function canAddPlacement(session: SignSession): boolean {
  return session.placements.length < SIGN_MAX_PLACEMENTS;
}

export function addPlacement(session: SignSession, placement: SignPlacement): SignSession | null {
  if (!canAddPlacement(session)) return null;
  if (session.pageCount <= 0) return null;
  if (placement.pageIndex < 0 || placement.pageIndex >= session.pageCount) return null;
  return {
    ...session,
    placements: [...session.placements, { ...placement, rect: clampRect(placement.rect) }],
  };
}

export function updatePlacement(session: SignSession, placement: SignPlacement): SignSession {
  const idx = session.placements.findIndex((p) => p.id === placement.id);
  if (idx < 0) return session;
  const placements = session.placements.slice();
  placements[idx] = { ...placement, rect: clampRect(placement.rect) };
  return { ...session, placements };
}

export function removePlacement(session: SignSession, id: string): SignSession {
  return { ...session, placements: session.placements.filter((p) => p.id !== id) };
}

export function withSelectedPage(session: SignSession, index: number): SignSession {
  if (session.pageCount <= 0) return { ...session, selectedPage: 0 };
  return {
    ...session,
    selectedPage: Math.min(session.pageCount - 1, Math.max(0, index)),
  };
}

/**
 * Alpha-composites stamp into a copy of page. Pixels are packed ARGB (`A<<24|R<<16|G<<8|B`).
 */
export function compositeArgb(
  page: Uint32Array,
  pageW: number,
  pageH: number,
  stamp: Uint32Array,
  stampW: number,
  stampH: number,
  rect: NormalizedRect,
): Uint32Array {
  if (page.length !== pageW * pageH) throw new Error("Page buffer size mismatch.");
  if (stamp.length !== stampW * stampH) throw new Error("Stamp buffer size mismatch.");
  if (stampW <= 0 || stampH <= 0) throw new Error("Stamp must be non-empty.");

  const out = new Uint32Array(page);
  const [left, top, right, bottom] = pixelRect(rect, pageW, pageH);
  const dstW = right - left;
  const dstH = bottom - top;
  if (dstW <= 0 || dstH <= 0) return out;

  for (let y = top; y < bottom; y++) {
    const v = (y - top + 0.5) / dstH;
    const sy = Math.min(stampH - 1, Math.max(0, Math.floor(v * stampH)));
    for (let x = left; x < right; x++) {
      const u = (x - left + 0.5) / dstW;
      const sx = Math.min(stampW - 1, Math.max(0, Math.floor(u * stampW)));
      const src = stamp[sy * stampW + sx] >>> 0;
      const sa = (src >>> 24) & 255;
      if (sa === 0) continue;
      const di = y * pageW + x;
      if (sa === 255) {
        out[di] = (src | (0xff << 24)) >>> 0;
        continue;
      }
      const dst = out[di] >>> 0;
      const inv = 255 - sa;
      const r = ((((src >>> 16) & 255) * sa + ((dst >>> 16) & 255) * inv + 127) / 255) | 0;
      const g = ((((src >>> 8) & 255) * sa + ((dst >>> 8) & 255) * inv + 127) / 255) | 0;
      const b = (((src & 255) * sa + (dst & 255) * inv + 127) / 255) | 0;
      out[di] = ((255 << 24) | (r << 16) | (g << 8) | b) >>> 0;
    }
  }
  return out;
}
