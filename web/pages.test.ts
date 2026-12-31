import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { test } from "node:test";
import { FILTERS } from "./src/engine/look.ts";
import { BATCH_LIMIT } from "./src/engine/doc.ts";
import { MASK_LIMIT } from "./src/engine/mask.ts";

const web = join(dirname(fileURLToPath(import.meta.url)), ".");

function read(name: string) {
  return readFileSync(join(web, name), "utf8");
}

type Node = { "@type": string | string[]; [key: string]: any };

function structured(file: string): Node[] {
  const blocks = [...read(file).matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)];
  assert.equal(blocks.length, 1);
  return JSON.parse(blocks[0][1])["@graph"];
}

function node(file: string, type: string): Node {
  const found = structured(file).find((n) => [n["@type"]].flat().includes(type));
  assert.ok(found, `${file} has ${type}`);
  return found;
}

test("guide page is crawlable photographer help", () => {
  const html = read("guide.html");
  for (const heading of [
    "What Kapalens is",
    "Quick start",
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
    "Limits",
    "Questions",
  ]) {
    assert.match(html, new RegExp(`<h[123][^>]*(?: id="[^"]+")?>${heading}</h[123]>`));
  }
  for (const question of [
    "Is Kapalens free?",
    "Does Kapalens add a watermark?",
    "Which file formats does Kapalens support?",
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
  node("guide.html", "HowTo");
  node("guide.html", "FAQPage");
  assert.match(html, /href="\/"/);
  assert.match(html, /href="\/pages.css"/);
});

test("public privacy page matches web privacy facts", () => {
  const html = read("privacy.html");
  assert.match(html, /<title>Kapalens privacy policy<\/title>/);
  assert.match(html, /no account or ads/i);
  assert.match(html, /Google Tag Manager/i);
  assert.match(html, /stay in this browser/i);
  assert.match(html, /Location is never written into exports/);
  assert.match(html, /only feature that may send a photo/i);
  assert.match(html, /href="\/"/);
});

test("every public page loads Google Tag Manager", () => {
  for (const file of ["index.html", "guide.html", "privacy.html"]) {
    const html = read(file);
    assert.match(html, /window\.dataLayer = window\.dataLayer \|\| \[\]/);
    assert.match(html, /googletagmanager\.com\/gtm\.js\?id=GTM-WCM54B6X/);
  }
});

test("editor shell exposes GEO tags and a static summary", () => {
  const html = read("index.html");
  assert.match(html, /<title>Kapalens — Photo Filter, Document Scanner, Superhero Cartoon and more<\/title>/);
  assert.ok(node("index.html", "SoftwareApplication").featureList.length > 0);
  node("index.html", "WebSite");
  node("index.html", "Organization");
  const summary = html.match(/<div id="app">([\s\S]*?)<\/main>/)?.[1] ?? "";
  assert.match(summary, />Kapalens</);
  assert.match(summary, /<h1>/);
  assert.match(summary, /href="\/guide.html"/);
  assert.match(summary, /href="\/privacy.html"/);
  for (const [, src] of summary.matchAll(/src="\/([^"]+)"/g)) assert.ok(existsSync(join(web, "public", src)), `missing ${src}`);
});

test("robots and sitemap name the public pages", () => {
  const robots = read("public/robots.txt");
  const sitemap = read("public/sitemap.xml");
  assert.match(robots, /User-agent: \*/);
  assert.match(robots, /Allow: \//);
  assert.match(robots, /Sitemap: https:\/\/kapalens\.com\/sitemap\.xml/);
  for (const path of ["/", "/guide.html", "/privacy.html"]) {
    assert.match(sitemap, new RegExp(`<loc>https://kapalens\\.com${path.replaceAll(".", "\\.")}</loc><lastmod>\\d{4}-\\d{2}-\\d{2}</lastmod>`));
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

test("each page names its canonical kapalens.com URL", () => {
  for (const [file, path] of [["index.html", "/"], ["guide.html", "/guide.html"], ["privacy.html", "/privacy.html"]]) {
    const html = read(file);
    assert.ok(html.includes(`<link rel="canonical" href="https://kapalens.com${path}" />`));
    assert.ok(html.includes(`<meta property="og:url" content="https://kapalens.com${path}" />`));
  }
});

test("structured data matches the visible guide", () => {
  const html = read("guide.html");
  const visible = [...html.matchAll(/<dt>(.*?)<\/dt>\s*<dd>(.*?)<\/dd>/g)].map((m) => [m[1], m[2]]);
  const marked = node("guide.html", "FAQPage").mainEntity.map((q: Node) => [q.name, q.acceptedAnswer.text]);
  assert.ok(visible.length > 0);
  assert.deepEqual(marked, visible);
  for (const step of node("guide.html", "HowTo").step) assert.ok(html.includes(`<strong>${step.name}.</strong> ${step.text}`));
  const modified = node("guide.html", "TechArticle").dateModified;
  assert.ok(html.includes(`<time datetime="${modified}">`));
  assert.ok(read("public/sitemap.xml").includes(`/guide.html</loc><lastmod>${modified}</lastmod>`));
});

test("published facts match the engine", () => {
  const guide = read("guide.html");
  const filters = FILTERS.filter((f) => f.id !== "none");
  const table = guide.match(/All \d+ Kapalens filters<\/caption>([\s\S]*?)<\/table>/)?.[1] ?? "";
  const listed: string[] = [];
  for (const [, count, names] of table.matchAll(/\((\d+)\)<\/th><td>(.*?)<\/td>/g)) {
    assert.equal(names.split(", ").length, Number(count));
    listed.push(...names.split(", "));
  }
  assert.deepEqual(listed, filters.map((f) => f.label));
  for (const html of [guide, read("index.html")]) {
    assert.ok(html.includes(`${filters.length} filters`));
    assert.ok(html.includes(`up to ${BATCH_LIMIT} photos`));
    assert.ok(html.includes(`Up to ${MASK_LIMIT} `));
  }
});

test("links inside the guide resolve", () => {
  const guide = read("guide.html");
  const ids = new Set([...guide.matchAll(/ id="([^"]+)"/g)].map((m) => m[1]));
  const targets = [...guide.matchAll(/href="#([^"]+)"/g), ...read("index.html").matchAll(/href="\/guide.html#([^"]+)"/g)];
  for (const [, id] of targets) assert.ok(ids.has(id), `missing #${id}`);
});

test("every page has icons and a social preview image", () => {
  for (const file of ["index.html", "guide.html", "privacy.html"]) {
    const html = read(file);
    const assets = [
      ...[...html.matchAll(/<link rel="(?:icon|apple-touch-icon)" href="\/([^"]+)"/g)].map((m) => m[1]),
      ...[...html.matchAll(/https:\/\/kapalens\.com\/([\w-]+\.(?:png|jpg))/g)].map((m) => m[1]),
    ];
    assert.ok(assets.includes("og-image.jpg") && assets.includes("favicon.ico"));
    for (const asset of assets) assert.ok(existsSync(join(web, "public", asset)), `missing ${asset}`);
  }
});
