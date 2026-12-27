# Step 0 & Step 1 Verification Tool Log

Recorded on branch `step1/prep-and-fixes` (base `main` @ `87813bb`).  
Every entry below reflects an actual read-only verification command, MCP tool call, or test/build execution observed in this workspace.

---

## 1. GitHub (`gh` CLI)

- **`gh repo view toprakalan704-prog/NexCut`**: Verified repository state (`main` @ `87813bb`).
- **`gh pr list`**: Listed open pull requests (`#1`–`#3`, all drafts).
- **`gh run list`**: Listed workflow runs including `Windows full test` and `Checks`.
- **`gh release list toprakalan704-prog/nexcut-releases`**: Verified published prerelease `mobile-test-0.3.0-alpha01`.
- **`gh repo view toprakalan704-prog/Cutvia-releases`**: Repository verified; `gh release list` returned HTTP `502` once on the tunnel, and the retry returned empty (no published releases yet).

---

## 2. Android CLI & Gradle

- **`adb.exe version`**: `1.0.41 / 37.0.3-16887417`.
- **`adb.exe devices`**: `0` attached devices.
- **Android SDK installed**: Platform `android-37.0` and `build-tools\37.0.0`.
- **JDK installed**: Eclipse Temurin JDK `21.0.13.1+2` at `C:\Users\topra\.gradle\jdks\jdk-21.0.13.1+2`.
- **Unit tests**:
  ```powershell
  .\gradlew.bat --no-daemon --rerun-tasks :core:test :app:testDebugUnitTest
  ```
  Result: `BUILD SUCCESSFUL` (`:core:test` **70/70** passed, `:app:testDebugUnitTest` **43/43** passed).

---

## 3. Website & Vercel

- **`vercel-plugin_vercel:list_projects`**: Verified project `nexcutstudio` (`prj_LWT3MqpY0f6dtBP1GC2UHeZqMpHU`).
- **`vercel-plugin_vercel:list_deployments`**: Verified production deployment `dpl_7mf7qtr9gV68ghEmNVhAVdQxMLwz` on `main` @ `87813bb`.
- **Live URL check**: `https://nexcutstudio.vercel.app/` verified reachable and serving the static site.
- **Local site tests**:
  ```powershell
  node --test site/site.test.mjs
  ```
  Result: **4/4** passed.
- **Offline static site build**:
  ```powershell
  node site/scripts/build.mjs --offline
  ```
  Result: `built 8 pages` into `dist/`.

---

## 4. Supabase

- **Repository state**: `infra/supabase/` exists with `NEXCUT_AUTH_ENABLED=false` (and `NEXCUT_SYNC_PREFERENCES=false`).
- **`supabase_mcp:list_projects`**: Returned project `nexcut` (`xhtplexdgvbgcrtfkxag`, region `eu-central-1`, status `ACTIVE_HEALTHY`).
- **`supabase_mcp:get_advisors`**: Returned `"Project 74913751 is currently hibernated and will wake on next supported request"`. Project was intentionally left hibernated to respect the live database gate.
- **Local SQL isolation check**: `node infra/supabase/isolation.mjs` failed with `ERR_MODULE_NOT_FOUND: @electric-sql/pglite` (no `node_modules` installed inside `infra/supabase`).

---

## 5. Browser & Chrome DevTools

- **`chrome-devtools` MCP**: Not configured in this session.
- **Live site inspection**: `parallel:web_fetch` on `https://nexcutstudio.vercel.app/` succeeded, and headless `chrome.exe` (`1440x900`) live capture succeeded (`480,390` bytes).

---

## 6. Context7 & Official Documentation

- **`context7_context7:resolve-library-id`**: Resolved `AndroidX Media3` to `/websites/developer_android_media_media3`.
- **`context7_context7:query-docs`**: Queried `Transformer 4K HDR export` against `/websites/developer_android_media_media3`.

---

## 7. Image Generation & Canva

- **`meshy_meshy:text_to_image`** (`nano-banana-3`, 4 credits each): Generated all 9 Light+Dark UI mockup sheets under `docs/mockups/`:
  - `docs/mockups/android-home.png`
  - `docs/mockups/android-editor.png`
  - `docs/mockups/android-keyframes.png`
  - `docs/mockups/android-export.png`
  - `docs/mockups/windows-home.png`
  - `docs/mockups/windows-editor.png`
  - `docs/mockups/windows-export.png`
  - `docs/mockups/site-desktop.png`
  - `docs/mockups/site-phone.png`
- **`canva_canva:list-brand-kits`**: Verified (`{"items":[]}`).

---

## 8. Google Search Console & Google Cloud

- **`gcloud` CLI**: Not installed on this PC (`NOT_FOUND`).
- **GSC / Google Cloud MCP**: No GSC or Google Cloud MCP server configured in this session.
- **Action needed**: Flagged for user sign-in/setup if Search Console or Cloud configuration is required in Step 4.

---

## 9. Step 4 Website, SEO, Screenshots & Lighthouse Verification

Recorded on branch `step1/prep-and-fixes`:

- **`gh release list --repo toprakalan704-prog/nexcut-releases --limit 5`**: Verified `mobile-test-0.3.0-alpha01` (`2026-12-25T15:55:20Z`) and `test-2026-12-16` (`2026-12-16T19:20:41Z`).
- **`gh release view mobile-test-0.3.0-alpha01 --repo toprakalan704-prog/nexcut-releases`**: Verified published asset `Cutvia-Mobile-0.3.0-alpha01.1.apk` (`39,201,152` bytes / `37.4 MB`, `sha256:abf8e81099dab975da57f1e3601f3b8661a509006053e6a1739b887a1fbe53d9`, Android 17 prerelease). Verified `Cutvia-Studio-Setup.exe` is not yet published on `nexcut-releases` (`test-2026-12-16` only has legacy `NexCut-Studio-Setup.exe`).
- **`vercel-plugin_vercel:get_project` (`prj_LWT3MqpY0f6dtBP1GC2UHeZqMpHU`)**: Verified Vercel project `nexcutstudio`, domains (`nexcutstudio.vercel.app`), Node `26.x`, and SSO settings.
- **`cmd /c npx -y vercel whoami`**: Returned `> Logged out.` (no local Vercel CLI session; preview deployment deferred to `Waiting for Teto`).
- **Site build (`node site/scripts/build.mjs`)**: Fetched `mobile-test-0.3.0-alpha01` and built `17` EN + TR pages plus `sitemap.xml`, `robots.txt`, `og-card.png`, and `screenshots/` into `site/dist/`.
- **Site unit tests (`node --test site/site.test.mjs`)**: **4/4** passed (release variable states, asset/alias filtering, EN/TR rendering, `hreflang`, `sitemap.xml`/`robots.txt`, `SoftwareApplication` JSON-LD without fake ratings, CSP inline-style guard, XSS escaping).
- **Headless Chrome visual captures (`C:\Program Files\Google\Chrome\Application\chrome.exe`)**:
  - Generated `site/og-card.png` (`1200x630`, `128,532` bytes) from real `windows-editor.png`.
  - Captured `docs/screenshots/site-desktop.png` (`1440x900`, `scrollWidth: 1425`) and `docs/screenshots/site-mobile.png` (`390x844` via CDP mobile emulation, `scrollWidth: 390`) and visually inspected both.
- **Lighthouse (`cmd /c npx -y lighthouse http://127.0.0.1:4173/ ...`)**:
  - Desktop: **Performance 100, Accessibility 100, Best Practices 100, SEO 100**.
  - Mobile: **Performance 100, Accessibility 100, Best Practices 100, SEO 100**.
