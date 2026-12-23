# Every network call Cutvia makes

Source of truth for `/privacy` on the website. Update this file in the same commit as any change that adds, removes or alters a request.

**Never sent anywhere:** videos, audio, images, exports, thumbnails or waveforms. Neither app has analytics, crash reporting, ads or tracking.

## Both apps: home cloud (off until the user enters a server address)

HTTPS only. The server is the user's own (`cloud/` in the Ozvia repository).

| When | Request | Sent |
|---|---|---|
| Connect | `GET /health` | Nothing personal |
| Sign in with email | `POST /auth/email/start`, `/auth/email/verify` | Email address, then the code |
| Sign in with Google or Microsoft | The browser opens `/auth/<provider>/start`, then `POST /auth/app` | A one-time code and its verifier. The password goes only to Google or Microsoft |
| Back up, restore, remove | `GET` and `PUT /sync` | Session token and projects: edits, titles, project names and media locations. A Windows path can include the user name |
| Delete cloud data | `DELETE /sync` | Session token |

The session is kept in app-private storage on Android and DPAPI-encrypted on Windows.

## Cutvia Mobile only

| When | Request | Sent |
|---|---|---|
| At most once a day, if the update check is on (off by default) | `GET api.github.com/repos/<releases repo>/releases/latest` | IP address and `User-Agent: Cutvia-update-check` |

`INTERNET` is the only network permission; `verify.ps1` fails the build if another appears.

## Cutvia Studio only

| When | Request | Sent |
|---|---|---|
| Media Hub | `html.duckduckgo.com` and the HTTPS addresses the user opens | Search words, IP address and standard headers. No cookies on downloads |
| Media Hub | Microsoft Edge WebView2 runtime | Microsoft's own update and safety traffic |

Studio has no automatic update check.

## Website

Static pages from `site/` with their own fonts and images; no scripts, cookies or third-party resources. Vercel sees the IP address and request details. Download buttons go to GitHub. The build itself reads the latest release from the GitHub API.
