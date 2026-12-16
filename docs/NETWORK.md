# Every network call NexCut makes

Source of truth for the privacy policy (`/privacy` on the website). Update this file in the same commit as any change that adds, removes or alters a network request.

**Never sent anywhere:** videos, audio, images, projects, drafts, thumbnails, waveforms, export settings or file names. There is no analytics, crash reporting, advertising, attribution or tracking SDK in either app.

## NexCut Mobile (Android)

The manifest requests `android.permission.INTERNET` only. `verify.ps1` fails the build if any other permission appears.

| # | When | Request | Sent | Stored |
|---|---|---|---|---|
| A1 | App start, at most once per 24 h, only if Settings → *Check for updates* is on (default **off** since 0.2.0-alpha02-rev2; a fresh install makes no request) | `GET https://api.github.com/repos/<releasesRepo>/releases/latest` | IP address and `User-Agent: NexCut-update-check` (GitHub sees these). No identifiers. | Version + release page URL in app-private prefs |
| A2 | User taps **Sign in with Google** | Google Credential Manager / Google Play services account picker | Handled on-device by Google Play services, which contacts Google to issue an ID token for the NexCut Web client ID | Nothing by NexCut |
| A3 | Right after A2 | `POST https://<ref>.supabase.co/auth/v1/token?grant_type=id_token` | Google ID token + nonce, publishable key | Supabase session (access + refresh token) in app-private storage (no backup: `allowBackup=false`) |
| A4 | While signed in, when Settings is opened and the session needs refreshing | `POST /auth/v1/token?grant_type=refresh_token` (supabase-kt may also call `GET /auth/v1/user`) | Refresh / access token | Updated session |
| A5 | **Sign out** | `POST /auth/v1/logout` | Access token | Session removed locally |
| A6 | **Delete account** (after confirmation) | `POST https://<ref>.supabase.co/functions/v1/delete-account` | Access token | Session removed locally |

The Supabase client is created only when Settings is opened, so a signed-out user who never opens Account makes no Supabase request. "View" on the update banner opens the release page in the user's browser.

## NexCut Studio (Windows)

| # | When | Request | Sent | Stored |
|---|---|---|---|---|
| W1 | **Account → Sign in with Google** | Default browser opens `https://<ref>.supabase.co/auth/v1/authorize?provider=google&…` → Google consent → redirect to `http://127.0.0.1:5368x/callback` on this PC | Normal browser traffic to Supabase and Google; the loopback request never leaves the PC | Nothing |
| W2 | Right after W1 | `POST /auth/v1/token?grant_type=pkce` | One-time code + PKCE verifier, publishable key | Refresh token, DPAPI-encrypted, `%LOCALAPPDATA%\NexCut\Studio\account.bin` |
| W3 | Opening the Account window while signed in | `POST /auth/v1/token?grant_type=refresh_token` | Refresh token | Rotated refresh token |
| W4 | **Sign out** | `POST /auth/v1/logout?scope=local` | Access token | `account.bin` deleted |
| W5 | **Delete account** (after confirmation) | `POST /functions/v1/delete-account` | Access token | `account.bin` deleted |
| W6 | **Media Hub** (user opens it and types) | Search terms to `https://html.duckduckgo.com/html/`; pages and media files from HTTPS addresses the user chooses | Search terms, IP address, standard request headers. No cookies on media downloads | Files the user explicitly saves; see `docs/BROWSER.md` |
| W7 | Media Hub only | Microsoft Edge WebView2 runtime | The runtime is part of Windows and may contact Microsoft for its own updates and safety services | Temporary InPrivate profile, cleared on close |

Studio has no automatic update check.

## What Supabase stores for a signed-in user

Supabase (our auth provider, project region chosen at setup) keeps, in its own `auth` schema:
- Google account ID, email, name and avatar URL (from Google's profile), plus created / last-sign-in timestamps.
- Session records and an auth audit log, which include **IP address and user agent** of sign-ins and token refreshes. Retention is set by Supabase; see their privacy and data-retention documentation.

NexCut's own table `public.user_preferences` (RLS: each user only their own row) exists but is not written by any current build.
Deleting the account (A6, W5 or the website) removes the user row, their identities, sessions and owned rows.

## Website

Static pages from `site/` (see [WEBSITE.md](WEBSITE.md)), shown at `/privacy`. No analytics, cookies, fonts or scripts from other sites.

| When | Request | Notes |
|---|---|---|
| Every visit | Vercel serves the pages | Vercel processes IP address and request details |
| User clicks a download button | `github.com/<owner>/nexcut-releases/releases/latest/download/<file>` | GitHub sees the IP address |
| `/delete-account` only | Browser goes to `https://<ref>.supabase.co/auth/v1/authorize` → Google → back; then `POST /auth/v1/token?grant_type=pkce` and `POST /functions/v1/delete-account` (or `/auth/v1/logout` on cancel) | PKCE verifier in `sessionStorage` until the redirect returns; tokens in memory only |
| Build time (Vercel build, not visitors) | `GET https://api.github.com/repos/<owner>/nexcut-releases/releases/latest` | Version, notes, sizes and SHA-256 digests baked into the pages |
