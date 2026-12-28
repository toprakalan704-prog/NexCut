import assert from "node:assert/strict";
import { mkdtemp, readFile, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import {
  EN_PAGES,
  PAGES,
  TR_PAGES,
  buildSite,
  config,
  escape,
  notesHtml,
  pickAsset,
  releaseVars,
  render,
} from "./scripts/build.mjs";

const fallback = JSON.parse(await readFile(new URL("./release.fallback.json", import.meta.url), "utf8"));

test("releaseVars surfaces stale warning alongside prerelease notice", () => {
  const stalePrerelease = releaseVars({
    state: "ok",
    tag: "mobile-test-0.3.0-alpha01",
    published: "2026-12-25T15:55:20Z",
    prerelease: true,
    stale: true,
    notes: "Cutvia Mobile 0.3.0-alpha01",
    android: null,
    windows: null,
  });
  assert.match(stalePrerelease["release.status"], /public test builds/i);
  assert.match(stalePrerelease["release.status"], /may be out of date/i);
  assert.match(stalePrerelease["release.status.tr"], /test derlemeleridir/i);

  const freshPrerelease = releaseVars({
    state: "ok",
    prerelease: true,
    stale: false,
    android: null,
    windows: null,
  });
  assert.match(freshPrerelease["release.status"], /public test builds/i);
  assert.doesNotMatch(freshPrerelease["release.status"], /out of date/i);

  const staleStable = releaseVars({
    state: "ok",
    prerelease: false,
    stale: true,
    android: null,
    windows: null,
  });
  assert.equal(
    staleStable["release.status"],
    "Release details couldn’t be refreshed when this page was built and may be out of date.",
  );

  assert.match(releaseVars({ state: "none" })["release.status"], /No public build/i);
  assert.match(releaseVars({ state: "unknown" })["release.status"], /unavailable/i);
});

test("release config and pickAsset enforce Cutvia-Studio-Setup.exe and Cutvia-Mobile.apk rules", () => {
  assert.equal(config.owner, "toprakalan704-prog");
  assert.equal(config.repo, "nexcut-releases");
  assert.equal(config.windows.asset, "Cutvia-Studio-Setup.exe");
  assert.deepEqual(config.windows.aliases, []);
  assert.equal(config.android.asset, "Cutvia-Mobile.apk");

  const base = `https://github.com/${config.owner}/${config.repo}/releases/download/v0.6.0`;
  const releases = [
    {
      tag_name: "v0.6.0",
      prerelease: true,
      body: "Cutvia Studio 0.6.0-dev\nCutvia Mobile 0.3.0-alpha01",
      assets: [
        {
          name: "NexCut-Studio-Setup.exe",
          size: 123456,
          digest: "sha256:" + "a".repeat(64),
          browser_download_url: `${base}/NexCut-Studio-Setup.exe`,
        },
        {
          name: "Cutvia-Studio-Setup.exe",
          size: 42_000_000,
          digest: "sha256:" + "b".repeat(64),
          browser_download_url: `${base}/Cutvia-Studio-Setup.exe`,
        },
        {
          name: "Cutvia-Mobile.apk",
          size: 39_000_000,
          digest: "sha256:" + "c".repeat(64),
          browser_download_url: `${base}/Cutvia-Mobile.apk`,
        },
      ],
    },
  ];

  const win = pickAsset(releases, "windows");
  assert.equal(win?.asset.name, "Cutvia-Studio-Setup.exe");
  assert.equal(win?.asset.sha256, "b".repeat(64));

  const apk = pickAsset(releases, "android");
  assert.equal(apk?.asset.name, "Cutvia-Mobile.apk");
  assert.equal(apk?.asset.sha256, "c".repeat(64));

  // Rejects assets hosted outside nexcut-releases.
  const external = pickAsset([
    {
      tag_name: "v0.6.0",
      assets: [
        {
          name: "Cutvia-Studio-Setup.exe",
          size: 100,
          browser_download_url: "https://evil.example/Cutvia-Studio-Setup.exe",
        },
      ],
    },
  ], "windows");
  assert.equal(external, null);

  // Rejects legacy NexCut-Studio-Setup.exe when Cutvia-Studio-Setup.exe is absent.
  const legacyOnly = pickAsset([
    {
      tag_name: "v0.5.0",
      assets: [
        {
          name: "NexCut-Studio-Setup.exe",
          size: 100,
          browser_download_url: `${base}/NexCut-Studio-Setup.exe`,
        },
      ],
    },
  ], "windows");
  assert.equal(legacyOnly, null);
});

test("offline build renders EN/TR pages, SEO files, real screenshots, and honest JSON-LD", async () => {
  const tmpOut = await mkdtemp(join(tmpdir(), "cutvia-site-test-"));
  try {
    await buildSite({
      outDir: tmpOut,
      releaseOverride: { ...fallback, stale: true },
      contactEmail: "",
    });

    assert.ok(EN_PAGES.includes("changelog"));
    assert.ok(TR_PAGES.includes("tr/changelog"));

    for (const page of PAGES) {
      const html = await readFile(join(tmpOut, `${page}.html`), "utf8");
      assert.doesNotMatch(html, /\{\{[^}]+\}\}/, `${page}.html has unresolved template tags`);
      assert.doesNotMatch(html, /\sstyle="/i, `${page}.html must not use inline style attributes (blocked by CSP)`);
      assert.doesNotMatch(html, /href="[^"]*\/NexCut-[^/"]*"/, `${page}.html contains legacy NexCut- download link`);
      assert.doesNotMatch(html, /\bNexCut-(?:Mobile|Studio)\b/i, `${page}.html contains legacy NexCut- binary name`);
      assert.match(html, new RegExp(`<html lang="${page.startsWith("tr/") ? "tr" : "en"}">`));
      assert.match(html, /<meta property="og:image" content="https:\/\/nexcutstudio\.vercel\.app\/og-card\.png">/);
      assert.match(html, /<meta name="twitter:card" content="summary_large_image">/);
      if (page !== "404") {
        assert.match(html, /rel="alternate" hreflang="en"/);
        assert.match(html, /rel="alternate" hreflang="tr"/);
        assert.match(html, /rel="alternate" hreflang="x-default"/);
      }
      assert.doesNotMatch(html, /aggregateRating|"@type"\s*:\s*"Review"/i, `${page}.html must not contain fake ratings`);
    }

    const indexHtml = await readFile(join(tmpOut, "index.html"), "utf8");
    assert.match(indexHtml, /These are public test builds\./);
    assert.match(indexHtml, /may be out of date\./);
    assert.match(indexHtml, /Windows: coming soon/);
    assert.match(indexHtml, /https:\/\/github\.com\/toprakalan704-prog\/nexcut-releases\/releases\/download\//);
    assert.match(indexHtml, /\/screenshots\/windows-editor\.png/);
    assert.match(indexHtml, /\/screenshots\/windows-home\.png/);
    assert.match(indexHtml, /\/screenshots\/windows-export\.png/);
    assert.match(indexHtml, /Real Android 17 emulator capture/);
    assert.match(indexHtml, /"@type":"SoftwareApplication"/);

    const windowsHtml = await readFile(join(tmpOut, "windows.html"), "utf8");
    assert.match(windowsHtml, /Coming soon/);
    assert.match(windowsHtml, /Cutvia-Studio-Setup\.exe/);

    const trIndexHtml = await readFile(join(tmpOut, "tr/index.html"), "utf8");
    assert.match(trIndexHtml, /Videonu kes\. Kontrol sende kalsın\./);
    assert.match(trIndexHtml, /Gerçek Android 17 emülatör görüntüsü/);

    const sitemapXml = await readFile(join(tmpOut, "sitemap.xml"), "utf8");
    assert.match(sitemapXml, /<urlset xmlns="http:\/\/www\.sitemaps\.org\/schemas\/sitemap\/0\.9"/);
    assert.match(sitemapXml, /<loc>https:\/\/nexcutstudio\.vercel\.app\/<\/loc>/);
    assert.match(sitemapXml, /<loc>https:\/\/nexcutstudio\.vercel\.app\/tr<\/loc>/);
    assert.match(sitemapXml, /<loc>https:\/\/nexcutstudio\.vercel\.app\/changelog<\/loc>/);
    assert.match(sitemapXml, /<loc>https:\/\/nexcutstudio\.vercel\.app\/tr\/changelog<\/loc>/);
    assert.doesNotMatch(sitemapXml, /404/);

    const robotsTxt = await readFile(join(tmpOut, "robots.txt"), "utf8");
    assert.match(robotsTxt, /User-agent: \*/);
    assert.match(robotsTxt, /Sitemap: https:\/\/nexcutstudio\.vercel\.app\/sitemap\.xml/);

    // Verify all internal anchor hrefs resolve to real routes and no trailing-slash hash links exist.
    const validRoutes = new Set(
      PAGES.filter((p) => p !== "404").map((p) => (p === "index" ? "/" : p === "tr/index" ? "/tr" : `/${p}`)),
    );
    for (const page of PAGES) {
      const html = await readFile(join(tmpOut, `${page}.html`), "utf8");
      assert.doesNotMatch(html, /href="\/tr\/404"/, `${page}.html must not link to missing /tr/404`);
      assert.doesNotMatch(html, /href="\/[^"]+\/#/, `${page}.html must not use trailing slash before #fragment`);
      for (const match of html.matchAll(/<a\b[^>]*\bhref="(\/[^"]*)"/g)) {
        const route = match[1].split("#")[0];
        assert.ok(validRoutes.has(route), `${page}.html links to unknown internal route: ${match[1]}`);
      }
    }
  } finally {
    await rm(tmpOut, { recursive: true, force: true });
  }
});

test("HTML escaping blocks XSS in template variables and release notes", () => {
  assert.equal(escape(`<script>"'&`), "&lt;script&gt;&quot;&#39;&amp;");

  const rendered = render("<p>{{name}}</p>", { name: '<img src=x onerror="alert(1)">' }, {});
  assert.equal(rendered, "<p>&lt;img src=x onerror=&quot;alert(1)&quot;&gt;</p>");

  const notes = notesHtml(
    "# <script>alert(1)</script>\n- **Bold** `code` [safe](https://example.com/a) [bad](javascript:alert(1))\n{{evil}}",
  );
  assert.doesNotMatch(notes, /<script>/i);
  assert.doesNotMatch(notes, /<a[^>]+javascript:/i);
  assert.ok(notes.includes("[bad](javascript:alert(1))"));
  assert.match(notes, /<h4>&lt;script&gt;alert\(1\)&lt;\/script&gt;<\/h4>/);
  assert.match(notes, /<strong>Bold<\/strong>/);
  assert.match(notes, /<code>code<\/code>/);
  assert.match(notes, /<a href="https:\/\/example\.com\/a" rel="noreferrer">safe<\/a>/);

  const vars = releaseVars({ state: "ok", notes: "{{android.url}}", android: null, windows: null });
  assert.doesNotMatch(vars["release.notes"], /\{\{/);
  assert.match(vars["release.notes"], /&#123;&#123;android\.url/);
});
