# Web User Guide and GEO Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a crawlable Kapalens web user guide, a public privacy page, a Home Guide link, and light GEO so photographers and AI search can read how the web editor works.

**Architecture:** The editor stays the Vite TypeScript app. The guide and public privacy policy are static HTML pages with their own stylesheet. Home links to `/guide.html`. GEO lives in page titles, descriptions, Open Graph, JSON-LD, a noscript summary, `robots.txt`, and `sitemap.xml`. No analytics and no new network use.

**Tech Stack:** Vite 7, TypeScript, static HTML/CSS, Node test runner.

**Spec:** [docs/superpowers/specs/2026-12-27-web-user-guide-geo-design.md](../specs/2026-12-27-web-user-guide-geo-design.md)

## Global Constraints

- Lightweight and offline-first: no accounts, ads, analytics, or extra runtime permissions. Colour grading stays on the device. Superhero cartoon may use the network to try free public models, then falls back on the device.
- Preview equals export: preview and full-resolution export must always run through the same rendering pipeline. Never lower a photo's resolution on import, save or share.
- Keep grading math free of UI framework imports.
- Non-destructive editing: all edits live in the document. Framing, text, and mask coordinates are normalized fractions (`0..1`).
- Guide copy stays factual and specific to the web app. Do not invent features, prices, or a public URL.
- Canonical tags stay omitted until the owner confirms a live domain. The sitemap lists site-root paths (`/`, `/guide.html`, `/privacy.html`).
- Colours stay bench `#242628`, tray `#313437`, chalk `#F1F2F2`, copper safelight `#E09A4F`.
- Do not commit unless the owner asks.
- Every task must pass `cd web && npm test && npm run build`.

## File map

| File | Responsibility |
|---|---|
| `web/pages.test.ts` | Assert guide, privacy, GEO files, and Home Guide markup |
| `web/guide.html` | Full photographer user guide, HowTo and FAQ JSON-LD |
| `web/privacy.html` | Public web privacy policy |
| `web/pages.css` | Shared styles for guide and privacy pages |
| `web/index.html` | Editor shell, SoftwareApplication JSON-LD, noscript summary |
| `web/public/robots.txt` | Allow crawl of the three public pages |
| `web/public/sitemap.xml` | List `/`, `/guide.html`, `/privacy.html` |
| `web/vite.config.ts` | Multi-page build inputs |
| `web/package.json` | Run `pages.test.ts` with the engine tests |
| `web/src/main.ts` | Home Guide link; in-app privacy link to `/privacy.html` |
| `web/src/style.css` | Quiet Guide/Privacy row on Home; page links |
| `docs/PRODUCT.md` | Note the web Guide on Home |
| `docs/STATUS.md` | Record the web guide and GEO pages |

---

### Task 1: Failing page tests

**Files:**
- Create: `web/pages.test.ts`
- Modify: `web/package.json`

**Interfaces:**
- Consumes: files under `web/`
- Produces: `npm test` fails until later tasks add the pages

- [ ] **Step 1: Write the failing tests**

Create `web/pages.test.ts`:

```ts
import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { test } from "node:test";

const web = join(dirname(fileURLToPath(import.meta.url)), ".");

function read(name: string) {
  return readFileSync(join(web, name), "utf8");
}

test("guide page is crawlable photographer help", () => {
  const html = read("guide.html");
  for (const heading of [
    "What Kapalens is",
    "Home",
    "Batch",
    "Editor basics",
    "Filters",
    "Adjust",
    "Local",
    "Crop",
    "Effects",
    "Text",
    "HSL",
    "Curves",
    "Double exposure",
    "Save and share",
    "Superhero cartoon",
    "Privacy",
    "Questions",
  ]) {
    assert.match(html, new RegExp(`<h[123][^>]*(?: id="[^"]+")?>${heading}</h[123]>`));
  }
  for (const question of [
    "Does Kapalens upload my photos?",
    "How do I grade only part of a photo?",
    "Can I edit several photos at once?",
    "How do I compare with the original?",
    "Does Superhero cartoon need the network?",
    "Where do saved pictures go?",
    "Does Kapalens keep location in the saved picture?",
  ]) {
    assert.match(html, new RegExp(question.replace("?", "\\?")));
  }
  assert.match(html, /"@type":\s*"HowTo"/);
  assert.match(html, /"@type":\s*"FAQPage"/);
  assert.match(html, /href="\/"/);
  assert.match(html, /href="\/pages.css"/);
});

test("public privacy page matches web privacy facts", () => {
  const html = read("privacy.html");
  assert.match(html, /<title>Kapalens privacy policy<\/title>/);
  assert.match(html, /no account, ads, or analytics/i);
  assert.match(html, /stay in this browser/i);
  assert.match(html, /Location is never written into exports/);
  assert.match(html, /Superhero cartoon is the only network feature/);
  assert.match(html, /href="\/"/);
});

test("editor shell exposes GEO tags and a noscript summary", () => {
  const html = read("index.html");
  assert.match(html, /<title>Kapalens — Filters, colour and effects for professional photographers<\/title>/);
  assert.match(html, /"@type":\s*"SoftwareApplication"/);
  assert.match(html, /<noscript>/);
  assert.match(html, /href="\/guide.html"/);
  assert.match(html, /href="\/privacy.html"/);
});

test("robots and sitemap name the public pages", () => {
  const robots = read("public/robots.txt");
  const sitemap = read("public/sitemap.xml");
  assert.match(robots, /User-agent: \*/);
  assert.match(robots, /Allow: \//);
  assert.match(robots, /Sitemap: \/sitemap.xml/);
  for (const path of ["/", "/guide.html", "/privacy.html"]) {
    assert.match(sitemap, new RegExp(`<loc>${path}</loc>`));
  }
});

test("Home links to the guide and in-app privacy links to the public policy", () => {
  const main = read("src/main.ts");
  assert.match(main, /href="\/guide.html"/);
  assert.match(main, />Guide</);
  assert.match(main, /href="\/privacy.html"/);
});

test("production build inputs include the extra pages", () => {
  const vite = read("vite.config.ts");
  assert.match(vite, /guide\.html/);
  assert.match(vite, /privacy\.html/);
  assert.equal(existsSync(join(web, "pages.css")), true);
});
```

- [ ] **Step 2: Point `npm test` at the new file**

In `web/package.json`, change the test script to:

```json
"test": "node --experimental-strip-types --test src/engine/engine.test.ts pages.test.ts"
```

- [ ] **Step 3: Run tests to verify they fail**

Run: `cd web && npm test`

Expected: FAIL because `guide.html`, `privacy.html`, `pages.css`, `public/robots.txt`, and `public/sitemap.xml` are missing, and `index.html` / `main.ts` / `vite.config.ts` lack the new markup.

---

### Task 2: Guide page and shared page styles

**Files:**
- Create: `web/pages.css`
- Create: `web/guide.html`
- Test: `web/pages.test.ts`

**Interfaces:**
- Consumes: darkroom colours from the spec
- Produces: `/guide.html` and `/pages.css`

- [ ] **Step 1: Write `web/pages.css`**

```css
:root {
  --bench: #242628;
  --tray: #313437;
  --edge: #52575b;
  --chalk: #f1f2f2;
  --dim: #b4babe;
  --safelight: #e09a4f;
  color-scheme: dark;
}
* { box-sizing: border-box; }
html, body {
  margin: 0;
  background: var(--bench);
  color: var(--chalk);
  font-family: "Avenir Next", "Segoe UI", sans-serif;
  font-size: 16px;
  line-height: 1.5;
}
body {
  max-width: 42rem;
  margin: 0 auto;
  padding: 1.5rem 1.25rem 4rem;
}
a { color: var(--safelight); }
h1, h2, h3 { font-family: "Iowan Old Style", Palatino, "Palatino Linotype", serif; font-weight: 500; letter-spacing: -0.03em; }
h1 { font-size: 2.2rem; margin: 0.4rem 0 0.6rem; }
h2 { font-size: 1.35rem; margin: 2rem 0 0.6rem; }
h3 { font-size: 1.1rem; margin: 1.4rem 0 0.4rem; }
p, li { color: var(--dim); }
.back { display: inline-block; margin-bottom: 1rem; color: var(--dim); text-decoration: none; }
.lede { color: var(--chalk); font-size: 1.05rem; }
.muted { color: var(--dim); }
nav.toc { background: var(--tray); padding: 0.9rem 1rem; margin: 1.2rem 0 0; }
nav.toc ol { margin: 0.4rem 0 0; padding-left: 1.2rem; }
dt { color: var(--chalk); margin-top: 1rem; }
dd { margin: 0.3rem 0 0; color: var(--dim); }
```

- [ ] **Step 2: Write `web/guide.html`**

Create `web/guide.html` with this full document. Keep the visible Questions text identical to the FAQ JSON-LD.

```html
<!DOCTYPE html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
    <meta name="theme-color" content="#242628" />
    <meta name="description" content="How to grade photos in Kapalens on the web: filters, colour, crop, local masks, batch editing, and Superhero cartoon." />
    <meta property="og:title" content="Kapalens user guide" />
    <meta property="og:description" content="How to grade photos in Kapalens on the web: filters, colour, crop, local masks, batch editing, and Superhero cartoon." />
    <meta property="og:type" content="article" />
    <title>Kapalens user guide</title>
    <link rel="stylesheet" href="/pages.css" />
    <script type="application/ld+json">
      {
        "@context": "https://schema.org",
        "@type": "HowTo",
        "name": "Grade a photo in Kapalens on the web",
        "description": "Open a photo in the Kapalens browser editor, apply a filter or adjustments, then save a full-resolution picture.",
        "step": [
          { "@type": "HowToStep", "name": "Choose photos", "text": "On Home, tap Choose photos or Take a photo." },
          { "@type": "HowToStep", "name": "Grade", "text": "Use Filters, Adjust, Local, Crop, Effects, Text, HSL, Curves, or Double exposure." },
          { "@type": "HowToStep", "name": "Save", "text": "Tap Save to download the full-resolution picture." }
        ]
      }
    </script>
    <script type="application/ld+json">
      {
        "@context": "https://schema.org",
        "@type": "FAQPage",
        "mainEntity": [
          { "@type": "Question", "name": "Does Kapalens upload my photos?", "acceptedAnswer": { "@type": "Answer", "text": "Editing photos stay in this browser. Superhero cartoon is the only feature that may send one chosen photo over HTTPS to a free public model." } },
          { "@type": "Question", "name": "How do I grade only part of a photo?", "acceptedAnswer": { "@type": "Answer", "text": "Open Local, choose Oval, Rectangle, or Freehand, drag a shape on the photo, then apply a filter or tonal Adjust to that shape." } },
          { "@type": "Question", "name": "Can I edit several photos at once?", "acceptedAnswer": { "@type": "Answer", "text": "Yes. Choose up to 30 photos. A grade applies to the whole batch unless Adjust is set to This photo." } },
          { "@type": "Question", "name": "How do I compare with the original?", "acceptedAnswer": { "@type": "Answer", "text": "Hold the photo. Kapalens shows the original until you lift your finger or pointer." } },
          { "@type": "Question", "name": "Does Superhero cartoon need the network?", "acceptedAnswer": { "@type": "Answer", "text": "Kapalens may try free public cartoon models over HTTPS. If those models are busy or the browser blocks the call, Kapalens draws the look on this device." } },
          { "@type": "Question", "name": "Where do saved pictures go?", "acceptedAnswer": { "@type": "Answer", "text": "Save downloads the full-resolution picture to your device. Share uses the browser share sheet when one is available." } },
          { "@type": "Question", "name": "Does Kapalens keep location in the saved picture?", "acceptedAnswer": { "@type": "Answer", "text": "No. Location is never written into exports." } }
        ]
      }
    </script>
  </head>
  <body>
    <a class="back" href="/">Back to Kapalens</a>
    <h1>Kapalens user guide</h1>
    <p class="lede">Filters, colour and effects for professional photographers. This guide covers the Kapalens editor in the browser.</p>
    <nav class="toc" aria-label="Guide sections">
      <strong>On this page</strong>
      <ol>
        <li><a href="#what">What Kapalens is</a></li>
        <li><a href="#home">Home</a></li>
        <li><a href="#batch">Batch</a></li>
        <li><a href="#basics">Editor basics</a></li>
        <li><a href="#tools">Tools</a></li>
        <li><a href="#save">Save and share</a></li>
        <li><a href="#cartoon">Superhero cartoon</a></li>
        <li><a href="#privacy">Privacy</a></li>
        <li><a href="#questions">Questions</a></li>
      </ol>
    </nav>

    <h2 id="what">What Kapalens is</h2>
    <p>Kapalens is a photo editor for colour grading. On the web it runs in the browser. Colour grading stays on this device. There is no account, ads, analytics, or subscription.</p>

    <h2 id="home">Home</h2>
    <p>Home shows the Kapalens mark, a contact sheet or the photos you are editing, and the main actions.</p>
    <ul>
      <li><strong>Choose photos</strong> opens the file picker. You can choose up to 30 photos.</li>
      <li><strong>Take a photo</strong> opens the camera when the browser allows it.</li>
      <li><strong>Superhero cartoon</strong> turns one photo into a cinematic comic still. It does not open the editor.</li>
      <li><strong>Guide</strong> opens this page.</li>
      <li><strong>Privacy</strong> explains what stays on this device.</li>
    </ul>
    <p>While a draft is open, the photos replace the contact sheet. <strong>Continue editing</strong> sits on those photos. <strong>Remove</strong> clears the draft after you confirm. Saved pictures are kept. If a draft is already open, Choose photos reads <strong>Choose other photos</strong> and asks before replacing the draft.</p>

    <h2 id="batch">Batch</h2>
    <p>Choose up to 30 photos. A filter or grade applies to the whole batch. On Adjust, <strong>This photo</strong> keeps a change on the open picture only. The filmstrip under the photo moves through the batch. You can also swipe the photo, or use the left and right arrow keys, except while Crop, Text, or Local is active. Local masks stay on the open photo.</p>

    <h2 id="basics">Editor basics</h2>
    <ul>
      <li>Hold the photo to compare with the original.</li>
      <li>Undo and redo sit in the top bar. Kapalens records one checkpoint before a discrete edit or at the start of a drag.</li>
      <li>Full screen hides the editor chrome. It is a view control, not part of the picture.</li>
      <li>Histogram and clipping stay hidden until you turn them on in Settings. Histogram shows the RGB graph. Clipping marks lost shadows in blue and lost highlights in red.</li>
    </ul>

    <h2 id="tools">Tools</h2>
    <p>The editor tools are Filters, Adjust, Local, Crop, Effects, Text, HSL, Curves, and Double exposure.</p>

    <h3 id="filters">Filters</h3>
    <p>Pick a look from the everyday, film, moody, retro, and monochrome recipes. Recommended filters are marked for the open photo. After you pick a filter, set Strength. Hold the photo to see the original.</p>

    <h3 id="adjust">Adjust</h3>
    <p>Adjust Exposure, Contrast, Highlights, Shadows, Warmth, Tint, Saturation, Fade, Sharpness, Grain, and Vignette. <strong>Auto</strong> grades from the photo. <strong>Reset all</strong> clears the sliders. <strong>Whole batch</strong> or <strong>This photo</strong> chooses whether the change applies to every open picture.</p>

    <h3 id="local">Local</h3>
    <p>Grade only part of a photo. Choose Oval, Rectangle, or Freehand, then drag on the photo. You can keep up to 8 shapes. Tap a shape to change it. On a selected shape you can apply a Filter or tonal Adjust, set Feather, Invert, or Delete. Local edits stay on the open photo. Masks stay on the subject through crop, rotate, and flip.</p>

    <h3 id="crop">Crop</h3>
    <p>Choose Free, Original, 1:1, 4:5, 3:4, 9:16, 16:9, or 3:2. Drag a corner to crop. Drag inside the frame to move it. Rotate, Flip across, Flip down, or Reset.</p>

    <h3 id="effects">Effects</h3>
    <p>Choose None, Glitch, RGB shift, VHS, Warm leak, or Rose leak, then set Amount.</p>

    <h3 id="text">Text</h3>
    <p>Add words, then drag them into place. Choose Sans, Serif, Heavy, Narrow, Script, or Typed. Finishes are Plain, Shadow, Outline, and Label. Set colour, Size, and Angle. Edit words, Delete, or Done.</p>

    <h3 id="hsl">HSL</h3>
    <p>Work on eight bands: Red, Orange, Yellow, Green, Aqua, Blue, Purple, and Magenta. For the selected band, set Hue, Saturation, and Luminance. Reset all clears every band.</p>

    <h3 id="curves">Curves</h3>
    <p>Shape RGB or the Red, Green, or Blue channel. Drag a point. Double-click resets the channel. Reset restores a straight curve.</p>

    <h3 id="double">Double exposure</h3>
    <p>Lay a second photo over this one. Choose Screen, Lighten, Multiply, or Overlay, then set Amount. Change photo or Remove the overlay.</p>

    <h2 id="save">Save and share</h2>
    <p>Save downloads the full-resolution picture as <code>kapalens.jpg</code>. Share uses the browser share sheet when one is available. Preview and export use the same rendering pipeline. Location is never written into exports.</p>

    <h2 id="cartoon">Superhero cartoon</h2>
    <p>Superhero cartoon uses one photo. Kapalens may send that photo over HTTPS to free public cartoon models. If those models are busy or the browser blocks the call, Kapalens draws ink, posterized colour, and a movie-poster grade on this device. The result is a preview with Save or Discard. It does not open the editor, and it leaves any draft already on Home as it is. Save writes the cartoon at the original pixel size.</p>

    <h2 id="privacy">Privacy</h2>
    <p>Kapalens has no account, ads, or analytics. Photos you edit stay in this browser. Drafts stay until you remove them. Saved pictures download to your device. Read the <a href="/privacy.html">privacy policy</a>.</p>

    <h2 id="questions">Questions</h2>
    <dl>
      <dt>Does Kapalens upload my photos?</dt>
      <dd>Editing photos stay in this browser. Superhero cartoon is the only feature that may send one chosen photo over HTTPS to a free public model.</dd>
      <dt>How do I grade only part of a photo?</dt>
      <dd>Open Local, choose Oval, Rectangle, or Freehand, drag a shape on the photo, then apply a filter or tonal Adjust to that shape.</dd>
      <dt>Can I edit several photos at once?</dt>
      <dd>Yes. Choose up to 30 photos. A grade applies to the whole batch unless Adjust is set to This photo.</dd>
      <dt>How do I compare with the original?</dt>
      <dd>Hold the photo. Kapalens shows the original until you lift your finger or pointer.</dd>
      <dt>Does Superhero cartoon need the network?</dt>
      <dd>Kapalens may try free public cartoon models over HTTPS. If those models are busy or the browser blocks the call, Kapalens draws the look on this device.</dd>
      <dt>Where do saved pictures go?</dt>
      <dd>Save downloads the full-resolution picture to your device. Share uses the browser share sheet when one is available.</dd>
      <dt>Does Kapalens keep location in the saved picture?</dt>
      <dd>No. Location is never written into exports.</dd>
    </dl>
  </body>
</html>
```

- [ ] **Step 3: Run the guide test**

Run: `cd web && node --experimental-strip-types --test pages.test.ts`

Expected: the guide test PASSes. Other tests still FAIL.

---

### Task 3: Public privacy page

**Files:**
- Create: `web/privacy.html`
- Test: `web/pages.test.ts`

**Interfaces:**
- Consumes: `/pages.css` from Task 2
- Produces: `/privacy.html`

- [ ] **Step 1: Write `web/privacy.html`**

```html
<!DOCTYPE html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
    <meta name="theme-color" content="#242628" />
    <meta name="description" content="Kapalens privacy policy for the web editor. Editing photos stay in the browser. Superhero cartoon is the only network feature." />
    <meta property="og:title" content="Kapalens privacy policy" />
    <meta property="og:description" content="Kapalens privacy policy for the web editor. Editing photos stay in the browser. Superhero cartoon is the only network feature." />
    <meta property="og:type" content="website" />
    <title>Kapalens privacy policy</title>
    <link rel="stylesheet" href="/pages.css" />
  </head>
  <body>
    <a class="back" href="/">Back to Kapalens</a>
    <h1>Privacy</h1>
    <p class="muted">Last updated 27 December 2026</p>
    <p class="lede">Kapalens has no account, ads, or analytics. Photos you edit stay in this browser. Location is never written into exports.</p>
    <h2>Photos you edit</h2>
    <p>When you choose or take a photo, Kapalens keeps a private copy in this browser so you can edit it. Drafts stay until you remove them. Saved pictures download to your device. Kapalens does not upload those editing photos to a Kapalens server.</p>
    <h2>Superhero cartoon</h2>
    <p>Superhero cartoon is the only network feature. If you start it, Kapalens may send that one photo over HTTPS to free public cartoon models. If those models are busy or the browser blocks the call, Kapalens draws the look on this device.</p>
    <h2>What we do not collect</h2>
    <p>Kapalens does not ask for your name, email, contacts, precise location, or advertising ID. It does not sell photos or other personal data.</p>
    <h2>Your choices</h2>
    <p>You can remove a draft from Home, discard a cartoon, and clear site data to delete the private copies Kapalens stored. Photos already saved stay until you delete them.</p>
    <p><a href="/guide.html">Read the user guide</a></p>
  </body>
</html>
```

- [ ] **Step 2: Run the privacy test**

Run: `cd web && node --experimental-strip-types --test pages.test.ts`

Expected: guide and privacy tests PASS. Remaining tests still FAIL.

---

### Task 4: Editor GEO, robots, sitemap, and Vite inputs

**Files:**
- Modify: `web/index.html`
- Modify: `web/vite.config.ts`
- Create: `web/public/robots.txt`
- Create: `web/public/sitemap.xml`
- Test: `web/pages.test.ts`

**Interfaces:**
- Consumes: `/guide.html` and `/privacy.html`
- Produces: crawlable editor shell and site files in `web/dist/` after build

- [ ] **Step 1: Update `web/index.html`**

Replace `web/index.html` with:

```html
<!DOCTYPE html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
    <meta name="theme-color" content="#242628" />
    <meta name="description" content="Filters, colour and effects for professional photographers. Grade photos in the browser. Editing stays on this device." />
    <meta property="og:title" content="Kapalens — Filters, colour and effects for professional photographers" />
    <meta property="og:description" content="Filters, colour and effects for professional photographers. Grade photos in the browser. Editing stays on this device." />
    <meta property="og:type" content="website" />
    <title>Kapalens — Filters, colour and effects for professional photographers</title>
    <link rel="stylesheet" href="/src/style.css" />
    <script type="application/ld+json">
      {
        "@context": "https://schema.org",
        "@type": "SoftwareApplication",
        "name": "Kapalens",
        "applicationCategory": "PhotographyApplication",
        "operatingSystem": "Web",
        "description": "Filters, colour and effects for professional photographers. Colour grading stays in the browser.",
        "offers": { "@type": "Offer", "price": "0", "priceCurrency": "USD" }
      }
    </script>
  </head>
  <body>
    <div id="app"></div>
    <noscript>
      <h1>Kapalens</h1>
      <p>Filters, colour and effects for professional photographers. The web editor grades photos in this browser. Colour grading stays on this device. There is no account, ads, or analytics.</p>
      <p><a href="/guide.html">User guide</a> · <a href="/privacy.html">Privacy</a></p>
    </noscript>
    <script type="module" src="/src/main.ts"></script>
  </body>
</html>
```

- [ ] **Step 2: Add Vite multi-page inputs**

Replace `web/vite.config.ts` with:

```ts
import { defineConfig } from "vite";

export default defineConfig({
  server: { port: 5173 },
  build: {
    rollupOptions: {
      input: {
        main: "index.html",
        guide: "guide.html",
        privacy: "privacy.html",
      },
    },
  },
});
```

- [ ] **Step 3: Write `web/public/robots.txt`**

```
User-agent: *
Allow: /
Sitemap: /sitemap.xml
```

- [ ] **Step 4: Write `web/public/sitemap.xml`**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
  <url><loc>/</loc></url>
  <url><loc>/guide.html</loc></url>
  <url><loc>/privacy.html</loc></url>
</urlset>
```

- [ ] **Step 5: Run tests and build**

Run: `cd web && npm test && npm run build`

Expected: GEO, robots, sitemap, and Vite-input tests PASS. Home Guide test still FAILs. After the build, `web/dist/guide.html`, `web/dist/privacy.html`, `web/dist/pages.css`, `web/dist/robots.txt`, and `web/dist/sitemap.xml` exist.

---

### Task 5: Home Guide link and public privacy link

**Files:**
- Modify: `web/src/main.ts` (Home actions around lines 311–316; privacy screen around lines 460–468)
- Modify: `web/src/style.css` (`.actions` and `.page`)
- Test: `web/pages.test.ts`

**Interfaces:**
- Consumes: `/guide.html` and `/privacy.html`
- Produces: Home **Guide** link; in-app privacy link to the public policy

- [ ] **Step 1: Update Home actions in `web/src/main.ts`**

Replace the Privacy button in `home()` with:

```ts
      <div class="quiet-row">
        <a class="btn quiet" href="/guide.html">Guide</a>
        <button class="btn quiet" data-act="privacy">Privacy</button>
      </div>
```

- [ ] **Step 2: Link the in-app privacy screen to the public policy**

In `privacy()`, after the last paragraph, add:

```ts
    <p><a href="/privacy.html">Read the public privacy policy</a></p>
```

- [ ] **Step 3: Style the quiet row and page links**

In `web/src/style.css`, after `.actions { display: grid; gap: 10px; }`, add:

```css
.quiet-row { display: flex; justify-content: center; gap: 8px; }
.quiet-row .btn { text-decoration: none; }
```

After `.page p, .page li { color: var(--dim); }`, add:

```css
.page a { color: var(--safelight); }
```

- [ ] **Step 4: Run tests and build**

Run: `cd web && npm test && npm run build`

Expected: all tests PASS. Build succeeds.

---

### Task 6: Product docs

**Files:**
- Modify: `docs/PRODUCT.md` Home section
- Modify: `docs/STATUS.md` Web table
- Modify: `README.md` Features list if it describes Home

**Interfaces:**
- Consumes: finished web guide
- Produces: docs that mention the web Guide

- [ ] **Step 1: Update `docs/PRODUCT.md`**

Change the Home paragraph to:

```markdown
One screen: mark, wordmark, contact sheet or draft photos, Choose photos, Take a photo, Superhero cartoon, Privacy. On the web, Home also links to Guide.
```

- [ ] **Step 2: Update `docs/STATUS.md`**

In the Web table, change the UI row to:

```markdown
| UI | Home contact sheet, editor tools, privacy, settings, cartoon Save/Discard, Guide link | `web/src/main.ts` |
| Guide and GEO | Crawlable user guide, public privacy page, robots, sitemap | `web/guide.html`, `web/privacy.html`, `web/public/` |
```

- [ ] **Step 3: Update `README.md` Home bullet if it lists Privacy without Guide**

Add that the web Home also links to the user guide.

- [ ] **Step 4: Re-run verification**

Run: `cd web && npm test && npm run build`

Expected: PASS.

---

### Task 7: Browser verification

**Files:**
- None, unless a layout bug appears

- [ ] **Step 1: Start the web app**

Run: `cd web && npm run dev`

Open `http://localhost:5173/`.

- [ ] **Step 2: Check Home and Guide**

Confirm **Guide** sits next to **Privacy**. Open Guide, read Filters and Local, then use Back to Kapalens. If a draft was open, it is still there.

- [ ] **Step 3: Check Privacy**

Open Privacy from Home, then open **Read the public privacy policy**. Confirm `/privacy.html` is readable.

- [ ] **Step 4: Check crawlable HTML**

Open `/guide.html` and confirm the headings and Questions are in the page source. Confirm `/robots.txt` and `/sitemap.xml` load.

- [ ] **Step 5: Check widths**

Check the guide and privacy pages at a desktop width and a narrow phone width. Confirm Home still fits and Choose photos still works.

---

## Spec coverage

| Spec requirement | Task |
|---|---|
| Crawlable `web/guide.html` with the nine sections and Questions | 2 |
| Crawlable `web/privacy.html` | 3 |
| Home Guide link | 5 |
| In-app privacy links to public policy | 5 |
| Titles, descriptions, Open Graph, JSON-LD, noscript | 2, 3, 4 |
| `robots.txt` and `sitemap.xml` | 4 |
| Vite builds the extra pages | 4 |
| `docs/PRODUCT.md` and `docs/STATUS.md` | 6 |
| `npm test`, `npm run build`, browser checks | 1, 4, 5, 7 |
| No analytics, no live domain, no Android/iOS guide | Global Constraints |
