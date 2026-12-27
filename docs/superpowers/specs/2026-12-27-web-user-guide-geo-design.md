# Web user guide and GEO: design spec

_Status: awaiting owner review. 27 December 2026._

## Goal

A photographer using Kapalens on the web can open a full user guide from Home. The same guide is a public HTML page that search engines and AI answer systems can read without running the editor.

**Success looks like:** Home has a quiet **Guide** link next to **Privacy**. `/guide.html` explains every web editor flow in Kapalens’s own names. Crawlers can read the guide, the privacy page, and a short editor summary with JavaScript off. The editor itself stays offline-first, with no analytics and no new network use.

## Scope

**In this version**

1. A crawlable user guide at `web/guide.html`.
2. A crawlable privacy page at `web/privacy.html`.
3. A **Guide** link on web Home that opens `/guide.html`.
4. GEO on the public pages: titles, descriptions, Open Graph, semantic headings, JSON-LD, `robots.txt`, `sitemap.xml`, and a noscript summary on the editor.
5. Vite builds all three HTML pages. `robots.txt` and `sitemap.xml` ship with the site.

**Not in this version:** Android or iOS guides, analytics, a live domain, publishing, extra help pages per tool, `llms.txt`, or a second copy of the guide inside the editor.

## How it works for the user

- Home keeps its current layout. Under Superhero cartoon, **Guide** and **Privacy** sit as quiet actions.
- **Guide** opens `/guide.html`. The guide uses the darkroom colours of the app. A link at the top returns to the editor.
- **Privacy** still opens the in-app privacy screen. That screen links to `/privacy.html` so the public policy is one tap away.
- The guide is written for a photographer at the web editor. It names the controls they actually see.
- Save still downloads a full-resolution picture. Opening the guide does not change a draft.

## Guide content

`/guide.html` is one page, organised with headings a person can scan.

1. **What Kapalens is** — Filters, colour and effects for professional photographers. Colour grading stays in the browser. No account, ads, analytics, or subscription.
2. **Home** — Choose photos, Take a photo, Superhero cartoon, drafts, Continue editing, Remove.
3. **Batch** — Up to 30 photos, shared grade, isolate on Adjust, filmstrip, swipe or arrow keys between photos.
4. **Editor basics** — Hold the photo to compare with the original. Undo and redo. Full screen. Histogram and clipping stay hidden until Settings turns them on.
5. **Tools**
   - **Filters** — Everyday, film, moody, retro, and monochrome recipes, with strength. Recommended filters are marked. Hold to compare.
   - **Adjust** — Exposure, Contrast, Highlights, Shadows, Warmth, Tint, Saturation, Fade, Sharpness, Grain, Vignette. Auto and Reset all. Whole batch or This photo.
   - **Local** — Oval, rectangle, or freehand. Up to 8 shapes. Filter and tonal Adjust on the shape. Feather, invert, delete. Local edits stay on the open photo.
   - **Crop** — Free, Original, 1:1, 4:5, 3:4, 9:16, 16:9, 3:2. Drag a corner or move the frame. Rotate, flip across, flip down, reset.
   - **Effects** — Glitch, RGB shift, VHS, Warm leak, Rose leak, with amount.
   - **Text** — Add words, drag into place, fonts, finishes, colour, size, angle.
   - **HSL** — Eight bands: Red, Orange, Yellow, Green, Aqua, Blue, Purple, Magenta. Hue, Saturation, Luminance.
   - **Curves** — RGB and per-channel tone curves. Drag a point. Double-click resets the channel.
   - **Double exposure** — Lay a second photo over the first. Screen, Lighten, Multiply, Overlay, with amount.
6. **Save and share** — Save downloads the full-resolution picture. Share uses the browser share sheet when one is available. Location is never written into exports.
7. **Superhero cartoon** — One photo. Kapalens may send that photo over HTTPS to free public cartoon models. If those models are busy or the browser blocks the call, Kapalens draws the look on the device. The result is Save or Discard. It does not open the editor.
8. **Privacy** — Editing photos stay in this browser. Drafts stay until removed. Link to `/privacy.html`.
9. **Questions** — Short answers a person or an AI system can quote:
   - Does Kapalens upload my photos?
   - How do I grade only part of a photo?
   - Can I edit several photos at once?
   - How do I compare with the original?
   - Does Superhero cartoon need the network?
   - Where do saved pictures go?
   - Does Kapalens keep location in the saved picture?

Copy stays factual and specific to the web app. It does not invent features, prices, or a public URL.

## Privacy page

`web/privacy.html` is the public web policy. It matches the in-app web privacy copy and the web-relevant parts of `docs/privacy-policy.html`:

- No account, ads, or analytics.
- Editing photos stay in the browser.
- Location is never written into exports.
- Superhero cartoon is the only network feature.
- Drafts stay until removed. Saved pictures download to the device.

The in-app privacy screen stays. The public page exists so a crawler or a store listing can open the policy without running the editor.

## GEO

GEO here means making Kapalens easy for generative search to find, understand, and cite. The work follows ordinary search quality: unique help content, crawlable HTML, and clear names.

**Each public page**

- A specific `<title>` and meta description.
- Open Graph title and description.
- Semantic headings and a short plain-language summary near the top.
- `lang="en"`.

**Structured data**

- Editor (`/`): `SoftwareApplication` named Kapalens, application category Photography, operating system Web, offers a free browser editor.
- Guide (`/guide.html`): `HowTo` for grading a photo in Kapalens, plus `FAQPage` for the Questions section.
- Privacy (`/privacy.html`): page title and description only.

**Editor home**

`web/index.html` keeps the app shell and adds a `<noscript>` summary: what Kapalens is, that editing stays in the browser, and links to the guide and privacy pages.

**Site files**

- `web/public/robots.txt` allows crawl of `/`, `/guide.html`, and `/privacy.html`, and points to the sitemap.
- `web/public/sitemap.xml` lists those three paths.

Until the owner confirms a live domain, canonical tags are omitted and the sitemap lists site-root paths (`/`, `/guide.html`, `/privacy.html`). When a host such as `kapalens.com` is live, the owner adds absolute canonical URLs and absolute sitemap URLs.

**Left out on purpose:** analytics, keyword-stuffed extra pages, `llms.txt` as a ranking tactic, and any new network call from the app.

## Architecture

The editor remains the Vite TypeScript app in `web/src/`. The guide and public privacy page are static HTML. They do not import the grading engine.

- `web/src/main.ts` adds the Home **Guide** link and the in-app privacy link to `/privacy.html`.
- `web/guide.html` and `web/privacy.html` are full documents. Vite includes them as extra build inputs.
- Guide and privacy pages load `web/pages.css`. Colours stay bench `#242628`, tray `#313437`, chalk `#F1F2F2`, copper safelight `#E09A4F`.
- `web/public/robots.txt` and `web/public/sitemap.xml` are copied to the site root by the production build.

Opening Guide leaves the current draft in IndexedDB. Returning to `/` restores Home or the draft the same way a reload does today.

## Error handling

- If `/guide.html` or `/privacy.html` is missing, the browser shows its normal missing-page result. Home still works.
- The guide does not depend on a draft, a camera, or the network.
- GEO tags do not change editor behaviour if a crawler ignores them.

## Testing

**Automated**

- `cd web && npm test`
- `cd web && npm run build`
- After the build, `web/dist/guide.html`, `web/dist/privacy.html`, `web/dist/robots.txt`, and `web/dist/sitemap.xml` exist.
- `web/dist/guide.html` contains the guide headings and the Questions answers as HTML text.

**Browser**

- Open Home. Confirm **Guide** sits next to **Privacy**.
- Open Guide, read Filters and Local, then return to the editor. A draft, if one was open, is still there.
- Open Privacy from Home, then open the public policy link.
- Load `/guide.html` with JavaScript disabled and confirm the full guide is readable.
- Check the guide and privacy pages on a desktop width and a narrow phone width.
- Confirm Home, Choose photos, and the editor still work.

## Decisions

**Decided 27 December 2026**

- GEO means generative engine optimization: crawlable, citable pages.
- The guide is a full photographer guide for the web editor.
- The guide lives as a public HTML page, with a Guide link on Home.
- One complete guide page, not a page per tool.
- No analytics, no extra network use, no Android or iOS guide in this version.
- Canonical host stays unset until the owner confirms the live domain.
