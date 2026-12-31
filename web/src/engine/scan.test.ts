import assert from "node:assert/strict";
import { test } from "node:test";
import {
  DEFAULT_QUAD,
  applyScanMode,
  detectDocumentQuad,
  orderQuad,
  rotatePixels,
  warpPerspective,
} from "./scan.ts";
import { buildPdf } from "./pdf.ts";

function rgb(r: number, g: number, b: number) {
  return ((255 << 24) | (r << 16) | (g << 8) | b) >>> 0;
}

test("orderQuad orders arbitrary corners clockwise from top-left", () => {
  const q = orderQuad([
    { x: 0.9, y: 0.85 },
    { x: 0.1, y: 0.12 },
    { x: 0.12, y: 0.88 },
    { x: 0.88, y: 0.1 },
  ]);
  assert.deepEqual(q[0], { x: 0.1, y: 0.12 });
  assert.deepEqual(q[1], { x: 0.88, y: 0.1 });
  assert.deepEqual(q[2], { x: 0.9, y: 0.85 });
  assert.deepEqual(q[3], { x: 0.12, y: 0.88 });
});

test("detectDocumentQuad finds a bright page on a dark desk", () => {
  const w = 160;
  const h = 120;
  const px = new Uint32Array(w * h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const inside = x >= 24 && x <= 136 && y >= 18 && y <= 102;
      px[y * w + x] = inside ? rgb(240, 238, 232) : rgb(30, 32, 36);
    }
  }
  const q = detectDocumentQuad(px, w, h);
  assert.ok(Math.abs(q[0].x - 24 / w) < 0.06, `tl.x=${q[0].x}`);
  assert.ok(Math.abs(q[0].y - 18 / h) < 0.06, `tl.y=${q[0].y}`);
  assert.ok(Math.abs(q[2].x - 136 / w) < 0.06, `br.x=${q[2].x}`);
  assert.ok(Math.abs(q[2].y - 102 / h) < 0.06, `br.y=${q[2].y}`);
});

test("detectDocumentQuad falls back to DEFAULT_QUAD on a uniform image", () => {
  const px = new Uint32Array(80 * 60).fill(rgb(120, 120, 120));
  assert.deepEqual(detectDocumentQuad(px, 80, 60), DEFAULT_QUAD);
});

test("warpPerspective extracts a sub-rectangle at expected dimensions", () => {
  const w = 100;
  const h = 100;
  const px = new Uint32Array(w * h).fill(rgb(20, 20, 20));
  for (let y = 20; y < 80; y++) {
    for (let x = 10; x < 90; x++) {
      px[y * w + x] = rgb(220, 200, 180);
    }
  }
  const warped = warpPerspective(px, w, h, [
    { x: 0.12, y: 0.22 },
    { x: 0.88, y: 0.22 },
    { x: 0.88, y: 0.78 },
    { x: 0.12, y: 0.78 },
  ]);
  assert.ok(warped.width > 70 && warped.width < 80);
  assert.ok(warped.height > 50 && warped.height < 60);
  const center = warped.pixels[Math.floor(warped.height / 2) * warped.width + Math.floor(warped.width / 2)];
  assert.equal((center >>> 16) & 255, 220);
  assert.equal((center >>> 8) & 255, 200);
  assert.equal(center & 255, 180);
});

test("rotatePixels rotates 90 degrees clockwise and swaps dimensions", () => {
  const px = Uint32Array.from([
    rgb(255, 0, 0), rgb(0, 255, 0),
    rgb(0, 0, 255), rgb(255, 255, 0),
    rgb(0, 255, 255), rgb(255, 0, 255),
  ]);
  const r1 = rotatePixels(px, 2, 3, 1);
  assert.equal(r1.width, 3);
  assert.equal(r1.height, 2);
  assert.equal(r1.pixels[0], rgb(0, 255, 255));
  assert.equal(r1.pixels[2], rgb(255, 0, 0));
});

test("applyScanMode handles all four modes", () => {
  const w = 48;
  const h = 48;
  const px = new Uint32Array(w * h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      // Dim warm paper with dark ink stripe in the middle
      const ink = y >= 20 && y <= 24 && x >= 10 && x <= 38;
      px[y * w + x] = ink ? rgb(35, 30, 30) : rgb(185, 178, 165);
    }
  }

  assert.deepEqual(applyScanMode(px, w, h, "original"), px);

  const color = applyScanMode(px, w, h, "color");
  const paperColor = color[4 * w + 4];
  assert.ok(((paperColor >>> 16) & 255) > 220, "paper should brighten in color mode");

  const gray = applyScanMode(px, w, h, "grayscale");
  for (const p of gray) {
    assert.equal((p >>> 16) & 255, (p >>> 8) & 255);
    assert.equal((p >>> 8) & 255, p & 255);
  }

  const bw = applyScanMode(px, w, h, "bw");
  const paperBw = bw[4 * w + 4] & 255;
  const inkBw = bw[22 * w + 24] & 255;
  assert.ok(paperBw > 230, `paperBw=${paperBw}`);
  assert.ok(inkBw < 30, `inkBw=${inkBw}`);
});

test("buildPdf produces a valid multi-page PDF 1.4 with DCTDecode images", () => {
  const fakeJpeg1 = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0xff, 0xd9]);
  const fakeJpeg2 = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x11, 0xff, 0xd9]);
  const pdf = buildPdf([
    { jpeg: fakeJpeg1, width: 1200, height: 1600 },
    { jpeg: fakeJpeg2, width: 1000, height: 1400 },
  ]);
  const text = new TextDecoder("latin1").decode(pdf);
  assert.ok(text.startsWith("%PDF-1.4\n"));
  assert.ok(text.includes("/Count 2"));
  assert.ok(text.includes("/Filter /DCTDecode"));
  assert.ok(text.includes("xref\n0 9\n"));
  assert.ok(text.trimEnd().endsWith("%%EOF"));
});
