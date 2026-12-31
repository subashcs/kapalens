import type { Photo } from "./engine/doc.ts";
import { buildPdf } from "./engine/pdf.ts";
import {
  DEFAULT_QUAD,
  SCAN_MODES,
  applyScanMode,
  detectDocumentQuad,
  rotatePixels,
  warpPerspective,
  type Quad,
  type ScanMode,
} from "./engine/scan.ts";

const MAX_PAGES = 30;

export interface ScanHost {
  decode: (file: Blob) => Promise<Photo>;
  paint: (canvas: HTMLCanvasElement, pixels: Uint32Array, w: number, h: number) => void;
  render: () => void;
  busy: (label: string | null) => void;
  toast: (msg: string) => void;
  ask: (title: string, body: string, confirm: string, then: () => void) => void;
  close: () => void;
}

interface ScanPage {
  id: string;
  pixels: Uint32Array;
  width: number;
  height: number;
  turns: number;
  modeOverride: ScanMode | null;
  thumbUrl: string;
}

interface PendingCrop {
  photo: Photo;
  quad: Quad;
  queue: File[];
}

interface ScanState {
  pages: ScanPage[];
  selected: number;
  defaultMode: ScanMode;
  applyToAll: boolean;
  pending: PendingCrop | null;
  dragCorner: number;
}

let host: ScanHost;
let state: ScanState | null = null;

function effectiveMode(s: ScanState, page: ScanPage): ScanMode {
  return page.modeOverride ?? s.defaultMode;
}

function makeThumb(pixels: Uint32Array, w: number, h: number, turns: number, mode: ScanMode): string {
  const max = 140;
  const k = Math.min(1, max / Math.max(w, h));
  const sw = Math.max(1, Math.round(w * k));
  const sh = Math.max(1, Math.round(h * k));
  const small = new Uint32Array(sw * sh);
  for (let y = 0; y < sh; y++) {
    const sy = Math.min(h - 1, Math.floor((y + 0.5) * h / sh));
    for (let x = 0; x < sw; x++) {
      const sx = Math.min(w - 1, Math.floor((x + 0.5) * w / sw));
      small[y * sw + x] = pixels[sy * w + sx];
    }
  }
  const rotated = rotatePixels(small, sw, sh, turns);
  const cleaned = applyScanMode(rotated.pixels, rotated.width, rotated.height, mode);
  const c = document.createElement("canvas");
  host.paint(c, cleaned, rotated.width, rotated.height);
  return c.toDataURL("image/jpeg", 0.78);
}

function refreshThumbs(s: ScanState) {
  for (const p of s.pages) {
    p.thumbUrl = makeThumb(p.pixels, p.width, p.height, p.turns, effectiveMode(s, p));
  }
}

export function openScanner(h: ScanHost) {
  host = h;
  state = {
    pages: [],
    selected: 0,
    defaultMode: "color",
    applyToAll: true,
    pending: null,
    dragCorner: -1,
  };
}

function pickScanFiles(camera = false) {
  if (!state) return;
  if (state.pages.length >= MAX_PAGES) {
    host.toast(`Up to ${MAX_PAGES} pages per scan.`);
    return;
  }
  const input = document.createElement("input");
  input.type = "file";
  input.accept = "image/*";
  input.multiple = !camera;
  if (camera) input.setAttribute("capture", "environment");
  input.hidden = true;
  input.onchange = () => {
    input.remove();
    const files = [...(input.files ?? [])];
    if (files.length) void enqueueFiles(files);
  };
  document.body.append(input);
  input.click();
}

async function enqueueFiles(files: File[]) {
  if (!state) return;
  const remaining = MAX_PAGES - state.pages.length;
  if (remaining <= 0) {
    host.toast(`Up to ${MAX_PAGES} pages per scan.`);
    return;
  }
  const trimmed = files.slice(0, remaining);
  if (files.length > remaining) {
    host.toast(`Kept first ${remaining} pages (max ${MAX_PAGES}).`);
  }
  await startNextCrop(trimmed);
}

async function startNextCrop(queue: File[]) {
  if (!state) return;
  if (queue.length === 0) {
    state.pending = null;
    host.render();
    return;
  }
  const [first, ...rest] = queue;
  host.busy("Detecting page edges…");
  try {
    const photo = await host.decode(first);
    const quad = detectDocumentQuad(photo.pixels, photo.width, photo.height);
    state.pending = { photo, quad, queue: rest };
  } catch {
    host.toast("Could not open that image.");
    if (rest.length) {
      host.busy(null);
      await startNextCrop(rest);
      return;
    }
  }
  host.busy(null);
  host.render();
}

async function confirmCrop() {
  if (!state?.pending) return;
  const { photo, quad, queue } = state.pending;
  host.busy("Straightening page…");
  await new Promise((r) => setTimeout(r, 0));
  const warped = warpPerspective(photo.pixels, photo.width, photo.height, quad);
  const page: ScanPage = {
    id: crypto.randomUUID(),
    pixels: warped.pixels,
    width: warped.width,
    height: warped.height,
    turns: 0,
    modeOverride: null,
    thumbUrl: makeThumb(warped.pixels, warped.width, warped.height, 0, state.defaultMode),
  };
  state.pages.push(page);
  state.selected = state.pages.length - 1;
  state.pending = null;
  host.busy(null);
  if (queue.length) {
    await startNextCrop(queue);
  } else {
    host.render();
  }
}

function renderPageFull(page: ScanPage, mode: ScanMode) {
  const rotated = rotatePixels(page.pixels, page.width, page.height, page.turns);
  const cleaned = applyScanMode(rotated.pixels, rotated.width, rotated.height, mode);
  const c = document.createElement("canvas");
  host.paint(c, cleaned, rotated.width, rotated.height);
  return { canvas: c, width: rotated.width, height: rotated.height };
}

function canvasToJpegBytes(c: HTMLCanvasElement, quality = 0.88): Promise<Uint8Array> {
  return new Promise((resolve, reject) => {
    c.toBlob(
      async (blob) => {
        if (!blob) { reject(new Error("JPEG encode failed")); return; }
        resolve(new Uint8Array(await blob.arrayBuffer()));
      },
      "image/jpeg",
      quality,
    );
  });
}

function downloadBlob(blob: Blob, filename: string) {
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}

async function exportPdf() {
  if (!state || state.pages.length === 0) return;
  host.busy("Building PDF…");
  await new Promise((r) => setTimeout(r, 0));
  try {
    const pdfPages = [];
    for (const page of state.pages) {
      const { canvas, width, height } = renderPageFull(page, effectiveMode(state, page));
      const jpeg = await canvasToJpegBytes(canvas, 0.88);
      pdfPages.push({ jpeg, width, height });
    }
    const pdfBytes = buildPdf(pdfPages);
    const stamp = new Date().toISOString().slice(0, 10);
    downloadBlob(new Blob([pdfBytes.buffer as ArrayBuffer], { type: "application/pdf" }), `kapalens-scan-${stamp}.pdf`);
    host.toast(`Saved ${state.pages.length}-page PDF.`);
  } catch {
    host.toast("Could not build PDF.");
  }
  host.busy(null);
}

async function exportJpegs() {
  if (!state || state.pages.length === 0) return;
  host.busy("Saving images…");
  await new Promise((r) => setTimeout(r, 0));
  try {
    const stamp = new Date().toISOString().slice(0, 10);
    for (let i = 0; i < state.pages.length; i++) {
      const page = state.pages[i];
      const { canvas } = renderPageFull(page, effectiveMode(state, page));
      const bytes = await canvasToJpegBytes(canvas, 0.92);
      const num = String(i + 1).padStart(2, "0");
      downloadBlob(new Blob([bytes.buffer as ArrayBuffer], { type: "image/jpeg" }), `kapalens-scan-${stamp}-${num}.jpg`);
    }
    host.toast(state.pages.length === 1 ? "Saved JPEG." : `Saved ${state.pages.length} JPEGs.`);
  } catch {
    host.toast("Could not save images.");
  }
  host.busy(null);
}

export function scanView(): string {
  if (!state) return "";

  // Corner-adjustment step
  if (state.pending) {
    const remaining = state.pending.queue.length;
    return `<div class="scanner">
      <div class="topbar">
        <button class="icon" data-scan="cancel-crop">Cancel</button>
        <span class="grow scan-title">Adjust corners${remaining ? ` (${remaining + 1} left)` : ""}</span>
        <button class="icon" data-scan="reset-quad">Reset</button>
        <button class="btn primary" data-scan="confirm-crop">Keep page</button>
      </div>
      <div class="stage scan-stage" id="scan-crop-stage">
        <canvas id="scan-crop-canvas" aria-label="Drag corners to frame the document"></canvas>
      </div>
      <div class="scan-hint">Drag the copper corners to match the page edges.</div>
    </div>`;
  }

  // Empty state: prompt to scan or import
  if (state.pages.length === 0) {
    return `<div class="scanner">
      <div class="topbar">
        <button class="icon" data-scan="close">Back</button>
        <span class="grow scan-title">Document scanner</span>
      </div>
      <div class="scan-empty">
        <p class="lede">Capture pages with your camera or choose existing photos. Straighten corners, clean up lighting, and export as a multi-page PDF or JPEGs.</p>
        <div class="actions">
          <button class="btn primary" data-scan="add-camera">Take a photo</button>
          <button class="btn" data-scan="add-files">Choose photos</button>
        </div>
      </div>
    </div>`;
  }

  const page = state.pages[state.selected];
  const activeMode = effectiveMode(state, page);

  return `<div class="scanner">
    <div class="topbar">
      <button class="icon" data-scan="close">Close</button>
      <span class="grow scan-title">Page ${state.selected + 1} / ${state.pages.length}</span>
      <button class="icon" data-scan="export-jpg">JPEGs</button>
      <button class="btn primary" data-scan="export-pdf">Save PDF</button>
    </div>
    <div class="stage scan-stage">
      <canvas id="scan-preview" aria-label="Scanned page ${state.selected + 1}"></canvas>
    </div>
    <div class="scan-bar">
      <div class="scan-modes" role="radiogroup" aria-label="Clean-up mode">
        ${SCAN_MODES.map((m) => `<button class="chip ${activeMode === m.id ? "on" : ""}" data-scan-mode="${m.id}">${m.label}</button>`).join("")}
      </div>
      <div class="scan-controls">
        <button class="chip ${state.applyToAll ? "on" : ""}" data-scan="toggle-scope">${state.applyToAll ? "All pages" : "This page"}</button>
        <button class="icon" data-scan="rotate" title="Rotate 90°">Rotate</button>
        <button class="icon" data-scan="move-left" ${state.selected === 0 ? "disabled" : ""} title="Move left">←</button>
        <button class="icon" data-scan="move-right" ${state.selected === state.pages.length - 1 ? "disabled" : ""} title="Move right">→</button>
        <button class="icon" data-scan="delete" title="Delete page">Delete</button>
      </div>
    </div>
    <div class="film scan-film">
      ${state.pages.length < MAX_PAGES ? `<button class="add" data-scan="add-files" aria-label="Add photos">+</button><button class="add" data-scan="add-camera" aria-label="Take a photo">📷</button>` : ""}
      ${state.pages.map((p, i) => `<button class="${i === state!.selected ? "on" : ""}" data-scan-page="${i}" aria-label="Page ${i + 1}"><img alt="" src="${p.thumbUrl}"></button>`).join("")}
    </div>
  </div>`;
}

export function paintScan() {
  if (!state) return;

  if (state.pending) {
    const canvas = document.querySelector("#scan-crop-canvas") as HTMLCanvasElement | null;
    if (!canvas) return;
    const { photo, quad } = state.pending;
    host.paint(canvas, photo.pixels, photo.width, photo.height);
    const ctx = canvas.getContext("2d");
    if (!ctx) return;

    const pts = quad.map((p) => ({ x: p.x * photo.width, y: p.y * photo.height }));
    const r = Math.max(10, Math.min(photo.width, photo.height) * 0.025);

    ctx.save();
    ctx.strokeStyle = "#E09A4F";
    ctx.lineWidth = Math.max(3, r * 0.25);
    ctx.beginPath();
    ctx.moveTo(pts[0].x, pts[0].y);
    for (let i = 1; i < 4; i++) ctx.lineTo(pts[i].x, pts[i].y);
    ctx.closePath();
    ctx.stroke();

    for (const pt of pts) {
      ctx.beginPath();
      ctx.arc(pt.x, pt.y, r, 0, Math.PI * 2);
      ctx.fillStyle = "#E09A4F";
      ctx.fill();
      ctx.strokeStyle = "#242628";
      ctx.lineWidth = Math.max(2, r * 0.2);
      ctx.stroke();
    }
    ctx.restore();
    return;
  }

  if (state.pages.length === 0) return;
  const canvas = document.querySelector("#scan-preview") as HTMLCanvasElement | null;
  if (!canvas) return;
  const page = state.pages[state.selected];
  const mode = effectiveMode(state, page);

  // Render preview at up to 1200px longest side through the exact same ScanEngine pipeline
  const maxSide = 1200;
  const k = Math.min(1, maxSide / Math.max(page.width, page.height));
  let srcPx = page.pixels;
  let sw = page.width;
  let sh = page.height;
  if (k < 1) {
    sw = Math.max(1, Math.round(page.width * k));
    sh = Math.max(1, Math.round(page.height * k));
    srcPx = new Uint32Array(sw * sh);
    for (let y = 0; y < sh; y++) {
      const sy = Math.min(page.height - 1, Math.floor((y + 0.5) * page.height / sh));
      for (let x = 0; x < sw; x++) {
        const sx = Math.min(page.width - 1, Math.floor((x + 0.5) * page.width / sw));
        srcPx[y * sw + x] = page.pixels[sy * page.width + sx];
      }
    }
  }
  const rotated = rotatePixels(srcPx, sw, sh, page.turns);
  const cleaned = applyScanMode(rotated.pixels, rotated.width, rotated.height, mode);
  host.paint(canvas, cleaned, rotated.width, rotated.height);
}

export function scanClick(t: HTMLElement): boolean {
  if (!state) return false;
  const act = t.dataset.scan;
  const mode = t.dataset.scanMode as ScanMode | undefined;
  const pageIdx = t.dataset.scanPage;

  if (pageIdx !== undefined) {
    state.selected = Number(pageIdx);
    host.render();
    return true;
  }
  if (mode) {
    if (state.applyToAll) {
      state.defaultMode = mode;
      for (const p of state.pages) p.modeOverride = null;
      refreshThumbs(state);
    } else {
      const p = state.pages[state.selected];
      if (p) {
        p.modeOverride = mode;
        p.thumbUrl = makeThumb(p.pixels, p.width, p.height, p.turns, mode);
      }
    }
    host.render();
    return true;
  }
  if (!act) return false;

  if (act === "close") {
    if (state.pages.length > 0) {
      host.ask("Discard scanned pages?", "Unsaved pages in this scan will be lost.", "Discard", () => {
        state = null;
        host.close();
      });
    } else {
      state = null;
      host.close();
    }
    return true;
  }
  if (act === "add-files") { pickScanFiles(false); return true; }
  if (act === "add-camera") { pickScanFiles(true); return true; }
  if (act === "cancel-crop") {
    state.pending = null;
    host.render();
    return true;
  }
  if (act === "reset-quad" && state.pending) {
    state.pending.quad = DEFAULT_QUAD.map((p) => ({ ...p })) as Quad;
    paintScan();
    return true;
  }
  if (act === "confirm-crop") { void confirmCrop(); return true; }
  if (act === "toggle-scope") {
    state.applyToAll = !state.applyToAll;
    host.render();
    return true;
  }
  if (act === "rotate") {
    const p = state.pages[state.selected];
    if (p) {
      p.turns = (p.turns + 1) % 4;
      p.thumbUrl = makeThumb(p.pixels, p.width, p.height, p.turns, effectiveMode(state, p));
      host.render();
    }
    return true;
  }
  if (act === "move-left" && state.selected > 0) {
    const i = state.selected;
    [state.pages[i - 1], state.pages[i]] = [state.pages[i], state.pages[i - 1]];
    state.selected = i - 1;
    host.render();
    return true;
  }
  if (act === "move-right" && state.selected < state.pages.length - 1) {
    const i = state.selected;
    [state.pages[i + 1], state.pages[i]] = [state.pages[i], state.pages[i + 1]];
    state.selected = i + 1;
    host.render();
    return true;
  }
  if (act === "delete") {
    state.pages.splice(state.selected, 1);
    state.selected = Math.max(0, Math.min(state.selected, state.pages.length - 1));
    host.render();
    return true;
  }
  if (act === "export-pdf") { void exportPdf(); return true; }
  if (act === "export-jpg") { void exportJpegs(); return true; }
  return false;
}

export function scanPointerDown(e: PointerEvent): boolean {
  if (!state?.pending) return false;
  const canvas = document.querySelector("#scan-crop-canvas") as HTMLCanvasElement | null;
  if (!canvas || e.target !== canvas) return false;
  const rect = canvas.getBoundingClientRect();
  const nx = (e.clientX - rect.left) / rect.width;
  const ny = (e.clientY - rect.top) / rect.height;
  let best = -1;
  let bestDist = 0.09;
  state.pending.quad.forEach((pt, idx) => {
    const d = Math.hypot(pt.x - nx, pt.y - ny);
    if (d < bestDist) { bestDist = d; best = idx; }
  });
  if (best >= 0) {
    state.dragCorner = best;
    canvas.setPointerCapture(e.pointerId);
    return true;
  }
  return false;
}

export function scanPointerMove(e: PointerEvent): boolean {
  if (!state?.pending || state.dragCorner < 0) return false;
  const canvas = document.querySelector("#scan-crop-canvas") as HTMLCanvasElement | null;
  if (!canvas) return false;
  const rect = canvas.getBoundingClientRect();
  const nx = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
  const ny = Math.max(0, Math.min(1, (e.clientY - rect.top) / rect.height));
  state.pending.quad[state.dragCorner] = { x: nx, y: ny };
  paintScan();
  return true;
}

export function scanPointerUp(): boolean {
  if (!state || state.dragCorner < 0) return false;
  state.dragCorner = -1;
  return true;
}
