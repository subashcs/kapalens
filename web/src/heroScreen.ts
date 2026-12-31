import type { Photo } from "./engine/doc.ts";
import { HEROES, SPAN_MAX, SPAN_MIN, clampFit, composeHero, defaultFit, draggedFit, headCrop, type FaceFit, type Hero, type Pixels, type Pose } from "./engine/hero.ts";
import { packRgba } from "./engine/photoEngine.ts";
import { generateHero } from "./heroClient.ts";
import { aiPausedUntil, pauseAi } from "./store.ts";

type Host = {
  decode: (file: Blob) => Promise<Photo>;
  paint: (canvas: HTMLCanvasElement, pixels: Uint32Array, w: number, h: number) => void;
  render: () => void;
  busy: (label: string | null, abort?: AbortController) => void;
  ask: (title: string, body: string, confirm: string, then: () => void) => void;
  close: () => void;
};

type Session = {
  photo: Photo;
  hero: Hero;
  pose: Pose;
  fit: FaceFit;
  start: FaceFit;
  fitting: boolean;
  consented: boolean;
  note: string;
  /** AI results by pose, kept so switching back costs nothing. */
  ai: Map<string, Photo>;
  failed: "" | keyof typeof NOTES;
  showAi: boolean;
};

const NOTES = {
  blocked: "The AI model declined this photo. Your picture is still here to save, or you can try another photo.",
  unavailable: "AI isn't available right now. Your picture is still here to save.",
  offline: "You're offline, so AI can't run. Your picture is still here to save.",
};
let pausedUntil = 0;

const art = new Map<string, Photo>();
let session: Session | null = null;
let host: Host;
let frame = 0;

const key = (s: Session) => `${s.hero.id}/${s.pose.id}`;
const artOf = (s: Session) => art.get(s.pose.art)!;
const aiOf = (s: Session) => (s.showAi ? s.ai.get(key(s)) : undefined);
const local = (s: Session): Pixels => ({ ...artOf(s), pixels: composeHero(artOf(s), s.photo, s.pose, s.fit) });
const shown = (s: Session): Pixels => aiOf(s) ?? local(s);

function toCanvas(p: Pixels) {
  const c = document.createElement("canvas");
  host.paint(c, p.pixels, p.width, p.height);
  return c;
}

function toJpeg(c: HTMLCanvasElement, quality = 0.92) {
  return new Promise<Blob>((resolve, reject) => c.toBlob((b) => (b ? resolve(b) : reject(new Error("encode"))), "image/jpeg", quality));
}

function scaled(src: HTMLCanvasElement, x: number, y: number, w: number, h: number, max: number) {
  const k = Math.min(1, max / Math.max(w, h));
  const c = document.createElement("canvas");
  c.width = Math.max(1, Math.round(w * k));
  c.height = Math.max(1, Math.round(h * k));
  const ctx = c.getContext("2d")!;
  ctx.imageSmoothingQuality = "high";
  ctx.drawImage(src, x, y, w, h, 0, 0, c.width, c.height);
  return c;
}

type Detector = new (o: object) => { detect(c: HTMLCanvasElement): Promise<{ boundingBox: DOMRectReadOnly }[]> };

/** Uses the browser's own face detector where one exists. */
async function findFace(c: HTMLCanvasElement): Promise<FaceFit | null> {
  const D = (window as unknown as { FaceDetector?: Detector }).FaceDetector;
  if (!D) return null;
  try {
    const faces = await new D({ maxDetectedFaces: 5, fastMode: false }).detect(c);
    const b = faces.map((f) => f.boundingBox).sort((p, q) => q.width * q.height - p.width * p.height)[0];
    if (!b) return null;
    return clampFit({ x: (b.x + b.width / 2) / c.width, y: (b.y + b.height * 0.4) / c.height, span: (b.width * 0.42) / Math.min(c.width, c.height), angle: 0 });
  } catch {
    return null;
  }
}

async function loadArt(paths: string[]) {
  await Promise.all(paths.filter((p) => !art.has(p)).map(async (p) => {
    const r = await fetch(p);
    if (!r.ok) throw new Error("Missing artwork");
    art.set(p, await host.decode(await r.blob()));
  }));
}

export async function openHero(file: Blob, h: Host) {
  host = h;
  const full = await host.decode(file);
  await loadArt(HEROES[0].poses.map((p) => p.art));
  void loadArt(HEROES.slice(1).flatMap((hero) => hero.poses.map((p) => p.art))).catch(() => {});
  // The face only ever fills a small part of the artwork, so a working copy is plenty.
  const c = scaled(toCanvas(full), 0, 0, full.width, full.height, 1600);
  const data = c.getContext("2d")!.getImageData(0, 0, c.width, c.height);
  const photo = { id: full.id, width: c.width, height: c.height, pixels: packRgba(data.data, c.width, c.height) };
  const found = await findFace(c);
  const fit = found ?? defaultFit();
  session = { photo, hero: HEROES[0], pose: HEROES[0].poses[0], fit, start: fit, fitting: !found, consented: false, note: "", ai: new Map(), failed: "", showAi: false };
  pausedUntil = Math.max(pausedUntil, aiPausedUntil());
}

// Zoom slider is logarithmic so small faces get fine control.
const toZoom = (span: number) => 100 * (1 - Math.log(span / SPAN_MIN) / Math.log(SPAN_MAX / SPAN_MIN));
const fromZoom = (z: number) => SPAN_MIN * Math.pow(SPAN_MAX / SPAN_MIN, 1 - z / 100);

function controls(s: Session, inFit: boolean) {
  return `<label class="slider"><span>${inFit ? "Frame size" : "Zoom"}</span><input type="range" min="0" max="100" step="0.5" value="${inFit ? 100 - toZoom(s.fit.span) : toZoom(s.fit.span)}" data-hero-slide="${inFit ? "frame" : "zoom"}"></label>
    <label class="slider"><span>Tilt</span><input type="range" min="-30" max="30" step="1" value="${s.fit.angle}" data-hero-slide="tilt"></label>`;
}

export function heroPage() {
  const s = session;
  if (!s) return "";
  const hasAi = s.ai.has(key(s));
  const paused = pausedUntil > Date.now();
  const panel = s.fitting
    ? `<h2>Fit your face</h2>
      <p class="hint">Tap your face or drag the frame. Put your eyes on the line and your chin near the bottom.</p>
      ${controls(s, true)}
      <div class="row"><button class="btn" data-hero="reset">Reset</button><button class="btn primary grow" data-hero="fitted">Done</button></div>`
    : `<h2>${s.hero.name}</h2><div class="hero-picks">
        <div class="hero-grid" role="group" aria-label="Hero">${HEROES.map((h) => `<button class="thumb ${h === s.hero ? "on" : ""}" data-hero-pick="${h.id}" aria-pressed="${h === s.hero}" aria-label="${h.name}"><img alt="" src="${h.poses[0].art}">${h.name}</button>`).join("")}</div>
        ${s.hero.poses.length > 1 ? `<div class="thumbs" role="group" aria-label="Pose">${s.hero.poses.map((p) => `<button class="thumb ${p === s.pose ? "on" : ""}" data-hero-pose="${p.id}" aria-pressed="${p === s.pose}"><img alt="" src="${p.art}">${p.label}</button>`).join("")}</div>` : ""}
      </div>
      ${hasAi ? `<div class="row"><button class="chip ${s.showAi ? "on" : ""}" data-hero="ai" aria-pressed="${s.showAi}">AI version</button><button class="chip ${s.showAi ? "" : "on"}" data-hero="local" aria-pressed="${!s.showAi}">On-device version</button></div>` : ""}
      ${aiOf(s) ? "" : controls(s, false)}
      ${paused ? `<div class="hero-note" role="status"><p><strong>AI is resting for now.</strong> Today's free AI pictures on your network are used up. It comes back within 24 hours, and you can still save this picture.</p><button class="btn quiet" data-hero="generate">Check again</button></div>`
        : s.note ? `<div class="hero-note" role="status"><p>${s.note}</p></div>` : ""}
      <div class="row hero-actions">
        ${aiOf(s) ? "" : `<button class="btn ${paused || s.failed === "blocked" ? "grow" : ""}" data-hero="fit">Fit face</button>`}
        ${paused || s.failed === "blocked" ? "" : `<button class="btn cartoon grow" data-hero="generate">${s.failed ? "Try AI again" : hasAi ? "Generate again" : "Generate with AI"}</button>`}
      </div>`;
  return `<div class="hero-page">
    <div class="topbar">
      <h1>Superhero cartoon</h1><span class="grow"></span>
      <button class="icon" data-hero="discard">Discard</button>
      <button class="btn primary" data-hero="save" ${s.fitting ? "disabled" : ""}>Save</button>
    </div>
    <div class="stage"><canvas id="hero" tabindex="0" role="img" aria-label="${s.fitting ? "Your photo with a face frame. Arrow keys move the frame." : `${s.hero.name}, ${s.pose.label}${aiOf(s) ? ", AI version" : ". Drag or use arrow keys to move your face."}`}"></canvas></div>
    <div class="hero-panel">${panel}</div>
  </div>`;
}

function draw() {
  const s = session;
  const c = document.querySelector<HTMLCanvasElement>("#hero");
  if (!s || !c) return;
  if (!s.fitting) {
    const p = shown(s);
    host.paint(c, p.pixels, p.width, p.height);
    return;
  }
  const { width: w, height: h, pixels } = s.photo;
  host.paint(c, pixels, w, h);
  const ctx = c.getContext("2d")!;
  const span = s.fit.span * Math.min(w, h);
  ctx.translate(s.fit.x * w, s.fit.y * h);
  ctx.rotate((s.fit.angle * Math.PI) / 180);
  const oval = () => ctx.ellipse(0, span * 0.5, span * 1.05, span * 1.45, 0, 0, Math.PI * 2);
  ctx.beginPath();
  ctx.rect(-w * 2, -h * 2, w * 4, h * 4);
  oval();
  ctx.fillStyle = "#00000099";
  ctx.fill("evenodd");
  ctx.lineWidth = Math.max(2, Math.max(w, h) / 250);
  ctx.strokeStyle = "#E09A4F";
  ctx.beginPath();
  oval();
  ctx.moveTo(-span, 0);
  ctx.lineTo(span, 0);
  ctx.stroke();
  ctx.fillStyle = "#F1F2F2";
  for (const d of [-0.5, 0.5]) { ctx.beginPath(); ctx.arc(d * span, 0, ctx.lineWidth * 1.6, 0, Math.PI * 2); ctx.fill(); }
  ctx.setTransform(1, 0, 0, 1, 0, 0);
}

const redraw = () => { cancelAnimationFrame(frame); frame = requestAnimationFrame(draw); };

function moveBy(s: Session, dx: number, dy: number) {
  s.fit = s.fitting
    ? clampFit({ ...s.fit, x: s.fit.x + dx / s.photo.width, y: s.fit.y + dy / s.photo.height })
    : draggedFit(s.fit, s.pose.face, dx, dy, artOf(s), s.photo);
  redraw();
}

export function bindHero() {
  const s = session;
  const c = document.querySelector<HTMLCanvasElement>("#hero");
  if (!s || !c) return;
  draw();
  document.querySelector<HTMLElement>("[data-hero-pick].on")?.scrollIntoView({ block: "nearest", inline: "nearest" });
  if (aiOf(s) && !s.fitting) return;
  c.classList.add("movable");
  let last: { x: number; y: number; moved: number } | null = null;
  const k = () => c.width / c.getBoundingClientRect().width;
  c.onpointerdown = (e) => { c.setPointerCapture(e.pointerId); last = { x: e.clientX, y: e.clientY, moved: 0 }; };
  c.onpointermove = (e) => {
    if (!last) return;
    const dx = e.clientX - last.x, dy = e.clientY - last.y;
    last = { x: e.clientX, y: e.clientY, moved: last.moved + Math.hypot(dx, dy) };
    moveBy(s, dx * k(), dy * k());
  };
  c.onpointerup = (e) => {
    if (last && s.fitting && last.moved < 4) {
      const r = c.getBoundingClientRect();
      const span = s.fit.span * Math.min(c.width, c.height);
      s.fit = clampFit({ ...s.fit, x: (e.clientX - r.left) / r.width, y: (e.clientY - r.top) / r.height - (span * 0.5) / c.height });
      redraw();
    }
    last = null;
  };
  c.onpointercancel = () => { last = null; };
  c.onkeydown = (e) => {
    const d = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key];
    if (!d) return;
    e.preventDefault();
    const step = c.width / (s.fitting ? 150 : 300);
    moveBy(s, d[0] * step, d[1] * step);
  };
}

export function heroInput(input: HTMLInputElement) {
  const s = session, kind = input.dataset.heroSlide;
  if (!s || !kind) return false;
  const v = Number(input.value);
  s.fit = clampFit(kind === "tilt" ? { ...s.fit, angle: v } : { ...s.fit, span: fromZoom(kind === "frame" ? 100 - v : v) });
  redraw();
  return true;
}

async function generate(s: Session) {
  const fail = (why: keyof typeof NOTES) => { s.failed = why; s.note = NOTES[why]; s.showAi = false; };
  s.consented = true;
  s.note = "";
  s.failed = "";
  if (!navigator.onLine) { fail("offline"); host.render(); return; }
  const abort = new AbortController();
  host.busy("Generating with AI. This can take up to a minute…", abort);
  try {
    const a = artOf(s);
    const crop = headCrop(s.fit, s.photo.width, s.photo.height);
    const face = await toJpeg(scaled(toCanvas(s.photo), crop.left, crop.top, crop.side, crop.side, 768));
    const result = await generateHero(await toJpeg(toCanvas(local(s))), face, a.width, a.height, abort.signal);
    if (abort.signal.aborted || session !== s) return;
    if (result.ok) {
      const image = await host.decode(result.image);
      if (abort.signal.aborted || session !== s) return;
      s.ai.set(key(s), image);
      s.showAi = true;
      pausedUntil = 0;
      pauseAi(0);
    } else if (result.reason === "quota") {
      pausedUntil = Date.now() + (result.retryMs ?? 3_600_000);
      pauseAi(pausedUntil);
      s.showAi = false;
    } else fail(result.reason);
  } catch {
    if (!abort.signal.aborted) fail(navigator.onLine ? "unavailable" : "offline");
  } finally {
    host.busy(null);
  }
}

export function heroClick(t: HTMLElement) {
  const s = session;
  if (!s) return false;
  const { hero: act, heroPick, heroPose } = t.dataset;
  if (!act && !heroPick && !heroPose) return false;
  if (heroPick) {
    const next = HEROES.find((h) => h.id === heroPick) ?? s.hero;
    const apply = () => {
      s.hero = next;
      s.pose = next.poses.find((p) => p.id === s.pose.id) ?? next.poses[0];
      s.showAi = true;
      if (s.failed !== "blocked") { s.note = ""; s.failed = ""; }
      host.render();
      document.querySelector<HTMLElement>(`[data-hero-pick="${heroPick}"]`)?.focus({ preventScroll: true });
    };
    if (next.poses.every((p) => art.has(p.art))) apply();
    else {
      host.busy("Loading hero…");
      void loadArt(next.poses.map((p) => p.art)).then(() => { host.busy(null); if (session === s) apply(); }).catch(() => { host.busy(null); });
    }
    return true;
  }
  if (heroPose) { s.pose = s.hero.poses.find((p) => p.id === heroPose) ?? s.pose; s.showAi = true;
    if (s.failed !== "blocked") { s.note = ""; s.failed = ""; } }
  switch (act) {
    case "fit": s.fitting = true; break;
    case "fitted": s.fitting = false; break;
    case "reset": s.fit = s.start; break;
    case "ai": s.showAi = true; break;
    case "local": s.showAi = false; break;
    case "generate":
      if (s.consented) void generate(s);
      else host.ask("Generate with AI?", "Kapalens will send a crop of this face and the picture on screen over HTTPS to a free public AI model on Hugging Face. Only use photos of yourself or of people who agreed.", "Send and generate", () => void generate(s));
      return true;
    case "save": {
      const a = document.createElement("a");
      a.href = toCanvas(shown(s)).toDataURL("image/jpeg", 0.95);
      a.download = `kapalens-${s.hero.id}-${s.pose.id}.jpg`;
      a.click();
      return true;
    }
    case "discard": session = null; host.close(); return true;
  }
  host.render();
  const sel = heroPick ? `[data-hero-pick="${heroPick}"]` : heroPose ? `[data-hero-pose="${heroPose}"]` : `[data-hero="${act}"]`;
  document.querySelector<HTMLElement>(sel)?.focus({ preventScroll: true });
  return true;
}
