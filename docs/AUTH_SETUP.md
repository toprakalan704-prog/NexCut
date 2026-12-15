# Optional Google sign-in: setup

Sign-in is optional. A build without this setup works normally and shows "Sign-in isn't set up in this build" under Account.
Do the steps in order. Keep this file in sync with `docs/NETWORK.md` and the website privacy policy.

You will collect five values:

| Value | Where it goes | Secret? |
|---|---|---|
| Supabase project URL `https://<ref>.supabase.co` | `local.properties`, `windows/account.local.props`, Vercel env | No |
| Supabase **publishable** key (`sb_publishable_…`, or the legacy `anon` key) | same as above | No (meant for clients) |
| Google **Web** client ID | `local.properties`, Supabase Google provider | No |
| Google **Web** client secret | Supabase Google provider **only** | **Yes** |
| Supabase **secret / service role** key | Nowhere. Edge Functions get it automatically | **Yes, never copy it** |

---

## 1. Release keystore (do this first: Google needs its SHA-1)

Create it **outside the repository**, for example in `C:\Users\<you>\NexCut-keys\`:

```powershell
keytool -genkeypair -v -keystore "$env:USERPROFILE\NexCut-keys\nexcut-release.jks" -alias nexcut -keyalg RSA -keysize 4096 -validity 10000 -storetype PKCS12
```

`keytool` is in Android Studio's JDK: `C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe`.
With PKCS12, use the same password for the store and the key.

> **Back it up now** to two places you control, for example an encrypted USB drive and a password manager attachment, with the password stored separately.
> If you lose this file or its password, you can never publish an update that installs over existing NexCut Mobile installs. Users would have to uninstall (losing local projects) and reinstall.

Then create `keystore.properties` in the repository root. It's already gitignored:

```properties
storeFile=C:/Users/<you>/NexCut-keys/nexcut-release.jks
storePassword=YOUR_PASSWORD
keyAlias=nexcut
keyPassword=YOUR_PASSWORD
```

Use forward slashes. A relative `storeFile` is resolved from the repository root. Without this file, `assembleRelease` produces an unsigned APK.

### SHA-1 fingerprints

```powershell
keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
```

```powershell
keytool -list -v -keystore "$env:USERPROFILE\NexCut-keys\nexcut-release.jks" -alias nexcut
```

Copy the `SHA1:` line from each. If the debug builds you test with were signed on another PC, use that PC's `debug.keystore`. `Test-AndroidSignature.ps1` can confirm which certificate an APK carries.

---

## 2. Google Cloud Console

Go to <https://console.cloud.google.com/> and create a project named **NexCut** (or pick an existing one).

### 2a. OAuth consent screen ("Google Auth Platform")

Left menu **APIs & Services → OAuth consent screen** (shown as **Google Auth Platform**).

1. **Branding**
   - App name: `NexCut`
   - User support email: your support address
   - App logo: optional. Adding one triggers brand verification; you can add it later.
   - App home page: `https://nexcutstudio.vercel.app/`
   - Privacy policy: `https://nexcutstudio.vercel.app/privacy`
   - Terms of service: `https://nexcutstudio.vercel.app/terms`
   - Authorized domains: `nexcutstudio.vercel.app` and `<ref>.supabase.co` (see the note below)
   - Developer contact email: your address
2. **Audience**: User type **External**. While it says *Testing*, only listed test users can sign in and their sessions expire after 7 days. Add your own Google account as a test user, then click **Publish app** when you're ready.
3. **Data access**: add only `openid`, `.../auth/userinfo.email` and `.../auth/userinfo.profile`. These are non-sensitive scopes. Add nothing else.

> Note on domains: Google verifies authorized domains through Search Console. A `*.vercel.app` subdomain can be verified with an HTML tag. If Google refuses `vercel.app` or `supabase.co` (both are shared "public suffix" domains), sign-in still works for an unverified app with these scopes, but the consent screen shows the Supabase domain. A custom domain for both the site and Supabase (paid Supabase feature) fixes that later.

### 2b. Web client (used by Supabase, and as Android's "server client ID")

**Clients → Create client**
- Application type: **Web application**
- Name: `NexCut Supabase`
- Authorized JavaScript origins: `https://nexcutstudio.vercel.app`
- Authorized redirect URIs: `https://<ref>.supabase.co/auth/v1/callback`

Copy the **Client ID** (ends in `.apps.googleusercontent.com`) and the **Client secret**.

### 2c. Android clients (one per signing certificate)

**Create client** twice, with application type **Android** both times:

| Name | Package name | SHA-1 |
|---|---|---|
| `NexCut Mobile (debug)` | `dev.nexcut.studio` | debug keystore SHA-1 |
| `NexCut Mobile (release)` | `dev.nexcut.studio` | release keystore SHA-1 |

If you later publish on Google Play with Play App Signing, add a third Android client with the **app signing key** SHA-1 from Play Console → Setup → App signing.
The app never uses these client IDs directly. Google uses them to check that the requesting app really is NexCut, then issues an ID token for the **Web** client.

### 2d. Desktop client: not needed

Studio does not talk to Google directly. It opens Supabase's `/auth/v1/authorize` in the browser, and Supabase runs the Google step with the Web client from 2b. A Desktop client would only matter if Studio exchanged Google tokens itself.

---

## 3. Supabase dashboard

**Status (2026-12-15):** project `nexcut` (ref `xhtplexdgvbgcrtfkxag`, Frankfurt `eu-central-1`, free plan)
is created. The `user_preferences` migration is applied and `delete-account` is deployed (no JWT check at
the gateway; the function verifies the token itself). Security advisor: no issues. Still to do in the
dashboard: the Google provider, turning off email sign-up and the URL configuration below.
`ALLOWED_ORIGINS` can stay unset while the only website is `https://nexcutstudio.vercel.app` (the default).
Free projects are paused after a period of inactivity; resume it in the dashboard if sign-in stops working.


Project: <https://supabase.com/dashboard>. If you don't have a NexCut project yet, create one (region close to your users) and note its `<ref>`.

1. **Authentication → Sign In / Providers → Google**: enable it.
   - Client IDs: the **Web** client ID from 2b
   - Client Secret: the Web client secret
   - **Skip nonce checks: off.** Android sends a nonce and Supabase must verify it.
   - Save.
2. **Authentication → Sign In / Providers**: turn **off** Email (and anything else you don't use) and **Allow anonymous sign-ins**, so Google is the only way in.
3. **Authentication → URL Configuration**
   - Site URL: `https://nexcutstudio.vercel.app`
   - Redirect URLs (add each one exactly):
     - `http://127.0.0.1:53682/callback`
     - `http://127.0.0.1:53683/callback`
     - `http://127.0.0.1:53684/callback`
     - `https://nexcutstudio.vercel.app/delete-account`
4. **Project Settings → API Keys**: copy the **publishable** key. Do not copy the secret/service role key anywhere.

### Database migration and Edge Function

With Node.js installed, from the repository root:

```powershell
npx supabase login
```

```powershell
npx supabase --workdir infra link --project-ref <ref>
```

```powershell
npx supabase --workdir infra db push
```

```powershell
npx supabase --workdir infra functions deploy delete-account --no-verify-jwt
```

```powershell
npx supabase --workdir infra secrets set ALLOWED_ORIGINS=https://nexcutstudio.vercel.app
```

- `db push` applies `infra/supabase/migrations/`. The only table is `public.user_preferences`, with RLS on and "own row only" policies for select/insert/update/delete. It's unused for now and reserved for later. Name, email and avatar live in Supabase's own `auth.users` table.
- `--no-verify-jwt` is intentional: the function checks the caller's token itself (`auth.getUser`), and the website's browser preflight request carries no token. `SUPABASE_SERVICE_ROLE_KEY` is injected by Supabase into the function at runtime.
- To test the RLS policies offline, see `infra/README.md` (`isolation.mjs`).

---

## 4. Put the public values into the builds

**Android**: add to `local.properties` (gitignored) in the repository root:

```properties
nexcut.supabaseUrl=https://<ref>.supabase.co
nexcut.supabasePublishableKey=sb_publishable_...
nexcut.googleWebClientId=1234567890-abc.apps.googleusercontent.com
```

**Windows**: copy `windows/account.local.props.example` to `windows/account.local.props` (gitignored) and fill in the URL and publishable key.

**Website:** set `NEXCUT_SUPABASE_URL` and `NEXCUT_SUPABASE_PUBLISHABLE_KEY` as Vercel environment variables. See [WEBSITE.md](WEBSITE.md).

Rebuild. Account should now show **Sign in with Google**.

---

## 5. Check it works

- Android debug build on a phone: Settings (•••) → Account → Sign in with Google → pick an account → your email shows. Force-stop the app, reopen Settings: still signed in. Sign out, sign in again. Then Delete account → confirm, and check the user is gone in Supabase → Authentication → Users.
- Release build: same, signed with the release keystore. A `DEVELOPER_ERROR`/"No credentials" usually means the release SHA-1 client from 2c is missing.
- Windows: Account → Sign in with Google → the browser opens → after consent the tab says you can close it → the window shows your email. Close and reopen Studio, open Account: still signed in.
- Airplane mode / offline: editing, preview and export must work exactly as before.
