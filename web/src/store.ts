const DB = "kapalens";
const STORE = "draft";

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => req.result.createObjectStore(STORE);
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function saveDraft(value: unknown) {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE, "readwrite");
    tx.objectStore(STORE).put(value, "current");
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function loadDraft<T>(): Promise<T | null> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE, "readonly");
    const req = tx.objectStore(STORE).get("current");
    req.onsuccess = () => resolve((req.result as T) ?? null);
    req.onerror = () => reject(req.error);
  });
}

export async function clearDraft() {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE, "readwrite");
    tx.objectStore(STORE).delete("current");
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export type Settings = { histogram: boolean; clipping: boolean };
const KEY = "kapalens-settings";

export function loadSettings(): Settings {
  try {
    const raw = localStorage.getItem(KEY);
    if (raw) return { histogram: false, clipping: false, ...JSON.parse(raw) };
  } catch { /* keep defaults */ }
  return { histogram: false, clipping: false };
}

export function saveSettings(settings: Settings) {
  localStorage.setItem(KEY, JSON.stringify(settings));
}

const AI_KEY = "kapalens-ai-paused-until";

/** Time until which AI generation stays paused after the free allowance ran out. */
export function aiPausedUntil(now = Date.now()): number {
  try {
    const until = Number(localStorage.getItem(AI_KEY));
    return until > now && until <= now + 24 * 3_600_000 ? until : 0;
  } catch { return 0; }
}

export function pauseAi(until: number) {
  try {
    if (until) localStorage.setItem(AI_KEY, String(until));
    else localStorage.removeItem(AI_KEY);
  } catch { /* storage is off; the pause lasts for this visit only */ }
}
