# Cutvia Handoff (`step1/prep-and-fixes`)

Branch: `step1/prep-and-fixes` (branched from `main` @ `87813bb`).  
Scope status: Gate 1 (`151/151` Gradle, `128/128` Windows, `4/4` Site) and Gate 2 Reviewer (`a49f580b`) + Challenger (`bc5ce92f`) all passed cleanly without touching `main`, live DNS, or secrets.

---

## Done

- **Step 0 & Step 1 (Prep & Reliability Fixes)**:
  - Verified repo, GitHub releases, JDK 21 (`21.0.13.1+2`), Android SDK `37`, and `.NET 10` (`10.0.405`) offline build inputs.
  - Fixed `Drafts.kt` / `EditorFiles.kt` null listing & grant pruning, `StudioState.kt` job cancellation, `Cloud.verifyCode()` blank target guard, `VideoMode.estimateSourceFps()` divide-by-zero guard, `site/scripts/build.mjs` stale warning alongside prerelease banner, and `verify.ps1` JDK 21 preference.
  - Recorded `docs/DECISIONS.md`, `docs/REFERENCES.md`, `docs/ANDROID_APP_ID_MIGRATION.md`, `docs/TOOL_LOG.md`, and 9 Light/Dark design mockups in `docs/mockups/`.
- **Step 2 (Android Core, Editing, Recovery, Blend, Export & One UI `#4F6BFF` Light/Dark UI)**:
  - Added core compositing (`Compositing.kt`), keyframes (`Keyframes.kt`), snapping (`Snap.kt`), One UI `#4F6BFF` Light/Dark theme & adaptive UI (`EditorScreen.kt`, `HomeScreen.kt`, `Timeline.kt`, `Panels.kt`, `QuickControls.kt`, `ExportSheet.kt`, `ToolBar.kt`, `EditorBridge.kt`), and Robolectric renders under `docs/renders/`.
  - Verified **`151/151` Gradle unit tests**, `:app:assembleDebug`, and `:app:lintDebug` (exit `0`).
- **Step 2 (Windows Studio)**:
  - Updated `windows/` (`0.6.0-dev`) to the One UI Light/Dark Cobalt-Indigo (`#4F6BFF`) workspace, Home recovery cards, Export dialog, and Keyboard shortcuts (`F1` / `Esc`), capturing real app screenshots in `docs/screenshots/windows-*.png`.
  - Verified **`128/128` assertions**, **`9/9` A/V sync checks**, and local installer **`Cutvia-Studio-Setup.exe`** (`0.6.0-dev`, SHA-256 `9E64E084...`) pending release approval.
- **Step 4 (Website, SEO, Real Screenshots & Lighthouse)**:
  - Built `site/` in the One UI Light/Dark Cobalt-Indigo (`#4F6BFF`) design system with **EN + TR `17` pages** (`/`, `/android`, `/windows`, `/guide`, `/changelog`, `/privacy`, `/terms`, `/delete-account`, `/404`, and `/tr` equivalents), strict CSP (`site/vercel.json`), SEO (`sitemap.xml`, `robots.txt`, `og-card.png`, `SoftwareApplication` JSON-LD without fake ratings), real Windows & Robolectric screenshots in `docs/screenshots/` and `site/screenshots/`, **`4/4` `site/site.test.mjs`** passing, and **Lighthouse `100/100/100/100`** on both Desktop and Mobile.
  - Honest release metadata against `toprakalan704-prog/nexcut-releases`: `Cutvia-Mobile-0.3.0-alpha01.1.apk` (`mobile-test-0.3.0-alpha01`, `37.4 MB`, SHA-256 `abf8e81099dab975da57f1e3601f3b8661a509006053e6a1739b887a1fbe53d9`, Android 17); `Cutvia-Studio-Setup.exe` marked `"Coming soon"` until published.
- **Gate 1 & Gate 2 PASS**:
  - `EditorSession` move/trim/recovery/effectiveLength fixes & unit tests (`EditorSessionTest.kt`).
  - `Render` / `Effects` audio `startMs` gap + independent fades + `Edit.blendMode` fixes & regression tests (`RenderEffectsRegressionTest.kt`).
  - Site `404.html` TR toggle (`/tr`) & `/tr#download` hash-anchor fixes verified in `site/site.test.mjs`.

---

## Half done

- **Vercel CLI Authentication**: Vercel CLI is currently logged out locally (`vercel whoami` = `Logged out.`); `site/dist` is ready for a branch preview deploy once authenticated.
- **Android Application ID Migration Plan**: `dev.nexcut.studio` → `dev.cutvia.studio` migration plan is prepared in `docs/ANDROID_APP_ID_MIGRATION.md` without changing `applicationId`.
- **Google Search Console Preparation**: `site/scripts/build.mjs` supports optional `GOOGLE_SITE_VERIFICATION` env injection alongside `sitemap.xml` and `robots.txt`, awaiting live verification.

---

## Broken

- **None** (only external Vercel auth is required for preview deploy).

---

## Exact next step

1. Run `vercel login` (in `site/`) and deploy a preview of `site/dist` on a branch preview URL (`npx vercel`) to smoke-test clean URLs (`/`, `/tr`, `/changelog`, `/sitemap.xml`, `/robots.txt`).
2. Merge and publish only after Teto approves the gated items below.

---

## Waiting for Teto

All items below require **explicit Teto approval**:

1. **Approve Android `applicationId` change** `dev.nexcut.studio` → `dev.cutvia.studio` (see `docs/ANDROID_APP_ID_MIGRATION.md`).
2. **Run `vercel login`** (or provide a Vercel token via environment variable) for the live preview deploy.
3. **Approve Google Search Console verification & production deploy (`--prod`)**, **signing/release publish** (`Cutvia-Studio-Setup.exe` `9E64E084...` / Play App Bundle + Android 17 device verification), and **merging `step1/prep-and-fixes` → `main`**.

---

## Reproduce Checks (Reference)

```powershell
# Site build & tests
node site/scripts/build.mjs
node --test site/site.test.mjs

# Android unit tests & lint
.\gradlew.bat --no-daemon :core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```
