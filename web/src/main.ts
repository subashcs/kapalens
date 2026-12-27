import "./style.css";
import { analyze } from "./engine/analyzer.ts";
import { cartoonize } from "./engine/cartoon.ts";
import { tryPublicCartoon } from "./cartoonClient.ts";
import {
  ADJ, BANDS, BLENDS, CHANNELS, EFFECTS, FILTERS, emptyLook, type Look,
} from "./engine/look.ts";
import {
  BATCH_LIMIT, CONTACT, RATIOS, centredCrop, cloneDoc, emptyDoc, flippedAcross, flippedDown,
  frameAspect, turned, withFraming, type EditDoc, type Photo, type TextItem,
} from "./engine/doc.ts";
import { drawnFree, drawnMask, hitMask, movedMask, MASK_LIMIT, type MaskKind } from "./engine/mask.ts";
import { drawTexts, finishPixels, framePixels } from "./engine/renderer.ts";
import { histogramLabel, readHistogram, CLIP_HIGHLIGHT, CLIP_SHADOW } from "./engine/histogram.ts";
import { packRgba, unpackRgba } from "./engine/photoEngine.ts";
import { sampleScene } from "./engine/sampleScene.ts";
import { clearDraft, loadDraft, loadSettings, saveDraft, saveSettings, type Settings } from "./store.ts";

type Screen = "home" | "editor" | "privacy" | "cartoon" | "settings";
type Tool = "filters" | "adjust" | "local" | "crop" | "effects" | "text" | "hsl" | "curves" | "double";

const app = document.querySelector("#app")!;
const photos = new Map<string, Photo>();
let docs: EditDoc[] = [];
let index = 0;
let screen: Screen = "home";
let tool: Tool = "filters";
let settings: Settings = loadSettings();
let undo: EditDoc[][] = [];
let redo: EditDoc[][] = [];

let isolate = false;
let compare = false;
let fullscreen = false;
let selectedMask = 0;
let selectedText = 0;
let maskKind: MaskKind = "oval";
let cropShape: number | null = null;
let hslBand = 0;
let curveChannel = 0;
let cartoonUrl: string | null = null;
let cartoonPhoto: Photo | null = null;
let busy: string | null = null;
let toast: string | null = null;
let abort: AbortController | null = null;
let nextId = 1;

const mark = `<svg viewBox="0 0 64 64" aria-hidden="true"><circle cx="32" cy="32" r="18" fill="none" stroke="#E09A4F" stroke-width="4"/><path d="M14 42 C24 42, 26 22, 50 22" fill="none" stroke="#F1F2F2" stroke-width="3"/></svg>`;

function current() { return docs[index]; }
function toastMsg(text: string) {
  toast = text;
  render();
  setTimeout(() => { if (toast === text) { toast = null; render(); } }, 2200);
}

function checkpoint() {
  undo.push(docs.map(cloneDoc));
  redo = [];
}

function restore(stack: EditDoc[]) {
  docs = stack.map(cloneDoc);
  index = Math.min(index, Math.max(docs.length - 1, 0));
}

async function persist() {
  const payload = {
    docs: docs.map((d) => ({ ...d })),
    photos: [...photos.values()].map((p) => ({ id: p.id, width: p.width, height: p.height, pixels: Array.from(p.pixels) })),
    index,
  };
  await saveDraft(payload);
}

async function restoreDraft() {
  const saved = await loadDraft<{ docs: EditDoc[]; photos: { id: string; width: number; height: number; pixels: number[] }[]; index: number }>();
  if (!saved?.docs?.length) return;
  photos.clear();
  for (const p of saved.photos) photos.set(p.id, { ...p, pixels: Uint32Array.from(p.pixels) });
  docs = saved.docs;
  index = saved.index ?? 0;
}

function decodeFile(file: Blob): Promise<Photo> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      const canvas = document.createElement("canvas");
      canvas.width = img.naturalWidth;
      canvas.height = img.naturalHeight;
      const ctx = canvas.getContext("2d")!;
      ctx.drawImage(img, 0, 0);
      const data = ctx.getImageData(0, 0, canvas.width, canvas.height);
      URL.revokeObjectURL(url);
      resolve({ id: crypto.randomUUID(), width: canvas.width, height: canvas.height, pixels: packRgba(data.data, canvas.width, canvas.height) });
    };
    img.onerror = () => { URL.revokeObjectURL(url); reject(new Error("Could not read that photo.")); };
    img.src = url;
  });
}

function paint(canvas: HTMLCanvasElement, pixels: Uint32Array, w: number, h: number, texts: TextItem[] = []) {
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext("2d")!;
  const image = ctx.createImageData(w, h);
  unpackRgba(pixels, image.data);
  ctx.putImageData(image, 0, 0);
  if (texts.length) drawTexts(ctx, w, h, texts);
}

function previewOf(doc: EditDoc, maxSide: number, original = false) {
  const photo = photos.get(doc.photo ?? "");
  if (!photo) return null;
  if (original) {
    const framing = tool === "crop" ? { ...doc.framing, crop: { left: 0, top: 0, right: 1, bottom: 1 } } : doc.framing;
    return framePixels(photo, framing, maxSide);
  }
  const overlay = doc.overlay ? photos.get(doc.overlay) ?? null : null;
  return finishPixels(photo, overlay, doc, maxSide);
}

function thumbUrl(doc: EditDoc) {
  const out = previewOf(doc, 160);
  if (!out) return "";
  const canvas = document.createElement("canvas");
  paint(canvas, out.pixels, out.width, out.height, doc.texts);
  return canvas.toDataURL("image/jpeg", 0.72);
}

async function openPicked(files: FileList | File[], replace: boolean) {
  const list = [...files].filter((f) => f.type.startsWith("image/")).slice(0, BATCH_LIMIT);
  if (!list.length) return;
  if ([...files].length > BATCH_LIMIT) toastMsg("Only the first 30 photos were opened.");
  busy = "Opening photos";
  render();
  try {
    const opened: { photo: Photo; doc: EditDoc }[] = [];
    for (const file of list) {
      const photo = await decodeFile(file);
      opened.push({ photo, doc: { ...emptyDoc(), photo: photo.id, aspect: photo.width / photo.height } });
    }
    if (replace) photos.clear();
    for (const item of opened) photos.set(item.photo.id, item.photo);
    docs = replace ? opened.map((x) => x.doc) : [...docs, ...opened.map((x) => x.doc)].slice(0, BATCH_LIMIT);
    index = replace ? 0 : Math.max(0, docs.length - opened.length);
    undo = [];
    redo = [];
    screen = "editor";
    await persist();
  } catch {
    toastMsg("Could not read that photo.");
  }
  busy = null;
  render();
}

function pick(multiple: boolean, capture = false) {
  const input = document.createElement("input");
  input.type = "file";
  input.accept = "image/*";
  input.multiple = multiple;
  if (capture) input.capture = "environment";
  input.onchange = () => { if (input.files) void openPicked(input.files, screen === "home"); };
  input.click();
}

function applyLook(mut: (look: Look) => void, all = !isolate) {
  const targets = all ? docs : [current()];
  for (const doc of targets) mut(doc.look);
}

async function exportCurrent(share: boolean) {
  const doc = current();
  const photo = photos.get(doc.photo ?? "");
  if (!photo) return;
  busy = "Saving";
  render();
  const overlay = doc.overlay ? photos.get(doc.overlay) ?? null : null;
  const out = finishPixels(photo, overlay, doc, 0);
  const canvas = document.createElement("canvas");
  paint(canvas, out.pixels, out.width, out.height, doc.texts);
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.95));
  busy = null;
  if (!blob) { toastMsg("Could not save that photo."); render(); return; }
  if (share && navigator.share) {
    const file = new File([blob], "kapalens.jpg", { type: "image/jpeg" });
    try { await navigator.share({ files: [file], title: "Kapalens" }); } catch { /* cancelled */ }
  } else {
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "kapalens.jpg";
    a.click();
    URL.revokeObjectURL(a.href);
  }
  render();
}

async function runCartoon(file: File) {
  busy = "Making cartoon";
  abort = new AbortController();
  render();
  try {
    const photo = await decodeFile(file);
    cartoonPhoto = photo;
    const canvas = document.createElement("canvas");
    paint(canvas, photo.pixels, photo.width, photo.height);
    const jpeg = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.92));
    let result: Photo | null = null;
    if (jpeg) {
      const remote = await tryPublicCartoon(jpeg, abort.signal, (label) => { busy = label; render(); });
      if (remote) result = await decodeFile(remote);
    }
    if (!result) {
      busy = "Drawing on this device";
      render();
      const pixels = cartoonize(photo.pixels, photo.width, photo.height);
      result = { id: crypto.randomUUID(), width: photo.width, height: photo.height, pixels };
    }
    cartoonPhoto = result;
    const out = document.createElement("canvas");
    paint(out, result.pixels, result.width, result.height);
    cartoonUrl = out.toDataURL("image/jpeg", 0.95);
    screen = "cartoon";
  } catch {
    if (!abort?.signal.aborted) toastMsg("Could not make that cartoon.");
  }
  busy = null;
  abort = null;
  render();
}

function home() {
  const hasDraft = docs.some((d) => d.photo);
  const sheet = hasDraft
    ? `<div class="sheet"><div class="drafts ${docs.length === 1 ? "one" : docs.length <= 4 ? "few" : "many"}">${docs.map((d) => `<img alt="Photo being edited" src="${thumbUrl(d)}">`).join("")}</div>
        <button class="remove-draft" data-act="remove" aria-label="Remove photos">×</button>
        <div class="sheet-actions"><button class="btn primary" data-act="continue">Continue editing</button></div></div>`
    : `<div class="sheet"><div class="contact" id="contact"></div></div>`;
  return `<div class="home">
    <div class="home-side">
      <div>
        <div class="mark">${mark}<h1 class="wordmark">Kapalens</h1></div>
        <p class="lede">Colour grading that stays on this device.</p>
      </div>
      <div class="actions">
        <button class="btn primary" data-act="choose">Choose photos</button>
        <button class="btn" data-act="camera">Take a photo</button>
        <button class="btn" data-act="cartoon">Superhero cartoon</button>
        <button class="btn quiet" data-act="privacy">Privacy</button>
      </div>
    </div>
    ${sheet}
  </div>`;
}

function fillContact() {
  const host = document.querySelector("#contact");
  if (!host) return;
  const scene = sampleScene(120, 150);
  for (const id of CONTACT) {
    const look = emptyLook();
    look.filter = id;
    const canvas = document.createElement("canvas");
    const graded = id === "none" ? scene : finishPixels({ id: "s", width: 120, height: 150, pixels: scene }, null, { ...emptyDoc(), look }, 0).pixels;
    paint(canvas, graded, 120, 150);
    host.append(canvas);
  }
}

function editor() {
  const doc = current();
  const tools: [Tool, string][] = [
    ["filters", "Filters"], ["adjust", "Adjust"], ["local", "Local"], ["crop", "Crop"], ["effects", "Effects"],
    ["text", "Text"], ["hsl", "HSL"], ["curves", "Curves"], ["double", "Double"],
  ];
  return `<div class="editor ${fullscreen ? "full" : ""}">
    ${fullscreen ? "" : `<div class="topbar">
      <button class="icon" data-act="home" aria-label="Home">←</button>
      <button class="icon" data-act="undo" aria-label="Undo">↶</button>
      <button class="icon" data-act="redo" aria-label="Redo">↷</button>
      <button class="icon" data-act="auto">Auto</button>
      <span class="grow"></span>
      <button class="icon" data-act="full" aria-label="Full screen">⛶</button>
      <button class="icon" data-act="settings" aria-label="Settings">⚙</button>
      <button class="icon" data-act="share">Share</button>
      <button class="btn primary" data-act="save">Save</button>
    </div>`}
    <div class="stage" id="stage">
      <canvas id="photo"></canvas>
      ${settings.histogram ? `<canvas class="hist" id="hist"></canvas>` : ""}
    </div>
    ${fullscreen ? "" : `
      <div class="film">${docs.map((d, i) => `<button class="${i === index ? "on" : ""}" data-photo="${i}"><img alt="" src="${thumbUrl(d)}"></button>`).join("")}
        ${docs.length < BATCH_LIMIT ? `<button data-act="add">+</button>` : ""}</div>
      <div class="tools">${tools.map(([id, label]) => `<button class="${tool === id ? "on" : ""}" data-tool="${id}">${label}</button>`).join("")}</div>
      <div class="panel">${panel(doc)}</div>`}
  </div>`;
}

function panel(doc: EditDoc) {
  if (tool === "filters") {
    const rec = photos.get(doc.photo ?? "") ? analyze(photos.get(doc.photo ?? "")!.pixels).recommendedFilters : [];
    return `<div class="chips">${FILTERS.map((f) => `<button class="chip ${doc.look.filter === f.id ? "on" : ""}" data-filter="${f.id}">${f.label}${rec.includes(f.id) ? " ·" : ""}</button>`).join("")}</div>
      ${slider("Strength", doc.look.strength, 0, 1, "strength")}`;
  }
  if (tool === "adjust") {
    return ADJ.map((a) => slider(a.label, doc.look.adjust[a.id], a.signed ? -1 : 0, 1, a.id)).join("")
      + `<div class="row"><button class="chip ${isolate ? "on" : ""}" data-act="isolate">${isolate ? "This photo" : "Whole batch"}</button></div>`;
  }
  if (tool === "local") {
    const mask = doc.masks[selectedMask];
    return `<div class="row">
        <button class="chip ${maskKind === "oval" ? "on" : ""}" data-kind="oval">Oval</button>
        <button class="chip ${maskKind === "rect" ? "on" : ""}" data-kind="rect">Rectangle</button>
        <button class="chip ${maskKind === "free" ? "on" : ""}" data-kind="free">Freehand</button>
        <button class="chip" data-act="delmask">Delete</button>
      </div>
      <div class="chips">${doc.masks.map((m, i) => `<button class="chip ${i === selectedMask ? "on" : ""}" data-mask="${i}">${m.kind} ${i + 1}</button>`).join("")}</div>
      ${mask ? slider("Feather", mask.feather, 0, 1, "feather") + `<div class="row"><button class="chip ${mask.invert ? "on" : ""}" data-act="invert">Invert</button></div>
        <div class="chips">${FILTERS.map((f) => `<button class="chip ${mask.look.filter === f.id ? "on" : ""}" data-local-filter="${f.id}">${f.label}</button>`).join("")}</div>
        ${ADJ.filter((a) => a.id !== "sharpness" && a.id !== "grain" && a.id !== "vignette").map((a) => slider(a.label, mask.look.adjust[a.id], a.signed ? -1 : 0, 1, `local-${a.id}`)).join("")}` : `<p>Draw on the photo to grade one area.</p>`}`;
  }
  if (tool === "crop") {
    return `<div class="row">
      ${RATIOS.map((r) => `<button class="chip ${cropShape === r.shape ? "on" : ""}" data-ratio="${r.shape ?? "free"}">${r.label}</button>`).join("")}
      <button class="chip" data-act="turn">Rotate</button>
      <button class="chip" data-act="flip">Flip</button>
      <button class="chip" data-act="flipv">Flip down</button>
    </div>`;
  }
  if (tool === "effects") {
    return `<div class="chips">${EFFECTS.map((e) => `<button class="chip ${doc.look.effect === e.id ? "on" : ""}" data-effect="${e.id}">${e.label}</button>`).join("")}</div>
      ${slider("Amount", doc.look.effectAmount, 0, 1, "effectAmount")}`;
  }
  if (tool === "text") {
    const t = doc.texts[selectedText];
    return `<div class="row"><button class="chip" data-act="addtext">Add text</button><button class="chip" data-act="deltext">Delete</button></div>
      ${t ? `<input data-text="body" value="${t.text.replaceAll('"', "&quot;")}" />
        ${slider("Size", t.size, 0.03, 0.3, "textSize")}
        ${slider("Angle", t.angle, -180, 180, "textAngle")}
        <div class="chips">${(["plain", "shadow", "outline", "label"] as const).map((f) => `<button class="chip ${t.finish === f ? "on" : ""}" data-finish="${f}">${f}</button>`).join("")}</div>` : ""}`;
  }
  if (tool === "hsl") {
    const band = doc.look.hsl[hslBand];
    return `<div class="chips">${BANDS.map((b, i) => `<button class="chip ${hslBand === i ? "on" : ""}" data-band="${i}">${b.label}</button>`).join("")}</div>
      ${slider("Hue", band.hue, -1, 1, "hslHue")}${slider("Sat", band.sat, -1, 1, "hslSat")}${slider("Lum", band.lum, -1, 1, "hslLum")}`;
  }
  if (tool === "curves") {
    return `<div class="chips">${CHANNELS.map((c, i) => `<button class="chip ${curveChannel === i ? "on" : ""}" data-channel="${i}">${c}</button>`).join("")}</div>
      <canvas id="curve" width="320" height="120"></canvas>
      <p>Drag the curve. Double-click resets this channel.</p>`;
  }
  return `<div class="row">
      <button class="chip" data-act="overlay">Choose overlay</button>
      <button class="chip" data-act="clearover">Clear</button>
    </div>
    <div class="chips">${BLENDS.map((b) => `<button class="chip ${doc.look.blend === b.id ? "on" : ""}" data-blend="${b.id}">${b.label}</button>`).join("")}</div>
    ${slider("Amount", doc.look.blendAmount, 0, 1, "blendAmount")}`;
}

function slider(label: string, value: number, min: number, max: number, key: string) {
  return `<label class="slider"><span>${label}</span><input type="range" min="${min}" max="${max}" step="0.01" value="${value}" data-slide="${key}"><span>${value.toFixed(2)}</span></label>`;
}

function privacy() {
  return `<div class="page">
    <button class="btn quiet" data-act="back">Back</button>
    <h1>Privacy</h1>
    <p>Kapalens has no account, ads, or analytics. Photos you edit stay on this device. Location is never written into exports.</p>
    <p>Superhero cartoon is the only network feature. If you start it, Kapalens may send that one photo over HTTPS to free public cartoon models. If those models are busy or the browser blocks the call, Kapalens draws the look on this device.</p>
    <p>Drafts stay in this browser until you remove them. Saved pictures download to your device.</p>
  </div>`;
}

function settingsPage() {
  return `<div class="page">
    <button class="btn quiet" data-act="editor">Back</button>
    <h1>Settings</h1>
    <label class="row"><input type="checkbox" data-set="histogram" ${settings.histogram ? "checked" : ""}> Histogram</label>
    <label class="row"><input type="checkbox" data-set="clipping" ${settings.clipping ? "checked" : ""}> Clipping marks</label>
    <p><button class="btn quiet" data-act="privacy">Privacy</button></p>
  </div>`;
}

function cartoonPage() {
  return `<div class="page">
    <h1>Superhero cartoon</h1>
    ${cartoonUrl ? `<img alt="Cartoon result" src="${cartoonUrl}" style="width:100%;background:#111">` : ""}
    <div class="row" style="margin-top:16px">
      <button class="btn primary" data-act="savecartoon">Save</button>
      <button class="btn" data-act="discardcartoon">Discard</button>
    </div>
  </div>`;
}

function drawStage() {
  const canvas = document.querySelector<HTMLCanvasElement>("#photo");
  const doc = current();
  if (!canvas || !doc) return;
  const stage = document.querySelector("#stage")!;
  const maxSide = Math.max(stage.clientWidth, stage.clientHeight, 320);
  const out = previewOf(doc, Math.min(1400, maxSide * 2), compare || tool === "crop");
  if (!out) return;
  let pixels = out.pixels;
  if (settings.clipping && !compare) {
    const reading = readHistogram(pixels, out.width, out.height);
    pixels = pixels.slice();
    for (let i = 0; i < pixels.length; i++) {
      if (reading.clips[i] === CLIP_SHADOW) pixels[i] = 0xff2a6cff;
      if (reading.clips[i] === CLIP_HIGHLIGHT) pixels[i] = 0xffff3b30;
    }
  }
  paint(canvas, pixels, out.width, out.height, compare || tool === "crop" ? [] : doc.texts);
  const ctx = canvas.getContext("2d")!;
  if (tool === "crop") drawCrop(ctx, canvas, doc);
  if (tool === "local") drawMasks(ctx, canvas, doc);
  if (settings.histogram) drawHist(pixels, out.width, out.height);
}

function drawCrop(ctx: CanvasRenderingContext2D, canvas: HTMLCanvasElement, doc: EditDoc) {
  const c = doc.framing.crop;
  ctx.strokeStyle = "#E09A4F";
  ctx.lineWidth = 2;
  ctx.strokeRect(c.left * canvas.width, c.top * canvas.height, (c.right - c.left) * canvas.width, (c.bottom - c.top) * canvas.height);
}

function drawMasks(ctx: CanvasRenderingContext2D, canvas: HTMLCanvasElement, doc: EditDoc) {
  ctx.strokeStyle = "#E09A4F";
  ctx.lineWidth = 2;
  for (const mask of doc.masks) {
    const x = mask.left * canvas.width;
    const y = mask.top * canvas.height;
    const w = (mask.right - mask.left) * canvas.width;
    const h = (mask.bottom - mask.top) * canvas.height;
    if (mask.kind === "oval") {
      ctx.beginPath();
      ctx.ellipse(x + w / 2, y + h / 2, w / 2, h / 2, 0, 0, Math.PI * 2);
      ctx.stroke();
    } else if (mask.kind === "free" && mask.points.length) {
      ctx.beginPath();
      mask.points.forEach((p, i) => i ? ctx.lineTo(p.x * canvas.width, p.y * canvas.height) : ctx.moveTo(p.x * canvas.width, p.y * canvas.height));
      ctx.closePath();
      ctx.stroke();
    } else ctx.strokeRect(x, y, w, h);
  }
}

function drawHist(pixels: Uint32Array, w: number, h: number) {
  const canvas = document.querySelector<HTMLCanvasElement>("#hist");
  if (!canvas) return;
  const reading = readHistogram(pixels, w, h);
  canvas.setAttribute("aria-label", histogramLabel(reading));
  const ctx = canvas.getContext("2d")!;
  ctx.clearRect(0, 0, canvas.width, canvas.height);
  const peak = Math.max(1, ...reading.red, ...reading.green, ...reading.blue);
  const plot = (bins: Int32Array, color: string) => {
    ctx.beginPath();
    ctx.strokeStyle = color;
    for (let i = 0; i < 256; i++) {
      const x = (i / 255) * canvas.width;
      const y = canvas.height - (bins[i] / peak) * canvas.height;
      i ? ctx.lineTo(x, y) : ctx.moveTo(x, y);
    }
    ctx.stroke();
  };
  plot(reading.red, "#e07070");
  plot(reading.green, "#70c070");
  plot(reading.blue, "#7090e0");
}

function drawCurve() {
  const canvas = document.querySelector<HTMLCanvasElement>("#curve");
  const doc = current();
  if (!canvas || !doc) return;
  const ctx = canvas.getContext("2d")!;
  ctx.fillStyle = "#242628";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.strokeStyle = "#E09A4F";
  ctx.beginPath();
  doc.look.curves[curveChannel].forEach((p, i) => {
    const x = p.x * canvas.width;
    const y = (1 - p.y) * canvas.height;
    i ? ctx.lineTo(x, y) : ctx.moveTo(x, y);
  });
  ctx.stroke();
}

function bindStage() {
  const canvas = document.querySelector<HTMLCanvasElement>("#photo");
  if (!canvas) return;
  let hold: number | null = null;
  let start: { x: number; y: number; u: number; v: number } | null = null;
  let path: { x: number; y: number }[] = [];
  let mode: "none" | "draw" | "move" | "swipe" | "crop" = "none";
  const pos = (e: PointerEvent) => {
    const r = canvas.getBoundingClientRect();
    return { x: e.clientX, y: e.clientY, u: (e.clientX - r.left) / r.width, v: (e.clientY - r.top) / r.height };
  };
  canvas.onpointerdown = (e) => {
    canvas.setPointerCapture(e.pointerId);
    start = pos(e);
    hold = window.setTimeout(() => { compare = true; drawStage(); }, 280);
    if (tool === "local") {
      const hit = current().masks.findIndex((m) => hitMask(m, start!.u, start!.v, 0.03));
      if (hit >= 0) { selectedMask = hit; mode = "move"; checkpoint(); }
      else { mode = "draw"; path = [{ x: start.u, y: start.v }]; checkpoint(); }
    } else if (tool === "crop") {
      mode = "crop";
      checkpoint();
    } else if (tool === "text") {
      const t = current().texts.find((item) => Math.hypot(item.x - start!.u, item.y - start!.v) < 0.08);
      if (t) { selectedText = current().texts.indexOf(t); checkpoint(); }
    } else mode = "swipe";
  };
  canvas.onpointermove = (e) => {
    if (!start) return;
    const now = pos(e);
    if (Math.hypot(now.x - start.x, now.y - start.y) > 8 && hold) { clearTimeout(hold); hold = null; }
    if (compare) return;
    if (mode === "draw" && maskKind === "free") path.push({ x: now.u, y: now.v });
    if (mode === "move") {
      const mask = current().masks[selectedMask];
      current().masks[selectedMask] = movedMask(mask, now.u - start.u, now.v - start.v);
      start = now;
      drawStage();
    }
    if (mode === "crop") {
      const crop = current().framing.crop;
      const onLeft = Math.abs(start.u - crop.left) < Math.abs(start.u - crop.right);
      const onTop = Math.abs(start.v - crop.top) < Math.abs(start.v - crop.bottom);
      current().framing.crop = resizedSafe(crop, onLeft, onTop, now.u, now.v);
      drawStage();
    }
    if (tool === "text" && current().texts[selectedText] && e.buttons) {
      current().texts[selectedText].x = now.u;
      current().texts[selectedText].y = now.v;
      drawStage();
    }
  };
  canvas.onpointerup = (e) => {
    if (hold) { clearTimeout(hold); hold = null; }
    if (compare) { compare = false; drawStage(); start = null; return; }
    const now = pos(e);
    if (mode === "draw" && start) {
      if (current().masks.length >= MASK_LIMIT) toastMsg("This photo already has 8 masks.");
      else {
        const mask = maskKind === "free" ? drawnFree(nextId++, path) : drawnMask(nextId++, maskKind, start.u, start.v, now.u, now.v);
        if (mask) { current().masks.push(mask); selectedMask = current().masks.length - 1; }
      }
    }
    if (mode === "swipe" && start && Math.abs(now.x - start.x) > 60 && tool !== "crop" && tool !== "text" && tool !== "local") {
      index = Math.min(docs.length - 1, Math.max(0, index + (now.x < start.x ? 1 : -1)));
    }
    start = null;
    mode = "none";
    void persist();
    render();
  };
}

function resizedSafe(crop: EditDoc["framing"]["crop"], onLeft: boolean, onTop: boolean, x: number, y: number) {
  const ax = onLeft ? crop.right : crop.left;
  const ay = onTop ? crop.bottom : crop.top;
  const roomX = onLeft ? ax : 1 - ax;
  const roomY = onTop ? ay : 1 - ay;
  let w = Math.min(Math.max(onLeft ? ax - x : x - ax, Math.min(0.1, roomX)), roomX);
  let h = Math.min(Math.max(onTop ? ay - y : y - ay, Math.min(0.1, roomY)), roomY);
  if (cropShape != null) {
    w = Math.max(w, h * cropShape);
    h = w / cropShape;
    const fit = Math.min(1, roomX / w, roomY / h);
    w *= fit; h *= fit;
  }
  return { left: onLeft ? ax - w : ax, top: onTop ? ay - h : ay, right: onLeft ? ax : ax + w, bottom: onTop ? ay : ay + h };
}

function bindCurve() {
  const canvas = document.querySelector<HTMLCanvasElement>("#curve");
  if (!canvas) return;
  const point = (e: PointerEvent) => {
    const r = canvas.getBoundingClientRect();
    return { x: Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, 1 - (e.clientY - r.top) / r.height)) };
  };
  canvas.onpointerdown = (e) => {
    checkpoint();
    const p = point(e);
    const curve = current().look.curves[curveChannel];
    const near = curve.findIndex((c) => Math.hypot(c.x - p.x, c.y - p.y) < 0.08);
    if (near >= 0) curve[near] = p;
    else curve.push(p);
    curve.sort((a, b) => a.x - b.x);
    drawCurve();
    drawStage();
  };
  canvas.ondblclick = () => {
    checkpoint();
    current().look.curves[curveChannel] = [{ x: 0, y: 0 }, { x: 1, y: 1 }];
    render();
  };
}

function render() {
  if (screen === "home") app.innerHTML = home();
  else if (screen === "privacy") app.innerHTML = privacy();
  else if (screen === "settings") app.innerHTML = settingsPage();
  else if (screen === "cartoon") app.innerHTML = cartoonPage();
  else app.innerHTML = editor();
  if (busy) app.insertAdjacentHTML("beforeend", `<div class="busy"><div><p>${busy}</p><button class="btn" data-act="cancel">Cancel</button></div></div>`);
  if (toast) app.insertAdjacentHTML("beforeend", `<div class="toast">${toast}</div>`);
  if (screen === "home") fillContact();
  if (screen === "editor") {
    drawStage();
    bindStage();
    drawCurve();
    bindCurve();
  }
}

app.addEventListener("click", async (e) => {
  const t = (e.target as HTMLElement).closest("button, input, [data-photo]") as HTMLElement | null;
  if (!t) return;
  const act = t.dataset.act;
  if (t.dataset.photo) { index = Number(t.dataset.photo); render(); return; }
  if (t.dataset.tool) { tool = t.dataset.tool as Tool; render(); return; }
  if (t.dataset.filter) { checkpoint(); applyLook((look) => { look.filter = t.dataset.filter!; }); await persist(); render(); return; }
  if (t.dataset.localFilter) {
    checkpoint();
    const mask = current().masks[selectedMask];
    if (mask) mask.look.filter = t.dataset.localFilter;
    await persist(); render(); return;
  }
  if (t.dataset.effect) { checkpoint(); applyLook((look) => { look.effect = t.dataset.effect as Look["effect"]; }); await persist(); render(); return; }
  if (t.dataset.blend) { checkpoint(); applyLook((look) => { look.blend = t.dataset.blend as Look["blend"]; }); await persist(); render(); return; }
  if (t.dataset.kind) { maskKind = t.dataset.kind as MaskKind; render(); return; }
  if (t.dataset.mask) { selectedMask = Number(t.dataset.mask); render(); return; }
  if (t.dataset.band) { hslBand = Number(t.dataset.band); render(); return; }
  if (t.dataset.channel) { curveChannel = Number(t.dataset.channel); render(); return; }
  if (t.dataset.ratio) {
    checkpoint();
    cropShape = t.dataset.ratio === "free" ? null : Number(t.dataset.ratio);
    if (cropShape) current().framing.crop = centredCrop(cropShape / frameAspect(current()));
    await persist(); render(); return;
  }
  if (t.dataset.finish) { checkpoint(); current().texts[selectedText].finish = t.dataset.finish as TextItem["finish"]; render(); return; }
  if (act === "choose") {
    if (docs.length && !confirm("Start with a new photo? It replaces the photos you're working on.")) return;
    pick(true); return;
  }
  if (act === "camera") {
    if (docs.length && !confirm("Start with a new photo? It replaces the photos you're working on.")) return;
    pick(false, true); return;
  }
  if (act === "cartoon") {
    if (!confirm("Kapalens may send this one photo over HTTPS to free public cartoon models. If those models are busy, Kapalens draws the look on this device. Colour grading never leaves the device.")) return;
    const input = document.createElement("input");
    input.type = "file"; input.accept = "image/*";
    input.onchange = () => { if (input.files?.[0]) void runCartoon(input.files[0]); };
    input.click();
    return;
  }
  if (act === "privacy") { screen = "privacy"; render(); return; }
  if (act === "back") { screen = docs.length && current() ? "editor" : "home"; if (screen === "editor" && !docs.length) screen = "home"; render(); return; }
  if (act === "continue") { screen = "editor"; render(); return; }
  if (act === "home") { screen = "home"; render(); return; }
  if (act === "remove") {
    if (confirm("Remove these photos? Saved pictures are kept.")) {
      docs = []; photos.clear(); await clearDraft(); render();
    }
    return;
  }
  if (act === "undo" && undo.length) { redo.push(docs.map(cloneDoc)); restore(undo.pop()!); await persist(); render(); return; }
  if (act === "redo" && redo.length) { undo.push(docs.map(cloneDoc)); restore(redo.pop()!); await persist(); render(); return; }
  if (act === "auto") {
    checkpoint();
    const photo = photos.get(current().photo ?? "");
    if (photo) {
      const result = analyze(photo.pixels);
      applyLook((look) => { look.adjust = { ...look.adjust, ...result.autoAdjust }; if (look.filter === "none") look.filter = result.recommendedFilters[0]; });
    }
    await persist(); render(); return;
  }
  if (act === "full") { fullscreen = !fullscreen; render(); return; }
  if (act === "settings") { screen = "settings"; render(); return; }
  if (act === "editor") { screen = "editor"; render(); return; }
  if (act === "save") { await exportCurrent(false); return; }
  if (act === "share") { await exportCurrent(true); return; }
  if (act === "add") { pick(true); return; }
  if (act === "isolate") { isolate = !isolate; render(); return; }
  if (act === "turn") { checkpoint(); docs[index] = withFraming(current(), turned(current().framing)); await persist(); render(); return; }
  if (act === "flip") { checkpoint(); docs[index] = withFraming(current(), flippedAcross(current().framing)); await persist(); render(); return; }
  if (act === "flipv") { checkpoint(); docs[index] = withFraming(current(), flippedDown(current().framing)); await persist(); render(); return; }
  if (act === "delmask") { checkpoint(); current().masks.splice(selectedMask, 1); selectedMask = 0; await persist(); render(); return; }
  if (act === "invert") { checkpoint(); current().masks[selectedMask].invert = !current().masks[selectedMask].invert; render(); return; }
  if (act === "addtext") {
    checkpoint();
    current().texts.push({ id: nextId++, text: "Kapalens", x: 0.5, y: 0.5, size: 0.09, angle: 0, color: "#F1F2F2", font: "sans", finish: "shadow" });
    selectedText = current().texts.length - 1;
    render(); return;
  }
  if (act === "deltext") { checkpoint(); current().texts.splice(selectedText, 1); selectedText = 0; render(); return; }
  if (act === "overlay") {
    const input = document.createElement("input");
    input.type = "file"; input.accept = "image/*";
    input.onchange = async () => {
      if (!input.files?.[0]) return;
      checkpoint();
      const photo = await decodeFile(input.files[0]);
      photos.set(photo.id, photo);
      current().overlay = photo.id;
      await persist(); render();
    };
    input.click();
    return;
  }
  if (act === "clearover") { checkpoint(); current().overlay = null; render(); return; }
  if (act === "savecartoon" && cartoonPhoto) {
    const canvas = document.createElement("canvas");
    paint(canvas, cartoonPhoto.pixels, cartoonPhoto.width, cartoonPhoto.height);
    const a = document.createElement("a");
    a.href = canvas.toDataURL("image/jpeg", 0.95);
    a.download = "kapalens-cartoon.jpg";
    a.click();
    return;
  }
  if (act === "discardcartoon") { cartoonPhoto = null; cartoonUrl = null; screen = "home"; render(); return; }
  if (act === "cancel") { abort?.abort(); busy = null; render(); }
});

app.addEventListener("pointerdown", (e) => {
  const input = e.target as HTMLInputElement;
  if (input.dataset.slide) checkpoint();
});
app.addEventListener("input", async (e) => {
  const input = e.target as HTMLInputElement;
  if (input.dataset.set) {
    settings = { ...settings, [input.dataset.set]: input.checked };
    saveSettings(settings);
    return;
  }
  if (input.dataset.text === "body") {
    current().texts[selectedText].text = input.value;
    drawStage();
    return;
  }
  const key = input.dataset.slide;
  if (!key) return;
  const value = Number(input.value);
  const doc = current();
  if (key === "strength") applyLook((look) => { look.strength = value; });
  else if (key === "effectAmount") applyLook((look) => { look.effectAmount = value; });
  else if (key === "blendAmount") applyLook((look) => { look.blendAmount = value; });
  else if (key === "feather") doc.masks[selectedMask].feather = value;
  else if (key.startsWith("local-")) doc.masks[selectedMask].look.adjust[key.slice(6) as keyof Look["adjust"]] = value;
  else if (key === "hslHue") doc.look.hsl[hslBand].hue = value;
  else if (key === "hslSat") doc.look.hsl[hslBand].sat = value;
  else if (key === "hslLum") doc.look.hsl[hslBand].lum = value;
  else if (key === "textSize") doc.texts[selectedText].size = value;
  else if (key === "textAngle") doc.texts[selectedText].angle = value;
  else if (key in doc.look.adjust) applyLook((look) => { look.adjust[key as keyof Look["adjust"]] = value; });
  drawStage();
});
app.addEventListener("change", async (e) => {
  const input = e.target as HTMLInputElement;
  if (input.dataset.slide || input.dataset.text) await persist();
});

window.addEventListener("keydown", (e) => {
  if (e.key === "Escape" && fullscreen) { fullscreen = false; render(); }
});
window.addEventListener("resize", () => { if (screen === "editor") drawStage(); });

await restoreDraft();
render();
