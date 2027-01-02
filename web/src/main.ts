import "./style.css";
import { analyze } from "./engine/analyzer.ts";
import { bindHero, heroClick, heroInput, heroPage, openHero } from "./heroScreen.ts";
import { openScanner, paintScan, scanClick, scanPointerDown, scanPointerMove, scanPointerUp, scanView } from "./scanScreen.ts";
import { openSigner, paintSign, signClick, signInput, signPointerDown, signPointerMove, signPointerUp, signView } from "./signScreen.ts";
import {
  ADJ, BANDS, BLENDS, CHANNELS, EFFECTS, FILTERS, emptyAdjust, emptyLook, type AdjId, type Look,
} from "./engine/look.ts";
import {
  BATCH_LIMIT, CONTACT, FULL_CROP, centredCrop, cloneDoc, emptyDoc, emptyFraming, flippedAcross, flippedDown,
  frameAspect, movedCrop, resizedCrop, turned, withFraming, type Crop, type EditDoc, type Photo, type TextFinish, type TextFont, type TextItem,
} from "./engine/doc.ts";
import { drawnFree, drawnMask, hitMask, movedMask, MASK_LIMIT, type MaskKind } from "./engine/mask.ts";
import { drawTexts, finishPixels, framePixels } from "./engine/renderer.ts";
import { histogramLabel, readHistogram, CLIP_HIGHLIGHT, CLIP_SHADOW } from "./engine/histogram.ts";
import { curveLut, packRgba, unpackRgba } from "./engine/photoEngine.ts";
import { sampleScene } from "./engine/sampleScene.ts";
import { clearDraft, loadDraft, loadSettings, saveDraft, saveSettings, type Settings } from "./store.ts";

type Screen = "home" | "editor" | "privacy" | "cartoon" | "scan" | "sign";
type Tool = "filters" | "adjust" | "local" | "crop" | "effects" | "text" | "hsl" | "curves" | "double";
type Dialog = {
  title: string;
  body: string;
  confirm: string;
  cancel?: string;
  act: string;
};
type CropHandle = "tl" | "tr" | "bl" | "br" | "move" | "new";

const CROP_RATIOS: { label: string; shape: number | null }[] = [
  { label: "Free", shape: null },
  { label: "Original", shape: 0 },
  { label: "1:1", shape: 1 },
  { label: "4:5", shape: 4 / 5 },
  { label: "3:4", shape: 3 / 4 },
  { label: "9:16", shape: 9 / 16 },
  { label: "16:9", shape: 16 / 9 },
  { label: "3:2", shape: 3 / 2 },
];
const TEXT_FONTS: { id: TextFont; label: string }[] = [
  { id: "sans", label: "Sans" }, { id: "serif", label: "Serif" }, { id: "heavy", label: "Heavy" },
  { id: "narrow", label: "Narrow" }, { id: "script", label: "Script" }, { id: "typed", label: "Typed" },
];
const TEXT_FINISHES: { id: TextFinish; label: string }[] = [
  { id: "plain", label: "Plain" }, { id: "shadow", label: "Shadow" }, { id: "outline", label: "Outline" }, { id: "label", label: "Label" },
];
const INKS = ["#FFFFFF", "#16181A", "#F4E3C1", "#FFC83D", "#FF7A45", "#E23D4B", "#F29BBB", "#9B7BE0", "#3E7BE0", "#56C2B8", "#4F9A54"];
const TONAL = ADJ.filter((a) => a.id !== "sharpness" && a.id !== "grain" && a.id !== "vignette");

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
let settingsOpen = false;
let privacyFrom: Screen = "home";
let selectedMask = 0;
let selectedText = 0;
let maskKind: MaskKind = "oval";
let cropShape: number | null = null;
let cropRatio: number | null = null;
let hslBand = 0;
let curveChannel = 0;
let adjustId: AdjId = "exposure";
let localAdj: AdjId = "exposure";
let localPane: "filter" | "adjust" | "feather" = "filter";
let busy: string | null = null;
let toast: string | null = null;
let abort: AbortController | null = null;
let nextId = 1;
let dialog: Dialog | null = null;
let pending: (() => void) | null = null;
let textDraft: { id: number | null; value: string } | null = null;

const mark = `<svg viewBox="0 0 64 64" aria-hidden="true"><circle cx="32" cy="32" r="18" fill="none" stroke="#E09A4F" stroke-width="4"/><path d="M14 42 C24 42, 26 22, 50 22" fill="none" stroke="#F1F2F2" stroke-width="3"/></svg>`;
const icons = {
  back: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  settings: `<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="3" fill="none" stroke="currentColor" stroke-width="2"/><path d="M12 3.5v2.2M12 18.3v2.2M4.8 7.2l1.9 1.1M17.3 15.7l1.9 1.1M4.8 16.8l1.9-1.1M17.3 8.3l1.9-1.1" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  share: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 4v10M8 8l4-4 4 4M6 14v5h12v-5" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  full: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 4H4v4M16 4h4v4M8 20H4v-4M16 20h4v-4" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  close: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6 6 18" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  photos: `<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="6" width="16" height="13" fill="none" stroke="currentColor" stroke-width="2"/><path d="m7 15 3-3 3 3 2-2 3 3" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  camera: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 8h4l2-2h4l2 2h4v11H4z" fill="none" stroke="currentColor" stroke-width="2"/><circle cx="12" cy="13" r="3" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  scan: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3M6 12h12" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
  spark: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3v4M12 17v4M3 12h4M17 12h4M6 6l2.5 2.5M15.5 15.5 18 18M18 6l-2.5 2.5M8.5 15.5 6 18" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
};

function current() { return docs[index]; }
function hasDraft() { return docs.some((d) => d.photo); }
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

function ask(next: Dialog, then: () => void) {
  dialog = next;
  pending = then;
  render();
}

async function openPicked(files: FileList | File[], replace: boolean) {
  const list = [...files].filter((f) => f.type.startsWith("image/")).slice(0, BATCH_LIMIT);
  if (!list.length) return;
  if ([...files].length > BATCH_LIMIT) toastMsg("Only the first 30 photos were opened.");
  busy = "Opening photos…";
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
    fullscreen = false;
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
  input.hidden = true;
  if (capture) input.capture = "environment";
  input.onchange = () => { input.remove(); if (input.files) void openPicked(input.files, screen === "home"); };
  document.body.append(input);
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
  busy = "Saving…";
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
    toastMsg("Saved.");
    return;
  }
  render();
}

async function runCartoon(file: File) {
  const job = new AbortController();
  abort = job;
  busy = "Opening photo…";
  render();
  try {
    await openHero(file, {
      decode: decodeFile,
      paint,
      render,
      busy: (label, next) => { busy = label; abort = next ?? null; render(); },
      ask: (title, body, confirm, then) => ask({ title, body, confirm, cancel: "Cancel", act: "hero" }, then),
      close: () => { screen = "home"; render(); },
    });
    if (!job.signal.aborted) screen = "cartoon";
  } catch {
    if (!job.signal.aborted) toastMsg("Could not make that cartoon.");
  }
  busy = null;
  abort = null;
  render();
}

function home() {
  const draft = hasDraft();
  const sheet = draft
    ? `<div class="sheet ${docs.length === 1 ? "plain" : ""}">${docs.length === 1
      ? `<div class="framed"><img class="print" alt="Photo being edited" src="${thumbUrl(docs[0])}"></div>`
      : `<div class="drafts ${docs.length <= 4 ? "few" : "many"}">${docs.map((d) => `<img alt="" src="${thumbUrl(d)}">`).join("")}</div>`}
        <button class="sheet-hit" data-act="continue" aria-label="Continue editing"></button>
        <button class="remove-draft" data-act="remove" aria-label="Remove photos">${icons.close}</button>
        <div class="sheet-actions"><button class="btn primary" data-act="continue">Continue editing</button></div></div>`
    : `<div class="sheet"><div class="contact" id="contact"></div></div>`;
  return `<div class="home">
    <header class="home-header">
      <div class="mark">${mark}<h1 class="wordmark">Kapalens</h1></div>
      <div class="safelight-rule" aria-hidden="true"></div>
      <p class="lede">Photo Filter, Document Scanner, Superhero Cartoon and more.</p>
    </header>
    ${sheet}
    <div class="actions">
      <button class="btn ${draft ? "" : "primary"}" data-act="choose">${icons.photos}${draft ? "Edit other photos" : "Edit photos"}</button>
      <button class="btn" data-act="camera">${icons.camera}Take a photo</button>
      <button class="btn" data-act="scan">${icons.scan}Scan document</button>
      <button class="btn" data-act="sign">${icons.scan}Sign PDF</button>
      <button class="btn cartoon" data-act="cartoon">${icons.spark}Superhero cartoon</button>
      <div class="quiet-row">
        <a class="btn quiet" href="/guide.html">Guide</a>
        <button class="btn quiet" data-act="privacy">Privacy</button>
      </div>
    </div>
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
    canvas.setAttribute("aria-hidden", "true");
    const graded = id === "none" ? scene : finishPixels({ id: "s", width: 120, height: 150, pixels: scene }, null, { ...emptyDoc(), look }, 0).pixels;
    paint(canvas, graded, 120, 150);
    host.append(canvas);
  }
}

function editor() {
  const doc = current();
  const tools: [Tool, string][] = [
    ["filters", "Filters"], ["adjust", "Adjust"], ["local", "Local"], ["crop", "Crop"], ["effects", "Effects"],
    ["text", "Text"], ["hsl", "HSL"], ["curves", "Curves"], ["double", "Double exposure"],
  ];
  return `<div class="editor ${fullscreen ? "full" : ""} ${tool === "crop" ? "cropping" : ""}">
    ${fullscreen ? `<button class="icon close-full" data-act="full" aria-label="Exit full screen">${icons.close}</button>` : `<div class="topbar">
      <button class="icon" data-act="home" aria-label="Back">${icons.back}</button>
      <span class="grow"></span>
      <button class="icon" data-act="undo" ${undo.length ? "" : "disabled"}>Undo</button>
      <button class="icon" data-act="redo" ${redo.length ? "" : "disabled"}>Redo</button>
      <button class="icon" data-act="settings" aria-label="Settings">${icons.settings}</button>
      <button class="icon" data-act="share" aria-label="Share">${icons.share}</button>
      <button class="btn primary" data-act="save">Save</button>
    </div>`}
    <div class="stage" id="stage">
      <canvas id="photo" aria-label="${compare ? "Original photo" : "Your edited photo"}"></canvas>
      ${settings.histogram ? `<canvas class="hist" id="hist" width="280" height="56"></canvas>` : ""}
      ${fullscreen ? "" : `<button class="icon stage-full" data-act="full" aria-label="Full screen">${icons.full}</button>`}
    </div>
    ${fullscreen ? "" : `
      <div class="film">${docs.length < BATCH_LIMIT ? `<button class="add" data-act="add" aria-label="Add photos">+</button>` : ""}
        ${docs.map((d, i) => `<button class="${i === index ? "on" : ""}" data-photo="${i}" aria-label="Photo ${i + 1}"><img alt="" src="${thumbUrl(d)}"></button>`).join("")}</div>
      <div class="panel">${panel(doc)}</div>
      <div class="tools" role="tablist">${tools.map(([id, label]) => `<button role="tab" aria-selected="${tool === id}" class="${tool === id ? "on" : ""}" data-tool="${id}">${label}</button>`).join("")}</div>`}
  </div>`;
}

function formatSlide(key: string, value: number, signed: boolean) {
  if (key === "textAngle") return `${Math.round(value)}°`;
  return `${Math.round((signed ? value : value) * 100)}`;
}

function slider(label: string, value: number, min: number, max: number, key: string, signed = min < 0) {
  return `<label class="slider"><span>${label}</span><input type="range" min="${min}" max="${max}" step="0.01" value="${value}" data-slide="${key}" data-signed="${signed ? "1" : "0"}"><span class="val">${formatSlide(key, value, signed)}</span></label>`;
}

function thumbButtons(selected: string, attr: string, recommended: string[] = []) {
  return `<div class="thumbs">${FILTERS.map((f) => `<button class="thumb ${selected === f.id ? "on" : ""}" ${attr}="${f.id}" aria-label="${f.label}${recommended.includes(f.id) ? ", recommended" : ""}"><span class="${recommended.includes(f.id) ? "rec" : ""}"><canvas data-thumb="${f.id}" width="76" height="76"></canvas></span>${f.label}</button>`).join("")}</div>`;
}

function panel(doc: EditDoc) {
  if (tool === "filters") {
    const rec = photos.get(doc.photo ?? "") ? analyze(photos.get(doc.photo ?? "")!.pixels).recommendedFilters : [];
    return `${thumbButtons(doc.look.filter, "data-filter", rec)}
      ${doc.look.filter === "none" ? `<p class="hint">Hold the photo to see the original.</p>` : slider("Strength", doc.look.strength, 0, 1, "strength", false)}`;
  }
  if (tool === "adjust") {
    const chosen = ADJ.find((a) => a.id === adjustId) ?? ADJ[0];
    return `<div class="chips">${ADJ.map((a) => `<button class="chip ${adjustId === a.id ? "on" : ""}" data-adjust="${a.id}">${a.label}</button>`).join("")}</div>
      ${slider(chosen.label, doc.look.adjust[chosen.id], chosen.signed ? -1 : 0, 1, chosen.id, chosen.signed)}
      <div class="row"><button class="chip" data-act="auto">Auto</button><button class="chip" data-act="resetadj">Reset all</button>
      <button class="chip ${isolate ? "on" : ""}" data-act="isolate">${isolate ? "This photo" : "Whole batch"}</button></div>`;
  }
  if (tool === "local") {
    const mask = doc.masks[selectedMask];
    if (!mask) {
      return `<div class="row">
        <button class="chip ${maskKind === "oval" ? "on" : ""}" data-kind="oval">Oval</button>
        <button class="chip ${maskKind === "rect" ? "on" : ""}" data-kind="rect">Rectangle</button>
        <button class="chip ${maskKind === "free" ? "on" : ""}" data-kind="free">Freehand</button>
      </div>
      <p class="hint">${doc.masks.length ? "Tap a shape on the photo to change it." : "Drag on the photo to draw a shape."}</p>`;
    }
    const chosen = TONAL.find((a) => a.id === localAdj) ?? TONAL[0];
    return `<div class="row">
        <button class="chip ${localPane === "filter" ? "on" : ""}" data-pane="filter">Filter</button>
        <button class="chip ${localPane === "adjust" ? "on" : ""}" data-pane="adjust">Adjust</button>
        <button class="chip ${localPane === "feather" ? "on" : ""}" data-pane="feather">Feather</button>
        <button class="chip ${mask.invert ? "on" : ""}" data-act="invert">Invert</button>
        <button class="chip" data-act="delmask">Delete</button>
      </div>
      ${doc.masks.length > 1 ? `<div class="chips">${doc.masks.map((m, i) => `<button class="chip ${i === selectedMask ? "on" : ""}" data-mask="${i}">${i + 1}</button>`).join("")}</div>` : ""}
      ${localPane === "feather" ? slider("Feather", mask.feather, 0, 1, "feather", false) : ""}
      ${localPane === "filter" ? `${thumbButtons(mask.look.filter, "data-local-filter")}${mask.look.filter === "none" ? `<p class="hint">Pick a filter, or Adjust this shape.</p>` : slider("Strength", mask.look.strength, 0, 1, "localStrength", false)}` : ""}
      ${localPane === "adjust" ? `<div class="chips">${TONAL.map((a) => `<button class="chip ${localAdj === a.id ? "on" : ""}" data-local-adj="${a.id}">${a.label}</button>`).join("")}</div>
        ${slider(chosen.label, mask.look.adjust[chosen.id], chosen.signed ? -1 : 0, 1, `local-${chosen.id}`, chosen.signed)}` : ""}`;
  }
  if (tool === "crop") {
    return `<div class="chips">${CROP_RATIOS.map((r) => `<button class="chip ${cropRatio === r.shape ? "on" : ""}" data-ratio="${r.shape ?? "free"}">${r.label}</button>`).join("")}</div>
      <div class="row">
        <button class="chip" data-act="turn">Rotate</button>
        <button class="chip" data-act="flip">Flip across</button>
        <button class="chip" data-act="flipv">Flip down</button>
        <button class="chip" data-act="resetcrop">Reset</button>
      </div>
      <p class="hint">Drag a corner to crop. Drag inside the frame to move it.</p>`;
  }
  if (tool === "effects") {
    return `<div class="chips">${EFFECTS.map((e) => `<button class="chip ${doc.look.effect === e.id ? "on" : ""}" data-effect="${e.id}">${e.label}</button>`).join("")}</div>
      ${doc.look.effect === "none" ? `<p class="hint">Choose an effect, then set how strong it is.</p>` : slider("Amount", doc.look.effectAmount, 0, 1, "effectAmount", false)}`;
  }
  if (tool === "text") {
    const t = doc.texts[selectedText];
    if (!t) return `<p class="hint">${doc.texts.length ? "Tap any text on the photo to change it." : "Add words, then drag them into place."}</p>
      <div class="row"><button class="btn primary" data-act="addtext">Add text</button></div>`;
    return `<div class="chips">${TEXT_FONTS.map((f) => `<button class="chip ${t.font === f.id ? "on" : ""}" data-font="${f.id}">${f.label}</button>`).join("")}</div>
      <div class="chips">${TEXT_FINISHES.map((f) => `<button class="chip ${t.finish === f.id ? "on" : ""}" data-finish="${f.id}">${f.label}</button>`).join("")}</div>
      <div class="swatches">${INKS.map((c) => `<button class="swatch ${t.color.toLowerCase() === c.toLowerCase() ? "on" : ""}" data-ink="${c}" aria-label="Text colour ${c}"><i style="background:${c}"></i></button>`).join("")}</div>
      ${slider("Size", t.size, 0.03, 0.3, "textSize", false)}
      ${slider("Angle", t.angle, -180, 180, "textAngle", true)}
      <div class="row"><button class="chip" data-act="edittext">Edit words</button><button class="chip" data-act="deltext">Delete</button><button class="chip" data-act="donetext">Done</button></div>`;
  }
  if (tool === "hsl") {
    const band = doc.look.hsl[hslBand];
    return `<div class="bands">${BANDS.map((b, i) => {
      const changed = doc.look.hsl[i].hue || doc.look.hsl[i].sat || doc.look.hsl[i].lum;
      return `<button class="band ${hslBand === i ? "on" : ""} ${changed ? "changed" : ""}" data-band="${i}" aria-label="${b.label}"><i style="background:hsl(${b.hue} 72% 56%)"></i></button>`;
    }).join("")}</div>
      ${slider("Hue", band.hue, -1, 1, "hslHue")}${slider("Saturation", band.sat, -1, 1, "hslSat")}${slider("Luminance", band.lum, -1, 1, "hslLum")}
      <div class="row"><button class="chip" data-act="resethsl">Reset all</button></div>`;
  }
  if (tool === "curves") {
    return `<div class="curve-wrap"><canvas id="curve" width="220" height="220" aria-label="${CHANNELS[curveChannel]} tone curve"></canvas>
      <div>${CHANNELS.map((c, i) => `<button class="chip ${curveChannel === i ? "on" : ""}" data-channel="${i}">${c}</button>`).join("")}
      <div class="row" style="margin-top:8px"><button class="chip" data-act="resetcurve">Reset</button></div>
      <p class="hint">Drag a point. Double-click resets this channel.</p></div></div>`;
  }
  return `${doc.overlay ? `<div class="chips">${BLENDS.map((b) => `<button class="chip ${doc.look.blend === b.id ? "on" : ""}" data-blend="${b.id}">${b.label}</button>`).join("")}</div>
    ${slider("Amount", doc.look.blendAmount, 0, 1, "blendAmount", false)}
    <div class="row"><button class="chip" data-act="overlay">Change photo</button><button class="chip" data-act="clearover">Remove</button></div>`
    : `<p class="hint">Lay a second photo over this one.</p><div class="row"><button class="btn primary" data-act="overlay">Choose second photo</button></div>`}`;
}

function privacy() {
  return `<div class="page">
    <button class="btn quiet" data-act="back">Back</button>
    <h1>Privacy</h1>
    <p>Kapalens has no account or ads. Photos you edit stay on this device. Location is never written into exports.</p>
    <p>kapalens.com uses Google Tag Manager to measure page visits. Edited photos are not included.</p>
    <p>Superhero cartoon is the only feature that may send a photo off this device. Your photo stays in this browser unless you choose Generate with AI. Then Kapalens sends a crop of the face and the picture on screen over HTTPS to a free public AI model hosted on Hugging Face.</p>
    <p>Document scanning and its clean-up modes also stay in this browser. Kapalens does not upload scanned pages.</p>
    <p>Sign PDF opens, stamps, and exports entirely in this browser. Signature drawings stay on this device.</p>
    <p>Drafts stay in this browser until you remove them. Saved pictures download to your device.</p>
    <p><a href="/privacy.html">Read the public privacy policy</a></p>
  </div>`;
}

function overlays() {
  let html = "";
  if (settingsOpen) {
    html += `<div class="overlay" data-act="closesettings"><div class="dialog" role="dialog" aria-labelledby="settings-title">
      <h2 id="settings-title">Settings</h2>
      <label class="option"><span>Histogram<small>Show the RGB graph over the photo.</small></span><input type="checkbox" data-set="histogram" ${settings.histogram ? "checked" : ""}></label>
      <label class="option"><span>Clipping<small>Mark lost shadows in blue and lost highlights in red.</small></span><input type="checkbox" data-set="clipping" ${settings.clipping ? "checked" : ""}></label>
      <p><button class="btn quiet" data-act="privacy">Privacy</button></p>
      <div class="row"><button class="btn primary" data-act="closesettings">Done</button></div>
    </div></div>`;
  }
  if (dialog) {
    html += `<div class="overlay"><div class="dialog" role="dialog" aria-labelledby="dialog-title">
      <h2 id="dialog-title">${dialog.title}</h2>
      <p>${dialog.body}</p>
      <div class="row">
        ${dialog.cancel ? `<button class="btn" data-act="dialog-cancel">${dialog.cancel}</button>` : ""}
        <button class="btn primary" data-act="dialog-ok">${dialog.confirm}</button>
      </div>
    </div></div>`;
  }
  if (textDraft) {
    html += `<div class="overlay"><div class="dialog" role="dialog" aria-labelledby="text-title">
      <h2 id="text-title">${textDraft.id == null ? "Add text" : "Edit text"}</h2>
      <textarea data-draft="text" maxlength="200" aria-label="Your words">${textDraft.value.replaceAll("<", "&lt;")}</textarea>
      <div class="row"><button class="btn" data-act="text-cancel">Cancel</button><button class="btn primary" data-act="text-ok">Done</button></div>
    </div></div>`;
  }
  if (busy) html += `<div class="busy" role="status" aria-live="polite"><div><div class="spinner" aria-hidden="true"></div><p>${busy}</p><button class="btn" data-act="cancel">Cancel</button></div></div>`;
  if (toast) html += `<div class="toast" role="status" aria-live="polite">${toast}</div>`;
  return html;
}

function fillThumbs() {
  const doc = current();
  const photo = photos.get(doc?.photo ?? "");
  if (!doc || !photo) return;
  const framed = framePixels(photo, tool === "crop" ? { ...doc.framing, crop: { ...FULL_CROP } } : doc.framing, 96);
  const canvases = document.querySelectorAll<HTMLCanvasElement>("[data-thumb]");
  if (!canvases.length) return;
  for (const canvas of canvases) {
    const id = canvas.dataset.thumb!;
    const look = emptyLook();
    look.filter = id;
    const graded = id === "none"
      ? framed
      : finishPixels({ id: "t", width: framed.width, height: framed.height, pixels: framed.pixels }, null, { ...emptyDoc(), look, framing: emptyFraming() }, 0);
    paint(canvas, graded.pixels, graded.width, graded.height);
  }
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
  const x = c.left * canvas.width;
  const y = c.top * canvas.height;
  const w = (c.right - c.left) * canvas.width;
  const h = (c.bottom - c.top) * canvas.height;
  ctx.fillStyle = "#00000088";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.clearRect(x, y, w, h);
  const photo = previewOf(doc, Math.max(canvas.width, canvas.height), true);
  if (photo) {
    const tmp = document.createElement("canvas");
    paint(tmp, photo.pixels, photo.width, photo.height);
    ctx.drawImage(tmp, x, y, w, h, x, y, w, h);
  }
  ctx.strokeStyle = "#E09A4F";
  ctx.lineWidth = 2;
  ctx.strokeRect(x, y, w, h);
  ctx.fillStyle = "#F1F2F2";
  for (const [hx, hy] of [[x, y], [x + w, y], [x, y + h], [x + w, y + h]]) {
    ctx.fillRect(hx - 6, hy - 6, 12, 12);
  }
}

function drawMasks(ctx: CanvasRenderingContext2D, canvas: HTMLCanvasElement, doc: EditDoc) {
  for (const [i, mask] of doc.masks.entries()) {
    ctx.strokeStyle = i === selectedMask ? "#E09A4F" : "#F1F2F2";
    ctx.lineWidth = i === selectedMask ? 2.5 : 1.5;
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
      mask.points.forEach((p, n) => n ? ctx.lineTo(p.x * canvas.width, p.y * canvas.height) : ctx.moveTo(p.x * canvas.width, p.y * canvas.height));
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
  ctx.strokeStyle = "#313437";
  ctx.lineWidth = 1;
  for (let i = 1; i < 4; i++) {
    const v = (canvas.width * i) / 4;
    ctx.beginPath(); ctx.moveTo(v, 0); ctx.lineTo(v, canvas.height); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(0, v); ctx.lineTo(canvas.width, v); ctx.stroke();
  }
  const lut = curveLut(doc.look.curves[curveChannel]);
  ctx.strokeStyle = "#E09A4F";
  ctx.lineWidth = 2;
  ctx.beginPath();
  for (let i = 0; i < 256; i++) {
    const x = (i / 255) * canvas.width;
    const y = (1 - lut[i]) * canvas.height;
    i ? ctx.lineTo(x, y) : ctx.moveTo(x, y);
  }
  ctx.stroke();
  ctx.fillStyle = "#F1F2F2";
  for (const p of doc.look.curves[curveChannel]) {
    ctx.beginPath();
    ctx.arc(p.x * canvas.width, (1 - p.y) * canvas.height, 5, 0, Math.PI * 2);
    ctx.fill();
  }
}

function cropHit(crop: Crop, u: number, v: number): CropHandle {
  const corners: [CropHandle, number, number][] = [
    ["tl", crop.left, crop.top], ["tr", crop.right, crop.top], ["bl", crop.left, crop.bottom], ["br", crop.right, crop.bottom],
  ];
  let best: CropHandle = "new";
  let dist = 0.045;
  for (const [name, x, y] of corners) {
    const d = Math.hypot(u - x, v - y);
    if (d < dist) { dist = d; best = name; }
  }
  if (best !== "new") return best;
  if (u >= crop.left && u <= crop.right && v >= crop.top && v <= crop.bottom) return "move";
  return "new";
}

function bindStage() {
  const canvas = document.querySelector<HTMLCanvasElement>("#photo");
  if (!canvas) return;
  let hold: number | null = null;
  let start: { x: number; y: number; u: number; v: number } | null = null;
  let path: { x: number; y: number }[] = [];
  let mode: "none" | "draw" | "move" | "swipe" | "crop" = "none";
  let cropHandleName: CropHandle = "new";
  let cropStart: Crop | null = null;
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
      cropStart = { ...current().framing.crop };
      cropHandleName = cropHit(cropStart, start.u, start.v);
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
    if (mode === "crop" && cropStart) {
      if (cropHandleName === "move") {
        current().framing.crop = movedCrop(cropStart, now.u - start.u, now.v - start.v);
      } else if (cropHandleName === "new") {
        const left = Math.min(start.u, now.u);
        const top = Math.min(start.v, now.v);
        const right = Math.max(start.u, now.u);
        const bottom = Math.max(start.v, now.v);
        current().framing.crop = {
          left, top,
          right: Math.max(right, left + 0.1),
          bottom: Math.max(bottom, top + 0.1),
        };
        if (cropShape != null) {
          current().framing.crop = resizedCrop(
            { left: start.u, top: start.v, right: start.u, bottom: start.v },
            now.u < start.u, now.v < start.v, now.u, now.v, cropShape,
          );
        }
      } else {
        const onLeft = cropHandleName === "tl" || cropHandleName === "bl";
        const onTop = cropHandleName === "tl" || cropHandleName === "tr";
        current().framing.crop = resizedCrop(cropStart, onLeft, onTop, now.u, now.v, cropShape);
      }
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
    cropStart = null;
    void persist();
    render();
  };
}

function bindCurve() {
  const canvas = document.querySelector<HTMLCanvasElement>("#curve");
  if (!canvas) return;
  const point = (e: PointerEvent) => {
    const r = canvas.getBoundingClientRect();
    return { x: Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, 1 - (e.clientY - r.top) / r.height)) };
  };
  let grab = -1;
  canvas.onpointerdown = (e) => {
    canvas.setPointerCapture(e.pointerId);
    checkpoint();
    const p = point(e);
    const curve = current().look.curves[curveChannel];
    grab = curve.findIndex((c) => Math.hypot(c.x - p.x, c.y - p.y) < 0.08);
    if (grab >= 0) curve[grab] = p;
    else if (curve.length < 8) { curve.push(p); curve.sort((a, b) => a.x - b.x); grab = curve.findIndex((c) => c.x === p.x && c.y === p.y); }
    applyLook((look) => { look.curves[curveChannel] = current().look.curves[curveChannel].map((c) => ({ ...c })); }, !isolate);
    drawCurve();
    drawStage();
  };
  canvas.onpointermove = (e) => {
    if (grab < 0 || !e.buttons) return;
    const p = point(e);
    const curve = current().look.curves[curveChannel];
    const end = grab === 0 || grab === curve.length - 1;
    const left = grab === 0 ? 0 : curve[grab - 1].x + 0.02;
    const right = grab === curve.length - 1 ? 1 : curve[grab + 1].x - 0.02;
    curve[grab] = { x: end ? curve[grab].x : Math.min(right, Math.max(left, p.x)), y: p.y };
    applyLook((look) => { look.curves[curveChannel] = curve.map((c) => ({ ...c })); }, !isolate);
    drawCurve();
    drawStage();
  };
  canvas.onpointerup = () => { grab = -1; void persist(); };
  canvas.ondblclick = () => {
    checkpoint();
    applyLook((look) => { look.curves[curveChannel] = [{ x: 0, y: 0 }, { x: 1, y: 1 }]; });
    render();
  };
}

function render() {
  if (screen === "home") app.innerHTML = home();
  else if (screen === "privacy") app.innerHTML = privacy();
  else if (screen === "cartoon") app.innerHTML = heroPage();
  else if (screen === "scan") app.innerHTML = scanView();
  else if (screen === "sign") app.innerHTML = signView();
  else app.innerHTML = editor();
  app.insertAdjacentHTML("beforeend", overlays());
  if (screen === "home") fillContact();
  if (screen === "cartoon") bindHero();
  if (screen === "scan") {
    paintScan();
    const cropCanvas = document.querySelector<HTMLCanvasElement>("#scan-crop-canvas");
    if (cropCanvas) {
      cropCanvas.onpointerdown = (e) => { scanPointerDown(e); };
      cropCanvas.onpointermove = (e) => { scanPointerMove(e); };
      cropCanvas.onpointerup = () => { scanPointerUp(); };
      cropCanvas.onpointercancel = () => { scanPointerUp(); };
    }
  }
  if (screen === "sign") {
    paintSign();
    const stage = document.querySelector<HTMLElement>("#sign-page");
    if (stage) {
      stage.onpointerdown = (e) => { signPointerDown(e); };
      stage.onpointermove = (e) => { signPointerMove(e); };
      stage.onpointerup = () => { signPointerUp(); };
      stage.onpointercancel = () => { signPointerUp(); };
    }
  }
  if (screen === "editor") {
    drawStage();
    bindStage();
    fillThumbs();
    drawCurve();
    bindCurve();
  }
  const draft = document.querySelector<HTMLTextAreaElement>("[data-draft=text]");
  if (draft) { draft.focus(); draft.setSelectionRange(draft.value.length, draft.value.length); }
}

function closeDialog(ok: boolean) {
  const run = pending;
  dialog = null;
  pending = null;
  render();
  if (ok) run?.();
}

app.addEventListener("click", async (e) => {
  const raw = e.target as HTMLElement;
  if (raw.classList.contains("overlay") && raw.dataset.act === "closesettings") { settingsOpen = false; render(); return; }
  const t = raw.closest("button, input, [data-photo]") as HTMLElement | null;
  if (!t) return;
  if (screen === "cartoon" && heroClick(t)) return;
  if (screen === "scan" && scanClick(t)) return;
  if (screen === "sign" && signClick(t)) return;
  const act = t.dataset.act;
  if (t.dataset.photo) { index = Number(t.dataset.photo); render(); return; }
  if (t.dataset.tool) { tool = t.dataset.tool as Tool; render(); return; }
  if (t.dataset.filter) { checkpoint(); applyLook((look) => { look.filter = t.dataset.filter!; look.strength = 1; }); await persist(); render(); return; }
  if (t.dataset.localFilter) {
    checkpoint();
    const mask = current().masks[selectedMask];
    if (mask) { mask.look.filter = t.dataset.localFilter; mask.look.strength = 1; }
    await persist(); render(); return;
  }
  if (t.dataset.effect) { checkpoint(); applyLook((look) => { look.effect = t.dataset.effect as Look["effect"]; }); await persist(); render(); return; }
  if (t.dataset.blend) { checkpoint(); applyLook((look) => { look.blend = t.dataset.blend as Look["blend"]; }); await persist(); render(); return; }
  if (t.dataset.kind) { maskKind = t.dataset.kind as MaskKind; render(); return; }
  if (t.dataset.mask) { selectedMask = Number(t.dataset.mask); render(); return; }
  if (t.dataset.band) { hslBand = Number(t.dataset.band); render(); return; }
  if (t.dataset.channel) { curveChannel = Number(t.dataset.channel); render(); return; }
  if (t.dataset.adjust) { adjustId = t.dataset.adjust as AdjId; render(); return; }
  if (t.dataset.localAdj) { localAdj = t.dataset.localAdj as AdjId; render(); return; }
  if (t.dataset.pane) { localPane = t.dataset.pane as typeof localPane; render(); return; }
  if (t.dataset.font) { checkpoint(); current().texts[selectedText].font = t.dataset.font as TextFont; render(); return; }
  if (t.dataset.ink) { checkpoint(); current().texts[selectedText].color = t.dataset.ink; render(); return; }
  if (t.dataset.ratio) {
    checkpoint();
    cropRatio = t.dataset.ratio === "free" ? null : Number(t.dataset.ratio);
    cropShape = cropRatio == null ? null : cropRatio === 0 ? 1 : cropRatio / frameAspect(current());
    if (cropRatio === 0) current().framing.crop = { ...FULL_CROP };
    else if (cropShape) current().framing.crop = centredCrop(cropShape);
    await persist(); render(); return;
  }
  if (t.dataset.finish) { checkpoint(); current().texts[selectedText].finish = t.dataset.finish as TextItem["finish"]; render(); return; }
  if (act === "dialog-cancel") { closeDialog(false); return; }
  if (act === "dialog-ok") { closeDialog(true); return; }
  if (act === "choose") {
    const start = () => pick(true);
    if (hasDraft()) ask({ title: "Start with a new photo?", body: "It replaces the photos you're working on. Saved pictures are kept.", confirm: "Start new", cancel: "Cancel", act: "choose" }, start);
    else start();
    return;
  }
  if (act === "camera") {
    const start = () => pick(false, true);
    if (hasDraft()) ask({ title: "Start with a new photo?", body: "It replaces the photos you're working on. Saved pictures are kept.", confirm: "Start new", cancel: "Cancel", act: "camera" }, start);
    else start();
    return;
  }
  if (act === "scan") {
    openScanner({
      decode: decodeFile,
      paint,
      render,
      busy: (label) => { busy = label; render(); },
      toast: toastMsg,
      ask: (title, body, confirm, then) => ask({ title, body, confirm, cancel: "Cancel", act: "scan" }, then),
      close: () => { screen = "home"; render(); },
    });
    screen = "scan";
    render();
    return;
  }
  if (act === "sign") {
    openSigner({
      paint,
      render,
      busy: (label) => { busy = label; render(); },
      toast: toastMsg,
      ask: (title, body, confirm, then) => ask({ title, body, confirm, cancel: "Cancel", act: "sign" }, then),
      close: () => { screen = "home"; render(); },
    });
    screen = "sign";
    render();
    return;
  }
  if (act === "cartoon") {
    const input = document.createElement("input");
    input.type = "file"; input.accept = "image/*"; input.hidden = true;
    input.onchange = () => { input.remove(); if (input.files?.[0]) void runCartoon(input.files[0]); };
    document.body.append(input);
    input.click();
    return;
  }
  if (act === "privacy") { privacyFrom = settingsOpen ? "editor" : screen; settingsOpen = false; screen = "privacy"; render(); return; }
  if (act === "back") { screen = privacyFrom === "editor" && hasDraft() ? "editor" : "home"; render(); return; }
  if (act === "continue") { screen = "editor"; render(); return; }
  if (act === "home") { screen = "home"; fullscreen = false; settingsOpen = false; render(); return; }
  if (act === "remove") {
    ask({ title: docs.length === 1 ? "Remove this photo?" : "Remove these photos?", body: "This clears the photos you're working on. Saved pictures are kept.", confirm: "Remove", cancel: "Cancel", act: "remove" }, () => {
      docs = []; photos.clear(); void clearDraft(); render();
    });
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
  if (act === "resetadj") { checkpoint(); applyLook((look) => { look.adjust = emptyAdjust(); }); await persist(); render(); return; }
  if (act === "resethsl") { checkpoint(); applyLook((look) => { look.hsl = look.hsl.map(() => ({ hue: 0, sat: 0, lum: 0 })); }); await persist(); render(); return; }
  if (act === "resetcurve") { checkpoint(); applyLook((look) => { look.curves[curveChannel] = [{ x: 0, y: 0 }, { x: 1, y: 1 }]; }); await persist(); render(); return; }
  if (act === "resetcrop") { checkpoint(); cropRatio = null; cropShape = null; docs[index] = withFraming(current(), emptyFraming()); await persist(); render(); return; }
  if (act === "full") { fullscreen = !fullscreen; render(); return; }
  if (act === "settings") { settingsOpen = true; render(); return; }
  if (act === "closesettings") { settingsOpen = false; render(); return; }
  if (act === "save") { await exportCurrent(false); return; }
  if (act === "share") { await exportCurrent(true); return; }
  if (act === "add") { pick(true); return; }
  if (act === "isolate") { isolate = !isolate; render(); return; }
  if (act === "turn") { checkpoint(); cropRatio = null; cropShape = null; docs[index] = withFraming(current(), turned(current().framing)); await persist(); render(); return; }
  if (act === "flip") { checkpoint(); docs[index] = withFraming(current(), flippedAcross(current().framing)); await persist(); render(); return; }
  if (act === "flipv") { checkpoint(); docs[index] = withFraming(current(), flippedDown(current().framing)); await persist(); render(); return; }
  if (act === "delmask") { checkpoint(); current().masks.splice(selectedMask, 1); selectedMask = 0; await persist(); render(); return; }
  if (act === "invert") { checkpoint(); current().masks[selectedMask].invert = !current().masks[selectedMask].invert; render(); return; }
  if (act === "addtext") { textDraft = { id: null, value: "" }; render(); return; }
  if (act === "edittext") { textDraft = { id: current().texts[selectedText].id, value: current().texts[selectedText].text }; render(); return; }
  if (act === "text-cancel") { textDraft = null; render(); return; }
  if (act === "text-ok") {
    const words = (document.querySelector<HTMLTextAreaElement>("[data-draft=text]")?.value ?? "").trim();
    if (!words) { textDraft = null; render(); return; }
    checkpoint();
    if (textDraft?.id == null) {
      current().texts.push({ id: nextId++, text: words, x: 0.5, y: 0.5, size: 0.09, angle: 0, color: "#F1F2F2", font: "sans", finish: "shadow" });
      selectedText = current().texts.length - 1;
    } else current().texts[selectedText].text = words;
    textDraft = null;
    await persist(); render(); return;
  }
  if (act === "deltext") { checkpoint(); current().texts.splice(selectedText, 1); selectedText = 0; render(); return; }
  if (act === "donetext") { selectedText = -1; render(); return; }
  if (act === "overlay") {
    const input = document.createElement("input");
    input.type = "file"; input.accept = "image/*"; input.hidden = true;
    input.onchange = async () => {
      input.remove();
      if (!input.files?.[0]) return;
      checkpoint();
      const photo = await decodeFile(input.files[0]);
      photos.set(photo.id, photo);
      current().overlay = photo.id;
      await persist(); render();
    };
    document.body.append(input);
    input.click();
    return;
  }
  if (act === "clearover") { checkpoint(); current().overlay = null; render(); return; }
  if (act === "cancel") { abort?.abort(); busy = null; render(); }
});

app.addEventListener("pointerdown", (e) => {
  const input = e.target as HTMLInputElement;
  if (input.dataset.slide) checkpoint();
});
app.addEventListener("dblclick", (e) => {
  const input = e.target as HTMLInputElement;
  if (!input.dataset.slide) return;
  const signed = input.dataset.signed === "1";
  input.value = signed || input.dataset.slide === "textAngle" ? "0" : input.dataset.slide === "strength" || input.dataset.slide === "localStrength" ? "1" : "0";
  input.dispatchEvent(new Event("input", { bubbles: true }));
  input.dispatchEvent(new Event("change", { bubbles: true }));
});
app.addEventListener("input", async (e) => {
  const input = e.target as HTMLInputElement;
  if (input.dataset.set) {
    settings = { ...settings, [input.dataset.set]: input.checked };
    saveSettings(settings);
    render();
    return;
  }
  if (heroInput(input)) return;
  if (signInput(input)) return;
  if (input.dataset.draft === "text" && textDraft) { textDraft.value = input.value; return; }
  const key = input.dataset.slide;
  if (!key) return;
  let value = Number(input.value);
  if (input.dataset.signed === "1" && Math.abs(value) < 0.03) { value = 0; input.value = "0"; }
  const doc = current();
  if (key === "strength") applyLook((look) => { look.strength = value; });
  else if (key === "localStrength") doc.masks[selectedMask].look.strength = value;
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
  const readout = input.parentElement?.querySelector(".val");
  if (readout) readout.textContent = formatSlide(key, value, input.dataset.signed === "1");
  drawStage();
});
app.addEventListener("change", async (e) => {
  const input = e.target as HTMLInputElement;
  if (input.dataset.slide) await persist();
});

window.addEventListener("keydown", (e) => {
  if (e.key === "Escape") {
    if (textDraft) { textDraft = null; render(); return; }
    if (dialog) { closeDialog(false); return; }
    if (settingsOpen) { settingsOpen = false; render(); return; }
    if (fullscreen) { fullscreen = false; render(); return; }
    if (screen === "privacy") { screen = privacyFrom === "editor" && hasDraft() ? "editor" : "home"; render(); return; }
    if (screen === "editor") { screen = "home"; render(); }
    return;
  }
  if (screen !== "editor" || dialog || textDraft || settingsOpen) return;
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "z") {
    e.preventDefault();
    if (e.shiftKey) { if (redo.length) { undo.push(docs.map(cloneDoc)); restore(redo.pop()!); void persist(); render(); } }
    else if (undo.length) { redo.push(docs.map(cloneDoc)); restore(undo.pop()!); void persist(); render(); }
  }
  if (e.key === "ArrowRight" && index < docs.length - 1) { index += 1; render(); }
  if (e.key === "ArrowLeft" && index > 0) { index -= 1; render(); }
});
window.addEventListener("resize", () => { if (screen === "editor") drawStage(); });

// The editor has loaded, so drop the static summary while a large draft restores.
app.replaceChildren();
await restoreDraft();
render();
