# Android Application ID Migration Plan (`dev.nexcut.studio` → `dev.cutvia.studio`)

> **Status: PAUSED FOR EXPLICIT USER APPROVAL ("yes")**  
> No files in `app/`, `core/`, `verify.ps1`, `Check-AndroidRelease.ps1`, or `NexCut-keys` have been modified. Changing `applicationId` is a one-way boundary for Android package identity, existing local installs, and store listings, so we are pausing for your explicit **"yes"** before editing `app/build.gradle`.

---

## 1. Current State in the Repository

| Surface | Current Value | File |
|---|---|---|
| `applicationId` | `dev.nexcut.studio` | `app/build.gradle` (line 21) |
| `namespace` | `dev.nexcut.studio` | `app/build.gradle` (line 18) |
| `FileProvider` authority | `${applicationId}.music` (`dev.nexcut.studio.music`) | `app/src/main/AndroidManifest.xml` (line 11), `app/src/main/java/dev/nexcut/studio/EditorFiles.kt` (`"$packageName.music"`) |
| Deep link | `cutvia://login` | `app/src/main/AndroidManifest.xml` (line 24), `app/src/main/java/dev/nexcut/studio/account/Cloud.kt` (`finishBrowser`) |
| Permission allow-list | `dev.nexcut.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | `verify.ps1` (line 42) |
| Release APK gate | `package: name='dev\.nexcut\.studio'` & permission regex | `Check-AndroidRelease.ps1` (lines 20, 40, 57) |
| App name / brand | `Cutvia` (`@string/app_name`) | `app/src/main/res/values/strings.xml` |
| Current version | `0.3.0-alpha01` (`versionCode 12`, `minSdk`/`compileSdk`/`targetSdk 37`) | `app/build.gradle` |

---

## 2. Exact Impact Analysis

### A. Existing Installs & App-Private Drafts (`filesDir/projects`, `edit.v1`, `imported-music`)
Android uniquely identifies an app by `applicationId` (not `app_name` or Kotlin `namespace`). Changing `applicationId` from `dev.nexcut.studio` to `dev.cutvia.studio` makes Android treat Cutvia Mobile as a **completely separate application**:

1. **No in-place upgrade:** Installing `dev.cutvia.studio` on a device that already has `dev.nexcut.studio` will install a **second app side-by-side** instead of upgrading the existing installation.
2. **Inaccessible app-private storage:** Android sandboxes internal storage per `applicationId` (UID). The new `dev.cutvia.studio` package **cannot read** data inside `/data/user/0/dev.nexcut.studio/files/`:
   - `filesDir/projects/` (`Drafts.kt` — saved project revision history).
   - `filesDir/edit.v1` (`EditorFiles.kt` — active atomic draft).
   - `filesDir/imported-music/*.audio` (`EditorFiles.kt` — locally copied soundtrack files).
   - `shared_prefs/home_cloud.xml` (`Cloud.kt` — Home Cloud server URLs, signed-in email, auth token, `lastSync`).
   - `contentResolver.persistedUriPermissions` — SAF read grants for source videos/audio belong strictly to the `dev.nexcut.studio` package UID and do not transfer automatically.
3. **Mitigation for alpha/test users:**
   - Because `app` is currently pre-1.0 (`0.3.0-alpha01`, `minSdk 37`), if existing testers have drafts they want to keep, they can back them up via **Home Cloud** (`Cloud.save()`) in `dev.nexcut.studio`, install `dev.cutvia.studio`, sign in to Home Cloud, and run **Restore** (`Cloud.restore()`), then re-pick source videos via *"Choose video again"* (`Edit.relink(...)`).
   - If any local-only projects cannot use Home Cloud, users must export finished MP4s before uninstalling `dev.nexcut.studio`.

### B. `FileProvider` Authority (`${applicationId}.music`)
- `app/src/main/AndroidManifest.xml` declares:
  ```xml
  <provider
      android:name="androidx.core.content.FileProvider"
      android:authorities="${applicationId}.music"
      android:exported="false"
      android:grantUriPermissions="true">
      <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/music_paths" />
  </provider>
  ```
- `EditorFiles.kt` constructs and checks URIs dynamically using `"$packageName.music"` (`Context.getPackageName()` returns `applicationId` at runtime, NOT Kotlin `namespace`).
- **Impact:** Once `applicationId` changes to `dev.cutvia.studio`, the `FileProvider` authority automatically becomes `dev.cutvia.studio.music`.
  - Newly imported music works immediately without code changes to `EditorFiles.kt` or `music_paths.xml`.
  - **Restored Home Cloud drafts caveat:** If an `Edit` restored from Home Cloud contains an old `audio` URI starting with `content://dev.nexcut.studio.music/music/<uuid>.audio`, `dev.cutvia.studio` **cannot** open it (the provider is `exported="false"` and owned by `dev.nexcut.studio`). The user simply re-selects the soundtrack in the Audio panel.

### C. Deep Links (`cutvia://login`)
- `AndroidManifest.xml` registers `<data android:scheme="cutvia" android:host="login" />` on `.Studio` (`launchMode="singleTask"`).
- `Cloud.kt` validates `uri?.scheme == "cutvia" && uri.host == "login"` and matches the callback `code` against the PKCE `verifier` and `loginServer` stored in `home_cloud` `SharedPreferences`.
- **Impact:**
  - If **only** `dev.cutvia.studio` is installed, `cutvia://login` routes cleanly back to Cutvia Mobile.
  - If **both** `dev.nexcut.studio` and `dev.cutvia.studio` remain installed side-by-side during transition, Android will show an app disambiguation sheet (or route to whichever the user previously chose as default). If `dev.nexcut.studio` intercepts a login started in `dev.cutvia.studio`, `verifier` won't match and sign-in won't complete.
  - **Recommendation:** Advise testers to uninstall `dev.nexcut.studio` after backing up/exporting, before signing in on `dev.cutvia.studio`.

### D. `verify.ps1` & `Check-AndroidRelease.ps1` Allow-Lists
Both scripts enforce strict package and permission checks and currently hardcode `dev.nexcut.studio`:

1. **`verify.ps1` (line 42):**
   ```powershell
   $allowed = @('android.permission.INTERNET', 'dev.nexcut.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')
   ```
   AndroidX generates `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. When `applicationId` becomes `dev.cutvia.studio`, `verify.ps1` **will fail** with `Unexpected permissions: dev.cutvia.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` unless updated to:
   ```powershell
   $allowed = @('android.permission.INTERNET', 'dev.cutvia.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')
   ```

2. **`Check-AndroidRelease.ps1` (lines 20, 40, 57):**
   - Line 20: `if($info -notmatch "(?m)^package: name='dev\.nexcut\.studio' versionCode='(\d+)' versionName='([^']+)'")` → must change to `dev\.cutvia\.studio`.
   - Line 40: `... (android\.permission\.INTERNET|dev\.nexcut\.studio\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)` → must change to `dev\.cutvia\.studio\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
   - Line 57: `applicationId='dev.nexcut.studio'` → must change to `'dev.cutvia.studio'`.

### E. Release Keystore & Signing Handling
- `app/build.gradle` reads `keystore.properties` (gitignored, pointing to the local keystore such as `NexCut-keys`) only if present; otherwise `app-release-unsigned.apk` is built and inspected by `Check-AndroidRelease.ps1 -InspectUnsigned`, and `Test-AndroidSignature.ps1` exercises signature verification using an ephemeral disposable PKCS#12 test key.
- **Google Play / Distribution impact:**
  - If `dev.nexcut.studio` has **never** been uploaded to Google Play (as noted in `docs/PLAY.md`: *"Both dev.nexcut.studio and NexCut Studio are provisional"*), switching to `dev.cutvia.studio` before first Play upload is the cleanest possible time to do it.
  - Once an APK/AAB is uploaded to Google Play, **Google Play never allows changing `applicationId` for that store listing**.
  - **Keystore reuse vs. new keystore:**
    - Reusing the existing release upload key (stored outside git in `NexCut-keys`) for `dev.cutvia.studio` is valid and avoids managing extra keystores, **or** you can generate a dedicated `Cutvia-release.jks` / `.p12` key if you want key separation before first publication.
    - Either way, **do NOT commit keystores or `keystore.properties` to git**, and after signing `app-release.apk`, run:
      ```powershell
      .\Check-AndroidRelease.ps1 -Apk app\build\outputs\apk\release\app-release.apk -CertificateSha256 <SHA256>
      ```

### F. Decoupling `applicationId` vs. Kotlin `namespace`
- **Recommended approach (Phase 1):** Change **only** `applicationId 'dev.cutvia.studio'` in `app/build.gradle` while keeping `namespace 'dev.nexcut.studio'` and Kotlin package `dev.nexcut.studio.*`.
  - Why: `BuildConfig`, `R`, `AndroidManifest.xml` (`.Studio`), `FileProvider` (`"$packageName.music"`), and all `:core` / `:app` unit tests continue to compile without renaming 40+ source directories, while Android's external package ID, Play Store ID, and `FileProvider` authority all become `dev.cutvia.studio`.
- **Optional cleanup (Phase 2, separate PR if desired):** Rename `namespace` and Kotlin packages from `dev.nexcut.studio` → `dev.cutvia.studio` across `core/` and `app/`.

---

## 3. Execution Checklist (After Explicit User `"yes"`)

1. Edit `app/build.gradle`:
   - Set `applicationId 'dev.cutvia.studio'` (keep `versionCode` monotonic: `13` if replacing an existing test APK, or keep `12` if fresh).
2. Edit `verify.ps1`:
   - Update `$allowed` to `'dev.cutvia.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'`.
3. Edit `Check-AndroidRelease.ps1`:
   - Update package regex, permission regex, and `applicationId` metadata output to `dev.cutvia.studio`.
4. Update docs referencing the old ID (`design/BRAND.md`, `docs/DECISIONS.md`, `docs/PLAY.md`).
5. Run full offline verification:
   - `.\verify.ps1`
   - `.\Test-AndroidSignature.ps1`
   - Verify `aapt dump badging` shows `package: name='dev.cutvia.studio'` and `application-label:'Cutvia'`.
6. Check `NexCut-keys` / `keystore.properties` (never committed) before any signed release build.
