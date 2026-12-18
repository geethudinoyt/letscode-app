# Let's Code — app download page & update feed

The handcrafted dark download page and release feed for the Let's Code Android app, hosted on Cloudflare Workers (worker `letscode-app`). The APK is attached as an asset on the GitHub Release `v4.4.0` ([`geethudinoyt/letscode-app`](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.4.0)); the Worker redirects `/download/LetsCode.apk` to that asset so the branded link stays stable and the 18.0 MB binary never has to pass through Worker CPU limits. The page is self-contained for sharing by email — it does not link to any organizer dashboard or control panel.

**Live:** https://letscode-app.djalokyt27.workers.dev  
**Always-on mirror (GitHub Pages, served from `/docs`):** https://geethudinoyt.github.io/letscode-app/

## Endpoints

| Path | Behaviour |
| --- | --- |
| `/` | Download page (`public/index.html`) — editorial dark hero, annotated screenshot rail, AI Bridge story, bento features, auto-update release notes, install + checksum card and 12 FAQ/release details |
| `/download/LetsCode.apk` | `302` → GitHub Release APK (`LetsCode-v4.4.0.apk`, 18,889,812 bytes, SHA-256 in `src/index.js`) |
| `/release.json` | Machine-readable update feed: version, build, fileName, sizeBytes, minAndroid, sha256, downloadUrl, downloadEndpoint, releaseNotes, generatedAt |
| `/healthz` | `{ ok: true, service, version }` |
| `/download/LetsCode.apk/` | `308` → `/download/LetsCode.apk` |

The same release JSON is mirrored at `release.json` in the repository root; the Android updater falls back to `raw.githubusercontent.com/geethudinoyt/letscode-app/main/release.json` if the Worker feed is unreachable or rate-limited.

## In-app auto update (v4.4.0)

- App checks `/release.json` automatically ~1.4 s after launch and on foreground resume when the last check is 30+ minutes old; throttled, silent on failure and controllable with the **Automatic update checks** switch.
- Newer `build` → **Update available** banner on Home with version/size, live download percentage/progress bar, then **Update ready to install**; tapping opens the App update screen.
- The App update screen shows installed vs latest build, Sideload-safe release notes, Check for updates, Download update, Install update, automatic-check toggle and “How updates work”.
- Download flow: HTTPS with redirect following → private `cache/updates/*.part` → streaming SHA-256 + exact byte size check → rename; bad/partial files deleted. Then FileProvider + `ACTION_VIEW` hands the APK to Android's package installer. Missing install permission opens the one-time “Install unknown apps” page; on resume the installer opens automatically.
- `releaseNotes` in `/release.json` drives the “What's new” list in the updater UI.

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
3. Update `RELEASE` in `src/index.js` (version, build, fileName, sizeBytes, sha256, downloadUrl, releaseNotes) and the version text, file name, size and checksum in `public/index.html`. Update `RELEASE_FILE` in `public/app.js`. Update `release.json` at the repo root to match (fallback feed).
4. Deploy the Worker and verify:

```powershell
curl.exe -sS -I https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
curl.exe -sS -L -r 0-99 -D - -o NUL https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
curl.exe -sS https://letscode-app.djalokyt27.workers.dev/release.json
```

The final response should be `206 Partial Content` (or `200`) with `content-disposition: attachment; filename=LetsCode-v4.4.0.apk`; `/release.json` must include `releaseNotes`.

## Design (handcrafted dark editorial site)

- **Ambient backdrop:** fixed midnight-ink canvas, lime/violet/teal radial glows and a dot grid.
- **Editorial hero:** app head + icon, mono meta line, huge headline `Your HACKNITE,` with a lime → pale-lime → violet gradient phrase, lead mentioning AI Bridge, lime Download APK button, ghost See screenshots button, trust row (including **In-app auto update**) and version line (`4.4.0 · Build 20`).
- **Hero showcase:** large phone stage (`home.png`) surrounded by four floating explanation cards — DO THIS NEXT, **AI BRIDGE · LIVE · 127.0.0.1:8787/v1**, AI JUDGE, PANIC MODE.
- **Pro strip + How it works:** four glass highlights and the 3-step grid.
- **14-screen annotated carousel:** each card has a colored mono kicker (`01 · TODAY HOME`, `02 · CORE CONNECTOR`, …), bold title and explanatory caption; working arrows, disabled states and separate desktop/mobile hints.
- **AI Bridge split (`#bridge`):** capability check-list beside a terminal code card with cURL snippet, Copy cURL and `HTTP 200` footer, with `bridge.png` overlapping.
- **Bento feature grid:** 2 wide cards + 6 regular + full-width banner (banner mentions in-app auto update with SHA-256 verification).
- **Install + download card:** 3 steps, ADB filename `LetsCode-v4.4.0.apk`, gradient card with 4.4.0 build 20 facts, Download button, SHA-256 row with Copy and GitHub release link.
- **Release notes:** “What's new in version 4.4.0 — in-app auto update” plus 11 FAQs including “How do in-app updates work?” and checksum verification.
- Fully responsive down to 390px with no horizontal overflow; focus-visible outlines, reduced-motion support, OG/meta tags, CSP and security headers.
- Page JS (`public/app.js`) handles sticky header shadow, reveal-on-scroll, rail arrows, clipboard copy with fallback, lime toast feedback and download feedback.

## Files

- `src/index.js` — Worker: release metadata + `releaseNotes`, download redirect, `/release.json`, `/healthz`, asset fetch + security headers.
- `public/index.html`, `public/styles.css`, `public/app.js` — the page.
- `public/shots/` — dark emulator screenshots (Home, AI Bridge live, Help & how-to, Settings, etc.).
- `public/fonts/`, `public/favicon.svg`, `robots.txt`, `sitemap.xml`.
- `../release.json` (repo root) — static fallback copy of the update feed.
