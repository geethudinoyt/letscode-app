# Let's Code — app download page

A dark, midnight-ink download page for the Let's Code Android app, hosted on Cloudflare Workers
(worker `letscode-app`). The APK is attached as an asset on the GitHub Release `v4.3.0`
([`geethudinoyt/letscode-app`](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.3.0));
the Worker redirects `/download/LetsCode.apk` to that asset so the branded link stays stable and
the 18.0 MB binary never has to pass through Worker CPU limits. The page is self-contained for
sharing by email — it does not link to any organizer dashboard or control panel.

**Live:** https://letscode-app.djalokyt27.workers.dev

## Endpoints

| Path | Behaviour |
| --- | --- |
| `/` | Download page (`public/index.html`) with dark hero, facts strip, 14-screenshot rail, About, What's new, Data safety, install guide, download panel and FAQ |
| `/download/LetsCode.apk` | `302` → GitHub Release APK (`LetsCode-v4.3.0.apk`, 18,869,928 bytes, SHA-256 in `src/index.js`) |
| `/release.json` | Release metadata: version, build, size, SHA-256, URLs |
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
3. Update `RELEASE` in `src/index.js` (version, build, fileName, sizeBytes, sha256, downloadUrl) and the version text, file name, size and checksum in `public/index.html`. Update `RELEASE_FILE` in `public/app.js`.
4. Deploy the Worker and verify:

```powershell
curl.exe -sS -I https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
curl.exe -sS -L -r 0-99 -D - -o NUL https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
```

The final response should be `206 Partial Content` (or `200`) with
`content-disposition: attachment; filename=LetsCode-v4.3.0.apk`.

## Design (v4.3.0 — dark original vibe, elevated)

- **Midnight ink + acid lime** carried back from the original site and matched to the app: page `#07090d`, glassy card surfaces, lime `#c9f73a`, violet `#8e7cff`, mint `#3ee0b0`, coral `#ff6b5e`, amber and sky accents; Space Grotesk + JetBrains Mono; local fonts only, no external CDNs.
- **Atmosphere:** fixed radial aurora glows (violet, lime, mint, sky), a subtle dot grid masked behind the top of the page, lime-glow brand mark, glowing buttons, glass borders and inner highlights.
- **Sticky header:** brand mark + lockup, section nav, lime Download APK pill; gains a darker glass background, border and shadow on scroll.
- **Hero:** breadcrumb, glass product card with icon lockup, kicker, two-line title with a lime-to-mint gradient on “AI Hackathon Buddy”, developer line, highlight chips, tagline featuring AI Bridge, lime Download APK button + glass View screenshots, install note, and a glowing phone stage with three floating cards — Do this next, **AI Bridge · LIVE** (OpenAI-compatible endpoint on your phone) and AI pitch judge. A 4-cell facts strip sits underneath (version 4.3.0 build 19, size 18.0 MB, compatibility, price/license).
- **Screenshot carousel:** 14 real captures in dark theme — Home, **AI Bridge connector** (live + HTTP 200 test result), Hackathon HQ, Plan, Settings, Help & how-to, Submission Pack, Pitch coach, Idea → MVP, Team Finder, Panic mode, General AI, Calls, Permissions. Working prev/next arrows with disabled states, touch scroll and snap on phones.
- **About:** prose card covering the event, clock, Ask Buddy and **AI Bridge**, 10 feature cards with colored icon tiles (AI Bridge is first), and a full-width “How it works” 3-step band (moved outside the two-column grid so the steps stay wide and readable) plus a sticky App information card with version, date, size, requirements, architecture, package, license, price, SHA-256 box with Copy, and source links.
- **What's new in 4.3.0 + Data safety:** dark glass cards; release list covers the AI Bridge promotion/redesign, UI fixes, Help & how-to and the dark site; Data safety adds “AI Bridge is local by default”.
- **HACKNITE 2026 spotlight:** deep gradient band with the six event facts, including “Connect your app” for AI Bridge.
- **Install:** three numbered steps, ADB developer note and a dark-green/lime download panel (file, size, requirements, Download button, SHA-256 copy, byte count).
- **FAQ:** nine accordion items including “What is AI Bridge and how do I use it?” and checksum verification for `LetsCode-v4.3.0.apk`; full dark footer.
- **Responsive down to 390px** with no horizontal page overflow; focus-visible lime outlines, reduced-motion support, semantic landmarks, email-shareable OG/meta tags, CSP and security headers on HTML responses.
- Page JS (`public/app.js`) handles sticky header shadow, reveal-on-scroll with no-IO fallback, screenshot rail arrows, clipboard copy with fallback, lime toast feedback and download feedback.

## Files

- `src/index.js` — Worker: release metadata, download redirect, release.json, healthz, asset fetch + security headers.
- `public/index.html`, `public/styles.css`, `public/app.js` — the page.
- `public/shots/` — emulator screenshots (Home + AI Bridge + Help & how-to refreshed for v4.3.0).
- `public/fonts/` — Space Grotesk and JetBrains Mono TTFs.
- `public/favicon.svg`, `robots.txt`, `sitemap.xml`.
