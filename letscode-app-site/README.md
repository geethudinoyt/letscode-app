# Let's Code — app landing page

A public download landing page for the Let's Code Android app, hosted on Cloudflare Workers (worker
`letscode-app`). The APK is attached as an asset on the GitHub Release `v4.0.0`
([`geethudinoyt/letscode-app`](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.0.0));
the Worker redirects `/download/LetsCode.apk` to that asset so the branded link stays stable and
the 18.0 MB binary never has to pass through Worker CPU limits. The page is self-contained for
sharing by email — it does not link to any organizer dashboard or control panel.

**Live:** https://letscode-app.djalokyt27.workers.dev

## Endpoints

| Path | Behaviour |
| --- | --- |
| `/` | Landing page (`public/index.html`) with screenshots, features, install steps and download buttons |
| `/download/LetsCode.apk` | `302` → GitHub Release APK (`LetsCode-v4.0.0.apk`, 18,845,184 bytes, SHA-256 in `src/index.js`) |
| `/release.json` | Release metadata: version, size, SHA-256, URLs |
| `/healthz` | `{ ok: true, service, version }` |
| `/download/LetsCode.apk/` | `308` → `/download/LetsCode.apk` |

## Run / deploy

```powershell
cd D:\games\hackthonapps\letscode-app-site
# wrangler is already installed in ../letscode-worker/node_modules
..\letscode-worker\node_modules\.bin\wrangler.cmd dev
..\letscode-worker\node_modules\.bin\wrangler.cmd deploy
```

## Updating the APK

1. Bump `versionName` / `versionCode` in `../LetsCode/app/build.gradle.kts` and rebuild.
2. Upload the new APK as a release asset on GitHub (or replace the existing asset for the same tag).
3. Update `RELEASE` in `src/index.js` (version, sizeBytes, sha256, downloadUrl) and the version text / checksum in `public/index.html`.
4. Deploy the Worker and verify:

```powershell
curl.exe -sS -I https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
curl.exe -sS -L -r 0-99 -D - -o NUL https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
```

The final response should be `206 Partial Content` (or `200`) with
`content-disposition: attachment; filename=LetsCode-v4.0.0.apk`.

## Design

- Dark ink (`#08090c`) + acid lime (`#c9f73a`) + soft violet, matching the Android app.
- Local fonts copied from the app (`Space Grotesk`, `JetBrains Mono`); no external CDNs at runtime.
- Structured as a professional app listing for the HACKNITE 2026 companion: app header, short hero with three phone shots (Home, Idea → MVP, Pitch coach), four at-a-glance highlights, a swipeable screenshot gallery (Home, Hackathon HQ, Idea → MVP, realistic build options, pitch coach, panic mode, Team Finder, general AI, calls, handbook Q&A, permissions), nine feature cards (no release tags), three install steps, download card with SHA-256, one collapsible "What's new in version 4.0.0" notes box and concise HACKNITE FAQs.
- Real emulator screenshots in `public/shots/` captured from v4.0.0: Home with Ask Buddy bar + progress mirror, Hackathon HQ, Idea → MVP (AI plan with "Not from your handbook" note), realistic build options, Pitch coach + AI judge, Team Finder match at 90%, panic mode Home with 1h 7m left, plus general-AI, call captions, handbook Q&A and permission setup.
- Responsive down to small phones, keyboard focus styles, reduced-motion support, semantic HTML, email-shareable (OG tags), CSP and security headers on HTML responses.
