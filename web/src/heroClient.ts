type FileData = { path: string; orig_name: string; meta: { _type: string } };
type Gallery = { image: FileData; caption: null }[];

export type HeroModel = {
  root: string;
  endpoint: string;
  /** Receives the on-device composite first and a close crop of the user's face second. */
  payload: (images: Gallery, prompt: string, width: number, height: number) => unknown[];
};

export type HeroResult =
  | { ok: true; image: Blob }
  | { ok: false; reason: "quota" | "blocked" | "unavailable"; retryMs?: number };

// Starting from the composite keeps the likeness; given the untouched artwork, the model tends to keep the drawn face.
export const HERO_PROMPT =
  "Redraw the photographic face inside the hood of the comic book hero in the first image as a hand-drawn comic book face " +
  "with bold black ink lines and flat cel shading. Preserve the identity, gender, expression and skin tone of the person " +
  "in the second image. Leave everything else in the first image exactly the same.";

export const HERO_MODELS: HeroModel[] = [
  {
    root: "https://black-forest-labs-flux-2-klein-4b.hf.space",
    endpoint: "infer",
    payload: (images, prompt, w, h) => [prompt, images, "Distilled (4 steps)", 0, true, w, h, 4, 1, false],
  },
];

class ModelError extends Error {}

export function classify(message: string): "quota" | "blocked" | "unavailable" {
  if (/blocked by our content filter/i.test(message)) return "blocked";
  if (/quota|runs limit/i.test(message)) return "quota";
  return "unavailable";
}

const HOUR = 3_600_000;

/** Reads "Try again in 5:12:30" from a quota error. Without one, wait an hour before offering AI again. */
export function retryAfter(message: string): number {
  const m = message.match(/try again in (\d+):(\d{2}):(\d{2})/i);
  if (!m) return HOUR;
  const ms = ((+m[1] * 60 + +m[2]) * 60 + +m[3]) * 1000;
  return Math.min(24 * HOUR, Math.max(60_000, ms));
}

/** Finds the first image file in a Gradio result. */
export function firstFile(node: unknown): { url?: string; path: string } | null {
  if (!node || typeof node !== "object") return null;
  if (Array.isArray(node)) {
    for (const item of node) {
      const found = firstFile(item);
      if (found) return found;
    }
    return null;
  }
  const rec = node as Record<string, unknown>;
  if (typeof rec.path === "string") return { path: rec.path, url: typeof rec.url === "string" ? rec.url : undefined };
  return firstFile(rec.image);
}

async function ok(response: Response) {
  if (!response.ok) throw new ModelError(`HTTP ${response.status}`);
  return response;
}

async function tryModel(model: HeroModel, art: Blob, photo: Blob, width: number, height: number, signal: AbortSignal): Promise<Blob> {
  const api = `${model.root}/gradio_api`;
  const config = await (await ok(await fetch(`${model.root}/config`, { signal }))).json();
  const fn = (config.dependencies as { id: number; api_name: string }[]).find((d) => d.api_name === model.endpoint);
  if (!fn) throw new ModelError("Endpoint missing");

  const form = new FormData();
  form.append("files", art, "hero.jpg");
  form.append("files", photo, "photo.jpg");
  const paths: string[] = await (await ok(await fetch(`${api}/upload`, { method: "POST", body: form, signal }))).json();
  if (paths.length !== 2) throw new ModelError("Upload failed");
  const images: Gallery = paths.map((path, i) => ({
    image: { path, orig_name: i ? "photo.jpg" : "hero.jpg", meta: { _type: "gradio.FileData" } },
    caption: null,
  }));

  // The queue API reports why a job failed, which the simpler /call API hides.
  const session = Math.random().toString(36).slice(2, 13);
  const joined = await (await ok(await fetch(`${api}/queue/join`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ data: model.payload(images, HERO_PROMPT, width, height), fn_index: fn.id, session_hash: session, event_data: null, trigger_id: null }),
    signal,
  }))).json();

  const stream = await ok(await fetch(`${api}/queue/data?session_hash=${session}`, { signal }));
  const reader = stream.body!.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) throw new ModelError("Stream closed");
      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split("\n");
      buffer = lines.pop() ?? "";
      for (const line of lines) {
        if (!line.startsWith("data:")) continue;
        const msg = JSON.parse(line.slice(5));
        if (msg.msg === "unexpected_error") throw new ModelError(String(msg.message ?? ""));
        if (msg.msg !== "process_completed" || msg.event_id !== joined.event_id) continue;
        if (!msg.success) throw new ModelError(`${msg.title ?? ""} ${msg.output?.error ?? ""}`);
        const file = firstFile(msg.output?.data);
        if (!file) throw new ModelError("No image");
        const url = file.url?.startsWith(`${model.root}/`) ? file.url : `${api}/file=${file.path}`;
        const blob = await (await ok(await fetch(url, { signal }))).blob();
        if (!blob.type.startsWith("image/") || blob.size < 32) throw new ModelError("No image");
        return blob;
      }
    }
  } finally {
    void reader.cancel().catch(() => {});
  }
}

/**
 * Tries each free public model in turn within one shared time budget.
 * A quota or content-filter refusal stops the search, because every model shares the same quota.
 */
export async function generateHero(
  art: Blob, photo: Blob, width: number, height: number, signal: AbortSignal,
  progress: (attempt: number, total: number) => void = () => {},
  models: HeroModel[] = HERO_MODELS, budgetMs = 60_000,
): Promise<HeroResult> {
  const deadline = Date.now() + budgetMs;
  for (const [i, model] of models.entries()) {
    const left = deadline - Date.now();
    if (left <= 0 || signal.aborted) break;
    progress(i + 1, models.length);
    const attempt = new AbortController();
    const stop = () => attempt.abort();
    signal.addEventListener("abort", stop);
    const timer = setTimeout(stop, i < models.length - 1 ? Math.min(left, budgetMs * 0.6) : left);
    try {
      return { ok: true, image: await tryModel(model, art, photo, width, height, attempt.signal) };
    } catch (e) {
      const message = e instanceof ModelError ? e.message : "";
      const reason = classify(message);
      if (reason === "quota") return { ok: false, reason, retryMs: retryAfter(message) };
      if (reason !== "unavailable") return { ok: false, reason };
    } finally {
      clearTimeout(timer);
      signal.removeEventListener("abort", stop);
    }
  }
  return { ok: false, reason: "unavailable" };
}
