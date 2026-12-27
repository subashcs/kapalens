type FileData = { path: string; orig_name: string; meta: { _type: string } };

type GradioSource = {
  kind: "gradio";
  root: string;
  api: string;
  endpoint: string;
  payload: (file: FileData) => unknown[];
};

type PredictSource = {
  kind: "predict";
  root: string;
};

type Source = GradioSource | PredictSource;

const SOURCES: Source[] = [
  {
    kind: "gradio",
    root: "https://tandrima16-anime-style-converter.hf.space",
    api: "/gradio_api",
    endpoint: "animegan_convert",
    payload: (file) => [file, "🎭 Paprika (Satoshi Kon)"],
  },
  {
    kind: "gradio",
    root: "https://yangyyyy-cartoonize.hf.space",
    api: "",
    endpoint: "transfer",
    payload: (file) => [file, "Kon Satoshi"],
  },
  {
    kind: "gradio",
    root: "https://tandrima16-anime-style-converter.hf.space",
    api: "/gradio_api",
    endpoint: "animegan_convert",
    payload: (file) => [file, "🌸 Shinkai (Your Name)"],
  },
  {
    kind: "gradio",
    root: "https://tandrima16-anime-style-converter.hf.space",
    api: "/gradio_api",
    endpoint: "animegan_convert",
    payload: (file) => [file, "🍃 Hayao (Ghibli)"],
  },
  {
    kind: "gradio",
    root: "https://yangyyyy-cartoonize.hf.space",
    api: "",
    endpoint: "transfer",
    payload: (file) => [file, "Hayao"],
  },
  { kind: "predict", root: "https://thankgod-anime-gan.hf.space" },
  {
    kind: "gradio",
    root: "https://sfxuchk-cartoonizer.hf.space",
    api: "/gradio_api",
    endpoint: "cartoonize_process",
    payload: (file) => [file, 8],
  },
];

async function trySource(source: Source, jpeg: Blob, signal: AbortSignal): Promise<Blob | null> {
  return source.kind === "predict" ? tryPredict(source, jpeg, signal) : tryGradio(source, jpeg, signal);
}

async function tryGradio(source: GradioSource, jpeg: Blob, signal: AbortSignal): Promise<Blob | null> {
  const form = new FormData();
  form.append("files", jpeg, "photo.jpg");
  const uploaded = await fetch(`${source.root}${source.api}/upload`, { method: "POST", body: form, signal });
  if (!uploaded.ok) return null;
  const path = (await uploaded.json())[0];
  if (!path) return null;
  const file = { path, orig_name: "photo.jpg", meta: { _type: "gradio.FileData" } };
  const started = await fetch(`${source.root}${source.api}/call/${source.endpoint}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ data: source.payload(file) }),
    signal,
  });
  if (!started.ok) return null;
  const event = (await started.json()).event_id;
  if (!event) return null;
  const sse = await fetch(`${source.root}${source.api}/call/${source.endpoint}/${event}`, { signal });
  if (!sse.ok) return null;
  const text = await sse.text();
  const match = text.match(/event: complete\ndata: (.*)/);
  if (!match) return null;
  const data = JSON.parse(match[1]);
  return firstImage(data, source.root, source.api, signal);
}

async function tryPredict(source: PredictSource, jpeg: Blob, signal: AbortSignal): Promise<Blob | null> {
  const dataUrl = await blobToDataUrl(jpeg);
  const response = await fetch(`${source.root}/api/predict`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ data: [dataUrl], fn_index: 0 }),
    signal,
  });
  if (!response.ok) return null;
  const image = (await response.json())?.data?.[0];
  if (typeof image !== "string" || !image.startsWith("data:image")) return null;
  const blob = await (await fetch(image, { signal })).blob();
  return (await looksLikeImage(blob)) ? blob : null;
}

async function firstImage(node: unknown, root: string, api: string, signal: AbortSignal): Promise<Blob | null> {
  if (!node) return null;
  if (typeof node === "string") {
    if (node.startsWith("data:image")) {
      const blob = await (await fetch(node, { signal })).blob();
      return (await looksLikeImage(blob)) ? blob : null;
    }
    if (node.startsWith("https://")) return fetchImage(node, signal);
    if (node.startsWith("/")) return fetchPath(root, api, node, signal);
    return null;
  }
  if (Array.isArray(node)) {
    for (const item of node) {
      const found = await firstImage(item, root, api, signal);
      if (found) return found;
    }
    return null;
  }
  if (typeof node === "object") {
    const rec = node as Record<string, unknown>;
    if (typeof rec.url === "string" && rec.url.startsWith("https://")) {
      const blob = await fetchImage(rec.url, signal);
      if (blob) return blob;
    }
    if (typeof rec.path === "string" && rec.path.startsWith("/")) {
      const blob = await fetchPath(root, api, rec.path, signal);
      if (blob) return blob;
    }
    for (const value of Object.values(rec)) {
      const found = await firstImage(value, root, api, signal);
      if (found) return found;
    }
  }
  return null;
}

async function fetchPath(root: string, api: string, path: string, signal: AbortSignal): Promise<Blob | null> {
  for (const prefix of [`${root}/gradio_api/file=`, `${root}/file=`, `${root}/ca/file=`, `${root}${api}/file=`]) {
    const blob = await fetchImage(prefix + path, signal);
    if (blob) return blob;
  }
  return null;
}

async function fetchImage(url: string, signal: AbortSignal): Promise<Blob | null> {
  const response = await fetch(url, { signal });
  if (!response.ok) return null;
  const blob = await response.blob();
  return (await looksLikeImage(blob)) ? blob : null;
}

async function looksLikeImage(blob: Blob): Promise<boolean> {
  if (blob.size < 32) return false;
  const bytes = new Uint8Array(await blob.slice(0, 12).arrayBuffer());
  const jpeg = bytes[0] === 0xff && bytes[1] === 0xd8;
  const png = bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47;
  const webp = bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46;
  const gif = bytes[0] === 0x47 && bytes[1] === 0x49 && bytes[2] === 0x46;
  return jpeg || png || webp || gif;
}

function blobToDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

export async function tryPublicCartoon(jpeg: Blob, signal: AbortSignal, progress: (label: string) => void): Promise<Blob | null> {
  for (let i = 0; i < SOURCES.length; i++) {
    if (signal.aborted) return null;
    progress(`Trying cartoon model ${i + 1} of ${SOURCES.length}`);
    try {
      const result = await trySource(SOURCES[i], jpeg, signal);
      if (result && result.size > 32) return result;
    } catch {
      /* CORS or a busy space: try the next one */
    }
  }
  return null;
}
