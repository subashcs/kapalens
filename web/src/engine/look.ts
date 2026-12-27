export type Rgb = { r: number; g: number; b: number };
export type Pt = { x: number; y: number };
export type Hsl = { hue: number; sat: number; lum: number };

export const ADJ = [
  { id: "exposure", label: "Exposure", signed: true },
  { id: "contrast", label: "Contrast", signed: true },
  { id: "highlights", label: "Highlights", signed: true },
  { id: "shadows", label: "Shadows", signed: true },
  { id: "warmth", label: "Warmth", signed: true },
  { id: "tint", label: "Tint", signed: true },
  { id: "saturation", label: "Saturation", signed: true },
  { id: "fade", label: "Fade", signed: false },
  { id: "sharpness", label: "Sharpness", signed: false },
  { id: "grain", label: "Grain", signed: false },
  { id: "vignette", label: "Vignette", signed: false },
] as const;

export type AdjId = (typeof ADJ)[number]["id"];
export type Adjust = Record<AdjId, number>;

export const BANDS = [
  { id: "red", label: "Red", hue: 0 },
  { id: "orange", label: "Orange", hue: 30 },
  { id: "yellow", label: "Yellow", hue: 58 },
  { id: "green", label: "Green", hue: 115 },
  { id: "aqua", label: "Aqua", hue: 178 },
  { id: "blue", label: "Blue", hue: 222 },
  { id: "purple", label: "Purple", hue: 272 },
  { id: "magenta", label: "Magenta", hue: 318 },
] as const;

export const CHANNELS = ["RGB", "Red", "Green", "Blue"] as const;
export const STRAIGHT: Pt[] = [{ x: 0, y: 0 }, { x: 1, y: 1 }];

export const EFFECTS = [
  { id: "none", label: "None" },
  { id: "glitch", label: "Glitch" },
  { id: "split", label: "RGB shift" },
  { id: "vhs", label: "VHS" },
  { id: "leakWarm", label: "Warm leak" },
  { id: "leakRose", label: "Rose leak" },
] as const;

export const BLENDS = [
  { id: "screen", label: "Screen" },
  { id: "lighten", label: "Lighten" },
  { id: "multiply", label: "Multiply" },
  { id: "overlay", label: "Overlay" },
] as const;

export type EffectId = (typeof EFFECTS)[number]["id"];
export type BlendId = (typeof BLENDS)[number]["id"];

export type Filter = {
  id: string;
  label: string;
  sat: number;
  contrast: number;
  low: Rgb;
  high: Rgb;
  mid: Rgb;
  shade: Rgb;
  light: Rgb;
};

const z = (): Rgb => ({ r: 0, g: 0, b: 0 });
const w = (): Rgb => ({ r: 1, g: 1, b: 1 });
const rgb = (r: number, g: number, b: number): Rgb => ({ r, g, b });

function f(
  id: string, label: string, sat = 1, contrast = 1,
  low: Rgb = z(), high: Rgb = w(), mid: Rgb = z(), shade: Rgb = z(), light: Rgb = z(),
): Filter {
  return { id, label, sat, contrast, low, high, mid, shade, light };
}

export const FILTERS: Filter[] = [
  f("none", "Original"),
  f("daylight", "Daylight", 1.08, 1.05, z(), w(), rgb(0.05, 0.045, 0.04)),
  f("crisp", "Crisp", 1.15, 1.18, z(), w(), rgb(-0.01, 0.01, 0.03)),
  f("honey", "Honey", 1.1, 1.05, z(), w(), rgb(0.06, 0.025, -0.05), z(), rgb(0.04, 0.02, -0.05)),
  f("peach", "Peach", 0.95, 0.96, rgb(0.05, 0.03, 0.03), w(), rgb(0.07, 0.02, 0.01), z(), rgb(0.03, 0, -0.02)),
  f("petal", "Petal", 0.92, 0.95, rgb(0.06, 0.03, 0.06), w(), rgb(0.06, 0, 0.05), z(), rgb(0.02, -0.02, 0.02)),
  f("vivid", "Vivid", 1.28, 1.22, z(), w(), rgb(-0.01, 0, 0.01)),
  f("airy", "Airy", 0.88, 0.9, rgb(0.04, 0.05, 0.06), w(), rgb(0.08, 0.08, 0.09), z(), rgb(-0.02, 0, 0.03)),
  f("golden", "Golden", 1.12, 1.08, z(), w(), rgb(0.08, 0.04, -0.07), rgb(0.03, 0.01, -0.02), rgb(0.06, 0.03, -0.06)),
  f("reel100", "Reel 100", 1.05, 1.1, rgb(0.03, 0.035, 0.045), rgb(1, 0.985, 0.95), z(), rgb(-0.01, 0.01, 0.03)),
  f("reel400", "Reel 400", 0.9, 1.12, rgb(0.05, 0.06, 0.05), rgb(0.98, 0.97, 0.9), rgb(0.02, 0.03, -0.02)),
  f("matinee", "Matinee", 1, 1.12, z(), w(), z(), rgb(-0.05, 0.015, 0.06), rgb(0.07, 0.02, -0.06)),
  f("faded", "Faded", 0.72, 0.85, rgb(0.12, 0.12, 0.13), rgb(0.95, 0.94, 0.91)),
  f("dusk", "Dusk", 0.9, 1.02, rgb(0.06, 0.04, 0.1), w(), rgb(0.03, -0.02, 0.04), z(), rgb(0.06, 0.01, -0.04)),
  f("slide", "Slide", 1.22, 1.16, rgb(0.02, 0.025, 0.03), rgb(0.98, 1, 1.02), z(), rgb(-0.02, 0, 0.02), rgb(0.02, 0.01, -0.01)),
  f("portrait", "Portrait", 0.98, 0.94, rgb(0.04, 0.03, 0.03), w(), rgb(0.05, 0.03, 0.01), z(), rgb(0.03, 0.015, -0.01)),
  f("instant", "Instant", 0.95, 0.92, rgb(0.1, 0.09, 0.08), rgb(1, 0.98, 0.92), rgb(0.04, 0.02, -0.02), rgb(0.02, 0.03, 0.04), rgb(0.03, 0.01, -0.03)),
  f("harbor", "Harbor", 0.78, 1.12, z(), w(), rgb(-0.06, -0.01, 0.04), rgb(-0.03, 0.01, 0.05)),
  f("forest", "Forest", 0.75, 1.08, rgb(0.02, 0.04, 0.03), w(), rgb(-0.04, 0.01, -0.03), rgb(-0.02, 0.03, 0.01)),
  f("ember", "Ember", 1.05, 1.2, z(), w(), rgb(0.03, -0.04, -0.09), rgb(0.04, 0, -0.01), rgb(0.05, 0.02, -0.05)),
  f("midnight", "Midnight", 0.55, 1.2, rgb(0.01, 0.02, 0.06), w(), rgb(-0.12, -0.08, -0.01), rgb(-0.01, 0, 0.06)),
  f("fog", "Fog", 0.7, 0.88, rgb(0.08, 0.09, 0.1), rgb(0.94, 0.95, 0.96), rgb(0.02, 0.02, 0.03), rgb(-0.01, 0, 0.03)),
  f("storm", "Storm", 0.82, 1.18, z(), w(), rgb(-0.05, -0.03, 0.02), rgb(-0.02, 0, 0.04)),
  f("attic", "Attic", 0.7, 0.92, rgb(0.1, 0.07, 0.05), rgb(1, 0.95, 0.82), rgb(0.05, 0.02, -0.03)),
  f("cassette", "Cassette", 1.2, 0.98, rgb(0.1, 0.03, 0.12), rgb(1, 0.96, 0.92), rgb(0.03, -0.02, 0.04), z(), rgb(0.04, 0, -0.03)),
  f("sepia", "Sepia", 0, 1, rgb(0.09, 0.06, 0.03), rgb(1, 0.94, 0.8), rgb(0.09, 0.01, -0.09)),
  f("booth", "Booth", 1.15, 1.05, rgb(0.08, 0.04, 0.02), rgb(1, 0.97, 0.88), z(), rgb(0.04, -0.01, -0.03), rgb(0.05, 0.02, -0.04)),
  f("mono", "Mono", 0, 1.05),
  f("coal", "Coal", 0, 1.5, z(), w(), rgb(-0.05, -0.05, -0.05)),
  f("silver", "Silver", 0, 0.88, rgb(0.09, 0.095, 0.105), rgb(0.96, 0.965, 0.97), rgb(0.04, 0.04, 0.045)),
  f("news", "News", 0, 1.28, z(), w(), rgb(-0.02, -0.02, -0.02)),
  f("paper", "Paper", 0, 0.95, rgb(0.06, 0.055, 0.045), rgb(0.98, 0.96, 0.92), rgb(0.03, 0.02, 0)),
];

export const FILTER_BY_ID = Object.fromEntries(FILTERS.map((x) => [x.id, x]));

export function emptyAdjust(): Adjust {
  return Object.fromEntries(ADJ.map((a) => [a.id, 0])) as Adjust;
}

export function emptyHsl(): Hsl[] {
  return BANDS.map(() => ({ hue: 0, sat: 0, lum: 0 }));
}

export type Look = {
  filter: string;
  strength: number;
  adjust: Adjust;
  hsl: Hsl[];
  curves: Pt[][];
  effect: EffectId;
  effectAmount: number;
  blend: BlendId;
  blendAmount: number;
};

export function emptyLook(): Look {
  return {
    filter: "none",
    strength: 1,
    adjust: emptyAdjust(),
    hsl: emptyHsl(),
    curves: [STRAIGHT, STRAIGHT, STRAIGHT, STRAIGHT].map((c) => c.map((p) => ({ ...p }))),
    effect: "none",
    effectAmount: 0.6,
    blend: "screen",
    blendAmount: 0.6,
  };
}

export function cloneLook(look: Look): Look {
  return {
    ...look,
    adjust: { ...look.adjust },
    hsl: look.hsl.map((h) => ({ ...h })),
    curves: look.curves.map((c) => c.map((p) => ({ ...p }))),
  };
}
