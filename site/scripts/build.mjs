// Builds the static site into dist/. No dependencies; runs on Node 18+.
//
//   node scripts/build.mjs            fetch the latest GitHub release, then build
//   node scripts/build.mjs --offline  build from release.fallback.json only
//
// Environment (all optional, set them in Vercel → Settings → Environment Variables):
//   GITHUB_TOKEN                       raises the GitHub API rate limit during builds
//   NEXCUT_CONTACT_EMAIL               public contact address; overrides contactEmail in release.config.json
//
// The contact address is printed on /privacy and /terms when set. The build refuses personal
// webmail addresses (Gmail, Outlook, iCloud and similar) so a private mailbox is never published.
//
// Release details come from the GitHub API at build time. If that fails, the last good
// copy in release.fallback.json is used and the page says the details may be out of date.
import { readFile, writeFile, mkdir, readdir, copyFile, rm } from "node:fs/promises";
import { join, dirname, extname } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const out = join(root, "dist");
const config = JSON.parse(await readFile(join(root, "release.config.json"), "utf8"));
const offline = process.argv.includes("--offline");
const PAGES = ["index", "android", "windows", "guide", "privacy", "terms", "delete-account", "404"];
const ASSETS = [".css", ".svg", ".png", ".jpg", ".webp", ".ico", ".js", ".woff2", ".txt"];

const escape = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);

function productVersion(product, tag, notes) {
  // Same convention as the Android update check: "Cutvia Mobile 0.3.0" in the notes.
  const match = new RegExp(product.replace(/ /g, "\\s+") + "\\s+v?(\\d[\\w.\\-]*)", "i").exec(notes || "");
  return match ? match[1] : String(tag || "").replace(/^v/, "");
}

function mib(bytes) {
  return bytes ? `${(bytes / 1048576).toFixed(1)} MB` : "";
}

/** Tiny, safe Markdown subset for release notes: headings, bullets, paragraphs, `code`, **bold**, links. */
function notesHtml(md) {
  const inline = (s) => escape(s)
    .replace(/`([^`]+)`/g, "<code>$1</code>")
    .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
    .replace(/\[([^\]]+)\]\((https:\/\/[^)\s]+)\)/g, '<a href="$2" rel="noreferrer">$1</a>');
  const html = [];
  let list = false;
  for (const raw of String(md || "").replace(/\r/g, "").split("\n")) {
    const line = raw.trim();
    const bullet = /^[-*]\s+(.*)$/.exec(line);
    if (!bullet && list) { html.push("</ul>"); list = false; }
    if (!line) continue;
    const heading = /^#{1,6}\s+(.*)$/.exec(line);
    if (heading) html.push(`<h4>${inline(heading[1])}</h4>`);
    else if (bullet) { if (!list) { html.push("<ul>"); list = true; } html.push(`<li>${inline(bullet[1])}</li>`); }
    else html.push(`<p>${inline(line)}</p>`);
  }
  if (list) html.push("</ul>");
  return html.join("\n");
}

async function fetchRelease() {
  const url = `https://api.github.com/repos/${config.owner}/${config.repo}/releases/latest`;
  const headers = { Accept: "application/vnd.github+json", "User-Agent": "nexcut-site-build" };
  if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
  const response = await fetch(url, { headers, signal: AbortSignal.timeout(10000) });
  if (response.status === 404) return { state: "none", checked: new Date().toISOString() };
  if (!response.ok) throw new Error(`GitHub API ${response.status}`);
  const body = await response.json();
  const asset = (name) => {
    const a = (body.assets || []).find((x) => x.name === name);
    if (!a) return null;
    const sha = /^sha256:([0-9a-f]{64})$/i.exec(a.digest || "");
    return { size: a.size, sha256: sha ? sha[1].toLowerCase() : null };
  };
  return {
    state: "ok",
    checked: new Date().toISOString(),
    tag: body.tag_name,
    published: body.published_at,
    page: body.html_url,
    notes: String(body.body || "").slice(0, 20000),
    android: asset(config.android.asset),
    windows: asset(config.windows.asset),
  };
}

async function loadRelease() {
  const fallbackFile = join(root, "release.fallback.json");
  let fallback = null;
  try { fallback = JSON.parse(await readFile(fallbackFile, "utf8")); } catch { /* none yet */ }
  if (!offline) {
    try {
      const fresh = await fetchRelease();
      await writeFile(fallbackFile, JSON.stringify(fresh, null, 2) + "\n");
      console.log(`release: ${fresh.state === "ok" ? fresh.tag : "no published release"}`);
      return { ...fresh, stale: false };
    } catch (error) {
      console.warn(`release: GitHub API unavailable (${error.message}); using fallback`);
    }
  }
  return fallback ? { ...fallback, stale: true } : { state: "unknown", stale: true };
}

function releaseVars(release) {
  const base = `https://github.com/${config.owner}/${config.repo}`;
  const vars = {
    "release.page": release.page || `${base}/releases/latest`,
    "release.tag": release.tag || "",
    "release.title": [release.tag, release.published && new Date(release.published).toISOString().slice(0, 10)]
      .filter(Boolean).join(" · "),
    "release.notes": notesHtml(release.notes).replace(/\{/g, "&#123;"), // never seen as a template tag
    "release.has-notes": release.state === "ok" && Boolean(release.notes),
    "release.status": "",
  };
  if (release.state === "none") vars["release.status"] = "Neither app is released yet. The downloads appear here when testing is finished.";
  else if (release.stale && release.state === "ok") vars["release.status"] = "Release details couldn’t be refreshed when this page was built and may be out of date.";
  else if (release.state === "unknown") vars["release.status"] = "Release details are unavailable right now.";

  for (const key of ["android", "windows"]) {
    const asset = release[key];
    const known = release.state === "ok";
    vars[`${key}.url`] = `${base}/releases/latest/download/${config[key].asset}`;
    vars[`${key}.file`] = config[key].asset;
    // No button without a release we know about: a dead link is worse than "coming soon".
    vars[`${key}.available`] = known && Boolean(asset);
    vars[`${key}.version`] = known ? productVersion(config[key].product, release.tag, release.notes) : "";
    vars[`${key}.size`] = asset ? mib(asset.size) : "";
    vars[`${key}.sha256`] = asset?.sha256 || "";
  }
  return vars;
}

/** {{> partial}}, {{name}} (escaped), {{{name}}} (raw), {{#if name}}…{{else}}…{{/if}} (no nesting). */
function render(template, vars, partials) {
  let text = template.replace(/\{\{>\s*([\w-]+)\s*\}\}/g, (_, name) => {
    if (!(name in partials)) throw new Error(`missing partial ${name}`);
    return partials[name];
  });
  text = text.replace(/\{\{#if (!?)([\w.-]+)\}\}([\s\S]*?)(?:\{\{else\}\}([\s\S]*?))?\{\{\/if\}\}/g,
    (_, not, name, yes, no = "") => {
      if (/\{\{#if/.test(yes + no)) throw new Error(`nested {{#if}} inside ${name} is not supported`);
      if (!(name in vars)) throw new Error(`unknown variable ${name}`);
      return Boolean(vars[name]) !== Boolean(not) ? yes : no;
    });
  return text
    .replace(/\{\{\{([\w.-]+)\}\}\}/g, (_, name) => { if (!(name in vars)) throw new Error(`unknown variable ${name}`); return vars[name]; })
    .replace(/\{\{([\w.-]+)\}\}/g, (_, name) => { if (!(name in vars)) throw new Error(`unknown variable ${name}`); return escape(vars[name]); });
}

/** Leading <!--page key="value" ...--> sets page.* variables. */
function pageMeta(source) {
  const match = /^<!--page([\s\S]*?)-->\s*/.exec(source);
  const meta = {};
  if (match) for (const m of match[1].matchAll(/([\w-]+)="([^"]*)"/g)) meta[`page.${m[1]}`] = m[2];
  return { meta, body: match ? source.slice(match[0].length) : source };
}

function publicContact() {
  const address = (process.env.NEXCUT_CONTACT_EMAIL || config.contactEmail || "").trim();
  if (!address) return ""; // the pages leave the contact line out
  if (!/^[^@\s]+@[^@\s]+\.[a-z]{2,}$/i.test(address)) throw new Error("Set a valid public contact email.");
  const personal = /@(gmail|googlemail|outlook|hotmail|live|msn|yahoo|ymail|icloud|me|mac|proton|protonmail|pm|yandex|aol|gmx|mail)\.[a-z.]+$/i;
  // Never echo the address: build logs can be public.
  if (personal.test(address)) throw new Error("The contact email is a personal mailbox and would be published on " +
    "/privacy and /terms. Use a project address, for example via NEXCUT_CONTACT_EMAIL.");
  return address;
}

const release = await loadRelease();
const year = new Date().getUTCFullYear();
const vars = {
  ...releaseVars(release),
  "site": config.site,
  "contact": publicContact(),
  "policies-updated": config.policiesUpdated,
  "year": String(Math.max(year, 2026)),
};

await rm(out, { recursive: true, force: true });
await mkdir(out, { recursive: true });
const partials = {};
for (const name of await readdir(join(root, "partials"))) {
  partials[name.replace(/\.html$/, "")] = await readFile(join(root, "partials", name), "utf8");
}
for (const page of PAGES) {
  const { meta, body } = pageMeta(await readFile(join(root, `${page}.html`), "utf8"));
  const pageVars = { "page.nav": "", "page.script": "", ...vars, ...meta };
  for (const nav of ["home", "android", "windows", "guide"]) pageVars[`nav.${nav}`] = pageVars["page.nav"] === nav ? ' aria-current="page"' : "";
  await writeFile(join(out, `${page}.html`), render(body, pageVars, partials));
}
for (const name of await readdir(root)) {
  if (ASSETS.includes(extname(name)) && name !== "release.config.json") await copyFile(join(root, name), join(out, name));
}
console.log(`built ${PAGES.length} pages into dist/`);
