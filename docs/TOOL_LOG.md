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
