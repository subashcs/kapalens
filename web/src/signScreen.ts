import { PDFDocument } from "pdf-lib";
import * as pdfjs from "pdfjs-dist";
import { buildPdf } from "./engine/pdf.ts";
import {
  SIGN_MAX_PAGES,
  addPlacement,
  canAddPlacement,
  caption,
  compositeArgb,
  createSession,
  removePlacement,
  updatePlacement,
  withSelectedPage,
  type SignPlacement,
  type SignSession,
} from "./engine/sign.ts";

pdfjs.GlobalWorkerOptions.workerSrc = new URL(
  "pdfjs-dist/build/pdf.worker.min.mjs",
  import.meta.url,
).toString();

const STAMP_KEY = "kapalens.sign.stamp";

export interface SignHost {
  paint: (canvas: HTMLCanvasElement, pixels: Uint32Array, w: number, h: number) => void;
  render: () => void;
  busy: (label: string | null) => void;
  toast: (msg: string) => void;
  ask: (title: string, body: string, confirm: string, then: () => void) => void;
  close: () => void;
}

interface PageImage {
  pixels: Uint32Array;
  width: number;
  height: number;
  previewUrl: string;
}

interface SignState {
  sourceBytes: Uint8Array;
  pages: PageImage[];
  session: SignSession;
  activeStampPng: Uint8Array | null;
  selectedId: string | null;
  printedName: string;
  includeDate: boolean;
  showDraw: boolean;
}

let host: SignHost;
let state: SignState | null = null;

function loadSavedStamp(): Uint8Array | null {
  try {
    const b64 = localStorage.getItem(STAMP_KEY);
    if (!b64) return null;
    const bin = atob(b64);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  } catch {
    return null;
  }
}

function saveStamp(bytes: Uint8Array) {
  let s = "";
  for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]!);
  localStorage.setItem(STAMP_KEY, btoa(s));
}

function packRgba(data: Uint8ClampedArray): Uint32Array {
  const out = new Uint32Array(data.length / 4);
  for (let i = 0, j = 0; i < out.length; i++, j += 4) {
    out[i] = ((data[j + 3]! << 24) | (data[j]! << 16) | (data[j + 1]! << 8) | data[j + 2]!) >>> 0;
  }
  return out;
}

function unpackToImageData(pixels: Uint32Array, w: number, h: number): ImageData {
  const data = new Uint8ClampedArray(w * h * 4);
  for (let i = 0, j = 0; i < pixels.length; i++, j += 4) {
    const p = pixels[i]!;
    data[j] = (p >>> 16) & 255;
    data[j + 1] = (p >>> 8) & 255;
    data[j + 2] = p & 255;
    data[j + 3] = (p >>> 24) & 255;
  }
  return new ImageData(data, w, h);
}

async function decodePng(bytes: Uint8Array): Promise<{ pixels: Uint32Array; width: number; height: number }> {
  const blob = new Blob([bytes.buffer as ArrayBuffer], { type: "image/png" });
  const bmp = await createImageBitmap(blob);
  const canvas = document.createElement("canvas");
  canvas.width = bmp.width;
  canvas.height = bmp.height;
  const ctx = canvas.getContext("2d")!;
  ctx.clearRect(0, 0, bmp.width, bmp.height);
  ctx.drawImage(bmp, 0, 0);
  const image = ctx.getImageData(0, 0, bmp.width, bmp.height);
  bmp.close();
  return { pixels: packRgba(image.data), width: bmp.width, height: bmp.height };
}

function bakeCaption(
  stamp: { pixels: Uint32Array; width: number; height: number },
  text: string | null,
): { pixels: Uint32Array; width: number; height: number } {
  if (!text) return stamp;
  const canvas = document.createElement("canvas");
  const ctx = canvas.getContext("2d")!;
  const fontSize = Math.min(48, Math.max(22, stamp.height * 0.22));
  ctx.font = `${fontSize}px system-ui, sans-serif`;
  const textW = ctx.measureText(text).width;
  const width = Math.max(stamp.width, Math.ceil(textW) + 24);
  const height = stamp.height + Math.ceil(fontSize * 1.4) + 12;
  canvas.width = width;
  canvas.height = height;
  ctx.clearRect(0, 0, width, height);
  const img = unpackToImageData(stamp.pixels, stamp.width, stamp.height);
  const tmp = document.createElement("canvas");
  tmp.width = stamp.width;
  tmp.height = stamp.height;
  tmp.getContext("2d")!.putImageData(img, 0, 0);
  ctx.drawImage(tmp, (width - stamp.width) / 2, 0);
  ctx.fillStyle = "#000";
  ctx.font = `${fontSize}px system-ui, sans-serif`;
  ctx.textBaseline = "top";
  ctx.fillText(text, (width - textW) / 2, stamp.height + 8);
  const out = ctx.getImageData(0, 0, width, height);
  return { pixels: packRgba(out.data), width, height };
}

function pagePreviewUrl(pixels: Uint32Array, w: number, h: number): string {
  const canvas = document.createElement("canvas");
  host.paint(canvas, pixels, w, h);
  return canvas.toDataURL("image/jpeg", 0.82);
}

async function renderPdfPages(bytes: Uint8Array): Promise<PageImage[]> {
  const doc = await pdfjs.getDocument({ data: bytes.slice() }).promise;
  if (doc.numPages <= 0 || doc.numPages > SIGN_MAX_PAGES) {
    throw new Error("PDF page count is not supported.");
  }
  const pages: PageImage[] = [];
  for (let i = 1; i <= doc.numPages; i++) {
    const page = await doc.getPage(i);
    const base = page.getViewport({ scale: 1 });
    const scale = 1650 / Math.max(base.width, base.height);
    const viewport = page.getViewport({ scale });
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.floor(viewport.width));
    canvas.height = Math.max(1, Math.floor(viewport.height));
    const ctx = canvas.getContext("2d")!;
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    await page.render({ canvasContext: ctx, viewport, canvas }).promise;
    const image = ctx.getImageData(0, 0, canvas.width, canvas.height);
    const pixels = packRgba(image.data);
    pages.push({
      pixels,
      width: canvas.width,
      height: canvas.height,
      previewUrl: pagePreviewUrl(pixels, canvas.width, canvas.height),
    });
  }
  return pages;
}

function isoToday(): string {
  const d = new Date();
  const m = `${d.getMonth() + 1}`.padStart(2, "0");
  const day = `${d.getDate()}`.padStart(2, "0");
  return `${d.getFullYear()}-${m}-${day}`;
}

async function exportFlatten(s: SignState): Promise<Uint8Array> {
  const date = isoToday();
  const pdfPages = [];
  for (let i = 0; i < s.pages.length; i++) {
    const page = s.pages[i]!;
    let pixels: Uint32Array = new Uint32Array(page.pixels);
    for (const placement of s.session.placements.filter((p) => p.pageIndex === i)) {
      const decoded = await decodePng(placement.assetPng);
      const stamped = bakeCaption(decoded, caption(placement.printedName, placement.includeDate, date));
      pixels = new Uint32Array(compositeArgb(
        pixels,
        page.width,
        page.height,
        stamped.pixels,
        stamped.width,
        stamped.height,
        placement.rect,
      ));
    }
    const canvas = document.createElement("canvas");
    host.paint(canvas, pixels, page.width, page.height);
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.85));
    if (!blob) throw new Error("JPEG encode failed");
    const jpeg = new Uint8Array(await blob.arrayBuffer());
    pdfPages.push({ jpeg, width: page.width, height: page.height });
  }
  return buildPdf(pdfPages);
}

async function exportAnnotate(s: SignState): Promise<Uint8Array> {
  const pdfDoc = await PDFDocument.load(s.sourceBytes.slice());
  const pages = pdfDoc.getPages();
  const date = isoToday();
  for (const placement of s.session.placements) {
    const page = pages[placement.pageIndex];
    if (!page) continue;
    const { width: pw, height: ph } = page.getSize();
    const decoded = await decodePng(placement.assetPng);
    const stamped = bakeCaption(decoded, caption(placement.printedName, placement.includeDate, date));
    const canvas = document.createElement("canvas");
    host.paint(canvas, stamped.pixels, stamped.width, stamped.height);
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"));
    if (!blob) throw new Error("PNG encode failed");
    const pngBytes = new Uint8Array(await blob.arrayBuffer());
    const image = await pdfDoc.embedPng(pngBytes);
    const r = placement.rect;
    const w = r.w * pw;
    const h = r.h * ph;
    const x = r.x * pw;
    const y = ph - (r.y + r.h) * ph;
    page.drawImage(image, { x, y, width: w, height: h });
  }
  return await pdfDoc.save();
}

function downloadPdf(bytes: Uint8Array, name: string) {
  const blob = new Blob([bytes.buffer as ArrayBuffer], { type: "application/pdf" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = name;
  a.click();
  URL.revokeObjectURL(a.href);
}

async function exportSigned() {
  const s = state;
  if (!s || s.session.placements.length === 0) {
    host.toast("Place a signature first.");
    return;
  }
  host.busy("Signing PDF…");
  try {
    try {
      const annotated = await exportAnnotate(s);
      const stamp = new Date().toISOString().slice(0, 19).replace(/[:T]/g, "-");
      downloadPdf(annotated, `kapalens-signed-${stamp}.pdf`);
      host.toast("Signed (kept text).");
    } catch {
      const flat = await exportFlatten(s);
      const stamp = new Date().toISOString().slice(0, 19).replace(/[:T]/g, "-");
      downloadPdf(flat, `kapalens-signed-${stamp}.pdf`);
      host.toast("Signed (flattened for compatibility).");
    }
  } catch {
    host.toast("Could not save signed PDF.");
  } finally {
    host.busy(null);
  }
}

function placeStamp() {
  const s = state;
  if (!s) return;
  if (!s.activeStampPng) {
    host.toast("Draw or import a signature first.");
    return;
  }
  if (!canAddPlacement(s.session)) {
    host.toast("Placement limit reached.");
    return;
  }
  const placement: SignPlacement = {
    id: crypto.randomUUID(),
    pageIndex: s.session.selectedPage,
    rect: { x: 0.55, y: 0.72, w: 0.35, h: 0.14 },
    assetPng: s.activeStampPng,
    printedName: s.printedName.trim() || null,
    includeDate: s.includeDate,
  };
  const next = addPlacement(s.session, placement);
  if (!next) return;
  s.session = next;
  s.selectedId = placement.id;
  host.render();
}

function openFilePicker() {
  const input = document.createElement("input");
  input.type = "file";
  input.accept = "application/pdf";
  input.onchange = async () => {
    const file = input.files?.[0];
    if (!file) {
      host.close();
      return;
    }
    host.busy("Opening PDF…");
    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      const pages = await renderPdfPages(bytes);
      state = {
        sourceBytes: bytes,
        pages,
        session: createSession(pages.length),
        activeStampPng: loadSavedStamp(),
        selectedId: null,
        printedName: "",
        includeDate: false,
        showDraw: false,
      };
      host.render();
    } catch {
      host.toast("Could not open that PDF.");
      host.close();
    } finally {
      host.busy(null);
    }
  };
  input.click();
}

export function openSigner(next: SignHost) {
  host = next;
  state = null;
  openFilePicker();
}

export function signView(): string {
  const s = state;
  if (!s) {
    return `<div class="scanner">
      <div class="topbar">
        <button class="icon" data-sign="close">Close</button>
        <span class="grow scan-title">Sign PDF</span>
      </div>
      <div class="scan-empty"><p class="lede">Choose a PDF to sign…</p></div>
    </div>`;
  }
  const page = s.pages[s.session.selectedPage];
  const pagePlacements = s.session.placements.filter((p) => p.pageIndex === s.session.selectedPage);
  const stamps = pagePlacements.map((p) => {
    const selected = p.id === s.selectedId ? " selected" : "";
    return `<button type="button" class="sign-stamp${selected}" data-sign="select" data-id="${p.id}" style="left:${p.rect.x * 100}%;top:${p.rect.y * 100}%;width:${p.rect.w * 100}%;height:${p.rect.h * 100}%;" aria-label="Signature"></button>`;
  }).join("");
  const film = s.pages.map((_, i) => {
    const on = i === s.session.selectedPage ? "on" : "";
    return `<button class="${on}" data-sign="page" data-i="${i}" aria-label="Page ${i + 1}">${i + 1}</button>`;
  }).join("");
  const draw = s.showDraw
    ? `<div class="sign-draw">
        <div class="sign-draw-card">
          <h2>Draw signature</h2>
          <canvas id="sign-pad" width="900" height="360"></canvas>
          <div class="sign-draw-actions">
            <button class="btn quiet" data-sign="draw-clear">Clear</button>
            <span class="grow"></span>
            <button class="btn quiet" data-sign="draw-cancel">Cancel</button>
            <button class="btn primary" data-sign="draw-use">Use</button>
          </div>
        </div>
      </div>`
    : "";
  return `<div class="scanner sign">
    <div class="topbar">
      <button class="icon" data-sign="close">Close</button>
      <span class="grow scan-title">Page ${s.session.selectedPage + 1} / ${s.session.pageCount}</span>
      <button class="btn primary" data-sign="export" ${s.session.placements.length ? "" : "disabled"}>Export</button>
    </div>
    <div class="stage scan-stage">
      <div class="sign-page" id="sign-page">
        <img alt="PDF page" src="${page?.previewUrl ?? ""}">
        <div class="sign-overlays">${stamps}</div>
      </div>
    </div>
    <div class="scan-bar">
      <div class="scan-controls">
        <button class="chip" data-sign="draw">Draw</button>
        <button class="chip" data-sign="saved">Use saved</button>
        <button class="chip" data-sign="import">Import</button>
        <button class="chip" data-sign="place">Place</button>
        <button class="icon" data-sign="delete" ${s.selectedId ? "" : "disabled"}>Delete</button>
      </div>
      <div class="scan-controls">
        <input class="sign-name" data-sign="name" placeholder="Printed name" value="${escapeAttr(s.printedName)}" maxlength="48">
        <button class="chip ${s.includeDate ? "on" : ""}" data-sign="date">Date</button>
      </div>
    </div>
    <div class="film scan-film">${film}</div>
    ${draw}
  </div>`;
}

function escapeAttr(s: string): string {
  return s.replace(/&/g, "&amp;").replace(/"/g, "&quot;").replace(/</g, "&lt;");
}

let padPath: Path2D | null = null;
let padDrawing = false;
let lastX = 0;
let lastY = 0;

export function paintSign() {
  const canvas = document.querySelector<HTMLCanvasElement>("#sign-pad");
  if (!canvas || !state?.showDraw) return;
  const ctx = canvas.getContext("2d")!;
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  if (padPath) {
    ctx.strokeStyle = "#000";
    ctx.lineWidth = 6;
    ctx.lineCap = "round";
    ctx.lineJoin = "round";
    ctx.stroke(padPath);
  }
  canvas.onpointerdown = (e) => {
    padDrawing = true;
    canvas.setPointerCapture(e.pointerId);
    const rect = canvas.getBoundingClientRect();
    lastX = ((e.clientX - rect.left) / rect.width) * canvas.width;
    lastY = ((e.clientY - rect.top) / rect.height) * canvas.height;
    padPath = padPath ?? new Path2D();
    padPath.moveTo(lastX, lastY);
  };
  canvas.onpointermove = (e) => {
    if (!padDrawing || !padPath) return;
    const rect = canvas.getBoundingClientRect();
    const x = ((e.clientX - rect.left) / rect.width) * canvas.width;
    const y = ((e.clientY - rect.top) / rect.height) * canvas.height;
    padPath.lineTo(x, y);
    lastX = x;
    lastY = y;
    paintSign();
  };
  canvas.onpointerup = () => {
    padDrawing = false;
  };
}

function rasterPad(): Uint8Array | null {
  const canvas = document.querySelector<HTMLCanvasElement>("#sign-pad");
  if (!canvas || !padPath) return null;
  const out = document.createElement("canvas");
  out.width = 900;
  out.height = 360;
  const ctx = out.getContext("2d")!;
  ctx.clearRect(0, 0, out.width, out.height);
  ctx.strokeStyle = "#000";
  ctx.lineWidth = 6;
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  ctx.stroke(padPath);
  const data = out.toDataURL("image/png");
  const bin = atob(data.split(",")[1]!);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

export function signClick(target: HTMLElement): boolean {
  const act = target.closest<HTMLElement>("[data-sign]")?.dataset.sign;
  if (!act) return false;
  const s = state;

  if (act === "close") {
    if (s && s.session.placements.length) {
      host.ask("Discard signed PDF?", "Unsaved signature placements will be lost.", "Discard", () => host.close());
    } else host.close();
    return true;
  }
  if (!s) return true;

  if (act === "export") {
    void exportSigned();
    return true;
  }
  if (act === "draw") {
    s.showDraw = true;
    padPath = null;
    host.render();
    paintSign();
    return true;
  }
  if (act === "draw-cancel") {
    s.showDraw = false;
    host.render();
    return true;
  }
  if (act === "draw-clear") {
    padPath = null;
    paintSign();
    return true;
  }
  if (act === "draw-use") {
    const png = rasterPad();
    if (!png) {
      host.toast("Draw a signature first.");
      return true;
    }
    s.activeStampPng = png;
    saveStamp(png);
    s.showDraw = false;
    host.toast("Signature ready — tap Place.");
    host.render();
    return true;
  }
  if (act === "saved") {
    const saved = loadSavedStamp();
    if (!saved) host.toast("No saved signature yet.");
    else {
      s.activeStampPng = saved;
      host.toast("Using saved signature.");
    }
    return true;
  }
  if (act === "import") {
    const input = document.createElement("input");
    input.type = "file";
    input.accept = "image/*";
    input.onchange = async () => {
      const file = input.files?.[0];
      if (!file) return;
      const bytes = new Uint8Array(await file.arrayBuffer());
      s.activeStampPng = bytes;
      saveStamp(bytes);
      host.toast("Signature stamp ready.");
      host.render();
    };
    input.click();
    return true;
  }
  if (act === "place") {
    placeStamp();
    return true;
  }
  if (act === "delete") {
    if (!s.selectedId) return true;
    s.session = removePlacement(s.session, s.selectedId);
    s.selectedId = null;
    host.render();
    return true;
  }
  if (act === "date") {
    s.includeDate = !s.includeDate;
    host.render();
    return true;
  }
  if (act === "page") {
    const i = Number(target.closest<HTMLElement>("[data-i]")?.dataset.i ?? "-1");
    s.session = withSelectedPage(s.session, i);
    s.selectedId = null;
    host.render();
    return true;
  }
  if (act === "select") {
    s.selectedId = target.closest<HTMLElement>("[data-id]")?.dataset.id ?? null;
    host.render();
    return true;
  }
  return false;
}

export function signInput(target: HTMLElement): boolean {
  if (!(target instanceof HTMLInputElement) || target.dataset.sign !== "name" || !state) return false;
  state.printedName = target.value.slice(0, 48);
  return true;
}

let dragId: string | null = null;
let dragStart: { x: number; y: number; rect: SignPlacement["rect"] } | null = null;

export function signPointerDown(e: PointerEvent): boolean {
  const stamp = (e.target as HTMLElement | null)?.closest<HTMLElement>(".sign-stamp");
  const s = state;
  if (!stamp || !s) return false;
  const id = stamp.dataset.id;
  const placement = s.session.placements.find((p) => p.id === id);
  if (!placement) return false;
  dragId = placement.id;
  s.selectedId = placement.id;
  dragStart = { x: e.clientX, y: e.clientY, rect: { ...placement.rect } };
  stamp.setPointerCapture(e.pointerId);
  return true;
}

export function signPointerMove(e: PointerEvent): boolean {
  if (!dragId || !dragStart || !state) return false;
  const page = document.querySelector<HTMLElement>("#sign-page");
  if (!page) return false;
  const box = page.getBoundingClientRect();
  const dx = (e.clientX - dragStart.x) / box.width;
  const dy = (e.clientY - dragStart.y) / box.height;
  const placement = state.session.placements.find((p) => p.id === dragId);
  if (!placement) return false;
  const nx = Math.min(1 - dragStart.rect.w, Math.max(0, dragStart.rect.x + dx));
  const ny = Math.min(1 - dragStart.rect.h, Math.max(0, dragStart.rect.y + dy));
  state.session = updatePlacement(state.session, {
    ...placement,
    rect: { ...dragStart.rect, x: nx, y: ny },
  });
  host.render();
  return true;
}

export function signPointerUp(): boolean {
  if (!dragId) return false;
  dragId = null;
  dragStart = null;
  return true;
}
