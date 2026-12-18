# Let's Code — static download page & update feed

The handcrafted dark download page for the Let's Code Android app, now hosted as a **fully static site** — no Worker in the download path.

- **Primary (Cloudflare Pages, static direct upload):** https://letscode-app-site.pages.dev/
- **Mirror (GitHub Pages, built from `/docs`):** https://geethudinoyt.github.io/letscode-app/
- **Direct APK (GitHub Releases):** https://github.com/geethudinoyt/letscode-app/releases/download/v4.4.0/LetsCode-v4.4.0.apk
- **Participant Handbook PDF:** https://letscode-app-site.pages.dev/HackNite-2026-Handbook.pdf (also `/handbook` → 302)
- **Static update feed:** https://letscode-app-site.pages.dev/release.json
- **Branded download:** https://letscode-app-site.pages.dev/download/LetsCode.apk → static 302 to the GitHub Release asset
- **Legacy Worker URL:** https://letscode-app.djalokyt27.workers.dev/ (kept only as a legacy mirror; Cloudflare Workers free plan counts total requests and rate-limits at its daily cap, so the site no longer depends on it)

## Why static (the 200k / 429 explanation)

Cloudflare Workers free-plan limits are **request counts**, not unique visitors: every page load, stylesheet/script/image fetch routed through a Worker, redirect, `/release.json` poll and bot/prefetch hit counts toward the daily Workers request cap. A static site avoids that completely — Cloudflare Pages serves static assets without counting Workers requests, and GitHub Pages is a second independent static host. Downloads go straight to GitHub's release asset (not proxied), and the update feed is a plain JSON file.

## Endpoints (Cloudflare Pages)

| Path | Behaviour |
| --- | --- |
| `/` | Static page (`public/index.html` mirrored to `docs/`) — editorial dark hero, annotated screenshot rail, AI Bridge story, bento features, auto-update notes, install + checksum card, 12 FAQ/release details |
| `/download/LetsCode.apk` | `302` via `_redirects` → GitHub Release asset `LetsCode-v4.4.0.apk` (18,889,812 bytes) |
| `/download` | `302` → `/download/LetsCode.apk` |
| `/HackNite-2026-Handbook.pdf` | Designed 6-page A4 Participant Handbook PDF (195,353 bytes, SHA-256 `4CA225521B23D5AF73EA26B2EB8E1715E6AD77EFDC307E97EB96D1FE80AAC49D`) |
| `/release.json` | Static release feed with `releaseNotes` and `downloadEndpoint` (`Cache-Control: no-cache` via `_headers`) |
| `/handbook` | `302` via `_redirects` → `/HackNite-2026-Handbook.pdf` |
| `/404.html` | Styled 404 page |

- `_headers` adds CSP, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, `X-Frame-Options: DENY`, `Permissions-Policy`, cache hints for assets/fonts/shots and no-cache for `release.json`.
- All links on the page point directly at the GitHub Release asset, so the GitHub Pages mirror works identically without redirects (it ignores `_redirects`/`_headers`).
- Relative asset paths (`./styles.css`, `./app.js`, `./shots/*`, `./fonts/*`) make the same `docs/` output work at both `letscode-app-site.pages.dev/` and `geethudinoyt.github.io/letscode-app/`.
- Canonical/OG URLs point at `https://letscode-app-site.pages.dev/`.

## Files

- `src/index.js`, `wrangler.jsonc` — legacy Cloudflare Worker (still present but no longer the primary site).
- `public/` — source page, CSS, JS, fonts, screenshots, favicon, `HackNite-2026-Handbook.pdf`.
- `../repo/docs/` (GitHub repo `docs/`) — the deployable static site built from `public/` with relative asset paths + direct release links + static `release.json` + `_headers` + `_redirects` + `404.html`.
- Mirror `release.json` at repo root is the raw-GitHub fallback feed used by the Android updater when a network path is unavailable.

## Deploy

### Cloudflare Pages (primary, static direct upload)

```powershell
cd D:\games\hackthonapps\tools\inspect\repo_stage_v41\docs
$env:CI = "1"
D:\games\hackthonapps\letscode-worker\node_modules\.bin\wrangler.cmd pages deploy . --project-name=letscode-app-site --branch=main --commit-dirty=true
```

Project `letscode-app-site` was created directly as a Pages project (`--force` once; do not pass `--force` on later deploys). Static Pages deployments do not consume Workers request quota.

### GitHub Pages (mirror)

Push `docs/` to `main`; Pages is enabled with source `main` / `/docs`. Builds are automatic.

### Rebuild the static output for a new release

1. Bump `versionName` / `versionCode` in `../LetsCode/app/build.gradle.kts`, build and upload the GitHub Release asset.
2. Update `release_notes`, version, file name, size and SHA-256 in `../letscode-app-site/public/index.html`, `../release.json` (repo root) and the legacy Worker `src/index.js`.
3. Run the static builder (`build_static_site_v44.mjs` in `tools/inspect`, updated with the new version/filename): it rewrites `docs/index.html` relative links + canonical/OG URLs, updates `_redirects`, copies `release.json`, fonts and shots.
4. Deploy `docs/` to Cloudflare Pages and push `docs/` to GitHub for the mirror.
5. Verify:
   - `/` and all assets 200 with relative paths
   - `/download/LetsCode.apk` 302 → the exact GitHub asset
   - downloaded asset SHA-256 matches `release.json`
   - `release.json` has `releaseNotes`, `downloadEndpoint` = Pages URL + `download/LetsCode.apk`, `siteUrl`
   - headers include CSP + nosniff; `/release.json` cache-control no-cache; unknown path gives styled 404.

## Design (handcrafted dark editorial site)

- Ambient midnight-ink canvas with lime/violet/teal glows and dot grid.
- Full-bleed editorial hero: app head/icon, mono meta line, huge `Your HACKNITE,` headline with lime→violet gradient phrase, lead mentioning AI Bridge, lime Download APK button, ghost See screenshots, trust row (including **In-app auto update**) and version line.
- Phone stage with four floating explanation cards: DO THIS NEXT, **AI BRIDGE · LIVE · 127.0.0.1:8787/v1**, AI JUDGE, PANIC MODE.
- 4-item pro strip, 3-step How it works grid.
- 14-screen annotated carousel: every card has a colored mono kicker, bold title and explanatory caption; working arrows + desktop/mobile hints.
- AI Bridge split (`#bridge`): capability check-list next to a terminal-style code card with cURL snippet, Copy cURL and `HTTP 200` footer, overlapping AI Bridge phone screenshot.
- 9-card bento feature grid (AI Bridge first, banner mentions auto update), gradient download card with 4.4.0 facts / checksum Copy / GitHub release link.
- “What's new in version 4.4.0 — in-app auto update” release notes and 11 FAQs including “How do in-app updates work?” and checksum verification.
- Responsive down to 390px with no horizontal overflow; focus-visible outlines, reduced-motion support, semantic landmarks.
- Page JS (`app.js`) handles sticky header shadow, reveal-on-scroll, rail arrows, clipboard copy with fallback, toast feedback.
