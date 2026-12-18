# Let's Code — app download page

The handcrafted dark download page for the Let's Code Android app, hosted on Cloudflare Workers
(worker `letscode-app`). The APK is attached as an asset on the GitHub Release `v4.3.0`
([`geethudinoyt/letscode-app`](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.3.0));
the Worker redirects `/download/LetsCode.apk` to that asset so the branded link stays stable and
the 18.0 MB binary never has to pass through Worker CPU limits. The page is self-contained for
sharing by email — it does not link to any organizer dashboard or control panel.

**Live:** https://letscode-app.djalokyt27.workers.dev

## Endpoints

| Path | Behaviour |
| --- | --- |
| `/` | Download page (`public/index.html`) — editorial dark hero, annotated screenshot rail, AI Bridge story, bento features, install + checksum card, release notes and FAQ |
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

## Design (v4.3.0 — old handcrafted vibe restored + elevated)

The first v4.3 dark rewrite felt like a plain boxed store page, so the old v4.1 editorial layout was restored as the base and extended with the v4.3 content and AI Bridge.

- **Ambient backdrop:** fixed midnight-ink canvas with lime, violet, coral/mint radial glows, a fixed subtle dot grid and a third deep-teal glow lower on the page.
- **Editorial hero:** app head + icon, mono meta line, huge two-line headline `Your HACKNITE,` with a lime → pale-lime → violet gradient phrase, long lead mentioning AI Bridge, lime Download APK button with size/Android subline, ghost See screenshots button, trust row and version line.
- **Hero showcase:** a large phone stage (`home.png`, dark theme with the AI Bridge card) surrounded by **four floating explanation cards** — DO THIS NEXT (lime), **AI BRIDGE · LIVE · 127.0.0.1:8787/v1** (mint, terminal-style address), AI JUDGE (violet), PANIC MODE (coral) — with gentle float animation, glow orbs and glass blur. Mobile keeps the two key cards (Do this next + AI Bridge).
- **Pro strip + How it works:** four glass highlight cards (Knows the clock, Connects your app, Coaches the scary parts, Calls & submits with you) followed by the 3-step How it works grid.
- **Annotated screenshot rail:** 14 real screens including the refreshed dark Home, **AI Bridge live with HTTP 200 result**, settings, dark Help & how-to, submission, pitch, MVP, panic and calls. Every card has a colored mono kicker (`01 · TODAY HOME`, `02 · CORE CONNECTOR`, …), a bold title and a short explanation of what the screen does. Working prev/next arrows with disabled states, a desktop hint (`14 SCREENS · SWIPE OR USE THE ARROWS`) and a mobile hint (`SWIPE TO BROWSE →`).
- **AI Bridge split story (`#bridge`):** split copy with check-list (standard OpenAI-compatible API shape, copy-ready values, test-before-you-build proof, private-by-default) beside a terminal-style code card with a real cURL snippet, a Copy cURL button and an `HTTP 200 · nvidia/nemotron-3.5-super-vl:free · mode=guest — 4` footer, with the AI Bridge phone screenshot overlapping the card.
- **Bento feature grid:** 2 wide cards (AI Bridge first with a CORE FEATURE tag, Pitch coach + AI judge), 6 regular cards (realistic build, stuck triage, progress mirror, panic mode, HACKNITE 2026, Team Finder) and a full-width banner for calls, quiet hours, Help & the full kit.
- **Install + download card:** three numbered steps + ADB snippet (`LetsCode-v4.3.0.apk`); gradient green-to-violet download card with badge, description, fact chips, 2×2 file facts, lime Download button, SHA-256 row with Copy and a GitHub release mirror line.
- **Release notes + 10 FAQs:** collapsible “What's new in 4.3.0” and FAQ details including AI Bridge, HACKNITE facts, offline/handbook, calls and quiet hours, privacy, submission, judging/prize, Team Finder and checksum verification; dark multi-column footer.
- **Responsive** down to 390px with no horizontal page overflow, readable mobile hero/cards/screenshots; focus-visible outlines, reduced-motion support, semantic landmarks, OG/meta tags, CSP and security headers.
- Page JS (`public/app.js`) handles the sticky `.site-header` shadow, reveal-on-scroll, screenshot rail arrows with disabled states, clipboard copy with fallback, lime toast feedback and download feedback.

## Files

- `src/index.js` — Worker: release metadata, download redirect, release.json, healthz, asset fetch + security headers.
- `public/index.html`, `public/styles.css`, `public/app.js` — the page.
- `public/shots/` — emulator screenshots (Home, AI Bridge, Help & how-to and Settings refreshed in dark theme for v4.3.0).
- `public/fonts/` — Space Grotesk and JetBrains Mono TTFs.
- `public/favicon.svg`, `robots.txt`, `sitemap.xml`.
