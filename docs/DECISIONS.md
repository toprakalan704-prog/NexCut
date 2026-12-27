# Architecture & Step 1 Decisions

Decisions recorded on branch `step1/prep-and-fixes` prior to UI implementation.

---

## 1. Repo-vs-Prompt Discrepancies

Inspection of the actual codebase on `main` (`87813bb`) revealed several differences relative to earlier prompt assumptions and stale docs:

| Area | Earlier Assumption / Docs | Actual Repository State | Decision |
|---|---|---|---|
| **Windows version & platform** | Earlier handoff (`docs/NEXCUT_STATUS.md`) cites `0.5.0-dev` | `windows/NexCut.csproj` and `windows/Setup.iss` are at **`0.6.0-dev`** (`Product`: `Cutvia Studio`, `AssemblyName`: `Cutvia`, `net10.0-windows`, `win-x64`, `MinVersion=10.0.26300` for Windows 11 26H2). | Treat `0.6.0-dev` as the baseline; keep Inno Setup `AppId=NexCutStudioLocalPreview` intact for in-place upgrades. |
| **Android version & SDK** | `docs/android/README.md` cites `0.2.0-alpha03-rev4`, code `11`, SDK `36`, Build Tools `35.0.0`, JDK `17`; `docs/android/STATUS.md` cites `0.1.0-alpha05`, code `6` | `app/build.gradle` is at **`0.3.0-alpha01`**, `versionCode 12`, **`compileSdk 37`**, **`minSdk 37`**, **`targetSdk 37`**, AGP `9.5.3`, Kotlin `2.5.0`, Media3 `1.8.0`, Compose BOM `2026.08.00`, `jvmToolchain(21)`. | Use `app/build.gradle` (`0.3.0-alpha01`, SDK `37`, JDK `21`) as the source of truth; do not downgrade SDK or version codes. |
| **Application ID** | Cutvia rebrand across products | `app/build.gradle` retains `applicationId 'dev.nexcut.studio'` and `namespace 'dev.nexcut.studio'`; `verify.ps1` allow-lists `dev.nexcut.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. | **Keep `dev.nexcut.studio` unchanged** pending explicit user approval so local upgrades, test signing, and permission checks do not break. |
| **`infra/supabase/` & Auth** | `docs/AUTH_SETUP.md` states Supabase sign-in was removed in favor of Home Cloud (`cutvia://login`) | `infra/supabase/` still exists (`migrations/20261215140752_preferences.sql`, `isolation.mjs`, `delete-account`), disabled by `NEXCUT_AUTH_ENABLED=false` and `NEXCUT_SYNC_PREFERENCES=false`. No `node_modules` is installed locally (`pglite` missing). Hosted Supabase project `nexcut` (`xhtplexdgvbgcrtfkxag`) is hibernated. | Leave `infra/supabase/` untouched and the hosted Supabase DB hibernated until an explicit Step 4 / live-DB decision is approved. |
| **Stale documentation** | `docs/android/README.md`, `docs/android/STATUS.md`, `docs/NEXCUT_STATUS.md` | Out of date on versions, SDK (`36` vs `37`), and JDK (`17` vs `21`). | Document discrepancies here without rewriting unrelated legacy handoff docs mid-milestone. |

---

## 2. Design System Choice

- **Visual language:** Original **One UI-inspired Light & Dark** design language (`#4F6BFF` cobalt-indigo primary accent) balancing an uncluttered upper preview/viewing area with a reachable, focus-block interaction area below.
- **Originality rule:** Zero copied icons, effects, brand marks, or screen layouts from CapCut, Alight Motion, or any third-party app.
- **Visual planning artifacts:** Nine Light+Dark concept sheets were generated into `docs/mockups/` (`android-home.png`, `android-editor.png`, `android-keyframes.png`, `android-export.png`, `windows-home.png`, `windows-editor.png`, `windows-export.png`, `site-desktop.png`, `site-phone.png`).

---

## 3. Wait-Time Non-UI Bug Fixes (`step1/prep-and-fixes`)

Before any UI changes, six focused non-UI reliability and build-hygiene fixes were committed on `step1/prep-and-fixes` (with zero changes to UI screens or `NexCut-keys`/secrets):

1. **`3fa83fd` — `Drafts` & `EditorFiles`**:
   - Handled `null` return from `File.listFiles()` in `core/src/main/kotlin/Drafts.kt` by returning `emptyList()` instead of throwing.
   - Isolated `EditorFiles.pruneGrants()` so unreadable revisions do not abort pruning of orphaned temporary files, iterated a snapshot (`toList()`) of `persistedUriPermissions`, and added an optional `musicUriFor` provider hook for deterministic unit tests (`EditorFilesTest`, `DraftsTest`).
2. **`d75f854` — `StudioState`**:
   - Tracked the async `prepareJob` coroutine in `StudioState`, guarded `clearTemporary()` and `prepare()` against concurrent active preparation, cancelled `prepareJob` in `cancelRender()` and `onCleared()`, and rethrew `CancellationException` (plus deleted partial preview files on cancellation) instead of misreporting cancellation as an encoder failure (`StudioStateTest`).
3. **`1fd80b9` — `Cloud`**:
   - Guarded `Cloud.verifyCode()` against null or blank `codeSentTo` before issuing `/auth/email/verify` (`CloudTest`).
4. **`1aa9f9b` — `VideoMode` & `ExportPlan`**:
   - Extracted `VideoMode.estimateSourceFps()` and guarded against `durationMs <= 0` division-by-zero (`VideoModeTest`).
   - Moved `SourceProbe` into `core/ExportPlan.kt` with a `require(width > 0 && height > 0)` invariant and added core export/edit unit tests (`ExportPlanTest`, `EditTest`).
5. **`5de9433` — `site/scripts/build.mjs`**:
   - Fixed release status banner logic so a stale-cache warning still renders alongside the prerelease warning when fallback data is used (`release.stale && release.state === "ok"`), exported `buildSite()` for unit testing, and added `site/site.test.mjs` (`4/4` tests).
6. **`3f2a2e1` — `verify.ps1`**:
   - Updated fallback JDK detection in `verify.ps1` to prefer `jdk21*` before `jdk17*`, matching `kotlin { jvmToolchain(21) }` in `app/build.gradle`.
