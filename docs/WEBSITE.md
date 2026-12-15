# Website (nexcutstudio.vercel.app)

Static pages in `site/`, built by `site/scripts/build.mjs` (Node 18+, no dependencies) into `site/dist/`.
`site/vercel.json` tells Vercel to run that build, serve `dist/`, keep the old URLs (`/mobile`, `/index`)
and send a strict Content-Security-Policy. Only `/delete-account` may run scripts (its own, same-origin)
and talk to `*.supabase.co`. No analytics, cookies, ad scripts or third-party resources.

## One config file

`site/release.config.json` holds the GitHub owner, the releases repo, the two asset file names,
the site URL, the contact email and the policies' "last updated" date.

Download buttons link to
`https://github.com/<owner>/<repo>/releases/latest/download/<asset>`. Upload the release files
under exactly those names (`NexCut-Mobile.apk`, `NexCut-Studio-Setup.exe`). The Inno Setup output
is named `NexCut-Setup-<tag>-x64.exe`, so rename it when you upload it.

## Release details

At build time the script reads `GET /repos/<owner>/<repo>/releases/latest`:
- version per app: `NexCut Mobile 1.2.3` / `NexCut Studio 1.2.3` in the release notes (the same
  convention the Android update check uses), otherwise the tag;
- size and SHA-256 from each asset (GitHub's `digest` field);
- release notes (safe Markdown subset; HTML is escaped).

The result is saved to `site/release.fallback.json`. If the API fails, the build uses that file and the
page says the details may be out of date. With no release, the buttons show "coming soon".

**The site only learns about a new release when it is rebuilt.** After publishing a release, redeploy
(Vercel → Deployments → Redeploy) or create a Vercel Deploy Hook and call it from the releases repo.

## Vercel environment variables

| Name | Value | Needed for |
|---|---|---|
| `NEXCUT_SUPABASE_URL` | `https://<ref>.supabase.co` | `/delete-account` |
| `NEXCUT_SUPABASE_PUBLISHABLE_KEY` | publishable (anon) key | `/delete-account` |
| `GITHUB_TOKEN` (optional) | fine-grained token, public read only | avoids API rate limits during builds |

The build refuses a key that looks like a secret or service role key. Without the Supabase
variables, `/delete-account` tells people to delete their account in the app or by email.

## Supabase settings for the website

- Auth → URL Configuration → Redirect URLs: `https://nexcutstudio.vercel.app/delete-account`
  (add `https://*-<team>.vercel.app/delete-account` only if you want to test on preview URLs).
- Edge Function secret `ALLOWED_ORIGINS`: `https://nexcutstudio.vercel.app` (comma-separate any extra
  origins, e.g. a preview URL while testing).

## Google OAuth consent screen URLs

- Home page: `https://nexcutstudio.vercel.app/`
- Privacy policy: `https://nexcutstudio.vercel.app/privacy`
- Terms of service: `https://nexcutstudio.vercel.app/terms`
- Account deletion: `https://nexcutstudio.vercel.app/delete-account`

## Local preview

```powershell
cd site
node scripts/build.mjs           # or --offline to skip the GitHub API
npx serve dist                   # any static server; clean URLs need .html fallback
```

## Before going live

- Replace `contactEmail` in `release.config.json` (currently a placeholder).
- Have someone qualified review `/privacy` and `/terms` for your jurisdiction.
- If you want visit counts, Vercel Web Analytics is cookieless; it is **not** enabled. Ask first.
