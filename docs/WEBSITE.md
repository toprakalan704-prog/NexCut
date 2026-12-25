# Website (nexcutstudio.vercel.app)

Static pages in `site/`, built by `site/scripts/build.mjs` (Node 18+, no dependencies) into `site/dist/`.
`site/vercel.json` tells Vercel to run that build, serve `dist/`, keep the old URLs (`/mobile`, `/index`)
and send a strict Content-Security-Policy. No page runs scripts. No analytics, cookies, ad scripts or third-party resources.

## One config file

`site/release.config.json` holds the GitHub owner, the releases repo, the two asset file names,
the site URL, the contact email and the policies' "last updated" date.

Download buttons link to the matching file on
`https://github.com/<owner>/<repo>/releases`. Upload the release files under the official names
(`Cutvia-Mobile.apk`, `Cutvia-Studio-Setup.exe`). Older public test files named
`NexCut-Mobile.apk` and `NexCut-Studio-Setup.exe` are accepted until those official names exist.
The Inno Setup output is named `Cutvia-Studio-Setup.exe`.
Keep every download on `nexcut-releases`. Do not point the site at `NexCut` releases.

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
