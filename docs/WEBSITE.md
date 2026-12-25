# Website (nexcutstudio.vercel.app)

Static pages in `site/`, built by `site/scripts/build.mjs` (Node 18+, no dependencies) into `site/dist/`.
`site/vercel.json` tells Vercel to run that build, serve `dist/`, keep the old URLs (`/mobile`, `/index`)
and send a strict Content-Security-Policy. No page runs scripts. No analytics, cookies, ad scripts or third-party resources.

## One config file

`site/release.config.json` holds the GitHub owner, the releases repo, the two asset file names,
the site URL, the contact email and the policies' "last updated" date.

Download buttons link to the matching file on
`https://github.com/<owner>/<repo>/releases`. Upload the release files under the official names
(`Cutvia-Mobile.apk`, `Cutvia-Studio-Setup.exe`). Old `NexCut-*` test files are
never offered: a platform without a Cutvia file shows "coming soon".
The Inno Setup output is named `Cutvia-Studio-Setup.exe`.
Keep every download on `nexcut-releases`. Do not point the site at `NexCut` releases.

The Windows installer workflow `.github/workflows/windows-installer.yml` builds that
file on `windows-latest`. Pull requests upload `Cutvia-Studio-Setup.exe` and
`SHA256SUMS.txt` as workflow artifacts. Publishing to `nexcut-releases` is opt-in:
run the workflow with **publish** enabled, or push a `studio-v*` / `studio-test-*` tag.
That upload needs repository secret `NEXCUT_RELEASES_TOKEN` or `RELEASES_TOKEN`
with contents write on `toprakalan704-prog/nexcut-releases`. Official signed
builds also need `WINDOWS_CERTIFICATE_BASE64` and `WINDOWS_CERTIFICATE_PASSWORD`
(optional `WINDOWS_TIMESTAMP_URL`). Leave those secrets unset for an unsigned
test build. Never commit certificates, passwords or keystores.
After the Windows file is on `nexcut-releases`, rebuild the site so the download
button appears.

## Release details

At build time the script reads `GET /repos/<owner>/<repo>/releases` and uses prereleases when
that is what GitHub currently publishes:

- version per app: `Cutvia Mobile 1.2.3` / `Cutvia Studio 1.2.3` in the release notes (the same
  convention the Android update check uses), otherwise the tag;
- size and SHA-256 from each asset (GitHub's `digest` field);
- release notes (safe Markdown subset; HTML is escaped).

The result is saved to `site/release.fallback.json`. If the API fails, the build uses that file and the
page says the details may be out of date. A platform with no matching public file still shows
"coming soon".

**The site only learns about a new release when it is rebuilt.** After publishing a release, redeploy
(Vercel → Deployments → Redeploy) or create a Vercel Deploy Hook and call it from the releases repo.

## Vercel environment variables

| Name | Value | Needed for |
|---|---|---|
| `NEXCUT_CONTACT_EMAIL` (optional) | a public project address, not a personal mailbox | contact line on `/privacy` and `/terms` |
| `GITHUB_TOKEN` (optional) | fine-grained token, public read only | avoids API rate limits during builds |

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
