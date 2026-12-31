import assert from "node:assert/strict";
import { test } from "node:test";
import { analyze } from "./analyzer.ts";
import { HEROES, composeHero, defaultFit, draggedFit, headCrop } from "./hero.ts";
import { generateHero, HERO_MODELS, retryAfter } from "../heroClient.ts";
import { emptyLook, FILTERS } from "./look.ts";
import { coverage, drawnMask, emptyMask } from "./mask.ts";
import { apply } from "./photoEngine.ts";
import { readHistogram } from "./histogram.ts";
import { turned, emptyFraming, withFraming, emptyDoc } from "./doc.ts";
import { framePixels } from "./renderer.ts";
import { sampleScene } from "./sampleScene.ts";

const w = 64;
const h = 32;
function rgb(r: number, g: number, b: number) {
  return ((255 << 24) | (r << 16) | (g << 8) | b) >>> 0;
}
const colours = Uint32Array.from({ length: w * h }, (_, i) => rgb(i % w * 4, (i / w) * 8, 255 - (i % w) * 4));

test("untouched photo comes out exactly", () => {
  assert.deepEqual(apply(colours, w, h, emptyLook()), colours);
});

test("every filter changes the photo and strength zero does not", () => {
  for (const f of FILTERS) {
    if (f.id === "none") continue;
    const look = emptyLook();
    look.filter = f.id;
    const out = apply(colours, w, h, look);
    assert.notDeepEqual(out, colours, f.label);
    look.strength = 0;
    assert.deepEqual(apply(colours, w, h, look), colours, f.label);
  }
});

test("every slider does something", () => {
  const signed = ["exposure", "contrast", "highlights", "shadows", "warmth", "tint", "saturation"] as const;
  const unsigned = ["fade", "sharpness", "grain", "vignette"] as const;
  for (const id of signed) {
    for (const v of [-1, 1]) {
      const look = emptyLook();
      look.adjust[id] = v;
      assert.notDeepEqual(apply(colours, w, h, look), colours, `${id} ${v}`);
    }
  }
  for (const id of unsigned) {
    const look = emptyLook();
    look.adjust[id] = 1;
    assert.notDeepEqual(apply(colours, w, h, look), colours, id);
  }
});

test("black and white filters have no colour", () => {
  for (const id of ["mono", "coal", "news"]) {
    const look = emptyLook();
    look.filter = id;
    const out = apply(colours, w, h, look);
    for (const p of out) {
      assert.equal((p >>> 16) & 255, (p >>> 8) & 255);
      assert.equal((p >>> 8) & 255, p & 255);
    }
  }
});

test("analyzer recommends and auto stays bounded", () => {
  const result = analyze(colours);
  assert.equal(result.recommendedFilters.length, 3);
  for (const v of Object.values(result.autoAdjust)) {
    assert.ok(v >= -1 && v <= 1);
  }
});

test("histogram marks clipped channels", () => {
  const px = Uint32Array.from([rgb(0, 10, 10), rgb(255, 10, 10), rgb(20, 20, 20)]);
  const reading = readHistogram(px, 3, 1);
  assert.equal(reading.clips[0], 1);
  assert.equal(reading.clips[1], 2);
  assert.equal(reading.clips[2], 0);
});

test("oval mask covers the centre and not the corner", () => {
  const mask = emptyMask(1, "oval");
  assert.ok(coverage(mask, 0.5, 0.5) > 0.9);
  assert.equal(coverage(mask, 0.01, 0.01), 0);
  assert.ok(drawnMask(2, "rect", 0.1, 0.1, 0.4, 0.4));
});

test("local mask grades only the covered area", () => {
  const look = emptyLook();
  const mask = emptyMask(1, "rect");
  mask.look.filter = "mono";
  const out = apply(colours, w, h, look, null, [mask]);
  const centre = out[(h / 2) * w + w / 2];
  const corner = out[0];
  assert.equal((centre >>> 16) & 255, (centre >>> 8) & 255);
  assert.equal(corner, colours[0]);
});

test("turning the photo swaps size and keeps pixels", () => {
  const photo = { id: "p", width: 4, height: 2, pixels: Uint32Array.from({ length: 8 }, (_, i) => rgb(i, i, i)) };
  const framed = framePixels(photo, turned(emptyFraming()));
  assert.equal(framed.width, 2);
  assert.equal(framed.height, 4);
  const doc = withFraming({ ...emptyDoc(), photo: "p", aspect: 2 }, turned(emptyFraming()));
  assert.equal(doc.framing.turns, 1);
});

test("hero composite changes only the face opening", () => {
  const art = { width: 192, height: 256, pixels: sampleScene(192, 256) };
  const photo = { width: 200, height: 200, pixels: sampleScene(200, 200) };
  assert.equal(HEROES.length, 23);
  assert.equal(new Set(HEROES.map((h) => h.id)).size, 23);
  for (const hero of HEROES) {
    assert.ok(hero.poses.length >= 1, hero.id);
    for (const pose of hero.poses) {
      const out = composeHero(art, photo, pose, defaultFit());
      const at = (x: number, y: number) => Math.floor(y * 256) * 192 + Math.floor(x * 192);
      assert.equal(out.length, art.pixels.length);
      assert.notEqual(out[at(pose.face.x, pose.face.y + 0.02)], art.pixels[at(pose.face.x, pose.face.y + 0.02)], `${hero.id} ${pose.id}`);
      assert.equal(out[at(0.5, 0.8)], art.pixels[at(0.5, 0.8)]);
      assert.equal(out[0], art.pixels[0]);
      assert.ok(pose.opening.length >= 8, `${hero.id} opening`);
    }
  }
});

test("dragging the face right moves the photo crop left", () => {
  const art = { width: 768, height: 1024, pixels: new Uint32Array(0) };
  const photo = { width: 1000, height: 1000, pixels: new Uint32Array(0) };
  const slot = HEROES[0].poses[0].face;
  const fit = { x: 0.5, y: 0.5, span: 0.2, angle: 0 };
  const moved = draggedFit(fit, slot, slot.span * 768, 0, art, photo);
  assert.ok(Math.abs(moved.x - 0.3) < 1e-9);
  const crop = headCrop({ ...fit, x: 0.02, y: 0.98 }, 1000, 600);
  assert.ok(crop.left >= 0 && crop.top + crop.side <= 600);
});

test("hero generation stops on quota or a content block and falls through on other errors", async () => {
  const real = globalThis.fetch;
  const models = [HERO_MODELS[0], { ...HERO_MODELS[0], root: "https://second.test" }];
  const run = async (error: string) => {
    const seen = new Set<string>();
    globalThis.fetch = (async (input: string) => {
      const url = String(input);
      seen.add(new URL(url).origin);
      if (url.endsWith("/config")) return Response.json({ dependencies: [{ id: 1, api_name: "infer" }] });
      if (url.endsWith("/upload")) return Response.json(["/a", "/b"]);
      if (url.endsWith("/queue/join")) return Response.json({ event_id: "e" });
      if (url.includes("/queue/data")) {
        const done = url.startsWith("https://second.test")
          ? { success: true, output: { data: [{ path: "/out.webp" }, 1] } }
          : { success: false, output: { error } };
        return new Response(`data: ${JSON.stringify({ msg: "process_completed", event_id: "e", ...done })}\n\n`);
      }
      return new Response(new Blob([new Uint8Array(64)], { type: "image/webp" }));
    }) as typeof fetch;
    const result = await generateHero(new Blob(["a"]), new Blob(["b"]), 768, 1024, new AbortController().signal, () => {}, models);
    return { result, tried: seen.size };
  };
  try {
    assert.deepEqual(await run("You have exceeded your ZeroGPU runs limit."), { result: { ok: false, reason: "quota", retryMs: 3_600_000 }, tried: 1 });
    assert.equal(retryAfter("You have exceeded your free GPU quota. Try again in 2:30:00."), 9_000_000);
    assert.deepEqual(await run("This request was blocked by our content filter."), { result: { ok: false, reason: "blocked" }, tried: 1 });
    const other = await run("RuntimeError");
    assert.equal(other.result.ok, true);
    assert.equal(other.tried, 2);
  } finally {
    globalThis.fetch = real;
  }
});
