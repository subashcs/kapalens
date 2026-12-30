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
  assert.match(robots, /Sitemap: https:\/\/kapalens\.com\/sitemap\.xml/);
  for (const path of ["/", "/guide.html", "/privacy.html"]) {
    assert.match(sitemap, new RegExp(`<loc>https://kapalens\\.com${path.replaceAll(".", "\\.")}</loc>`));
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
