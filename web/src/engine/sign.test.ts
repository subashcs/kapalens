import assert from "node:assert/strict";
import { test } from "node:test";
import {
  SIGN_MAX_PLACEMENTS,
  addPlacement,
  canAddPlacement,
  caption,
  clampRect,
  compositeArgb,
  createSession,
  pixelRect,
  removePlacement,
} from "./sign.ts";

function argb(a: number, r: number, g: number, b: number) {
  return ((a << 24) | (r << 16) | (g << 8) | b) >>> 0;
}

test("caption formats name date and both", () => {
  assert.equal(caption(null, false, "2027-01-02"), null);
  assert.equal(caption("Ada", false, "2027-01-02"), "Ada");
  assert.equal(caption(null, true, "2027-01-02"), "2027-01-02");
  assert.equal(caption("Ada", true, "2027-01-02"), "Ada · 2027-01-02");
  assert.equal(caption("  Ada  ", false, "2027-01-02"), "Ada");
});

test("clampRect keeps rect inside unit square", () => {
  const r = clampRect({ x: -0.2, y: 0.1, w: 1.5, h: 0.9 });
  assert.equal(r.x, 0);
  assert.equal(r.y, 0.1);
  assert.equal(r.w, 1);
  assert.ok(Math.abs(r.h - 0.9) < 0.001);
});

test("pixelRect maps normalized coords", () => {
  const box = pixelRect({ x: 0.25, y: 0.5, w: 0.5, h: 0.25 }, 200, 400);
  assert.deepEqual(box, [50, 200, 150, 300]);
});

test("compositeArgb blends opaque stamp inside bounds only", () => {
  const pageW = 10;
  const pageH = 10;
  const page = new Uint32Array(pageW * pageH).fill(argb(255, 255, 255, 255));
  const stamp = new Uint32Array(4).fill(argb(255, 0, 0, 0));
  const rect = { x: 0.4, y: 0.4, w: 0.2, h: 0.2 };
  const out = compositeArgb(page, pageW, pageH, stamp, 2, 2, rect);
  const [l, t, r, b] = pixelRect(rect, pageW, pageH);
  for (let y = 0; y < pageH; y++) {
    for (let x = 0; x < pageW; x++) {
      const p = out[y * pageW + x];
      const inside = x >= l && x < r && y >= t && y < b;
      if (inside) assert.equal((p >>> 16) & 255, 0);
      else assert.equal((p >>> 16) & 255, 255);
    }
  }
});

test("session rejects past placement limit", () => {
  let session = createSession(2);
  for (let i = 0; i < SIGN_MAX_PLACEMENTS; i++) {
    const next = addPlacement(session, {
      id: `p${i}`,
      pageIndex: 0,
      rect: { x: 0.1, y: 0.1, w: 0.2, h: 0.1 },
      assetPng: new Uint8Array([1, 2, 3]),
      printedName: null,
      includeDate: false,
    });
    assert.ok(next);
    session = next!;
  }
  assert.equal(canAddPlacement(session), false);
  assert.equal(
    addPlacement(session, {
      id: "overflow",
      pageIndex: 0,
      rect: { x: 0.1, y: 0.1, w: 0.2, h: 0.1 },
      assetPng: new Uint8Array([9]),
      printedName: null,
      includeDate: false,
    }),
    null,
  );
  assert.equal(canAddPlacement(removePlacement(session, "p0")), true);
});
