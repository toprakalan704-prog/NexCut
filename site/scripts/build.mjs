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
import { join, dirname, extname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const out = join(root, "dist");
const config = JSON.parse(await readFile(join(root, "release.config.json"), "utf8"));
const offline = process.argv.includes("--offline");
const PAGES = ["index", "android", "windows", "guide", "privacy", "terms", "delete-account", "404"];
const ASSETS = [".css", ".svg", ".png", ".jpg", ".webp", ".ico", ".js", ".woff2", ".txt"];

const escape = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);

function productVersion(product, tag, notes, legacyProduct) {
  // Same convention as the Android update check: "Cutvia Mobile 0.3.0" in the notes.
  const names = [product, legacyProduct].filter(Boolean);
  for (const name of names) {
    const labeled = new RegExp(name.replace(/ /g, "\\s+") + "[\\s\\S]{0,80}?v?(\\d+\\.\\d+\\.\\d+[\\w.\\-]*)", "i").exec(notes || "");
    if (labeled) return labeled[1];
    const simple = new RegExp(name.replace(/ /g, "\\s+") + "\\s+v?(\\d[\\w.\\-]*)", "i").exec(notes || "");
    if (simple) return simple[1];
  }
  return String(tag || "").replace(/^v/, "");
}

function githubHeaders() {
  const headers = { Accept: "application/vnd.github+json", "User-Agent": "nexcut-site-build" };
  if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
  return headers;
}

function assetNames(key) {
  return [config[key].asset, ...(config[key].aliases || [])].filter(Boolean);
}

function readAsset(asset) {
  const sha = /^sha256:([0-9a-f]{64})$/i.exec(asset.digest || "");
  return {
    name: asset.name,
    size: asset.size,
    sha256: sha ? sha[1].toLowerCase() : null,
    url: asset.browser_download_url,
  };
}

/** Prefer the official Cutvia file name on any release, then older published aliases. */
function pickAsset(releases, key) {
  for (const name of assetNames(key)) {
    for (const release of releases) {
      const asset = (release.assets || []).find((item) => item.name === name);
      const expected = `https://github.com/${config.owner}/${config.repo}/releases/download/`;
      if (asset?.browser_download_url?.startsWith(expected)) return { release, asset: readAsset(asset) };
    }
  }
  return null;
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
  // /releases/latest ignores prereleases, and the public test builds are prereleases.
  const url = `https://api.github.com/repos/${config.owner}/${config.repo}/releases?per_page=30`;
  const response = await fetch(url, { headers: githubHeaders(), signal: AbortSignal.timeout(10000) });
  if (response.status === 404) return { state: "none", checked: new Date().toISOString() };
  if (!response.ok) throw new Error(`GitHub API ${response.status}`);
  const releases = (await response.json()).filter((release) => !release.draft);
  const android = pickAsset(releases, "android");
  const windows = pickAsset(releases, "windows");
  if (!android && !windows) return { state: "none", checked: new Date().toISOString() };
  const primary = android?.release || windows.release;
  return {
    state: "ok",
    checked: new Date().toISOString(),
    tag: primary.tag_name,
    published: primary.published_at,
    page: primary.html_url,
    notes: String(primary.body || "").slice(0, 20000),
    prerelease: Boolean(android?.release.prerelease || windows?.release.prerelease),
    android: android?.asset || null,
    windows: windows?.asset || null,
    androidRelease: android ? { tag: android.release.tag_name, notes: String(android.release.body || ""), prerelease: Boolean(android.release.prerelease) } : null,
    windowsRelease: windows ? { tag: windows.release.tag_name, notes: String(windows.release.body || ""), prerelease: Boolean(windows.release.prerelease) } : null,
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
  if (release.state === "none") {
    vars["release.status"] = "No public build is on GitHub Releases yet.";
  } else if (release.state === "ok") {
    const status = [];
    if (release.prerelease) status.push("These are public test builds. Check the SHA-256 before you install.");
    if (release.stale) status.push("Release details couldn’t be refreshed when this page was built and may be out of date.");
    vars["release.status"] = status.join(" ");
  } else if (release.state === "unknown") {
    vars["release.status"] = "Release details are unavailable right now.";
  }

  for (const key of ["android", "windows"]) {
    const asset = release[key];
    const meta = release[`${key}Release`] || {};
    const known = release.state === "ok";
    vars[`${key}.url`] = asset?.url || "";
    vars[`${key}.file`] = asset?.name || config[key].asset;
    // No button without a published file on the public releases repo.
    vars[`${key}.available`] = known && Boolean(asset?.url);
    vars[`${key}.version`] = known && asset ? productVersion(config[key].product, meta.tag || release.tag, meta.notes || release.notes, config[key].legacyProduct) : "";
    vars[`${key}.size`] = asset ? mib(asset.size) : "";
    vars[`${key}.sha256`] = asset?.sha256 || "";
    vars[`${key}.needs`] = key === "android" ? "Android 17" : "Windows 11 version 26H2, 64-bit";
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

function publicContact(overrideEmail) {
  const address = (overrideEmail ?? process.env.NEXCUT_CONTACT_EMAIL ?? config.contactEmail ?? "").trim();
  if (!address) return ""; // the pages leave the contact line out
  if (!/^[^@\s]+@[^@\s]+\.[a-z]{2,}$/i.test(address)) throw new Error("Set a valid public contact email.");
  const personal = /@(gmail|googlemail|outlook|hotmail|live|msn|yahoo|ymail|icloud|me|mac|proton|protonmail|pm|yandex|aol|gmx|mail)\.[a-z.]+$/i;
  // Never echo the address: build logs can be public.
  if (personal.test(address)) throw new Error("The contact email is a personal mailbox and would be published on " +
    "/privacy and /terms. Use a project address, for example via NEXCUT_CONTACT_EMAIL.");
  return address;
}

async function buildSite({ outDir = out, releaseOverride = null, contactEmail = undefined } = {}) {
  const release = releaseOverride ?? await loadRelease();
  const year = new Date().getUTCFullYear();
  const vars = {
    ...releaseVars(release),
    "site": config.site,
    "contact": publicContact(contactEmail),
    "policies-updated": config.policiesUpdated,
    "year": String(Math.max(year, 2026)),
  };

  await rm(outDir, { recursive: true, force: true });
  await mkdir(outDir, { recursive: true });
  const partials = {};
  for (const name of await readdir(join(root, "partials"))) {
    partials[name.replace(/\.html$/, "")] = await readFile(join(root, "partials", name), "utf8");
  }
  for (const page of PAGES) {
    const { meta, body } = pageMeta(await readFile(join(root, `${page}.html`), "utf8"));
    const pageVars = { "page.nav": "", "page.script": "", ...vars, ...meta };
    for (const nav of ["home", "android", "windows", "guide"]) pageVars[`nav.${nav}`] = pageVars["page.nav"] === nav ? ' aria-current="page"' : "";
    await writeFile(join(outDir, `${page}.html`), render(body, pageVars, partials));
  }
  for (const name of await readdir(root)) {
    if (ASSETS.includes(extname(name)) && name !== "release.config.json") await copyFile(join(root, name), join(outDir, name));
  }
  return { pages: PAGES.length, vars };
}

const isMain = process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  const { pages } = await buildSite();
  console.log(`built ${pages} pages into dist/`);
}

export {
  PAGES,
  buildSite,
  config,
  escape,
  notesHtml,
  pageMeta,
  pickAsset,
  productVersion,
  publicContact,
  releaseVars,
  render,
};
