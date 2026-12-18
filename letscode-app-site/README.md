# Let's Code — app download page

An official app-store style download page for the Let's Code Android app, hosted on Cloudflare
Workers (worker `letscode-app`). The APK is attached as an asset on the GitHub Release `v4.2.0`
([`geethudinoyt/letscode-app`](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.2.0));
the Worker redirects `/download/LetsCode.apk` to that asset so the branded link stays stable and
the 18.0 MB binary never has to pass through Worker CPU limits. The page is self-contained for
sharing by email — it does not link to any organizer dashboard or control panel.

**Live:** https://letscode-app.djalokyt27.workers.dev

## Endpoints

| Path | Behaviour |
| --- | --- |
| `/` | Download page (`public/index.html`) with hero, facts strip, screenshots, About, What's new, Data safety, install guide, download panel and FAQ |
| `/download/LetsCode.apk` | `302` → GitHub Release APK (`LetsCode-v4.2.0.apk`, 18,866,016 bytes, SHA-256 in `src/index.js`) |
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
`content-disposition: attachment; filename=LetsCode-v4.2.0.apk`.

## Design (v4.2.0 — official store style)

- Calm light palette: warm off-white page (`#f3f5ef`), white cards, deep green brand (`#0e6b4f`), lime highlight (`#c9f73a`) carried over from the app; Space Grotesk + JetBrains Mono; local fonts only, no external CDNs.
- Store header with brand mark, section nav, sticky border/shadow on scroll and a compact Download APK button.
- Product card: breadcrumb, 104px app icon lockup, title, developer/license line, highlight chips (NO ADS, NO ACCOUNT, ANDROID 8.0+, WORKS OFFLINE*), tagline, primary **Download APK** + **View screenshots** actions, install note, and a single phone showcase with two floating cards. A 4-cell facts strip sits below.
- Screenshot carousel uses real UI 2.0 emulator captures (Home, Hackathon HQ, Plan, Settings, Submission Pack, Pitch coach, Idea → MVP, Team Finder, Panic mode, General AI, Calls, Permissions) with working prev/next arrows and disabled states; horizontal touch scroll on phones.
- About section: prose card, 2-column feature cards, "How it works" 3-step band and a sticky App information card with version, updated date, size, requirements, architecture, package, license, price, SHA-256 box with Copy button and source links.
- What's new in 4.2.0 + Data safety cards, a dark HACKNITE 2026 spotlight band, a 3-step install guide with an ADB note and a green download panel (file, size, requirements, Download button, SHA-256 copy, bytes line), FAQ accordions and a full footer.
- Pinned-header fix reflected in the screenshots: the Help & how-to shot shows the Back arrow and title fixed above the scrolling guide.
- Responsive down to 390px with no horizontal page overflow (chips become a 2×2 grid, facts 2×2, install 1 column); focus-visible outlines, reduced-motion support, semantic landmarks, email-shareable OG/meta tags, CSP and security headers on HTML responses.
- Page JS (`public/app.js`) handles sticky header shadow, reveal-on-scroll with no-IO fallback, screenshot rail arrows, clipboard copy with fallback, non-blocking toast and download feedback.

## Files

- `src/index.js` — Worker: release metadata, download redirect, release.json, healthz, asset fetch + security headers.
- `public/index.html`, `public/styles.css`, `public/app.js` — the page.
- `public/shots/` — emulator screenshots (UI 2.0 + v4.2.0 Help & how-to).
- `public/fonts/` — Space Grotesk and JetBrains Mono TTFs.
- `public/favicon.svg`, `robots.txt`, `sitemap.xml`.
