# Let's Code — HackNite 2026

The official Android companion app and shared backend for **HackNite 2026** participants. The download page is a **fully static site on Cloudflare Pages** (`https://letscode-app-site.pages.dev/`, served from `docs/`) with a **GitHub Pages mirror** (`https://geethudinoyt.github.io/letscode-app/`). It uses no Worker in the download path: buttons link straight to the GitHub Release assets, `/download/LetsCode.apk` (64-bit) and `/download/LetsCode-arm32.apk` (32-bit ARM) are static 302 redirects, and the update feed is a plain `release.json` file listing both APK variants.
**MIT licensed** — free to reuse, remix and redistribute as an event template (see [`LICENSE`](LICENSE)).

> **Download page (static, Cloudflare Pages):** https://letscode-app-site.pages.dev/  
> **Mirror (GitHub Pages):** https://geethudinoyt.github.io/letscode-app/  
> **Direct APK (64-bit ARM, 18.0 MB):** https://letscode-app-site.pages.dev/download/LetsCode.apk (302 → GitHub Release asset)  
> **Direct APK (32-bit ARM, 12.7 MB, Galaxy M13 4G & similar):** https://letscode-app-site.pages.dev/download/LetsCode-arm32.apk (302 → GitHub Release asset)  
> **Static update feed:** https://letscode-app-site.pages.dev/release.json  
> **Participant handbook:** https://letscode-app-site.pages.dev/HackNite-2026-Handbook.pdf (PDF) · https://github.com/geethudinoyt/letscode-app/blob/main/HackNite-2026-Handbook.txt (TXT)  
> **Current release:** [v4.4.1 — 32-bit ARM APK for Galaxy M13 & architecture-aware auto update](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.4.1)  
> **Legacy Worker URL:** https://letscode-app.djalokyt27.workers.dev/ (retained only as a legacy mirror; Cloudflare Workers free plan is limited by total requests, so the site no longer depends on it)  
> **Organizer Control Room:** https://letscode-buddy.djalokyt27.workers.dev/

Let's Code is a native Android app (Kotlin + Jetpack Compose, Material 3) plus two Cloudflare
Workers. It answers questions from the HackNite handbook with page citations, rings participants
for kickoff/deadlines, breaks, meals and organizer announcements, works offline with an optional
on-device Gemma model, includes **Buddy Agent** that turns chat and live calls into scheduled calls
and tasks, answers questions **asynchronously** when you're offline, checks **handbook health**
and reports unanswered questions to organizers, and ships **AI Bridge** — a local
OpenAI-compatible endpoint for the app each participant is building. Version 3.0.0 adds a
**Hackathon HQ**: a Submission Pack with six live checks and a 3-minute demo timer, a 6-hour deadline
call and a “what should I do now?” coach, Team Rooms with shared checklists and nudges, a
**Get unstuck** mentor help queue, live organizer handbook publishing with Organizer FAQ addenda,
tappable citation sources, and WhatsApp-style background wake-ups backed by a 9-minute exact-alarm
watchdog so organizer messages and calls still reach the phone when the app is closed, swiped away,
locked or dozing.

Version 4.0.0 rebuilds Let's Code as a **HACKNITE 2026 companion**: the bundled handbook and default clock now match the real 24-hour online buildathon for Gen AI agents (19 Dec 2026 20:00 UTC → 20 Dec 2026 20:00 UTC); Hackathon HQ adds a time-aware **Idea → MVP** planner, **realistic build** options, **stuck triage with an error explainer**, **pitch coach with AI judge roleplay**, a **progress mirror**, and **submission panic mode** (missing checks + next 15 minutes in the final two hours); plus a **README drafter**, **Team Finder**, guided **first 30 minutes**, plain-English **event guide**, **10-minute crash courses**, **.ics calendar export** and **quiet hours**. The original AI handbook Q&A, calls, autopilot, Submission Pack and Team Rooms remain.

Version 4.1.0 is the **UI 2.0 redesign** of the HACKNITE 2026 companion: a calm Today Home with one contextual "Do this next" card, Plan split into Schedule / Checklist / Automate / Reliability tabs, master-detail Settings, a two-mode Submission Pack (Overview + Edit), a contextual 2-column Hackathon HQ grid, tabbed Pitch coach, Topic-based Event guide, circular rings and 2×2 evidence tiles in the Progress mirror, cleaner Chat citations and an expandable Docs health card. Every overlay now uses one back-arrow header and hierarchical back (tool → HQ → Home). The landing page gets a single-phone hero showcase, a bento feature grid and a "How it works" band.

Version 4.2.0 adds an **official app-store style download page** — a calm light store listing with breadcrumb, app lockup, highlight chips, facts strip, screenshot carousel with working arrows, About feature cards, What's new, Data safety, a HACKNITE 2026 spotlight, a 3-step install guide, a green download panel with SHA-256 copy button, FAQ and footer — and brings **Help & how-to** into the app: a new Settings category with a 30-second guide covering Ask Buddy, Call Buddy, Hackathon HQ, submission, handbook vs general AI, calls and quiet hours, and privacy/permissions. The first-run permission screen also uses friendlier wording that explains how to skip and change permissions later in Plan → Reliability.

Version 4.3.0 brings the **dark original vibe back to the download page** — and pushes it further. The page is a full-bleed editorial hero again: a huge lime-to-violet gradient headline, app meta and trust row, a large phone stage with **four floating explanation cards** (Do this next, **AI Bridge · LIVE**, AI judge, Panic mode), a 4-item pro strip and a 3-step How it works grid. Below: a **14-screen annotated screenshot carousel** (every card has a mono kicker, bold title and explanatory caption), a terminal-style **AI Bridge split** with a cURL snippet, live HTTP 200 footer and overlapping phone screenshot, an expanded **9-card bento feature grid** (AI Bridge first), a gradient download card with checksum copy, release notes and 10 FAQs. In the app, **AI Bridge is promoted to a highlighted APP CONNECTOR / AI Bridge card right below Do this next** on Home, with a redesigned connector screen (pinned header, live hero, copyable Base URL/key/model, test request result box, 2×2 snippet tabs, Kilo account card). Home's Ask Buddy bar becomes one calm pill, Plan's next-call description wraps in full, and Settings detail screens lose their skipped-item gap while the overview lists categories only.

Version 4.4.0 adds **in-app auto update**. The app checks the official release feed shortly after launch and when you come back after 30+ minutes (with a raw-GitHub fallback if the Worker is rate-limited), throttled and controllable with an **Automatic update checks** switch. When a newer build exists, Home shows an update banner with version, size and live download progress; tapping opens the new **App update** screen with installed vs latest pills, release notes, Check for updates, Download update and Install update. Downloads go over HTTPS to a private cache folder, are hashed with SHA-256 and checked for exact byte size, and bad/partial files are deleted. Android's own installer is always used: if "install unknown apps" is not yet allowed, the app opens the one-time permission screen and resumes the installer automatically on return. Adds `REQUEST_INSTALL_PACKAGES` and 10 new UpdateManager tests (108 total).

Version 4.4.1 adds a **separate 32-bit ARM (`armeabi-v7a`) APK** for phones that run a 32-bit Android userland even on a 64-bit chip — most notably the **Samsung Galaxy M13 4G (SM-M135F, Exynos 850)**, Galaxy A13/A04s/F13/M12 and other entry devices that reject the arm64 APK with "App not compatible". The 12.7 MB build is produced by the `release32` Gradle build type (same package name, signing key and feature set, `abiFilters = armeabi-v7a`). Auto update becomes **architecture-aware**: `release.json` now carries `variants` for `arm64-v8a` and `armeabi-v7a` (top-level fields remain arm64 for compatibility with older builds), and each APK resolves, downloads and SHA-256-verifies the asset built for its own CPU. New builds check the static feed at `letscode-app-site.pages.dev/release.json` first, with the raw-GitHub `release.json` fallback and no Worker quota in the path. The optional 2.5 GB offline Gemma model stays arm64-only: on 32-bit phones the app explains that clearly instead of failing, while cloud AI, AI Bridge and every built-in coaching tool keep working. Tests: **111 unit + Robolectric tests, 0 failures** (adds per-ABI variant resolution, missing-variant rejection, legacy-feed compatibility and variant JSON parsing).

## Download v4.4.1 core APKs

Both APKs are version **4.4.1, build 21 (versionCode 21)**, require **Android 8.0+ (minSdk 26)**, use package `com.letscode.buddy` and install side by side only with the same variant.

| Variant | File | Size | CPU ABI | SHA-256 |
| --- | --- | --- | --- | --- |
| 64-bit ARM (modern phones) | `LetsCode-v4.4.1.apk` | 18.0 MB (18,892,560 bytes) | `arm64-v8a` | `510e5e8840bb2578cace31ef0ff0f9abf8c19078a7d523437e288914a6f3c6e6` |
| 32-bit ARM (Galaxy M13 4G, A13, A04s, F13, M12) | `LetsCode-v4.4.1-arm32.apk` | 12.7 MB (13,333,560 bytes) | `armeabi-v7a` | `dc41403466c26abc26cd9b190f440326e028ee3c33daa3a96d8846244c5f635f` |

Both files are attached to the [v4.4.1 GitHub Release](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.4.1). Install directly from the download page, or:

```powershell
adb install -r LetsCode-v4.4.1.apk        # 64-bit ARM phone (or arm64 emulator)
adb install -r LetsCode-v4.4.1-arm32.apk  # 32-bit ARM phone such as Galaxy M13 4G
```

### Which APK does my phone need?

- **Most modern Android phones (2018+ flagship/mid-range)** run a 64-bit userland → install the 18.0 MB `LetsCode-v4.4.1.apk` (`arm64-v8a`).
- **Samsung Galaxy M13 4G (SM-M135F / Exynos 850), Galaxy A13, A04s, F13, M12 and other 32-bit-only phones** → install the 12.7 MB `LetsCode-v4.4.1-arm32.apk` (`armeabi-v7a`). If the phone rejects the main APK with "App not compatible" / "not installed", it needs this 32-bit APK.
- **Galaxy M13 5G (Dimensity 700)** has a 64-bit userland and uses the arm64 APK. Only Intel/AMD x86 Android tablets and emulators are unsupported by both release APKs; use the all-ABI debug build for emulators.
- Both APKs share the same package name, so switching from the arm64 build to the arm32 build on a 32-bit phone requires uninstalling the old APK once; after that, auto update keeps the correct architecture automatically.

### Why is the core APK so much smaller?

- **No model weights are bundled** — and never were: the optional on-device Gemma 4 E2B model is a
  2.5 GB download inside the app that participants can skip completely. Buddy Agent, reminders,
  calls, alarms, the autopilot and handbook health all work without it; handbook Q&A uses the free
  cloud Worker when online.
- **One model runtime instead of two** — the MediaPipe runtime (used only by the old Qwen 0.5B Lite
  fallback) was removed; the modern LiteRT-LM runtime for Gemma stays in the arm64 APK.
- **R8 minified + resource-shrunk release build**, signed for direct install (the debug build is
  ~56 MB of unminified code and resources).
- **One ABI per release APK** with **compressed native libraries**: the arm64 APK ships only
  `arm64-v8a`; the arm32 APK ships only `armeabi-v7a` (12.7 MB, with no `liblitertlm_jni.so`, because
  the optional offline Gemma model needs 64-bit and is disabled with a clear message on 32-bit phones).

The debug/emulator build (all ABIs) is still available for development and tests.

## Features

- **Two ARM release APKs + architecture-aware auto update (v4.4.1)** — separate signed `arm64-v8a` (18.0 MB) and `armeabi-v7a` (12.7 MB) builds; `release.json` `variants` map for both ABIs; `UpdateManager` selects the matching variant from `BuildConfig.APK_ABI`, verifies its own SHA-256/size and falls back to legacy single-APK feeds when `variants` is absent; static Pages feed `letscode-app-site.pages.dev/release.json` with raw-GitHub fallback.
- **32-bit safety guard (v4.4.1)** — `LlmEngine` and `ModelManager` check `Build.SUPPORTED_ABIS` for `arm64-v8a` before loading or downloading the optional Gemma model, so the 32-bit APK starts cleanly and shows a plain "needs a 64-bit phone" message instead of hitting a missing native library; cloud AI, AI Bridge and all built-in tools remain available.
- **v4.4.1 tests** — 111 unit + Robolectric tests, 0 failures; new `UpdateManagerTest` cases cover selecting the arm32 variant, arm64 variant, rejecting a variant feed without the device ABI, keeping legacy feeds working, and parsing per-ABI variants from JSON.
- **Static dual-APK download site (v4.4.1)** — Cloudflare Pages (`docs/`) and GitHub Pages mirror show two download cards (18.0 MB ARM64 + 12.7 MB 32-bit ARM) with separate SHA-256 copy buttons, Galaxy M13 compatibility FAQ, 13 FAQs total, release notes, direct GitHub Release buttons and static 302 redirects for both APKs (legacy Worker URL retained only as a fallback mirror).
- **In-app auto update (v4.4.0)** — automatic background checks on launch/resume (30-min throttle, toggle in App update, static Pages feed + raw GitHub `release.json` fallback), Home update banner with live progress, dedicated App update screen with installed/latest pills and feed release notes, HTTPS download with SHA-256 + byte-size verification and `.part` cleanup, then Android's package installer via FileProvider with automatic resume after the one-time install-permission page.
- **Update test coverage (v4.4.0)** — 10 UpdateManager tests (feed parsing, build comparison, path-safe file names, verified download + progress, checksum mismatch cleanup, incomplete file, HTTP errors, HTTPS enforcement, size formatting) and the UiSmokeTest App update screen walkthrough — 108 tests at v4.4.0, 111 at v4.4.1, 0 failures.
- **AI Bridge front and center (v4.3.0)** — highlighted APP CONNECTOR / AI Bridge card directly below Do this next on Home with live/guest/setup status, endpoint chip and one-tap open; redesigned connector screen with pinned header, live hero, copyable Base URL/key/model, test-request result box, 3-step guide, 2×2 snippet tabs, Kilo account card and notes. Verified end to end on the emulator (GET /v1/models, POST /v1/chat/completions → “bridge ok”, in-app HTTP 200).
- **Old-vibe handcrafted site + UI polish (v4.3.0)** — full-bleed hero with gradient headline and four floating insight cards, 4-item pro strip, How it works grid, 14 annotated screenshot cards (kicker + title + explanation), AI Bridge terminal split with code snippet and overlapping phone shot, expanded bento feature grid, gradient download card with checksum, 10 FAQs and release notes; Home Ask Buddy single pill; Plan next-call description wraps in full; Settings overview shows only categories and detail screens lose skipped-item spacing; pinned Back arrows stay put.
- **Help & how-to + friendlier permissions + app-store style site (v4.2.0)** — Settings → Help & how-to opens a 30-second guide and plain-language cards for Ask Buddy, Call Buddy, Hackathon HQ, submission, handbook vs general AI, calls/quiet hours, where everything lives, and privacy/offline use/permissions; the first-run permission screen now says "Almost done — Let Buddy reach you" and explains skipping for now; the download site is a calm, light official-store layout with facts strip, screenshot carousel, feature cards, What's new, Data safety, HACKNITE spotlight, install steps, checksum panel and FAQ.
- **Pinned Back arrows (v4.2.0)** — Settings keeps its header pinned in overview and every focused detail screen (Profile & event, Alerts & cloud AI, Offline brain, Voice & calls, Appearance, Help & how-to, About Let's Code); CoachScaffold keeps the title and Back arrow pinned on Hackathon HQ, all coaches, Submission Pack, Team Finder, Event guide and Crash courses while only the content scrolls. The Help guide smoke test scrolls to its privacy card and returns through the pinned Back arrow.
- **App-store style webpage (v4.2.0)** — breadcrumb, app icon lockup, developer line, highlight chips, 4-cell facts strip, primary Download APK button, screenshot rail with working prev/next arrows, About feature cards + "How it works", What's new in 4.2.0, Data safety, HACKNITE 2026 spotlight, 3-step install guide + ADB note, download panel with SHA-256 copy, FAQ and footer; responsive down to 390px with no page overflow.
- **UI 2.0 — Today Home (v4.1.0)** — one contextual Focus card computed from the clock, short Ask Buddy bar, four action tiles, two Up-next calls, a progress-ring strip, handbook row, compact Action plan preview and a collapsed Connections card. Autopilot + test tools moved to Plan → Automate.
- **UI 2.0 — tabbed Plan, master-detail Settings & two-mode Submission Pack (v4.1.0)** — Plan tabs Schedule / Checklist / Automate / Reliability; Settings overview (Profile & event, Alerts & cloud AI, Offline brain, Voice & calls, Appearance, About) opening focused detail screens; Submission Pack Overview (ring, missing checks only, passed checks tucked away, demo timer) + Edit pack; README drafter shortcut.
- **UI 2.0 — HQ grid, coach polish & landing refresh (v4.1.0)** — 2-column HQ tool tiles; auto-revealing result cards with Built-in / AI badge + Copy; Pitch pack / Practice tabs; Progress ring + 2×2 evidence tiles; Panic CTA above next-15 steps; Event guide topic chips + timeline; cleaner Chat header and single Sources row; expandable Docs health card; onboarding Solo/Team + experience cards; single-phone hero showcase, bento features and How-it-works band on the landing page.
- **HACKNITE 2026 handbook + clock (v4.0.0)** — the bundled handbook is the official 24-hour buildathon handbook (kickoff Sat 19 Dec 20:00 UTC, submission Sun 20 Dec 20:00 UTC, Solo/Team up to 4, freewill problem, checkpoints, judging, $10 CommandCode prize, disqualification, contacts). Existing HackNite installs migrate once to the real window; autopilot schedules Checkpoint 1 (+3h), Checkpoint 2 (+6h), halfway (+12h) and final hour (deadline −1h).
- **First-timer survival coach (v4.0.0)** — Idea → scoped MVP, "what can I realistically build?" (3 scoped options), "I'm stuck" triage (error explainer / scope cut / confidence check), pitch coach + AI judge roleplay, progress mirror, submission panic mode (final 2h) with next-15-minute plan, and README + 100-word description drafter.
- **Team Finder, first 30 minutes, guide & crash courses (v4.0.0)** — Worker-backed opt-in Team Finder with ranked matches, icebreakers, role split and "Say hello" notifications; adaptive first-30 checklist; event guide; just-in-time 10-minute crash courses with offline fallbacks.
- **Calendar export, quiet hours & expanded Submission Pack (v4.0.0)** — RFC 5545 .ics export; quiet hours suppress non-urgent calls but never deadlines/checkpoints/organizer calls; 8 submission checks for repo + demo + build note + problem statement + README.
- **General AI answers + live call captions + calls without a handbook (v3.1.x)** — general answers end with "Not from your handbook — this is a general AI answer." (calls: "This is not from your handbook."), calls/briefings work with or without a handbook, live "YOU'RE SAYING" captions, on-device speech recognizer fallback, first-run permission walkthrough, custom ringtone + chime.
- **Ask Buddy from Home, copy answers, share transcript/app (v3.2.0)** — Ask Buddy bar on Home, Copy action on answers, Share transcript on the call summary, Share Let's Code in Settings.
- **Hackathon HQ, Submission Pack, Team Rooms, Get unstuck, organizer handbook updates, AI Bridge (v3.0.0)** — structured mentor queue, team rooms with shared checklist and nudges, live organizer handbook/FAQ sync, WhatsApp-style wake-ups, tappable citation sources, local OpenAI-compatible AI Bridge.
- **HACKNITE 2026 handbook + clock (v4.0.0)** — the bundled handbook is the official 24-hour buildathon handbook (kickoff Sat 19 Dec 20:00 UTC, submission Sun 20 Dec 20:00 UTC, Solo/Team up to 4, freewill problem, checkpoints, judging, $10 CommandCode prize, disqualification, contacts). Existing HackNite installs migrate once to the real window; autopilot schedules Checkpoint 1 (+3h), Checkpoint 2 (+6h), halfway (+12h) and final hour (deadline −1h).
- **First-timer survival coach (v4.0.0)** — Idea → scoped MVP (pitch, timed plan, cut list, if-demo-breaks), "what can I realistically build?" (3 scoped options), "I'm stuck" triage (error explainer / scope cut / confidence check), pitch coach + AI judge roleplay, progress mirror, submission panic mode (final 2h) with next-15-minute plan, and README + 100-word description drafter.
- **Team Finder, first 30 minutes, guide & crash courses (v4.0.0)** — Worker-backed opt-in Team Finder with ranked matches, icebreakers, role split and "Say hello" notifications; onboarding step for Solo/Team, team size and experience seeding an adaptive first-30 checklist; plain-English event guide; just-in-time 10-minute crash courses with offline fallbacks.
- **Calendar export, quiet hours & expanded Submission Pack (v4.0.0)** — RFC 5545 .ics export for upcoming calls; quiet hours (default 11 PM–7 AM) suppress non-urgent calls but never deadlines/checkpoints/organizer calls; 8 submission checks (title + ≤100-word description, testable problem, repo, demo, short build note, run instructions, README, judge-open links).
- **General AI answers + live call captions + calls without a handbook (v3.1.x)** — general answers end with "Not from your handbook — this is a general AI answer." (calls: "This is not from your handbook."), calls/briefings work with or without a handbook, live "YOU'RE SAYING" captions, on-device speech recognizer fallback, first-run permission walkthrough, custom ringtone + chime.
- **Ask Buddy from Home, copy answers, share transcript/app (v3.2.0)** — Ask Buddy bar on Home, Copy action on answers, Share transcript on the call summary, Share Let's Code in Settings.
- **Hackathon HQ, Submission Pack, Team Rooms, Get unstuck, organizer handbook updates, AI Bridge (v3.0.0)** — structured mentor queue, team rooms with shared checklist and nudges, live organizer handbook/FAQ sync, WhatsApp-style wake-ups, tappable citation sources, local OpenAI-compatible AI Bridge.
- **Ask Buddy from Home (v3.2.0)** — a one-line `Ask Buddy anything — e.g. what is HTML?` bar under the Home greeting sends any question straight to Chat (with or without a handbook) and answers immediately.
- **Copy answers, share transcripts & the app (v3.2.0)** — finished Chat answers have a one-tap Copy action; the call-ended summary shares the full YOU/BUDDY transcript; Settings → About has Share Let's Code with the download link.
- **Professional app listing page (v3.2.0)** — the download site was rebuilt from a version-heavy changelog into a clean app landing page: app header, short hero, swipeable screenshot gallery, nine feature cards, three install steps, download card with SHA-256, one collapsible "What's new in version 3.2.0" box and concise FAQs.
- **"Not from your handbook" note & handbook-free calls (v3.1.1)** — general answers end with an italic "Not from your handbook — this is a general AI answer." line; on calls Buddy says "This is not from your handbook." out loud. Calls greet and brief naturally without a handbook; speech recognition falls back to the on-device recogniser, recovers a stuck recogniser and replies faster.
- **General AI answers (local model first), live call captions, first-run permissions, custom ringtone & calm Home (v3.1.0)** — ask basic or general questions in Chat/calls/background offline or online; a live "YOU'RE SAYING" strip on calls; one permission walkthrough on first launch; bundled musical ringtone + message chime; clean single-column Home.
- **Hackathon HQ (v3.0.0)** — Submission Pack with six live checks and a 3-minute demo timer, Team Rooms, Get unstuck mentor queue, live organizer handbook updates/FAQ addenda, WhatsApp-style wake-ups and tappable citation sources.
- **"Not from your handbook" note on every general answer (v3.1.1)** — general AI answers in Chat and async notifications end with an italic final line `Not from your handbook — this is a general AI answer.`; on live calls the spoken and captioned answer ends with `This is not from your handbook.` so TTS reads it out loud. Handbook-cited answers don't get the note; the note is never duplicated.
- **Calls are first-class, with or without a handbook (v3.1.1)** — Buddy never says "I have no handbook": call greetings say "I can help with your hackathon or any question you have", built-in call briefings run with or without a handbook, and the call subtitle is "Ask anything — handbook or general". Speech recognition falls back to the phone's on-device recogniser after online errors, recreates a stuck/busy recogniser, uses shorter end-of-speech timings for faster replies, and keeps the live "YOU'RE SAYING" captions + transcript working. Queued async questions whose handbook was removed fall back to a general answer instead of failing.
- **Handbook included:** published HackNite 2026 Handbook + Organizer FAQ auto-syncs on install; `HackNite-2026-Handbook.txt` is exported alongside the APK for offline reading.
- **General AI answers (on-device model first, v3.1.0)** — basic and general questions ("what is HTML?", "explain APIs", brainstorming) are answered in Chat, on live calls and in the background queue, preferring the optional Gemma 4 E2B model when installed and cloud AI otherwise; handbook Q&A keeps page citations and falls back to a general answer when the handbook doesn't cover a question.
- **Live call captions & calmer Home (v3.1.0)** — live "YOU'RE SAYING" strip while listening, captioned Buddy replies, transcript saved; first-run permission walkthrough; custom musical ringtone + message chime; clean single-column Home.
- **Ask anything — general AI with on-device model first (v3.1.0)** — basic and general questions (“what is HTML?”, “explain APIs”, brainstorming) are answered in Chat, on live call and in the background queue. When the optional Gemma 4 E2B model is installed, general questions use the **on-device model first** (private, offline); cloud AI is the fallback. Answers are labelled *General answer* and never fake page citations. If a handbook question isn't covered, Buddy records the gap for organizers and still answers it generally instead of saying “I couldn't find it”. Chat shows general starter chips when no handbook is loaded and renders fenced code blocks.
- **Live call captions — see what you're saying (v3.1.0)** — while Buddy listens on a call, a live **“YOU'RE SAYING”** strip shows your interim speech as it is recognised (hidden while muted), final YOU / BUDDY turns and streaming replies are captioned, and the conversation is saved to Call history. When speech recognition isn't available the Type box opens automatically and typed words show the same way.
- **First-run permission walkthrough (v3.1.0)** — right after onboarding a single calm screen lists Notifications, Microphone, Exact alarms, Full-screen calls and Unrestricted battery with live ALLOWED / ALLOW status. **Allow all permissions** chains the system dialogs and settings pages; rows can be granted individually and **Continue to app** always works. You can revisit everything in Plan → Reliability check.
- **Custom ringtone + soft message chime (v3.1.0)** — bundled `buddy_ringtone.ogg` (8-second musical arpeggio loop) and `buddy_message.ogg` (two-note bell) power incoming calls and reminders/answers (new v2 notification channels replace the old ones on upgrade).
- **Calmer Home + quieter background (v3.1.0)** — clean single-column Home with a large countdown, three quick actions, Up next, Hackathon HQ, Buddy Agent, compact service rows and softer backdrop glows/dots; Submission Pack adds a native Share button.
- **WhatsApp-style background wake-ups (v3.0.0)** — a foreground WebSocket link plus a 9-minute exact-alarm watchdog (`RoomWatchdog` / `RoomWatchReceiver`) that reconciles over HTTP, delivers queued items and revives the link; a 20-second quick check when the app is swiped from recents; `stopWithTask=false`; wake locks held while pushed items post so heads-up notifications and full-screen calls land after Doze; 45 s resync while connected; boot/update re-arm via `BootReceiver`; 15-minute WorkManager fallback; offline catch-up on reconnect; per-phone delivery receipts. Home shows a reliability banner and **Plan → Reliability check** includes an **Unrestricted battery** row.
- **Submission Pack, 6-hour call & "what should I do now?" coach (v3.0.0)** — Home → Hackathon HQ → Submission Pack holds title, description (live word count, 100-word limit), repository link, demo video link, build/run instructions, README four-section confirmation and judge-access confirmation. Six live checks, readiness %, copy-ready portal text, a 3-minute demo timer and auto-save. A new call rings six hours before the deadline, and asking Buddy "what should I do now?" / "what should I do next?" / "coach me" returns **Do this next** + **Why now**.
- **Team Rooms (v3.0.0)** — create a room or join with a 6-character code: shared checklist with done-by names, status + note, online dots and one-tap nudges delivered as Buddy notifications. State lives on the Worker.
- **Get unstuck mentor queue (v3.0.0)** — send a structured help request (blocker, what you tried, optional link) to the organizer queue; the answer arrives as a high-priority notification and appears under your requests.
- **Organizer handbook publishing + FAQ addenda (v3.0.0)** — organizers paste an updated handbook on the dashboard; phones fetch, re-index and update the organizer handbook in place automatically (push + join signature). Answering a reported gap inline publishes an Organizer FAQ addendum that every phone indexes and cites. Tap any citation pill (`p.3`) to read the exact handbook passage behind an answer.
- **Wi-Fi-only optional model download (v3.0.0)** — the 2.5 GB Gemma 4 E2B download waits for Wi-Fi by default (toggle in Settings).
- **Buddy Agent in Chat and live calls** — built-in deterministic natural-language agent, no
  model or handbook required. It schedules full-screen Buddy calls from sentences like
  “Remind me in 25 minutes to push my branch”, “Wake me up at 7:30 am”, “Call me at 4 pm to
  review the demo” (one-shot or daily), “Break in 45 minutes”, “Break every 90 minutes”,
  “Take a 10-minute break” and “Start a 50-minute focus session” / “Pomodoro”. It also manages
  checklist tasks (“Add task: record the demo video”, “My tasks”, “Mark demo video as done”),
  answers “What's next?” and “How long until the deadline?”, and cancels reminders
  (“Cancel my next reminder”, “Cancel my breaks”, “Cancel all my reminders”,
  “Cancel my hackathon plan”). The same agent runs on spoken or typed input during a live
  call and confirms out loud.
- **Hackathon Autopilot (on by default)** — from just your kickoff and deadline it
  auto-schedules stretch & hydration breaks (10:00, 16:00, 22:00 local), breakfast (08:10),
  lunch, dinner, midnight fuel, and milestone calls (team check-in, mid-sprint checkpoint,
  working draft, feature freeze, 3-minute demo video). Collision-aware and limited to the
  event window. Toggle or delete any planned call in **Plan → Scheduled calls**; deletions
  stick until an explicit **Rebuild plan** / “Plan my hackathon”. A **Buddy Agent** card on
  Home shows the autopilot status with one-tap **Rebuild hackathon plan**, **Focus 50 min**
  and **Break in 30m**.
- **Time-zone-aware scheduling (v2.9.0)** — a global, remote hackathon needs wall-clock plans to
  follow the right zone. **Settings → Time zone** lets each participant either *follow the phone*
  (default; updates automatically when travelling) or *pin* any IANA zone (searchable picker,
  common event zones first). Breaks, meals, morning/event-day briefs, the autopilot, date/time
  pickers, displayed times and agent time parsing (“wake me at 7 am”) all use the effective zone;
  changing it regenerates wall-clock schedules and re-arms alarms, and `BootReceiver` re-plans on
  `TIMEZONE_CHANGED`/`TIME_SET`. Home and Plan show the active zone.
- **Async Q&A (v2.9.0)** — when a handbook question can't be answered right now (offline and no
  on-device model installed, or the cloud Worker is unreachable), it is **queued instead of
  failing**: a WorkManager worker (`AsyncAnswerWorker`) answers it as soon as a connection or the
  optional offline model is available, appends the cited answer to the chat thread, marks it
  answered and posts a high-priority **“Buddy answered your question”** notification. Chat shows
  live *“Answering in the background”* cards, failed ones offer **Retry / Dismiss**, and pending
  questions resume after app restarts or when a model finishes downloading (`AsyncAnswerRunner`
  is unit-tested with fake engines).
- **Handbook health + support-load loop (v2.9.0)** — an offline analyzer checks the active handbook
  against nine must-have topics (dates & deadlines, what to submit, teams & eligibility, judging
  criteria, tracks & prizes, agenda & mentorship, rules & integrity, venue/food/wellbeing, support
  & contacts). **Docs** shows the score, missing topics with hints and **Import updated handbook**;
  Home's Active handbook card shows the badge and gaps. Answers where Buddy honestly says it
  couldn't find something (no citations) are recorded as deduplicated **handbook gaps**, shown in
  Docs (“Questions the handbook didn't answer”) and uploaded to the organizer **Control Room**
  (`POST /api/room/gaps`), where the new **Handbook gaps** card lists each question with its ask
  count and lets organizers mark it resolved or clear all after updating the handbook.
- **Participant-only edition** — every profile is locked to Participant. No organizer/admin
  controls, dashboard links, Worker URL field, role picker, sync/test buttons or Website button
  exist in the APK. Old profiles migrate automatically.
- **HackNite 2026** — event name updated across the app, onboarding, sample handbook, tests,
  download page and organizer control panel. Old `HackNova 2026` profiles migrate to HackNite.
- **Handbook Q&A with page citations** — import PDF/TXT/MD, chunk + index locally in SQLite,
  retrieve the best passages, and answer with `[p.N]` citations using cloud Workers AI or the
  optional on-device Gemma model.
- **Calls that feel like calls** — full-screen incoming calls over the lock screen with
  Answer/Decline, an ongoing-call notification with live timer + **Hang up**, grouped WhatsApp-style
  reminders with summary + **Mark as read**, and missed-call cards with **Call back**.
- **Voice + typed call input** — microphone permission is requested automatically when a call
  starts. Speech recognition uses the phone language and allows the online recognizer. When speech
  recognition is unavailable or typing is preferred, the Type box opens with the keyboard; Buddy
  answers out loud and the keyboard returns for the next question. Keyboard Send also submits.
- **AI Bridge for participants' apps** — `http://127.0.0.1:8787/v1`, model `kilo-auto/free`,
  protected by a per-install local key. Copy-paste agent prompt, cURL, JavaScript and ADB snippets
  are built into the app. Sign in with your own Kilo account via OAuth 2.1 device flow, or use
  guest mode on Kilo's anonymous free route.
- **Control Room backend** — the organizer dashboard at https://letscode-buddy.djalokyt27.workers.dev/ runs on a Cloudflare Worker, with a Durable
  Object room and WebSocket push (~1 s delivery) to every connected phone, plus cloud LLM and neural
  voice, handbook-gap reporting and delivery receipts. The dashboard URL is intentionally not linked from participant surfaces.
- **Optional offline mode** — no model is bundled and none is required. Participants who want
  answers without a connection can download **Gemma 4 E2B (LiteRT-LM, 2.5 GB)** once from
  Home/Settings; Cloudflare Workers AI is used when online and cloud AI stays the fallback-free
  default for everyone else.

## Repository layout

```text
LetsCode/                 Android app (Kotlin, Jetpack Compose, Gradle)
  app/src/main/           UI, AI engine, agent, async worker, calls, speech, Room DB, AI Bridge
  app/src/test/           Unit + Robolectric integration/UI tests
  app/build.gradle.kts    Application config, dependencies, release/core packaging, versioning
letscode-worker/          Cloudflare Worker: Control Room dashboard, Durable Object room,
                          WebSocket push, Workers AI answers/TTS, handbook gaps, OAuth metadata
letscode-app-site/        Cloudflare Worker: public download landing page + APK redirect
LICENSE                   MIT License — reuse and redistribute freely as an event template
THIRD_PARTY_NOTICES.md    Attribution summary for bundled libraries, fonts, models and services
```

## Build & test the Android app

Requirements: JDK 17–21, Android SDK platform 36 + build-tools 36 (or Android Studio). Gradle
wrapper `gradle-8.14.3` is included.

```powershell
cd LetsCode
# local.properties should point at your Android SDK (not committed)
./gradlew :app:testDebugUnitTest          # 111 unit + Robolectric tests
./gradlew :app:assembleDebug              # dev/emulator APK (all ABIs)
./gradlew :app:assembleRelease            # 64-bit ARM release APK (arm64-v8a, R8, signed with debug key)
./gradlew :app:assembleRelease32          # 32-bit ARM release APK (armeabi-v7a, R8, signed with debug key)
```

Outputs: `LetsCode/app/build/outputs/apk/debug/app-debug.apk`,
`LetsCode/app/build/outputs/apk/release/app-release.apk` (publish as `LetsCode-v4.4.1.apk`) and
`LetsCode/app/build/outputs/apk/release32/app-release32.apk` (publish as `LetsCode-v4.4.1-arm32.apk`).

Tests cover the handbook/chunker/prompt pipeline, schedules, text guard, AI Bridge loopback server,
grouped/ongoing/missed-call notifications, the Buddy Agent parser (50+ phrasings), the autopilot
timeline generator, the agent lifecycle in chat/calls, time-zone offsets/sanitization and
zone-aware plan regeneration, the handbook health analyzer, async Q&A processing (answer, gap
recording, retry, failure), and Robolectric UI/integration flows. Current result:
**111 tests, 0 failures**.

## Deploy the Workers

Both Workers use Wrangler. Authenticate once with `npx wrangler login` or `CLOUDFLARE_API_TOKEN`.

### Control Room Worker (`letscode-worker`)

```powershell
cd letscode-worker
npm install
npx wrangler deploy
```

Bindings in `wrangler.jsonc`: Workers AI (`AI`), Durable Objects (`INBOX`, `ROOM`) and static
assets. It serves the organizer dashboard, `/api/room/*` push/ack/telemetry endpoints, handbook gaps
(`POST /api/room/gaps`, `POST /api/room/gaps/delete`, surfaced in `GET /api/room`), cloud
answers/TTS, and `/api/oauth/client.json` (Kilo OAuth Client ID Metadata Document). No provider
secrets are stored in the repo.

### Download site Worker (`letscode-app-site`)

```powershell
cd letscode-app-site
npm install
npx wrangler deploy
```

Live at https://letscode-app.djalokyt27.workers.dev/ (legacy mirror only — the primary download site is the static Cloudflare Pages site at https://letscode-app-site.pages.dev/, served from `docs/`). The Worker serves the landing page and redirects `/download/LetsCode.apk` and `/download/LetsCode-arm32.apk` to the matching GitHub Release APK assets (APKs are too large for Cloudflare's 25 MiB per-asset limit). Update `RELEASE` in `src/index.js` and the version/checksum text in `public/index.html` when publishing a new APK.

The primary static site is built from `letscode-app-site/public/` into `docs/`; buttons link straight to GitHub Release assets, `docs/_redirects` provides `/download/LetsCode.apk` (arm64) and `/download/LetsCode-arm32.apk` (arm32) 302 redirects for Cloudflare Pages, and `docs/release.json` is the static update feed.

## Publishing a release

1. Bump `versionCode` / `versionName` in `LetsCode/app/build.gradle.kts`, set `APK_ABI` for the default (`arm64-v8a`) release, keep `release32` overriding it to `armeabi-v7a`, rebuild and run tests.
2. Build both lightweight release APKs with `./gradlew :app:assembleRelease :app:assembleRelease32` (signed with the debug key for direct install) and verify each APK's ABI (`aapt2 dump badging` → `native-code`), size and SHA-256.
3. Create a GitHub Release and upload both assets: `LetsCode-vX.Y.Z.apk` (arm64) and `LetsCode-vX.Y.Z-arm32.apk` (arm32).
4. Update `release.json` (`fileName`/`sizeBytes`/`sha256`/`downloadUrl` at top level for arm64 plus both entries under `variants`), then update `letscode-app-site/public/index.html`, `public/app.js`, `src/index.js` and rebuild/deploy `docs/` to Cloudflare Pages and push the repo so GitHub Pages updates. If you use the legacy Worker, deploy it too.
5. Verify the branded download redirects (`/download/LetsCode.apk` and `/download/LetsCode-arm32.apk`) reach the correct assets, `/release.json` lists both variants, and each full downloaded file matches its published SHA-256.

## License

Let's Code is released under the **MIT License** — see [`LICENSE`](LICENSE). You can use it for your
own hackathon, fork it, rebrand it, redistribute it and build on it commercially, provided the
copyright notice and permission notice are included. Third-party libraries, fonts, model weights
and services are listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md); the Gemma weights are
an optional download and remain under Google's Gemma Terms of Use.

## Privacy, safety and attribution

- Documents, chats and call transcripts are stored in the app's private storage. No account, ads or
  analytics inside the app.
- Agent commands (reminders, breaks, focus sessions, tasks, autopilot) and handbook health checks
  are processed entirely on the phone. Async questions are answered locally when the offline model
  is installed, or via the hackathon Worker when online.
- Cloud answers send only the retrieved handbook excerpts to the Control Room Worker. Unanswered
  question text (handbook gaps) is shared with organizers so they can improve the handbook — no
  names or device identifiers are attached to the gap text beyond the phone's room id used for
  sync. AI Bridge requests go directly from the phone to Kilo AI Gateway using the participant's
  OAuth session (or anonymous guest route).
- Free model routes may log prompts or use them for improvement — **do not send personal,
  confidential or proprietary data**.
- AI Bridge is an independent integration and is **not affiliated with or endorsed by Kilo Code /
  Anaconda**. It does not run or bundle the Kilo CLI.
- The organizer dashboard is intentionally not linked from the participant landing page or app UI.
