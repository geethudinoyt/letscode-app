# Let's Code — your hackathon buddy

A native Android app (Kotlin + Jetpack Compose, Material 3) built for the "Let's Code" hackathon.

**New in v4.4.1 — a separate 32-bit ARM APK for the Samsung Galaxy M13 4G and other 32-bit phones, plus architecture-aware auto update.**

- **Two lightweight APKs, one app.** The existing 64-bit `arm64-v8a` release is joined by a separate signed, R8-minified `armeabi-v7a` APK (`./gradlew :app:assembleRelease32`, 12.7 MB). Phones that run a 32-bit Android userland even on a 64-bit chip — most notably the **Samsung Galaxy M13 4G (SM-M135F, Exynos 850)**, Galaxy A13, A04s, F13 and M12 — can now install Let's Code instead of getting “App not compatible”. The Galaxy M13 5G (Dimensity 700) uses the standard arm64 APK. Both APKs share the same package name, signing key and feature set, require Android 8.0+, and ship only their own ABI.
- **Architecture-aware auto update.** `release.json` now includes a `variants` map for `arm64-v8a` and `armeabi-v7a` (top-level fields remain arm64 so already-shipped v4.4.0 clients keep updating). `UpdateManager` resolves the variant matching `BuildConfig.APK_ABI` from the installed APK, downloads that asset, verifies its own SHA-256 and byte size, and hands it to Android's installer. Legacy feeds without `variants` still work, and a variant feed missing the device's ABI is rejected instead of downloading the wrong CPU build.
- **Static update feed first.** New builds check `https://letscode-app-site.pages.dev/release.json` first (Cloudflare Pages, no Worker quota) and fall back to the raw-GitHub `release.json`. The download page at `https://letscode-app-site.pages.dev/` is fully static, with a GitHub Pages mirror at `https://geethudinoyt.github.io/letscode-app/`.
- **Clear 32-bit note for the optional offline model.** The optional 2.5 GB Gemma 4 E2B model uses LiteRT-LM native libraries shipped only in the arm64 APK. On 32-bit phones `LlmEngine` and `ModelManager` now detect the missing arm64 ABI and show a plain “needs a 64-bit (arm64) phone” message; cloud AI, AI Bridge and every built-in coaching, planning and handbook tool continue to work normally.
- **Tests:** **111 unit + Robolectric tests, 0 failures.** Three new `UpdateManagerTest` cases cover per-ABI variant selection (arm32 and arm64), rejecting a variant feed without the device ABI, legacy single-APK feeds, and parsing `variants` from JSON. Both release APKs were inspected with `aapt2 dump badging` (versionCode 21 / versionName 4.4.1, minSdk 26, `native-code: 'arm64-v8a'` and `'armeabi-v7a'` respectively) and SHA-256 verified after downloading from the live GitHub Release. The x86_64 emulator cannot execute an armeabi-v7a-only release APK, so runtime behavior on 32-bit hardware is covered by the ABI/native-library inspection, the unit tests and the arm64 guard path.

**APKs (v4.4.1):**

| Variant | File | Size | SHA-256 |
| --- | --- | --- | --- |
| 64-bit ARM (modern phones) | `LetsCode-v4.4.1.apk` | 18,892,560 bytes (18.0 MB) | `510e5e8840bb2578cace31ef0ff0f9abf8c19078a7d523437e288914a6f3c6e6` |
| 32-bit ARM (Galaxy M13 4G, A13, A04s, F13, M12) | `LetsCode-v4.4.1-arm32.apk` | 13,333,560 bytes (12.7 MB) | `dc41403466c26abc26cd9b190f440326e028ee3c33daa3a96d8846244c5f635f` |

Both are version 4.4.1 / versionCode 21 · Android 8.0+ · published on the [v4.4.1 GitHub Release](https://github.com/geethudinoyt/letscode-app/releases/tag/v4.4.1) and linked from https://letscode-app-site.pages.dev/.

**v4.4.0 — in-app auto update: automatic checks, Home banner, verified download and one-tap install.**

- **Automatic update checks.** Let's Code checks the official release feed shortly after launch and whenever you return to the app after 30+ minutes. It now uses the static feed at `https://letscode-app-site.pages.dev/release.json` first, with the same JSON mirrored at `raw.githubusercontent.com/geethudinoyt/letscode-app/main/release.json` as fallback. Checks are throttled, never block the UI, and silent failures stay quiet until you open the screen. An **Automatic update checks** switch in App update (on by default) turns them off or on.
- **Home update banner + App update screen.** As soon as a newer `build` is found, Home shows an **Update available · v4.4.1** banner with size; while downloading it shows a live percentage, byte count and progress bar, then switches to **Update ready to install**. Tapping opens a dedicated **App update** screen (also in Settings → App update and About Let's Code → Update Let's Code): pinned Back arrow, installed vs latest pills, release notes from the feed, Check for updates, Download update, Install update, error/retry box and a Last checked line.
- **Verified download and graceful installer hand-off.** The APK downloads over HTTPS following redirects (GitHub release asset → CDN), streams to a private `cache/updates` `.part` file while hashing SHA-256, checks exact byte size and only then promotes it; partial or tampered files are deleted. If Android has not granted install permission, Install update opens the one-time “Install unknown apps” screen; returning to the app detects the grant and opens Android's package installer automatically. System installer always asks for confirmation; notes, chats, handbook and settings stay. New permission: `REQUEST_INSTALL_PACKAGES`.
- **v4.4.0 coverage:** 10 new `UpdateManagerTest` cases cover feed parsing with unknown fields, build comparison, path-safe file names, successful verified download with progress, SHA-256 mismatch cleanup, incomplete downloads, HTTP errors, HTTPS enforcement and size formatting. `UiSmokeTest` opens **Settings → App update** and verifies the new screen alongside the rest of the UI 2.0 flow.
- **Live verified (v4.4.0, Android 15 emulator):** automatic check found the newer release from the live feed, Home showed the update banner, the App update screen showed installed vs latest build, the 18 MB APK downloaded with progress and passed SHA-256 verification, and Android's installer opened after the one-time permission hand-off. The shipped v4.4.0 build reports "You're on the latest version" against the 4.4.0 feed.

**v4.3.0 — the dark original vibe is back on the web, and AI Bridge is elevated as a first-class connector in the app.**

- **AI Bridge connector, elevated on Home.** The low-emphasis collapsed `Connections` section is gone. Right below the Focus card sits a highlighted **APP CONNECTOR / AI Bridge** card with a violet-to-mint wash, a status pill (`LIVE · KILO`, `LIVE · GUEST` or `SET UP`), the local endpoint `127.0.0.1:8787/v1` when running and an `Open AI Bridge` / `Open bridge` action. Offline model and organizer alerts remain in Settings.
- **Redesigned AI Bridge screen.** Pinned Back arrow and title, a live status hero with Start bridge / Stop bridge, copyable Base URL, API key and model, **Send test request** with an inline green/coral result box, a three-step "How the connector works" card when off, all four snippet tabs visible in a 2×2 grid (Agent prompt, cURL, JavaScript, Android / ADB), a Kilo account card and plain-language notes.
- **Connector verified end to end.** Android 15 emulator: bridge running on `127.0.0.1:8787`, `GET /v1/models` returned `kilo-auto/free`, `POST /v1/chat/completions` returned `bridge ok`, and the in-app Send test request showed `HTTP 200 · nvidia/nemotron-3.5-super-vl:free · mode=guest — 4`.
- **UI oddities fixed.** Ask Buddy is a single calm pill (removed the nested OutlinedTextField border); Plan's Next call description wraps in full instead of cutting mid-word at 72 characters; Settings detail screens now show only their active form (overview stays categories only, detail guards use `section != key`) and skipped LazyColumn items no longer add unused spacing above the content.
- **Website: the old handcrafted dark vibe, restored and elevated.** The download page uses the original editorial layout again — a full-bleed hero with a huge lime-to-violet gradient headline, app meta and trust row, and a large phone stage with four floating feature cards (Do this next, **AI Bridge · LIVE**, AI judge, Panic mode). Below it: a 4-item pro strip, a 3-step How it works grid, a **14-screen annotated carousel** where every card has a mono kicker, bold title and explanatory caption, a terminal-style **AI Bridge split** with a cURL snippet, live `HTTP 200` footer and overlapping phone screenshot, an expanded 9-card bento feature grid (AI Bridge first), a gradient download card with checksum copy, release notes and 10 FAQs. Working prev/next arrows, swipe hints, checksum copy, download toast and no horizontal overflow down to 390px.
- **Tests:** 98 unit + Robolectric tests, 0 failures. `UiSmokeTest` now verifies the Home AI Bridge card opens the redesigned connector (tabs, Kilo account, back), confirms the Settings overview hides detail forms until a category is opened, and still scrolls Help & how-to to its privacy card and returns via the pinned Back arrow.
- **Live verified (v4.3.0, Android 15 emulator, dark theme):** Home with the AI Bridge card, live connector, test request HTTP 200, 2×2 snippet tabs, Settings overview, Help & how-to with pinned Back arrow, and Plan with full next-call description. The endpoint was also called from the host over `adb forward tcp:8787 tcp:8787`.

**APK (v4.3.0):** `LetsCode-v4.3.0.apk` — 18,869,928 bytes (18.0 MB) · SHA-256 `f0ebee23699ed1c6282a25283395fa65546737acd741cf3f9ff3ef4f1c26323d` · version 4.3.0 / versionCode 19 · Android 8.0+ · arm64-v8a.**v4.2.0 — an official app-store style download page and an easier in-app Help & how-to guide.**

- **Official app-store style webpage.** The download site moved from a dark "hacker" landing page to a calm, light store listing: breadcrumb (Apps / Productivity / Let's Code), app icon lockup with title, developer line and highlight chips (NO ADS, NO ACCOUNT, ANDROID 8.0+, WORKS OFFLINE*), a 4-cell facts strip (version, size, compatibility, price and license), primary **Download APK** action, screenshot carousel with working prev/next arrows, About with feature cards and a "How it works" band, **What's new in version 4.2.0**, **Data safety**, a HACKNITE 2026 spotlight band, a 3-step install guide with a green download panel + SHA-256 copy button, FAQ and full footer. The mobile layout stacks cleanly with a 2×2 chip grid and no horizontal page overflow.
- **Help & how-to built into Settings.** A new **Help & how-to** category sits between Appearance and About Let's Code. It opens a focused "Let's Code in 30 seconds" guide with four numbered steps (Ask anything, Let Buddy call you, Open Hackathon HQ, Submit before the deadline) and four plain-language cards: Handbook answers vs general AI, Calls, reminders & quiet hours, Where things live, and Privacy, offline use & permissions. The guide is static, always available, and never depends on the clock, cloud AI or a handbook.
- **Back arrows no longer scroll away.** The Settings header (overview and every detail screen, including Help & how-to) and every `CoachScaffold` screen (Hackathon HQ, Idea → MVP, Realistic build, I'm stuck, Pitch coach, Progress mirror, Panic mode, Submission Pack, Team Finder, First 30 minutes, Event guide, Crash courses, Explain my project) now keep the title and Back arrow pinned at the top while only the content below scrolls. Before this, scrolling down removed the Back control from the composition.
- **Help guide test coverage.** `UiSmokeTest` still walks the entire app (98 tests, 0 failures) and now opens Settings → Help & how-to, checks all four 30-second steps, scrolls to the privacy card and returns through the pinned **Back to settings** arrow; Profile, About and tabbed Plan checks were updated for the pinned header.
- **Friendlier first-run permission screen.** The screen after onboarding now reads "Almost done — Let Buddy reach you" and explains that the five permissions let Buddy ring at checkpoints, hear you on calls and caption what you say; you can tap **Allow all permissions** or skip for now and change them later in **Plan → Reliability**.
- **Tests:** 98 unit + Robolectric tests, 0 failures after the 4.2.0 changes. `UiSmokeTest` now also opens Settings → Help & how-to, checks all four 30-second steps, scrolls to the privacy card and returns via the pinned Back arrow; the new Help & how-to detail, pinned headers and permission copy were exercised live on the Android 15 emulator.
- **Live verified (v4.2.0, debug build on Android 15 emulator):** Help & how-to walkthrough in Settings, Settings overview and focused detail, Today Home, tabbed Plan, Hackathon HQ, Submission Pack, Chat, Docs and calls. The emulator runs the same versionName/versionCode (4.2.0 / 18) as the release APK.

**APK (v4.2.0):** `LetsCode-v4.2.0.apk` — 18,866,016 bytes (18.0 MB) · SHA-256 `2218beb7a1763ae74d9473ec443a600df15c57b65b37349195dd188c3e92e67e` · version 4.2.0 / versionCode 18 · Android 8.0+ · arm64-v8a.**

**v4.1.0 — UI 2.0: a calmer Today Home, tabbed Plan, master-detail Settings, Overview/Edit Submission Pack, a contextual HQ grid and a refreshed landing page.**

- **Home is now a Today dashboard.** The top answers "what should I do next?" with a single contextual Focus card computed from the clock (before kickoff — scope your idea; during the build — checkpoint / progress / pitch; final 2h — panic mode). The overflowing sections were consolidated: compact Ask Buddy bar (short, non-truncating placeholder), header with the Buddy call orb, four action tiles (Ask Buddy, I'm stuck, Pitch coach, Submission ready count), two Up-next calls, a progress-ring strip, the handbook row, a compact Action plan preview and one collapsed **Connections** card (AI Bridge, offline model, organizer alerts). Autopilot and the test tools (Ring in 10s / Preview call) moved off Home.
- **Plan is organized into four tabs:** `Schedule` (next-call hero, grouped scheduled calls, daily brief time, call history collapsed), `Checklist` (progress ring, compact AI action plan, tasks + add field), `Automate` (compact Autopilot card, compact expandable Quiet hours card, .ics export, Test tools) and `Reliability` (permissions/reliability card).
- **Settings is master-detail.** The overview lists six grouped categories — Profile & event, Alerts & cloud AI, Offline brain, Voice & calls, Appearance, About Let's Code — each with icon, one-line summary and current value. Tapping one opens only that focused section with a back arrow (and system Back). Profile details show a subtle "Saved automatically" state instead of an always-on olive button; the participant pill copy was simplified and the start-date fallback now adds 24h.
- **Submission Pack split into Overview and Edit pack.** Overview shows a progress ring, only missing checks expanded with hints, passed checks tucked into an expandable row, the 3-minute demo rehearsal timer and the README drafter shortcut. Edit pack groups project, problem/pitch and links/build note with a single action row (Share, Copy pack, Save & close). Back returns to Hackathon HQ.
- **Hackathon HQ redesign.** Contextual Right now hero, then compact 2-column tool tiles grouped as Get unstuck, Plan & build, Pitch & submit, Team & support. Removed "WOW" marketing badges; only meaningful badges remain (Progress mirror %, Submission ready). One back-arrow header on every overlay and hierarchical back: tool — HQ — Home.
- **Coach screens polished.** `CoachScaffold` now uses a back arrow and consistent header; shared result cards show a `BUILT-IN` / `AI GENERATED` badge, optional Copy action and auto-scroll into view the first time a result appears. Pitch coach has **Pitch pack** and **Practice** tabs (plus a "Practice with AI judge" shortcut) so judge roleplay no longer lives below a long result. Event guide uses topic chips (At a glance, Schedule with timeline, Rules, Submit & win, Contacts) instead of one article. Progress mirror uses a circular ring and 2×2 evidence tiles. Panic mode moves the primary "Open Submission Pack" CTA above the next-15-minutes steps and puts countdown + ring in the hero. Onboarding step 3 uses selectable Solo/Team and experience cards.
- **Chat, Docs and visual system.** Chat header now reads "Buddy chat · handbook / general AI" with a fitting handbook title, citations collapse into a single SOURCES row (no triple citation UI), and the engine footer uses readable type. Docs health card is a compact expandable row; document cards say "pages" (not "sections"), show characters inline and use one primary action. Global surface tokens were refined: darker ink canvas, three surface tiers, calmer card borders, 24dp card radius, bolder readable type scale (bodySmall 13sp, labelSmall 11sp minimum, body 14.5sp), and consistent Ghost/Primary button shapes.
- **Landing page UI 2.0.** The hero is now a single large phone showcase with floating Do this next / AI judge / Panic mode cards instead of three overlapping phones; added a "How it works" 3-step band (Scope, Build, Pitch & submit); features use a 6-column bento grid (two wide cards, regular cards, a full-width final banner); screenshot rail updated to the UI 2.0 screens; release notes and meta updated for 4.1.0.
- **Tests:** 98 unit + Robolectric tests, 0 failures. `UiSmokeTest` now walks the UI 2.0 flow (Today Home, tabbed Plan, master-detail Settings, Docs expandable health, Chat header, active call summary). All `CoachLogicTest` (16), `SubmissionPackTest`, `HackathonPlanTest` and `AppIntegrationTest` suites remain green.
- **Live verified (v4.1.0, Android 15 emulator):** Home Today dashboard, HQ 2-column grid, Pitch coach tabs + AI pitch pack with auto-reveal, Plan tabs (Schedule/Checklist/Automate/Reliability), Settings overview and detail navigation, Submission Pack Overview. Emulator runs 4.1.0 (versionCode 17) with the official handbook active and the real HACKNITE window.

**APK (v4.1.0):** `LetsCode-v4.1.0.apk` — 18,863,224 bytes (18.0 MB) · SHA-256 `238157eb30587a35c7e1a8cb14e109d120d020a20f483dec11328451a8f52edb` · version 4.1.0 / versionCode 17 · Android 8.0+ · arm64-v8a.**v4.0.0 — HACKNITE 2026 companion: official 24-hour handbook + clock, first-timer survival coach, Team Finder, panic mode and quiet hours.**

- **Official HACKNITE 2026 handbook and clock.** `app/src/main/assets/sample_handbook.txt` was rewritten from the current event facts: a 24-hour online buildathon for Gen AI agents, kickoff Saturday 19 December 2026 at 20:00 UTC, submission closes Sunday 20 December 2026 at 20:00 UTC; Solo or Team up to 4; final tracks, every member named at registration, one testable freewill problem statement; open-source libraries, model APIs, hosted services and public data allowed, templates disclosed in the build note; checkpoints at 23:00, 02:00, 08:00 and 19:00 UTC; submission = repository link + demo link + short build note via the official form (timestamp is official, late/incomplete not reviewed); judging Round 1 AI screening on problem clarity, agent behaviour, technical execution and originality, Round 2 management review; one prize — a $10 CommandCode subscription (each winning team member gets one); proof checks and disqualification; referral, official contacts and FAQ. The same text is published to the Worker (version 2) and exported as `HackNite-2026-Handbook.txt`. `HackNiteEvent` + `SettingsStore` migrate existing HackNite installs once to the real UTC window; onboarding defaults use it; custom times set by the participant are never overwritten.
- **Autopilot aligned to the real schedule.** `HackathonPlan` now schedules the official checkpoints: Checkpoint 1 at start +3h (one full task by itself), Checkpoint 2 at start +6h (freeze features), halfway mark at start +12h (support pass), final hour at deadline — 1h. Milestones are placed first and meals/breaks yield on collision; no stretch break is placed on top of kickoff or the final crunch.
- **Idea → scoped MVP.** New Hackathon HQ screen (`MvpCoachScreen`): reads build time left (or the 24h window before kickoff), skill level and stack; instantly shows a built-in plan (one-line pitch, timed blocks sized to the clock, cut-this-if-behind list, if-the-demo-breaks checklist) and upgrades it with AI (labelled `Not from your handbook — this is a general AI answer.`). Saves the idea and stack.
- **What can I realistically build?** `RealisticCoachScreen`: enter hours, skill and stack; get three scoped-down options (safe one-task agent, balanced agent + tiny UI, stretch only if ahead) with what the agent does, what the demo shows and what to skip.
- **“I'm stuck” triage + error explainer.** `StuckCoachScreen`: technical blocker → paste a stack trace, get plain-language meaning, likely cause, step-by-step fixes (built-in classifier fallback + AI); scope issue → cut plan for the time left; motivation dip → grounded reality check from real evidence; plus the existing mentor queue.
- **Pitch coach + AI judge roleplay.** `PitchCoachScreen`: 60-second demo script, 3-slide outline and judge Q&A answers from the participant's own facts; then a live mock Q&amp;A where an AI judge gives one line of feedback and asks the next question (built-in drill fallback).
- **Progress mirror &amp; submission panic mode.** `ProgressMirrorScreen` and the Home card show judge-criteria evidence from real checklist wins, what the participant says works and submission checks, with time-aware nudges. In the final 2 hours Home automatically switches to panic mode (schedule hidden): missing checks, the exact next 15 minutes (at most 3 fixes + submit/confirm steps), 2-minute README shortcut and a copyable panic checklist. `PanicModeScreen` works any time as a rehearsal checklist.
- **Submission Pack for HACKNITE.** Eight live checks: title + ≤100-word description, specific testable freeview problem statement, repository link, demo link, short build note (≥40 chars), run instructions/build, README and judge-open links. The 3-minute demo rehearsal timer remains. `ReadmeCoachScreen` drafts a 100-word description + README from notes (built-in fallback + AI), copies/shares it and saves the pitch + marks README ready in Submission Pack.
- **Team Finder &amp; guided first 30 minutes.** Team Finder (Worker-backed board): opt-in profile (no emails), complementary-skill/shared-interest/time-zone ranking, icebreakers, suggested role, role split for teams up to 4, and a one-tap “Say hello” delivered as a notification. Team Rooms now enforce the HACKNITE limit of 4. Onboarding has a fourth step (Solo/Team + team size + experience + interests); `CoachLogic.first30` seeds an adaptive 7-item checklist into Plan, and existing installs get it on upgrade; `First30Screen` shows it with refresh/Open Action plan.
- **Plain-language event guide + 10-minute crash courses.** `EventGuideScreen` tells the whole event in plain English with official schedule converted to the phone's time zone, contacts and links; `CrashCoursesScreen` generates just-in-time 10-minute lessons (REST APIs, Git &amp; GitHub, prompting, structured outputs, API keys, debugging, demo video, README/build note) with built-in fallbacks.
- **Calendar export (.ics) &amp; quiet hours.** `IcsExporter` + `ShareUtils` write a real RFC 5545 .ics file (FileProvider) for upcoming armed calls with alarms and daily RRULE, shared from Plan and the event guide. `QuietHours` (default 11:00 PM — 7:00 AM, configurable in Plan) suppresses non-urgent breaks, meals, focus reminders, custom reminders and organizer messages; kickoff, deadline warnings, official checkpoints, organizer calls and tests always ring.
- **Tests:** 98 unit + Robolectric tests, 0 failures — new `CoachLogicTest` (16 tests: event clock, MVP blocks, realistic options, first30 adaptivity, pitch/README fallbacks, drafter split, error fallback, progress mirror, panic steps, Team Finder ranking, role split, quiet hours, ICS export, crash courses) plus updated `HackathonPlanTest`, `SubmissionPackTest`, `AppIntegrationTest` (RAG fixture, new pack, quiet hours, offline toolkit, Team Finder ranking) and `UiSmokeTest` (4-step onboarding, first-30 checklist, checkpoint names).
- **Live verified (v4.0.0, Android 15 emulator, Worker v2):** Home migrated to the real HACKNITE window (Kickoff 19 Dec 20:00 UTC = Sun 20 Dec 1:30 AM IST; Checkpoint 1/2 and deadline calls on the new schedule); Hackathon HQ; Idea → MVP produced an AI plan for “an agent that reads messy receipts and makes a monthly ledger” with the general-AI footer; three realistic build options; pitch pack + AI judge roleplay (feedback + next question after a typed answer); error explainer on a pasted TypeError; README drafter filled a 51/100-word description + README and Submission Pack showed 3/8 checks; Team Finder matched a seeded teammate at 90% with icebreaker and sent a hello notification; time-travel to 18:52 UTC on 20 Dec switched Home to panic mode (1h 7m left, 5/8 missing, next 15 minutes) and the schedule disappeared; emulator clock restored. Worker endpoints for handbook publish, finder list/upsert/wave/remove verified end-to-end.


**v3.2.0 — Ask Buddy from Home, copy answers, share call transcripts &amp; app, and a professional app-listing download page.**

- **Ask Buddy from Home.** A one-line `Ask Buddy anything — e.g. what is HTML?` bar sits under the greeting on Home. Sending a question (button or keyboard Send) hides the keyboard, queues the question through `ChatViewModel.queueQuestion()`, switches to the Chat tab and answers immediately — with a handbook (page-cited if covered, otherwise general) or without one. The Chat queued-question effect no longer requires a handbook.
- **Copy any answer.** Finished assistant bubbles in Chat now show a subtle `Copy` action beside the engine footer that copies the answer text to the clipboard and confirms with a toast.
- **Share call transcripts.** The call-ended summary has a `Share transcript` action that opens the Android share sheet with the full YOU / BUDDY conversation (in addition to saving it in Call history).
- **Share Let's Code.** Settings → About has a `Share Let's Code` button that sends the download link and a one-line description to teammates.
- **Professional download page.** `letscode-app-site/public/index.html` was rebuilt as a polished app listing instead of a version-by-version “what's new” page: compact app header (icon, name, FREE · MIT · Android 8+ · 17.9 MB), a short hero with three real screenshots, four at-a-glance highlights, a swipeable screenshot gallery with captions, nine clean feature cards with no release tags, three install steps, a download card with version/file/size/SHA-256 and a single collapsible “What's new in version 3.2.0” notes box, eight concise FAQs and a tidy footer. New CSS components (`.app-head`, `.pro-strip`, `.shot-rail`, `.release-notes`, `.download-facts`) were added to `styles.css`; the old “NEW IN 3.x” tags, live-verification pills and 18-card changelog grid are gone.
- **Tests:** 79 unit + Robolectric tests pass (Home Ask Buddy bar presence added to `UiSmokeTest`; all existing general AI, call caption, permissions, ringtone, Submission Pack, Team Rooms and integration suites stay green).
- **Live verified (v3.2.0, Android 15 emulator):** typing `What is HTML` in the Home Ask Buddy bar jumped to Chat and returned a general answer ending with “Not from your handbook — this is a general AI answer.” with the new Copy action; a second Home-bar question (`what is an api`) also answered once. Calls still work with the spoken closing note, and the emulator now runs 3.2.0 (versionCode 15) with the handbook active.


**v3.1.1 — general answers end with a clear “Not from your handbook” note, calls work with or without a handbook, and speech recognition is more robust.**

- **Explicit end-of-answer note on every general answer.** `BuddyEngine.answerGeneral()` now appends a deterministic closing line: in Chat / async notifications **`_Not from your handbook — this is a general AI answer._`** (rendered as an italic final line after the answer), and on live calls the spoken & captioned answer ends with **`This is not from your handbook.`** so TTS reads it aloud. It is streamed as part of the answer, never duplicated, and never added to page-cited handbook answers. Works identically whether a handbook is loaded or not (including the not-found fallback).
- **Never “I have no handbook”.** No-handbook call greetings now say “I can help with your hackathon or any question you have”; built-in call briefings run with or without a handbook (prompt asks for a useful general briefing and never to say it lacks a handbook); the “Call me now” / preview subtitle is “Ask anything — handbook or general”; Home's empty-library card is “Add a handbook (optional)” and notes that general questions already work. Removed the last handbook-loaded wording from call prompts.
- **Calls are the priority.** Speech recognition now retries with the phone's **on-device recogniser** (`EXTRA_PREFER_OFFLINE`) after online network/server errors, recreates a stuck/busy recogniser automatically, uses shorter end-of-speech timings so Buddy replies faster once you stop talking, and resets cleanly after each recognised turn. Live “YOU'RE SAYING” captions, final YOU/BUDDY turns, typed fallback and saved transcripts all keep working together. Verified live on 3.1.1: Chat and live call both answered “what is html” with the ending “Not from your handbook” / “This is not from your handbook.” (call transcript included it), including after removing the handbook from the device.
- **Stability.** `AsyncAnswerRunner` answers queued questions generally (with the note) if their handbook was removed instead of failing; `SpeechRecognizerManager` guards recogniser creation and errors; `BuddyEngine.withHandbookNote` is idempotent and covered by tests.
- **Handbook ready.** The published **HackNite 2026 Handbook + Organizer FAQ** stays auto-synced for new installs; `HackNite-2026-Handbook.txt` (12,226 chars, includes the FAQ addendum) is exported next to the APKs for offline reading, and the emulator has the sample handbook active.
- **Tests:** 79 unit + Robolectric tests pass (general AI local-first, streamed closing note, spoken closing note, general briefing without handbook, queued general Q&A with note, handbook-gap general fallback, call caption strip, permissions, custom channel sounds and UI smoke flow).


**v3.1.0 — general AI answers (on-device model first), live “YOU'RE SAYING” call captions, first-run permission walkthrough, custom ringtone + chime, and a calmer Home.**

- **Ask anything — no handbook required.** `BuddyEngine.answerGeneral()` answers basic/general questions (“what is HTML?”, “explain APIs”, brainstorming) in Chat, on live calls and in the async queue. It prefers the **on-device Gemma 4 E2B model** whenever it is installed (private, works offline) and falls back to cloud AI otherwise; general answers are labelled *General answer*, never carry page citations, and spoken call answers ask for short plain sentences. When a grounded handbook question isn't covered, Buddy records the gap (for organizers) **and then answers the question generally** instead of refusing — in Chat, on calls and in `AsyncAnswerRunner` (including queued no-handbook questions with `docId = 0`). Chat shows general starter chips (“What is HTML?”, “Explain APIs simply”, “Give me 3 demo ideas”) when no handbook is loaded, and `BuddyMarkdown` renders fenced code blocks cleanly.
- **Live call captions — see what you're saying.** While a call is in `LISTENING`, the call surface shows a live **“YOU'RE SAYING”** strip with the interim speech-recognition text (or “Listening… speak naturally and your words show up here”), hides while muted, and keeps final “YOU” / “BUDDY” turns plus streaming drafts in the transcript (saved to Call history). Typed call input appears the same way when speech recognition isn't available. Covered by the new Compose `CallCaptionUiTest` (3 tests).
- **First-run permissions in one place.** New `AppSettings.permissionsSetupDone` + `ui/onboarding/PermissionSetupScreen.kt` shown right after onboarding: Notifications, Microphone, Exact alarms, Full-screen calls and Unrestricted battery, each with live ALLOWED / ALLOW status. **Allow all permissions** requests notifications + microphone via `RequestMultiplePermissions`, then chains the system settings pages (exact alarms → full-screen calls → battery) one after another, advancing when each returns and re-checking on `ON_RESUME`; rows can also be granted individually and **Continue to app** always works. `AppRoot` opens Home only after the walkthrough is finished.
- **Custom ringtone + message chime.** Bundled `res/raw/buddy_ringtone.ogg` (an 8-second musical arpeggio loop) and `res/raw/buddy_message.ogg` (a soft two-note bell) are synthesized for Let's Code. `RingtonePlayer` loops the ringtone with `MediaPlayer` (system ringtone only as fallback) and a matching vibration pattern; notification channels `incoming_calls_v2`, `buddy_reminders_v2` and `buddy_answers_v2` use the custom sounds (v1 channels are removed on upgrade so the new sounds take effect).
- **Calmer Home + quieter backdrop.** Home is now a clean single-column layout: greeting, slim alert-setup row only when something is missing, a large countdown (no four-box telemetry, no progress bar, no duplicate weekday), three compact quick actions, Up next, Hackathon HQ, Buddy Agent, Active handbook (or the “No handbook yet” card that explains general questions work too), compact AI Bridge / Offline model / Organizer alerts rows, and the action plan. `BuddyBackground` glows and dots are much softer.
- **Also in this release:** Submission Pack gained a native **Share** button (next to “Copy pack”); `Prompting.stripForSpeech` strips HTML-like tags for speech; `AsyncAnswerWorker` runs without a network constraint when an on-device model is ready.
- **Tests:** 79 unit + Robolectric tests pass (new `CallCaptionUiTest` (3), `PromptingTest.stripForSpeechRemovesHtmlTags`, general AI local-first + spoken-prompt assertions, queued general Q&A + handbook-gap general fallback in `AppIntegrationTest`, permission walkthrough + custom channel-sound assertions, and updated `UiSmokeTest` covering the first-run permission screen and the new Home).
- **Live verification (v3.1.0, Android 15 emulator + deployed Worker):** fresh install (`pm clear`) walked onboarding → **Let Buddy reach you** → Allow all permissions (microphone + notification dialogs; battery settings dialog) → all five rows **ALLOWED** → Home with the new clean layout. Chat “what is html” returned a **General answer · Llama 3.3 70B · Cloudflare Workers AI** with a working `<p>Hello World!</p>` example (no “couldn't find it in the handbook”), and the same question on a live Buddy call was answered out loud and in the captions. On the fresh install `incoming_calls_v2` / `buddy_reminders_v2` / `buddy_answers_v2` show the bundled sound URIs; no MediaPlayer/FATAL errors on an incoming call. With the app swiped away + screen asleep, an organizer message still posted its notification in ~3 s and an organizer call woke the screen and rang full-screen over the lock screen. Watchdog alarm armed, 100% handbook health on organizer sync.


**v3.0.0 — WhatsApp-style background wake-ups, Submission Pack & deadline coach, Team Rooms, Get unstuck mentor queue, and live organizer handbook updates.**

- **Wakes up like WhatsApp when the app is closed.** The foreground WebSocket link now has a layered safety net: `RoomWatchdog` arms an exact `setExactAndAllowWhileIdle` alarm every 9 minutes and `RoomWatchReceiver` reconciles over HTTP, delivers anything queued, revives `CloudLinkService` and re-arms; swiping the app from recents triggers a quick 20-second check (`onTaskRemoved`); `stopWithTask=false` keeps the link alive; `WakeBriefly` holds a short partial wake lock while pushed items post so notifications and full-screen calls land reliably after Doze; the link resyncs every 45 s and handles a new `{type:"handbook"}` push. `BootReceiver` re-arms the watchdog + link on boot/update, WorkManager keeps its 15-minute fallback, and offline messages are delivered the moment the socket reconnects (per-phone receipts on the server). Home shows a **Make alerts wake your phone reliably** banner and `Plan → Reliability check` adds an **Unrestricted battery** row (`PermissionChecks.isIgnoringBatteryOptimizations`).
- **Submission Pack + deadline coach.** Home → **Hackathon HQ → Submission Pack** (`ui/screens/SubmissionScreen.kt`): project title, description with live `22/100 words` counter, repository link, demo video link, build/run instructions, README four-section toggle and judge-access toggle; auto-saves on close. Pure `core/SubmissionPack.kt` evaluates six live checks (title + ≤100-word pitch, repo URL, README, demo video, build/run steps, judge access), readiness %, next step and a copy-ready portal block. Includes a **3-minute demo timer** (Start/Pause/Resume/Reset) and a **Copy portal pack** button. A new `CallReason.DEADLINE_6H` (`deadline_6h` call) rings six hours before the deadline with its own greeting and call-screen label. Asking `what should I do now?` / `what should I do next?` / `coach me` in Chat hits `AgentIntent.WhatNow` and returns **Do this next** + **Why now** (missing submission item, hours left, open tasks, next call); `Status` also reports Submission Pack readiness.
- **Team Rooms.** `ui/screens/TeamScreen.kt` + Worker `/api/room/team/*`: create a room or join with a 6-character code; shared checklist (add/toggle/delete with done-by names), member status + note (`building/break/sleeping/blocked/demo`), online dots, and one-tap nudges delivered to teammates as Buddy notifications. State lives on the Worker; the screen polls every 5 s. Member name/lastSeen refresh on join; empty teams are pruned.
- **Get unstuck mentor queue.** `ui/screens/HelpScreen.kt` + Worker `/api/room/help/*`: a structured request (track, blocker, what you tried, optional link) lands in the organizer queue; a mentor's answer returns as a high-priority **Mentor answered your help request** notification, appears under your requests, and stays until resolved.
- **Organizer handbook publishing + Organizer FAQ addenda.** The dashboard's new **Publish handbook update** card posts `POST /api/room/handbook` (paste text or load a .txt/.md file, up to 100,000 chars). Join responses carry `handbookSig` and, when changed, the handbook + addenda; the Worker pushes `{type:"handbook"}` to every connected phone. `calls/OrganizerHandbookSync.kt` re-indexes the combined text on-device, updates the organizer handbook document in place (keeping chats), activates it when appropriate, saves `syncedHandbookSig` / `syncedHandbookDocId` and notifies. Answering a gap inline on the dashboard (`POST /api/room/gaps/answer`) publishes an **Organizer FAQ addendum** to every phone automatically.
- **Quick wins.** Citation pills (`p.3`) in Chat are now tappable and open a **Page N** source dialog with the exact handbook passage + document title (`ChatViewModel.openCitation`). The optional 2.5 GB Gemma download is **Wi-Fi only by default** (`AppSettings.wifiOnlyModelDownload`, mirrored in `RuntimePrefs`, checked in `ModelManager.onUnmeteredNetwork`, toggle under Settings → Optional offline brain). New Hackathon HQ overlays respect status/navigation/IME insets and handle Android Back (`BackHandler`).
- **Tests:** 75 unit + Robolectric tests pass (new `SubmissionPackTest` (7), `WhatNow` parser coverage + `coachWhatNow`, `AppIntegrationTest` coverage for `deadline_6h`, Submission Pack save/evaluate/portal text, WhatNow coach replies, status readiness and the Wi-Fi-only toggle, and updated UI smoke flow).
- **Live verification (v3.0.0, Android 15 emulator + deployed Worker):** app swiped from recents + screen asleep → direct organizer message notification in ~3 s; direct organizer call woke the screen (`mWakefulness=Awake`) and rang the full-screen **Organizer call** overlay over the lock screen; offline message queued and delivered automatically on reconnect; per-phone receipts 1/1. Submission Pack completed through the UI to **6/6 READY** and the 3-minute timer ran 3:00 → pause → resume; `what should I do next?` returned **Do this next** + **Submission Pack: 6/6 ready**. Team Room created on the phone, joined from a second device, shared tasks synced both ways, and nudges arrived as grouped notifications. Help request sent from the phone, answered from the dashboard API → notification + ANSWERED card. Organizer handbook v1 (sample handbook) + FAQ addendum fetched on launch, re-indexed at 100% health, and a question answered citing `p.2` / `p.7` of **HackNite 2026 Handbook + Organizer FAQ**; citation dialog opened the Page 5 passage from the local handbook. Watchdog alarm confirmed armed in `dumpsys alarm` (`ROOM_WATCH`, exact, +9 min).


**v2.9.0 — lightweight core APK, time-zone-aware scheduling, async Q&A, handbook health & MIT license.**

- **Lightweight core APK (17.8 MB, down from 185.8 MB).** The release build (`app-release.apk`) is R8-minified, resource-shrunk, arm64-v8a only and stores compressed native libraries; the MediaPipe runtime (old Qwen 0.5B Lite fallback) was removed, leaving only the modern LiteRT-LM runtime for the **optional** Gemma 4 E2B model. No model weights are bundled or required: the 2.5 GB Gemma download in Home/Settings is optional, and cloud AI + Buddy Agent + calls + autopilot + handbook health all work without it. The debug/emulator build (all ABIs) remains for development.
- **Time-zone-aware scheduling.** `AppSettings.timezoneId` (blank = follow the phone) + `TimeZones` helpers + `RuntimePrefs.zone()` drive every wall-clock plan and displayed time. Settings → **Time zone** has a searchable IANA picker (common event zones first) with *Follow phone* vs *Pinned* modes; `SystemScheduleSync` regenerates breaks, meals, morning/event-day briefs and the autopilot in the chosen zone when it changes (also from `BootReceiver` on `TIMEZONE_CHANGED`/`TIME_SET`), `HackathonPlanSync` and `AgentParser`/`BuddyAgent` use the effective zone, and Home/Plan show the active zone.
- **Async Q&A.** New Room v3 tables `async_questions` + `handbook_gaps` (migration 2→3). When handbook Q&A fails because the device is offline / cloud is unreachable and no on-device model is installed (`AsyncAnswerRunner.isQueueable`), `ChatViewModel` queues the question instead of erroring. `AsyncAnswerWorker` (WorkManager, network-constrained, exponential backoff, `APPEND_OR_REPLACE`) answers queued questions as soon as connectivity or a downloaded model allows, appends the cited assistant message to the thread, marks it answered and posts a high-priority “Buddy answered your question” notification. Pending questions resume on app start and when a model becomes ready. Chat shows “Answering in the background” cards; failed ones offer Retry/Dismiss (`retryAsync`/`dismissAsync`).
- **Handbook health + support-load loop.** `HandbookHealthAnalyzer` (pure) checks the active handbook offline against nine must-have topics and returns a score, per-topic pages, gaps and hints. Docs shows a **Handbook health** card (score, status, missing topics with hints, **Import updated handbook**) plus **Questions the handbook didn't answer**; Home's Active handbook card shows the score/gaps badge. Answers where Buddy honestly couldn't find the answer (`AnswerGaps.isNotFound`, no citations) are recorded as deduplicated gaps (`count`, `lastAskedAt`, `synced=false`) and uploaded by `CloudSync` to the organizer Control Room (`POST /api/room/gaps`), where the new **Handbook gaps** card lists each question with its ask count and supports resolve/clear (`POST /api/room/gaps/delete`).
- **MIT License.** Added `LICENSE` (MIT, © 2026 Let's Code contributors) and `THIRD_PARTY_NOTICES.md`, so the project can be reused, rebranded and redistributed as an event template with attribution.
- **Tests:** 67 unit + Robolectric tests pass (new `TimeZonesTest`, `HandbookHealthTest`, timezone pin/switch/sanitize regeneration, async answer/gap/retry/failure lifecycle, health checks on sample vs thin handbooks, and updated UI smoke test for async cards, handbook health, time zone and single optional model).


**v2.8.0 — Buddy Agent + Hackathon Autopilot.** Chat and live Buddy calls now share a deterministic agent that turns natural language into real actions on the phone — no handbook or model required:

- **Reminders & wake-ups:** “Remind me in 25 minutes to push my branch”, “Wake me up at 7:30 am”, “Call me at 4 pm to review the demo” → a full-screen Buddy call (one-shot or daily). Titles are extracted from the sentence; missing titles get sensible defaults; missing times get a friendly clarification.
- **Breaks:** “Break in 45 minutes”, “Break every 90 minutes”, “Take a 10-minute break” → stretch/hydration break calls, recurring breaks, or a break timer that calls you back to work.
- **Focus / pomodoro:** “Start a 50-minute focus session”, “Pomodoro” → focus-complete + back-to-work calls (default 50/10, pomodoro 25/5; custom durations parsed).
- **Hackathon autopilot:** “Plan my hackathon” (or the Home/Plan buttons) rebuilds the full smart timeline — stretch & hydration breaks at 10:00/16:00/22:00, breakfast (08:10, clear of the 08:00 brief), lunch, dinner, midnight fuel, and milestones at team check-in (+90m), mid-sprint checkpoint (+27h), working draft (+29.5h), feature freeze (deadline −12h) and demo video (deadline −6h), all collision-aware and inside the event window.
- **Checklist & status by chat:** “Add task: record the demo video”, “My tasks”, “Mark demo video as done”, “What's next?”, “How long until the deadline?” and “Help” — all answered locally.
- **Cancellation:** “Cancel my next reminder”, “Cancel my breaks / focus session”, “Cancel all my reminders”, “Cancel my hackathon plan” / “Turn off autopilot”.
- **Works on live calls:** the same agent runs on spoken or typed input during a Buddy call; the confirmation is read out loud and the call is scheduled.

**Hackathon autopilot behaviour:** on by default (`AppSettings.autoPlan = true`). `HackathonPlanSync` keeps `plan_*` rows in sync with the event window, preserves manual off-toggles while a planned moment hasn't moved, remembers deleted planned calls in `dismissedPlanKeys` until an explicit rebuild, and serializes syncs with a mutex so overlapping syncs never duplicate rows. Home shows a **Buddy Agent** card with **Rebuild hackathon plan**, **Focus 50 min** and **Break in 30m**; Plan shows the autopilot switch, live count and **Rebuild plan**; every planned call is a normal scheduled call with its own Switch/Delete in Plan. Built-in kickoff/deadline calls, morning briefs and organizer alerts are untouched.

**Verification (v2.8.0):** 59 unit + Robolectric tests pass (new `AgentParserTest` covering 50+ phrasings, `HackathonPlanTest` covering the sample 39h window, 47h window, short overnight fallback and past/invalid windows, and the `AppIntegrationTest` agent lifecycle). Live-verified on the Android 15 emulator: Home Agent card shows "AUTOPILOT ON · 15 ahead"; chat chip "Plan my hackathon" returns the scheduled plan; typed "remind me in 20 minutes to drink water" → "Reminder set — Drink water"; "whats next" lists it first; during a live Buddy call, typed "remind me in 15 minutes to stretch" → "Reminder set — Stretch" spoken back, and the "Stretch" call appears in Plan. APK: `LetsCode-v2.9.0.apk` (194,850,489 bytes, SHA-256 `9a0f5226910d84c246db3322c17938ad83501b96a5307a9d1d4f854baf421293`), version 2.8.0 / versionCode 10.

**v2.7.0 — HackNite 2026 + reliable call voice & typing.** Microphone permission is requested automatically when a call starts. Speech recognition now uses the phone language and allows the online recognizer (the forced offline-only flag that broke voice even with permission granted was removed), and start/listen calls are marshalled to the main looper. When speech recognition is unavailable or you prefer typing, the Type box opens automatically with the keyboard: send a typed question, Buddy answers out loud, and the keyboard returns for the next question. The hackathon was renamed from HackNova to **HackNite 2026** across the app, sample handbook, onboarding, tests, download page and organizer control panel; existing profiles migrate automatically.

**Participant Edition (v2.6.0).** This APK is for participants only. All organizer/admin controls were removed: no dashboard links, no Worker URL field, no sync/test/website buttons, and no role picker. Profiles are locked to **Participant** (older Mentor / Organizer / Judge profiles migrate automatically). Organizer alerts, WhatsApp-style calls, cloud/offline AI and the AI Bridge all keep working automatically.

**WhatsApp-style reminders and calls (v2.5.0).** — WhatsApp-style reminder and call notifications.** Control Room reminders now arrive as a grouped, chat-like stack with a summary and a **Mark as read** action. Calls ring as a full-screen incoming call over the lock screen, then show an **ongoing call** notification with a live timer and **Hang up** action when you leave the app. A ring that times out leaves a **Missed call** card with **Call back**. The background Control Room card now reliably shows “Connected” instead of getting stuck on “Connecting…”. See [Notifications & calls](#whatsapp-style-notifications--calls) below.

**AI Bridge for the apps teams are building (v2.4.0).** The Home screen now has an **AI Bridge for your app** card. One participant can turn their phone into a local OpenAI-compatible endpoint, connect their own Kilo account (or use Kilo's anonymous guest route), and copy the base URL, key, code snippets, and a ready-to-paste agent prompt. See [AI Bridge](#ai-bridge-for-participants-apps) below. This is separate from Buddy's coding/agent features and does not run the Kilo CLI.

Buddy ingests your hackathon handbook (PDF / TXT), answers questions with **page citations**, and
literally **rings you like a phone call** at kickoff, on every hackathon day, two hours and 30 minutes
before the deadline, or whenever you tell it to. Answer the call and Buddy briefs you out loud with a
natural neural voice, then answers your questions from your handbook.

**v2.3 — zero-setup fleet control that works even when the app is closed:** every phone joins the Control Room by itself, and a quiet background link (foreground service + WebSocket push) keeps it reachable so broadcasts arrive in ~1 second with the app closed, swiped away or the screen off.

| Brain | Where it runs | Default model | Notes |
| --- | --- | --- | --- |
| **On-device (SMART)** | Phone CPU via **LiteRT-LM** (Google's production on-device runtime) | **Gemma 4 E2B Instruct** — Gemma-class, 2B effective parameters, mixed 2/4/8-bit mobile quantization, 2.5 GB | Native system prompt, configurable thinking (off for fast grounded answers), 3072-token window, Apache 2.0, ungated. Answers grounded Q&A, full multi-item lists, rubrics and to-do extraction offline. |
| **On-device (LITE)** | MediaPipe LLM Inference | **Qwen2.5 0.5B Instruct** (INT8, 521 MB) | Tiny fallback for 4 GB phones. |
| **Cloud AI** (online) | Your own **Cloudflare Worker → Workers AI** | **Llama 3.3 70B Instruct** (`@cf/meta/llama-3.3-70b-instruct-fp8-fast`) | Streams grounded, cited answers in ~0.6–0.9 s. Fallback chain: Mistral Small 3.1 24B, Llama 4 Scout 17B, Gemma-family SEA-LION 27B. Model ids are plain vars in `wrangler.jsonc`. |
| **Voice** | Worker → **Deepgram Aura** neural TTS | `@cf/deepgram/aura-1`, voice *asteria* | Played in calls through `MediaPlayer` (voice-communication audio); MeloTTS fallback on the Worker. Offline → the device's own TTS with paced captions. |

A **Cloudflare Worker + website ("Buddy Control Room")** is bundled in [`../letscode-worker`](../letscode-worker)
and **deployed on your Cloudflare account at `https://letscode-buddy.djalokyt27.workers.dev`**. The app
**ships pointed at that Worker and joins the room automatically** — no sync code, no URL to paste, no
manual pairing. On first launch it mints its own device id (`D…`), and on every 15-second foreground
sync (plus a background WorkManager job) it heartbeats its presence and picks up everything addressed
to it. The website shows **every connected phone** (name · role · event · app version · online/last
seen) and lets the organizer:

- **broadcast a reminder notification or a Buddy call to every connected phone at once** (ring all
  phones simultaneously — each answers and hears the message in the natural neural voice, then can ask
  handbook questions),
- or **target a single phone** ("Send only to this phone"),
- now / in 10 minutes / in 1 hour / at a picked date & time, with **cancel** (allowed only until the
  first phone receives it) and **delete**,
- and watch **per-phone delivery receipts** live in the queue ("✓ Ari · 9:44 AM", "✓ Ravi · 9:44 AM",
  "Delivered to all 2 phones", "Partial 1/2", "Scheduled", "Cancelled").

The same Worker also powers the cloud LLM and neural voice, and `/api/room` is the single source of
truth for the dashboard. The legacy per-code inbox endpoints still exist for older app builds.

**Closed app? Still instant.** When the "Stay reachable when closed" switch is on (the default), a
low-priority foreground service (`CloudLinkService`, with a quiet ongoing *"Let's Code is connected"*
notification) holds a **WebSocket** to the Worker's room. The moment the organizer sends something, the
Worker pushes it down every matching phone's socket and the app delivers a notification, a full-screen
incoming call or a locally armed alarm — **about a second, with the app closed, swiped from Recents or
the screen off**. If the socket drops it reconnects with backoff and reconciles over HTTP, and it
re-syncs every 60 s as a safety net. Phones with a live socket show as *online* on the website.

The app works fully offline as well: with no network (or in airplane mode) it falls back to the
on-device Gemma model automatically. Documents, chats and call transcripts stay in the app's private
storage; only the retrieved handbook excerpts (for a question) are sent to *your own* Worker when cloud
AI is enabled. No account inside the app, no analytics, no third-party inference.

**Landing page & download (static, no Worker):** `https://letscode-app-site.pages.dev/` · **GitHub Pages mirror:** `https://geethudinoyt.github.io/letscode-app/` · **Direct APK:** `https://letscode-app-site.pages.dev/download/LetsCode.apk` → GitHub Release asset `LetsCode-v4.4.0.apk` (v4.4.0 build 20 · 18.0 MB) · **Static update feed:** `https://letscode-app-site.pages.dev/release.json`
**Debug APK:** [`../LetsCode-debug.apk`](../LetsCode-debug.apk) (also `app/build/outputs/apk/debug/app-debug.apk`)
**Screenshots from the Android 15 emulator:** [`../screenshots/`](../screenshots)
**Control Room Worker:** [`../letscode-worker`](../letscode-worker) · **Control Room website:** `https://letscode-buddy.djalokyt27.workers.dev`

---

## Buddy Agent & Hackathon Autopilot (v2.8.0)

```text
core/AgentParser.kt          Pure NL → AgentIntent parser (reminders, breaks, focus, tasks, autopilot, status, cancel)
core/HackathonPlan.kt        Pure timeline generator (breaks, meals, milestones) from kickoff + deadline
agent/BuddyAgent.kt          Executor: schedules calls, updates tasks, builds replies (shared by Chat + Calls)
calls/HackathonPlanSync.kt   Mutex-serialized sync of plan_* rows with autoPlan/dismissedPlanKeys settings
ui/ChatViewModel.kt          Agent-first chat: works with docId 0 (no handbook), falls back to grounded Q&A
ui/CallViewModel.kt          Agent runs on spoken/typed call input; built-in briefings only for built-in calls
ui/screens/HomeScreen.kt     Buddy Agent card: autopilot status, Rebuild plan, Focus 50 min, Break in 30m
ui/screens/PlanScreen.kt     Hackathon autopilot switch + live count + Rebuild plan
```

**What the autopilot schedules** (only future moments inside the event window, starting no earlier than kickoff − 10 min and stopping 5 min before the deadline):

| Kind | When | Call |
| --- | --- | --- |
| Milestones (v4.0) | start +3h · start +6h · start +12h · deadline — 1h | Checkpoint 1 · one full task · Checkpoint 2 · freeze features · Halfway mark · support pass · Final hour · build note + demo (skipped if outside the window or within 25 min of a placed call) |
| Meals | 08:10 breakfast, 13:00 lunch, 20:00 dinner (20:30 on kickoff day), 00:30 midnight fuel | Breakfast break · Lunch break · Dinner break · Midnight fuel (yield to milestones within 25 min) |
| Breaks | 10:00, 16:00, 22:00 local time each event day, never within 30 min of kickoff/deadline | Stretch &amp; hydrate break (short overnight events fall back to start+60 min, then every 90 min) |
Each row gets a stable `plan_*` key (date-stamped for meals/breaks) and its own `CallReason` (`MILESTONE`, `MEAL`, `BREAK`, `FOCUS`, `AGENT`) so Plan/Home can style it, CallViewModel can speak its note directly without an AI briefing, and toggling/deleting works like any other scheduled call. Deleted `plan_*` rows are recorded in `dismissedPlanKeys`; changing the event window or pressing **Rebuild plan** / saying “plan my hackathon” clears that list and recreates the full plan.

**Agent phrasing examples covered by `AgentParserTest`:** “in 2 hours remind me to push my branch”, “remind me to stretch in 45 min”, “remind me in an hour and a half to eat”, “remind me in 2 hrs 15 mins to check logs”, “wake me up at 7:30 am”, “set an alarm for 7 pm to call mom”, “remind me at 9” (nearest 9am/9pm), “remind me at 16:30 about the demo”, “remind me tomorrow at 8am to submit the video”, “remind me tomorrow to push”, “remind me every day at 7am to take meds” (daily repeat), “remind me 30 minutes from now to stretch”, “call me in 10 minutes”, “break every hour”, “take 3 breaks every 45 minutes”, “schedule a break at 4pm”, “take a 10-minute break”, “pomodoro”, “focus for 90 minutes with a 15 minute break”, “add finish README to my checklist”, “add a task to my checklist: push final build”, “todo: buy chargers”, “mark record the demo video as done”, “check off push final build”, “what's on my checklist?”, “my tasks”, “what's next?”, “show my reminders”, “how long until the deadline?”, “What is the submission deadline?”, “time left”, “cancel my next reminder”, “delete my last alarm”, “cancel all my reminders”, “clear my schedule”, “cancel my hackathon plan”, “turn off autopilot”, “cancel my focus session”, “cancel my breaks”, “help”, “what can you do?”. Handbook-style questions (“What are the judging criteria?”, “How long until lunch?”, “What breaks are allowed in the schedule?”) return `null` so Q&A answers them.

**Matching completed tasks:** “mark … as done” matches open tasks by exact title, containment, or token overlap (stop-words ignored) and falls back to listing open tasks if nothing matches.

---

## WhatsApp-style notifications & calls

Added in v2.5.0 on top of the Control Room WebSocket push pipeline:

- **Grouped reminders:** Control Room messages use a stable notification id keyed by item id, are grouped under `com.letscode.buddy.REMINDERS`, and get an InboxStyle summary ("Let's Code updates · N notifications") that updates as items arrive or are dismissed. Only child notifications alert; the summary stays quiet.
- **Mark as read:** each reminder has a **Mark as read** action that cancels that card and refreshes/removes the group summary. Swiping a card also refreshes the summary.
- **Full-screen incoming call:** high-priority `CATEGORY_CALL` notification with Answer/Decline and `fullScreenIntent`; verified waking the lock screen and showing the Compose call screen.
- **Ongoing call card:** after Answer, `CallNotifier.showOngoingCall` posts a silent ongoing notification on `ongoing_calls` with a live chronometer, the call title, tap-to-return and a **Hang up** action. It is removed when the call ends/declines or the ViewModel is cleared; **Hang up** broadcasts `END_ACTIVE_CALL`, which reaches `CallViewModel` through `CallCoordinator.endRequests` and ends the call.
- **Missed call + Call back:** if an incoming Buddy call times out unanswered, the app cancels the ringing notification and posts a `missed_call` notification with a **Call back** action that rings the same call again. Explicit declines are logged without showing a missed-call card.
- **Background status fix:** `CloudLinkService` previously reset its foreground notification to "Connecting…" whenever the app re-started the already-running service. It now tracks socket health and preserves "Connected — organizer reminders & calls arrive instantly" until the socket actually drops.

Verified live against the deployed Worker on the Android 15 emulator:

- Targeted reminder to the emulator device → child notification plus grouped summary; second reminder updated the summary to 2 notifications.
- Expanded group → **MARK AS READ** → tapped it → both the child and the empty summary disappeared.
- Sent a call while the app was backgrounded → high-priority incoming-call notification; with the screen locked, the full-screen call UI woke the screen and showed Answer/Decline.
- Ring timeout → **Missed call from Demo Day briefing** with **CALL BACK**; tapping Call back opened the incoming-call UI again.
- Answered a call → `Buddy call in progress` ongoing notification with chronometer and **HANG UP**. Pressing Home kept it in the shade; expanding it and tapping **HANG UP** removed the notification and ended the call.
- Unit tests `CallNotifierTest` cover grouped reminders + summary refresh + mark-read cleanup, ongoing-call notification shape, missed-call notification shape, and cancellation.

---

## AI Bridge for participants' apps

**Where:** Home → **AI Bridge for your app** card. When the endpoint is running, the card shows `LIVE · KILO ACCOUNT` or `LIVE · GUEST`.

**What it does:** runs a loopback-only (`127.0.0.1:8787`) OpenAI-compatible HTTP bridge in a foreground service (`AiBridgeService`) while the Let's Code app is installed. Each participant uses their own app and their own connection; nothing is pooled between teammates' accounts.

### Participant flow

1. Open the **AI Bridge** card on Home.
2. Optional: tap **Sign in with Kilo**. The app shows a one-time code and opens Kilo's official device sign-in page. After approval, the bridge uses that participant's own Kilo account token (`kilo-gateway:inference` scope).
3. Tap **Start bridge** (guest mode works immediately with no sign-in, using Kilo's anonymous free route).
4. Copy the **Base URL**, **API key** and **Model** (`kilo-auto/free`), or switch to **Use it in your app** for the agent prompt, `cURL`, JavaScript and `adb forward` snippets.
5. Tap **Send test request** to exercise the whole path from inside the app.

```text
Base URL: http://127.0.0.1:8787/v1
API key:  lc_bridge_<per-install random key shown in the app>
Model:    kilo-auto/free
```

### Endpoints exposed locally

| Method & path | Behaviour |
| --- | --- |
| `GET /health` | Public status (no local key): running, port, auth mode, request count |
| `GET /v1/models` | OpenAI model list (requires local key) — advertises `kilo-auto/free` |
| `POST /v1/chat/completions` | OpenAI Chat Completions, streaming SSE and non-streaming |
| `POST /v1/responses` | Passed through to Kilo's OpenAI Responses-compatible endpoint |
| `POST /v1/messages` | Passed through to Kilo's Anthropic Messages-compatible endpoint (local key accepted as `Authorization: Bearer` or `x-api-key`) |
| `OPTIONS *` | CORS preflight (`Access-Control-Allow-Origin: *`, allows `Authorization`, `Content-Type`, `x-api-key`) |

Any `/v1/*` POST path except `/v1/models` is proxied to `https://ai-gateway.kilo.ai/api/v1/...`. Requests with a missing model or the alias `ai-bridge` / `hackathon-free` / `bridge` / `default` are rewritten to `kilo-auto/free`; other model IDs pass through. Streaming responses are re-chunked immediately; upstream 429/5xx status, body, `Retry-After` and `x-should-retry` are relayed. Local errors use OpenAI-shaped JSON.

### Authentication and security

- **Loopback only:** socket binds `127.0.0.1`; other devices on the network cannot reach it. For a laptop-side app during development, run `adb forward tcp:8787 tcp:8787` (the app's snippet includes the command).
- **Per-install local key:** random 24-byte key, required on every `/v1` request. CORS does not expose it; arbitrary web pages cannot use the bridge without it.
- **OAuth 2.1 device flow:** Client ID Metadata Document is hosted at `https://letscode-buddy.djalokyt27.workers.dev/api/oauth/client.json` (served by the Worker in `../letscode-worker`). No client secret. The app never sees the Kilo password.
- **Token storage:** access + rotating refresh tokens are stored encrypted with AES-256-GCM under an Android Keystore key (`SecureTokenStore`). Refreshes are serialized; the rotated refresh token is persisted before the new access token is used.
- **Sign out:** clears local tokens first and asks Kilo's `/revoke` endpoint to revoke the refresh token.
- **Upstream auth:** sends `Authorization: Bearer <access token>` when signed in; guest mode sends no Authorization header and calls Kilo's anonymous free route.
- **Fallback:** if a signed-in request gets HTTP 401 and the session cannot be refreshed, one retry is attempted in guest mode so the bridge stays usable.
- **New source files:** `bridge/SecureTokenStore.kt`, `bridge/KiloAuthManager.kt`, `bridge/AiBridgeServer.kt`, `bridge/AiBridgeService.kt`, `bridge/AiBridgeController.kt`, `ui/screens/BridgeScreen.kt`, `ui/AiBridgeNavigation.kt`, `res/xml/network_security_config.xml` (cleartext allowed only for `127.0.0.1` / `localhost`; all internet traffic is HTTPS). `HomeScreen`, `AppRoot`, `AppViewModel`, `ServiceLocator`, `MainActivity` and `AndroidManifest.xml` were updated. Version code 9 / version name 2.7.0.

### Verified on the Android 15 emulator

- Installed over v2.3.0 and launched directly into the Bridge screen; also installed and started on the Android 14 emulator.
- Debug log on the Android 15 emulator: `KiloAuth: Android Keystore AES-GCM round trip: true` (the encrypted session store really encrypts/decrypts with Android Keystore).
- Started the bridge from the UI; foreground service (`AiBridgeService`, id 6201, `specialUse`) appears in `dumpsys` with notification *“Let's Code AI Bridge is live”*.
- `adb forward tcp:8787 tcp:8787` then from Windows:
  - `GET /health` → `200`, `auth_mode=guest-anonymous-free`.
  - `GET /v1/models` without a key → `401` OpenAI-shaped error; with key → `200` and `kilo-auto/free`.
  - `POST /v1/chat/completions` through the emulator → real Kilo Gateway → `200`, content `4`, resolved `nvidia/nemotron-3.5-super-vl:free`, mode `guest`.
  - Streaming SSE (`stream: true`) → `text/event-stream`, `Transfer-Encoding: chunked`, first byte in ~0.66 s, 56 SSE lines ending in `[DONE]`.
  - Three concurrent requests (one using alias `ai-bridge`) → all `200` in ~4.1 s, content `7`, `Paris`, `81`.
- In-app **Send test request** → `HTTP 200 · nvidia/nemotron-3.5-super-vl:free · mode=guest — 4`.
- OAuth device flow started against the live Kilo auth service with the Worker-hosted metadata document: one-time code displayed (e.g. `VNKS-KGJF`), **Open Kilo sign-in** opened the system browser, **Cancel sign-in** cleared it cleanly. Full account approval/refresh needs the participant's own Kilo sign-in and passkey; the app uses Kilo's documented device-code and rotating-refresh contract.
- Pressed Home (app backgrounded): foreground service and notification remain; `/health` and `/v1/models` still answer through the forwarded port.
- Stop bridge → service removed, endpoint stops answering; Start bridge → live again; Back → Home card shows `LIVE · GUEST`.
- Unit tests: `AiBridgeServerTest` (loopback server vs mock upstream) and the existing suite pass via `gradlew testDebugUnitTest`.

**Important:** free models can change or be rate-limited; prompt/response content may be logged or used by upstream providers. Do not send personal, confidential, or proprietary data. Guest mode uses Kilo's anonymous free route; signed-in mode uses that participant's own Kilo account. The app is not affiliated with or endorsed by Kilo Code / Anaconda. Native Android client apps calling `127.0.0.1` must allow cleartext traffic for localhost in debug builds (the agent prompt says this).

---

## Verified on real Android emulators (not just compiled)

The app was installed on **two emulators at once** — a visible x86_64 Android 15 (API 35) AVD as
"**Ari · Mentor**" and a second Android 14 (API 34) AVD as "**Ravi · Participant**" — and driven end
to end; the Worker is live on Cloudflare and was exercised from the Control Room website in a real
Chromium browser. Highlights from the **v2.2 multi-phone run**:

| Area | Verified behaviour on the emulators / live website |
| --- | --- |
| **Closed app + screen off → reminder in 0.7 s** | Put Ravi's app in the background and **swiped it out of Recents** (launcher on top, task gone) and turned the **screen off**. The foreground service stayed alive (`CloudLinkService … isForeground=true`, process `fg-service` adj 200) with its silent *"Let's Code is connected"* notification, and the room still showed *live=True*. Sent *"Closed-app test: snacks"* from the website to all phones → the website showed **DELIVERED · ✓ Ari · 10:18 AM · ✓ Ravi · 10:18 AM within 744 ms of the click**, Ravi's phone had the heads-up notification in its shade while asleep (`dumpsys notification` + screenshot), and the app UI was never opened. |
| **Closed app + screen off → full-screen Buddy call wakes the phone** | Sent *"Buddy · Closed-app call"* to all phones while Ravi was still swiped away and asleep: logcat `push received: call 'Buddy · Closed-app call'`; the device **woke up** (`mWakefulness=Awake`) and `MainActivity` came to the front showing the full-screen **INCOMING CALL · Call from your Control Room · Buddy · Closed-app call** overlay over the lock screen. Tapped **Answer** → neural greeting played (`cloud neural voice played=true bytes=64104`) → **End call** → *"Call ended · Duration 00:22"* → dashboard **Delivered 2/2** (Ari, whose app was open, rang in-app at the same time). |
| **Background-link switch** | Settings → Control Room → **Stay reachable when closed**: switched OFF → `CloudLinkService` stopped (no service record), the ongoing notification disappeared and the room showed `live=False`; switched back ON → service restarted, logcat `live socket open for DFCGV8V4B27F6`, room `live=True` again. The service is re-armed after boot/app update (`BootReceiver`) and the 15-minute WorkManager job remains as a last-resort fallback. |
| **Zero-setup auto-join (two phones)** | Fresh Android 14 emulator: installed the APK, completed onboarding as "Ravi · Participant" → **nothing else**. Within seconds the Control Room website listed **2 online phones** — *Ravi · Participant · HackNite 2026 · v2.2.0 · online now* and *Ari · Mentor · HackNite 2026 · v2.2.0 · online now* — with phone logs *"Connected · 2 of 2 phones online"*. Phone 1 (existing install) migrated from the old pairing flow automatically: the retired code was dropped, its 1.5B/old cloud rows swept, a device id `D3YSHC3DMZ2WH` minted, and it appeared in the room without any input. |
| **Broadcast reminder to ALL phones** | Website → **All connected phones (2)** → template *Reminder message* → **Send reminder to all phones now** → *"→ ALL PHONES · QUEUED"* instantly, toast *"Reminder queued for all 2 phones"*. Both emulators posted the `buddy_reminders` notification *"Lunch is served"* within the 15 s poll (`dumpsys notification` checked on both) and the queue flipped to **DELIVERED · ✓ Ravi · 9:44 AM · ✓ Ari · 9:44 AM · Delivered to all 2 phones · last at 9:44 AM**. |
| **Broadcast Buddy CALL to ALL phones** | Switched to **☎ Buddy call**, *"Buddy · Mentor meetup"*, **Call all phones now** → the queue showed *"→ ALL PHONES · QUEUED"*; **both phones rang full-screen at once** (*"INCOMING CALL · Call from your Control Room · Buddy · Mentor meetup"* on Ari and Ravi). Answered on Ravi → neural greeting played (`cloud neural voice played=true bytes=57521`), typed *"what is the submission deadline"* in the call → cloud answer spoken (`bytes=48744`), ended → summary saved; the dashboard showed **Delivered 2/2** with a receipt chip per phone for every call and message. |
| **Targeted phone control** | Picked **Ravi** in *Send to* → button became *"Send Ravi a reminder now"* → item showed **"→ RAVI"**; the notification *"Ravi only: pitch slot"* appeared **only on Ravi's phone** (`dumpsys notification` on Ari: absent) and the card showed *"✓ Ravi · 9:49 AM · 1/1 Delivered"*. |
| **Scheduled broadcast → Cancel on all phones** | *"Dinner is at 8 PM"* with **In 10 minutes** → **SCHEDULED · Today at 9:59 AM · in 10 minutes**; both phones logged `delivered=0 scheduled=1` (alarm armed locally). **Cancel** on the website → **CANCELLED · Cancelled · was set for today at 9:59 AM**, both phones dropped the armed alarm on their next sync (alarm references 23→21 and 19→17; the row disappeared from Ravi's Plan). The Worker also refuses to cancel an item once any phone has a receipt (HTTP 409). |
| **Website + second phone full feature check** | Lighthouse on the new fleet page: **Accessibility 1.0 · Best Practices 1.0 · SEO 1.0** (0 failures, zero console errors). Ravi's phone (fresh install, no on-device model) loaded the sample handbook and answered *"What is the submission deadline"* via the cloud model (764 ms, *"Answer by Llama 3.3 70B · Cloudflare Workers AI · citations verified"*), proving a brand-new phone is fully useful with just the APK. |
| **Worker room API** | Scripted checks: two devices join → `room:{online:2,total:2}`; broadcast to all → both feeds carry the item; ack from A → dashboard `delivered=1/2` with receipt `Test Ari`; ack from B → `2/2`; targeted item → only B's feed; cancel allowed before delivery, refused (`409`) after; delete removes item + receipts; `forget` removes an offline device. Requests are serialized per Durable Object so concurrent joins/acks/broadcasts cannot lose updates. |

Highlights from the previous v2.1 on-device verification run (same emulator, airplane mode):

| Area | Verified behaviour on the emulator |
| --- | --- |
| **On-device Gemma 4 E2B download** | Settings → On-device brain lists **Gemma 4 E2B Instruct** (SELECTED, *2B effective params · Gemma 4 · Mixed 2/4/8-bit · LiteRT-LM · 2.5 GB · needs 6 GB+ RAM*) above **Qwen2.5 0.5B Instruct** (Lite). Tapped **Download 2.5 GB** → resumable download finished at exactly **2,481,831,936 bytes**. The retired 1.5B Qwen model file and its 1.5 GB XNNPACK cache are swept automatically on start. |
| **On-device Gemma 4 E2B answers** (airplane mode, no cloud, no network) | Footer **"Answer by Gemma 4 E2B · on-device · citations verified"** on every grounded answer. *"What is the submission deadline"* → *"The submission portal closes on Sunday at 09:00 (9:00 AM) sharp [p.1]. Late submissions are not judged [p.1]."* (≈10 s after the model is loaded). *"What do I need to submit"* → all **five** required items with the page-4 descriptions and the Team-Lead rule `[p.3]` (≈14 s). *"How are projects judged"* → the full 100-point rubric: three judges, average score, tie-break rule and all four criteria with points `[p.4]` (≈23 s). *"What prizes can I win"* → overall winner, runner-up, five track winners, three special awards with INR amounts and payout rule `[p.6]` (≈13 s). *"What are the team rules"* → all eight rules `[p.2]` (≈13 s). *"What should I do in the last hour before the deadline"* → the 7-step pre-submission checklist `[p.7]` (≈10 s). *"Who won the football world cup"* → honest *"I couldn't find that in my copy of the handbook…"* with no LLM call. No repetition loops, no invented facts. |
| **On-device checklist** | Plan → Re-scan handbook while offline → Gemma 4 E2B extracted **7 tasks** in the strict `Action \| When \| Detail` format ("Register your team · Friday at 19:30 · 2 to 4 members registered on the portal", "Select a primary track", "Submit the 100-word description", "Push the full source code with the four README sections", "Upload a demo video under 3 minutes", "Attach an APK or clear run instructions", "Grant judge access to your repository"), shown with `EXTRACTED BY BUDDY` pills and a 0/7 progress bar. |
| **On-device call Q&A** | Home → **Call me now** → greeting caption → typed *"what is the submission deadline"* → Gemma answered *"The submission portal closes on Sunday at 09:00 (9:00 AM) sharp. Late submissions are not judged."* in the call captions (`BUDDY · ON-DEVICE`). |
| **Control Room auto-connect (live Worker)** | The app ships pointed at `https://letscode-buddy.djalokyt27.workers.dev` (a real Cloudflare account, no expiry) and joins with its own device id; Settings → Control Room shows *"THIS PHONE IN THE ROOM — Ari · Mentor · HackNite 2026 · Auto-joined as D… · AUTO"* with *"Text: Llama 3.3 70B · Voice: Deepgram Aura · synced just now"*. |
| **Cloud chat** | *"What is the submission deadline"* with cloud AI on → *"The submission portal closes on Sunday at 09:00 (9:00 AM) sharp [p.1]."*, footer **"Answer by Llama 3.3 70B · Cloudflare Workers AI · citations verified"** (logcat: `CLOUD answer model=@cf/meta/llama-3.3-70b-instruct-fp8-fast ms=589`). |
| **Control Room website — live end-to-end in a real browser** | Opened `https://letscode-buddy.djalokyt27.workers.dev/` in Chromium (the site the Worker serves on your Cloudflare account): status pill *"Worker online · Llama 3.3 70B · Aura neural voice"*, zero console errors. Typed `cnu-z8y` → normalized to **CNUZ8Y** (a previously saved `CNU-Z8Y` also migrates on reload) → **Connect** → *"Connected to phone code CNUZ8Y"*. Clicked the **Demo video rules** template → **Send reminder now** → toast *"Reminder queued for CNUZ8Y"*, item appeared instantly; on the phone the `buddy_reminders` notification *"Demo video rules"* arrived within the 15 s poll (`dumpsys notification` verified), and the queue auto-refreshed to **DELIVERED · Delivered today at 8:42 AM**. |
| **Scheduled Buddy call created from the website** | Switched to **☎ Buddy call**, titled *"Buddy · Expo floor call"*, picked **Pick date & time… → 8:45 AM** (button label *"Call my phone at the chosen time"*) → item showed **SCHEDULED · Today at 8:45 AM · in 1 minute**. The phone armed a local alarm; at **08:45:03** the full-screen overlay *"Call from your Control Room · Buddy · Expo floor call"* appeared, **Answer** played the neural greeting (`cloud neural voice played=true bytes=49841`), **End call** saved the transcript summary (*Duration 00:29*), and the website flipped to **DELIVERED · Delivered today at 8:45 AM** (ack from the alarm receiver). |
| **Scheduled reminder → Cancel → Delete** | Sent *"Warm-up session"* with **In 10 minutes** → **SCHEDULED · Today at 8:56 AM · in 10 minutes** on the site and armed on the phone. **Cancel** on the website → **CANCELLED · Cancelled · was set for today at 8:56 AM**, the phone's next sync removed the armed row from Plan (confirmed absent), and **Delete** removed it from the queue. Cancelling an already-delivered item is refused by the Worker (`cancelled:false`, stays Delivered). |
| **Website UX checks** | **Copy link** copies `…/?code=CNUZ8Y` (with a readable fallback toast when the browser blocks clipboard writes); **Change code** clears the paired code, local storage, queue and stops polling (stays *"Nothing here yet"* after 9 s); reload restores the saved code and inbox. Lighthouse on the live site: **Accessibility 1.0 · Best Practices 1.0 · SEO 1.0** (0 failures). |
| **Reminder message from the website API** | `POST /api/reminders {kind:"message", title:"Pitch clinic starts soon", body:"Pitch clinic at the Demo Stage starts in 10 minutes…"}` → delivered to the phone within the 15 s poll as a notification on the `buddy_reminders` channel (title/body verified via `dumpsys notification`) and acked (`deliveredAt` set on the Worker). |
| **Buddy call from the Control Room** | `POST /api/reminders {kind:"call", title:"Buddy · Demo Day reminder", body:"The expo floor opens at 5 PM in Hall B…"}` → full-screen incoming-call overlay appeared **6 s after the request** → **Answer** → greeting spoken with the neural voice (logcat: `cloud neural voice played=true bytes=63321`). Typed *"what is the submission deadline"* → cloud answer in 888 ms → second neural reply `bytes=25704` → **End call** → summary and Call history. |
| **Worker health & endpoints** | `GET /api/health` → v2.0.0 with `llama-3.3-70b-instruct-fp8-fast` + Aura TTS and `features:{ai:true,durableInbox:true,assets:true}`; `POST /api/ai/answer` grounded answer in **875 ms**; `POST /api/tts` 30,250-byte MP3 in 512 ms; Control Room website served (45 KB, `Cache-Control: no-cache` via `_headers`). A concurrency test (6 parallel reminder adds + 3 parallel acks + cleanup) confirmed the serialized Durable Object inbox loses nothing. |
| Build & stability | Room DB migrated 1→2 with all data intact (profile "Ari", Mentor, HackNite 2026, handbook 49 chunks, Gemma 4 E2B model kept); **no `FATAL EXCEPTION`** across the sessions on either emulator; v2.2.0 installed over v2.1.0 (Ari) and fresh-installed (Ravi), both auto-rejoined after reinstall. |

**Not covered by the AOSP emulator image:** there is no Google TTS engine and no speech-recognition
service installed, and the emulator runs without host audio, so nothing was *heard*. What was verified
is the real audio pipeline: the Worker's Aura MP3 bytes were downloaded and **decoded/played to
completion by Android `MediaPlayer`** (call greeting + Q&A reply), and the call state machine waits for
playback to finish before moving on. Offline TTS falls back silently with paced captions; missing STT
switches the call to typed questions. A phone with Google Speech/TTS services exercises the audible
local paths.

---

## Feature tour

| Area | What it does |
| --- | --- |
| **Onboarding** | 3-step setup: welcome, name / role / event name, kickoff + deadline pickers, wake-at-kickoff toggle. Defaults = the upcoming Friday 18:00 kickoff and that Sunday 09:00 deadline. Nothing to configure for the Control Room — the app is already connected. |
| **Home** | Time-of-day greeting, live D/H/M/S countdown to kickoff (then to the submission deadline, then a "wrapped" state) with an event progress bar, quick actions (*Ask Buddy*, *Call me now*, *Ring in 10s*), **"Control Room auto-connected"** card (organizers can send reminders & calls from the website · cloud model + neural voice · offline fallback), "Up next" scheduled calls, action-plan preview, active handbook card. |
| **Chat** | Grounded RAG chat over the active document. Streamed cloud answers (~0.7 s) with automatic on-device fallback, streamed on-device Gemma answers, stop button (keeps partial answer), suggestion chips, numbered/bulleted markdown rendering, `p.N` citation pills, per-document history in Room, per-answer **engine footer** (*"Answer by Llama 3.3 70B · Cloudflare Workers AI · citations verified"* or *"Answer by Gemma 4 E2B · on-device · citations verified"*), repetition guard on streamed tokens, new-chat. Grounded, citation-verified answers; honest "couldn't find" instead of guessing. |
| **Library** | Import PDF (selectable text) or TXT/MD via the system file picker, paste raw text, or load the bundled *HackNite 2026 Handbook*. Documents are paginated → paragraph-focused chunks → indexed into SQLite. Set active, delete (cascades chunks + chats). |
| **Plan** | AI action-plan extraction (cloud when connected, on-device Gemma otherwise), manual to-dos, progress bar, **scheduled calls on hackathon days**: kickoff, a **Day N morning brief** for every event day at the daily-brief time, deadline −2 h / −30 min, plus the opt-in repeating daily brief — each with a switch; custom call scheduler (title, note, Material 3 date + time pickers); daily brief time picker; "Ring in 10s" test; "Preview call"; **reliability check** (notifications, full-screen intent, exact alarms, microphone — live status + one-tap fix); cloud-sourced rows (`CLOUD_CALL` / `CLOUD_MESSAGE`) with Delete (also cancels the item on the Worker); call history with transcripts. |
| **Incoming call UI** | Full-screen Compose overlay that mimics a real phone call: dark ink backdrop, animated ringing orb with sonar rings, caller title/subtitle, pulsing Answer / Decline buttons. Delivered through a high-priority `CATEGORY_CALL` notification with `fullScreenIntent`, ringtone channel, vibration and Answer / Decline notification actions when the app is in the background. Cloud calls show *"Call from your Control Room"* and the sender's title/body. |
| **Active call** | Live timer, orb modes (connecting → thinking → speaking → listening), captions (turns + streaming draft + STT partials), waveform bars, controls for Mute / Speaker / Type / End, in-call microphone prompt, typed-question fallback with auto-hiding keyboard, auto-end for test calls, end-of-call transcript summary saved to history. Greeting and answers use the **neural cloud voice** when connected, else device TTS / paced captions. Cloud calls use the sender's message as Buddy's briefing (skipping a handbook lookup) and accept follow-up questions. Header pill reads *BUDDY · CLOUD + ON-DEVICE* when a Control Room is configured, else *BUDDY · ON-DEVICE*. |
| **Scheduling** | `AlarmManager` exact alarms (`setExactAndAllowWhileIdle` when `canScheduleExactAlarms()`, graceful `setAndAllowWhileIdle` fallback + `SecurityException` fallback). Repeating daily calls advance themselves; one-shots disable after firing; test calls delete themselves; Boot / app-update / time-change receiver re-arms everything; expired one-shot rows are dropped instead of ringing late. Moving kickoff/deadline in Settings re-plans the hackathon-day briefs while preserving your on/off choices. |
| **Control Room (Settings)** | **Auto-join identity block** ("THIS PHONE IN THE ROOM" — *Ari · Mentor · HackNite 2026*, *Auto-joined as D…*, AUTO pill — nothing to pair or type), Worker URL field pre-filled with the bundled hackathon Worker (blank snaps back; change only for your own deployment), **Cloud AI brain**, **Natural neural voice** and **Stay reachable when closed** switches (background link: foreground service + WebSocket push, on by default), **Save & connect** / **Sync now**, **Website** (opens the fleet dashboard), **Test connection**, live status line (*"Connected · 2 of 2 phones online"*) + model names + last-sync time. |
| **On-device brain (Settings)** | Two model rows — **Gemma 4 E2B Instruct** (smart default, Gemma-class, LiteRT-LM, 2.5 GB, 6 GB+ RAM) and **Qwen2.5 0.5B Instruct** (Lite, MediaPipe, 521 MB, 3 GB+) — with live state (SELECTED / ACTIVE / INSTALLED / Downloading % / Paused-Error), resumable download with free-space check and Pause, switch active model, Delete to free space. Only the active model is loaded; switching releases the previous runtime. |
| **Settings (rest)** | Profile (name, role, event, start/deadline, wake-at-kickoff) with reschedule on save, speech-rate slider + **Hear a sample** (uses the neural voice when connected), haptics toggle (controls ring vibration), theme (System / Dark / Light), wallpaper dynamic color on Android 12+, about, replay setup. |

### Design

An original "midnight ink + acid lime + soft violet" identity built from scratch:

- Dark ink canvas `#08090C` with blurred brand glows and a faint dot grid; rounded surface cards with hairline borders. Light theme uses warm paper `#F4F3EC` with deep-green accents; dynamic-color variants on Android 12+.
- Typography: **Space Grotesk** (display/UI labels), **JetBrains Mono** (overlines, timers, citations, captions, device ids), system sans for body.
- The **`</>` orb** is the brand mark and emotional centre of every call state — drawn on a Compose `Canvas` with sweep-gradient arcs, sonar rings and a breathing core.
- Custom adaptive launcher icon (vector foreground/monochrome) and a monochrome notification icon.
- The call surface always stays dark like a real dialer, and system bars/icons switch appropriately.

---

## How it works

```
                                ┌─────────────────────── your Cloudflare Worker ───────────────────────┐
 Control Room website ──POST──► │ ControlRoom DO: phone roster · broadcasts · receipts (serialized)     │
 (reminders + calls)            │ Workers AI: Llama 3.3 70B (→ Mistral / Llama 4 Scout / Gemma SEA-LION)│
                                │ Deepgram Aura-1 neural TTS (→ MeloTTS)                                │
                                └───────────────▲───────────────────────────┬──────────────────────────┘
                                  poll 15 s /   │ /api/ai/answer            │ /api/tts (MP3)
                                  WorkManager   │ /api/reminders /api/ack   ▼
 PDF / TXT ──► DocumentImporter ──► Chunker (pseudo-pages → paragraph chunks ≤420 chars) ──► Room
 question / voice / call ──► Retriever.rank (stemmed tf-idf + domain expansions + lead bonus + bigrams)
                                     │ section continuation (numbered lists / rubrics)
                                     ▼
                       Cloud AI on? ──yes──► POST Worker /api/ai/answer (top-5 excerpts, 3400 chars)
                            │ no / unreachable         │ stream text ─► finalizeAnswer
                            ▼                          ▼
              LlmEngine ── .litertlm ─► LiteRT-LM Engine + Conversation (Gemma 4 E2B, CPU + XNNPACK)
                        └─ .task     ─► MediaPipe LlmInferenceSession (Qwen2.5 0.5B Lite, CPU)
                            │ stream deltas ─► TextGuard loop guard ─► finalizeAnswer
                            ▼
             clean ─► verify/remap citations ─► grounding check ─► citations + engine label
```

### Hybrid AI

- **`BuddyEngine.ask`** first runs retrieval (pure on-device). Zero matching terms → honest *"I couldn't
  find it in my copy of the handbook…"* immediately, no LLM call.
- If `RuntimePrefs.cloudAiEnabled()` and a Worker URL is saved, it sends the grounded prompt to
  `POST /api/ai/answer` (`topK 5`, 3400 chars of excerpts). On success the answer is streamed into the
  chat and labelled `"<pretty model> · Cloudflare Workers AI"`.
- On any cloud failure (offline, Worker down, timeout, bad URL) it logs `CLOUD ask failed: …` and falls
  through to the **on-device model** if one is installed; if none is installed it surfaces a clear
  message telling you to check the connection or download a model.
- Local answers use `topK 4`, 2600 chars of excerpts, section continuation up to 7 following chunks, and
  are labelled `"Gemma 4 E2B · on-device"` (or `"Qwen2.5 0.5B · on-device"`).
- Briefings, the call greeting and checklist extraction follow the same cloud-first / local-fallback rule.
- **`TextGuard`** watches streamed text for repetition loops (repeated sentences/lines, repeated
  phrases, long repeated blocks) and trims trailing duplicates in the UI; inside `LlmEngine` a detected
  loop cancels generation (`cancelGenerateResponseAsync()` / `cancelProcess()`) so a small model can
  never ramble in circles.

### On-device models

| Id | Model | Runtime / file | Size | Min RAM | Notes |
| --- | --- | --- | --- | --- | --- |
| `gemma4e2b` (default) | [`litert-community/gemma-4-E2B-it-litert-lm`](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) (base: `google/gemma-4-E2B-it`, Apache 2.0) | **LiteRT-LM** `gemma-4-E2B-it.litertlm` | 2,481,831,936 bytes (2.5 GB) | 6 GB+ | 2B effective params, mixed 2/4/8-bit Gemma-4 mobile quantization, native system prompt, thinking disabled for fast grounded answers, 3072-token window, CPU + XNNPACK |
| `qwen0.5b` | [`litert-community/Qwen2.5-0.5B-Instruct`](https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct) (Apache 2.0) | **MediaPipe** `Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task` | 546,660,344 bytes (521 MB) | 3 GB+ | INT8 `.task`, 1280-token KV window — the small Lite fallback |

- Downloaded on demand into `filesDir/models/<fileName>`, resumable with HTTP `Range` (`.part` file),
  free-space check, Pause, Delete. The active model is loaded lazily the first time it is needed.
- **LiteRT-LM runtime** (`com.google.ai.edge.litertlm:litertlm-android:0.20.1`, Kotlin API): a single
  `Engine` per loaded model with `EngineConfig(modelPath, backend = Backend.CPU(threadCount 2–4),
  maxNumTokens = 3072, cacheDir = cacheDir/litertlm-gemma-4-e2b-it)`. Every request runs in a fresh
  `Conversation` with a native **system instruction** (concise, cite `[p.N]`, copy dates/times
  verbatim, answer only from excerpts), `SamplerConfig(topK 30, topP 0.90, temperature 0.55, seed 42)`,
  `maxOutputToken 420`, `ThinkingConfig(enableThinking = false)`. Streaming uses `sendMessageAsync`
  (`MessageCallback`); a detected repetition loop calls `cancelProcess()` and keeps the clean prefix;
  conversations are closed off the JNI callback thread. Loading the first time compiles an XNNPACK cache
  (~790 MB under `cacheDir`) so later loads are faster.
- **MediaPipe runtime** (`com.google.mediapipe:tasks-genai:0.10.35`) stays for the `.task` Lite model:
  fresh `LlmInferenceSession` per request, temperature 0.55, topK 30, topP 0.90, seed 42; the `.task`
  bundle embeds the Qwen ChatML template so a plain user prompt is passed.
- **Only one model in memory:** `LlmEngine` closes the other runtime when the active model changes.
  Retired model ids (like the old `qwen1.5b`) fall back to Gemma 4 E2B; `ModelManager` deletes retired
  model files and their XNNPACK caches on start so storage is returned.
- **Why not Gemma on MediaPipe?** Gemma `.task` bundles on Hugging Face are license-gated (HTTP 401),
  while the LiteRT-LM `.litertlm` Gemma 4 E2B release is ungated, newer and stronger. (The cloud brain
  additionally offers a Gemma-family Workers AI fallback: `@cf/aisingapore/gemma-sea-lion-v4-27b-it`.)

### Retrieval, grounding and citations

- **Chunking**: plain-text pages are grouped into ~2200-char pseudo-pages (PDF pages keep their real page
  numbers). Each page becomes focused chunks: a paragraph is one chunk, a short numbered/ALL-CAPS heading
  is glued to the paragraph after it, and only oversized paragraphs are split (at sentence boundaries);
  no chunk exceeds 420 chars.
- **Retrieval**: `Retriever.rank` tokenizes with a consistent light stemmer (`closes/closed/close → clos`),
  scores tf-idf with lower-weighted domain expansions (deadline → closes/locks/due; submit →
  submission/upload/portal; judged → rubric/scores/points; prizes → awards/winners/INR; rules →
  allowed/disqualification/eligible; team → members/roster), adds a topic-sentence/heading bonus and
  bigram matches, and returns the best chunks within the char budget.
- **Section continuation**: when a top-ranked chunk opens a numbered section or ends with `:`, Buddy
  pulls in the following chunks in reading order so the model sees the actual list items/rubric.
- **Citation verification & grounding** (`BuddyEngine.finalizeAnswer`): output is cleaned (stop markers,
  literal `\n`, stray `[20]` artifacts, `[Label]` unwrapping) and repetition-trimmed; cited pages that
  were not supplied are remapped to the best-overlapping excerpt; a citation is added if none was given.
  Uncited answers need ≥ 55 % of their content words grounded in the excerpts on-device (cloud answers
  need a retrieval hit), otherwise the honest "couldn't find" fallback is returned.

### Cloudflare Worker — "Buddy Control Room"

`../letscode-worker` is a single Cloudflare Worker (`src/index.js`) that serves the static dashboard
(`public/index.html`) and the API. It is **deployed on the account signed in to Wrangler on this machine
at `https://letscode-buddy.djalokyt27.workers.dev`** (permanent, not a temporary preview). Bindings in
`wrangler.jsonc`:

| Binding | Type | Purpose |
| --- | --- | --- |
| `AI` | Workers AI | LLM answers + TTS |
| `ROOM` | Durable Object `ControlRoom` (SQLite, migration `v2`) | **The shared fleet room** (one instance, `main`): phone roster (`devices` with name/role/event/app version/last seen), broadcast queue (`items`, 3-day TTL, max 80) and per-phone delivery receipts (`rcpt:<itemId>`). Requests are serialized so concurrent joins/acks/broadcasts can never overwrite each other. |
| `INBOX` | Durable Object `CodeInbox` (SQLite, migration `v1`) | Legacy per-code inbox, kept for older app builds. |
| `ASSETS` | Static assets (`./public`, `run_worker_first: ["/api/*"]`) | The Control Room website |
| `AI_TEXT_MODEL` | var | `@cf/meta/llama-3.3-70b-instruct-fp8-fast` |
| `AI_TEXT_FALLBACK` | var | first fallback `@cf/mistralai/mistral-small-3.1-24b-instruct` (built-in chain also tries Llama 4 Scout 17B, Gemma-family SEA-LION 27B, `gemma-3-12b-it` if the account allows it) |
| `TTS_MODEL`, `TTS_VOICE` | vars | `@cf/deepgram/aura-1`, `asteria` |

API:

| Method & path | Body / query | Result |
| --- | --- | --- |
| `GET /api/health` | — | `{ok, service: "letscode-buddy-control-room", version: "2.3.0", models:{…}, features:{ai, durableInbox, room, assets}}` |
| `GET /api/room/ws?deviceId=…&name=…` | WebSocket upgrade (query carries the phone's profile) | **Live push channel** for phones holding a socket (background service): the DO sends `{type:"hello", room}`, then `{type:"item", item}` the instant a matching broadcast is created and `{type:"cancel", id}` when a scheduled one is cancelled. Hibernatable WebSockets (`ctx.acceptWebSocket`); replies `{type:"pong"}` to `{"type":"ping"}` |
| `POST /api/room/join` | `{deviceId, name, role, event, appVersion, platform}` | **Phone poll + heartbeat:** registers/updates the phone, returns everything addressed to it (`items` for all phones + items targeted at this `deviceId`, each with this phone's `deliveredAt`) and `room:{online, total}` |
| `POST /api/room/ack` | `{deviceId, id}` | delivery receipt for one phone → `{ok, deliveredAt}` |
| `GET /api/room` | — | **Dashboard snapshot:** `{devices:[…online,live,lastSeen…], items:[… receipts, deliveredCount, targetCount, targetIds], stats:{online,total}, time}` — a phone is *online* if it holds a live socket **or** heartbeated in the last 50 s |
| `POST /api/room/broadcast` | `{kind:"message"\|"call", title, body, at?, to?:"all"\|deviceId}` | creates a broadcast (or single-phone item) |
| `POST /api/room/cancel` · `/delete` | `{id}` | cancels only while no phone has a receipt (else `409`) / removes item + receipts |
| `POST /api/room/forget` | `{deviceId}` | removes an (offline) phone from the roster |
| `POST /api/ai/answer` | `{code, system?, prompt, maxTokens?, temperature?}` | `{ok, text, model, ms}` — tries the primary model, then the fallback chain (`code` = the phone's device id, used only for validation) |
| `POST /api/tts` | `{code, text, voice?}` | raw `audio/mpeg` bytes (`x-tts-model` header), Aura → MeloTTS fallback |
| `GET /api/ai/probe?models=…` | — | diagnostic: which models the account can call |
| Legacy (`/api/inbox?code=`, `/api/reminders`, `/api/reminders/cancel\|delete`, `/api/ack` with `code`) | — | old per-code inbox, still supported for older builds |

The **website** (`public/index.html`) is a polished dark ink/lime/violet **fleet dashboard** — nothing
to pair, it opens straight into the room: status pill (*"Worker online · Llama 3.3 70B · Aura neural
voice"*), **Phones in the room** card (online/joined pills, each phone's name · role, event · app
version · *online now* / *last seen 3m ago*, and a **Send only to this phone** button; offline phones
get **Remove**), **Broadcast** composer (target chips *All connected phones (N)* + one chip per phone;
*Reminder message* / *Buddy call*; title/message; quick templates; Now / 10 min / 1 h / Pick date &
time; the send button names the action, e.g. *"Call all phones now"* or *"Send Ravi a reminder now"*),
and the **Broadcasts & receipts** queue (target badge *→ ALL PHONES* / *→ RAVI*, state badge
Scheduled / Queued / Delivered / Partial x/y / Cancelled, a receipt chip per phone with time,
*"Delivered to all 2 phones · last at 9:44 AM"*, Cancel only before the first receipt, Delete,
auto-refresh every 5 s and right after actions). `public/_headers` sets `Cache-Control: no-cache`,
`X-Content-Type-Options: nosniff` and `Referrer-Policy`. Lighthouse on the live page:
**Accessibility 1.0, Best Practices 1.0, SEO 1.0**.

#### Deploying / changing the Worker

The Worker is already live on your Cloudflare account with Wrangler logged in on this machine:

```powershell
cd D:\games\hackthonapps\letscode-worker
npx wrangler deploy          # redeploys https://letscode-buddy.djalokyt27.workers.dev
npx wrangler login           # only if the Wrangler session has expired
npx wrangler deploy --temporary   # alternative: 60-minute preview account + claim URL, no login
```

To change models, edit `AI_TEXT_MODEL` / `TTS_MODEL` in `wrangler.jsonc` and redeploy; check what your
account can call with `https://letscode-buddy.djalokyt27.workers.dev/api/ai/probe`. The app's built-in
Worker URL comes from `buildConfigField DEFAULT_WORKER_URL` in `app/build.gradle.kts`; to point a custom
build at another deployment, change that value (or paste the URL in **Settings → Control Room → Worker
URL** → **Save & connect**). Every phone connects with the same room — there is nothing to type on the
website.

### Auto-connect, broadcasts, calls and receipts

- **Identity:** on first launch the app generates a stable device id (`D` + 12 letters/digits) and
  stores it with the settings (`AppSettings.deviceId`, mirrored in `RuntimePrefs`). Installs upgraded
  from the old pairing-code builds drop their old cloud rows, mint a device id, and switch a blank
  Worker URL to the built-in Worker (`BuildConfig.DEFAULT_WORKER_URL`).
- **`CloudSync.syncNow()`** = one `POST /api/room/join` round-trip carrying this phone's device id,
  name, role, event, app version and platform. That registers/heartbeats the phone (online = seen in
  the last 50 s) and returns every item addressed to it — broadcasts (`to: "all"`) plus items targeted
  at this phone — with this phone's delivery receipt already merged in (`deliveredAt`). Each item is
  recorded in Room's `cloud_events` table (`pending / scheduled / delivered / cancelled`) so the same
  item is never delivered twice, even if the server forgot or the phone re-syncs.
- A due `message` → notification on channel `buddy_reminders` (title + body) + `POST /api/room/ack`.
- A due `call` → `CallCoordinator.ring(CallReason.CLOUD_CALL)` full-screen incoming call when the app is
  in the foreground, or a high-priority incoming-call notification with full-screen intent otherwise.
  The message becomes Buddy's spoken briefing; follow-up questions are answered from the handbook.
- Future items are armed with `AlarmManager` (`ScheduledCallEntity.key = "cloud_<id>"`); when the alarm
  fires (`CallAlarmReceiver`) the row is removed and the receipt is posted. A cancelled item makes the
  next sync remove the armed alarm. Deleting a cloud row in Plan only removes it from *this* phone
  (broadcasts stay for everyone else); the Worker refuses to cancel an item once any phone has a
  receipt.
- **Background link (closed app):** `CloudLinkService` — a `specialUse` foreground service with a
  silent, ongoing *"Let's Code is connected"* notification (channel `buddy_link`, low importance) —
  holds a WebSocket to `/api/room/ws` (OkHttp, 15 s ping frames). On `{type:"item"}` it calls
  `CloudSync.handleStreamedItem(item)` (same mutex-guarded, idempotent `processItem` pipeline: Room
  `cloud_events` `pending → delivered`, receipt ack; a due call goes through `CallNotifier.showIncoming`
  with a full-screen intent, which wakes the screen and shows the incoming-call overlay over the lock
  screen); on `{type:"cancel"}` it calls `handleCancel(id)` to disarm the local alarm. While connected
  it reconciles over HTTP every 60 s; if the socket drops it reconnects with backoff and reconciles
  first. `START_STICKY`, nothing in `onTaskRemoved` → survives swiping the app from Recents; started
  when the app opens and from `BootReceiver` after reboot/app update; stopped/started by the
  **Stay reachable when closed** switch. The Worker treats a phone with an open socket as *online*.
- Polling: every 15 s while the app is resumed, plus a 15-minute periodic `CloudSyncWorker`
  (WorkManager, unique name `buddy-cloud-sync`) enqueued at app start as a last-resort fallback.
  Manual **Sync now** is in Settings.

### Voice

- **Cloud neural voice** (`CloudVoicePlayer`): when `cloudVoice` is on, a Worker is configured and the
  device is online, `CallViewModel.speakSuspending` posts the line to `/api/tts`, receives MP3 bytes and
  plays them with `MediaPlayer` on `USAGE_VOICE_COMMUNICATION`, waiting (with a timeout) for completion
  before moving to the next call phase. `TtsSpeaker` is only used if the cloud voice fails or is off.
- **Device voice** (`TtsSpeaker`): Android `TextToSpeech`, US English with locale fallback,
  voice-communication audio attributes, 2-second init timeout → **paced silent fallback**
  (`estimateSpeechMs`, ~2.7 words/s) so a missing TTS engine can never hang a call.
- **Listening**: `SpeechRecognizerManager` (partial results, offline preference); missing service or
  repeated errors switch the call to typed questions automatically.
- **Call state machine** (`CallViewModel`): `INCOMING → CONNECTING → SPEAKING (greeting) → THINKING
  (briefing) → SPEAKING → LISTENING ⇄ THINKING → … → ENDED`. `RingtonePlayer` loops the default ringtone
  with vibration while ringing (honouring the haptics setting). Audio routes to speakerphone via
  `MODE_IN_COMMUNICATION` + `setCommunicationDevice` and is restored on hang-up.

### Persistence & runtime config

- **Room 2.8** (version 2, migration `1→2` adds `messages.engine` and the `cloud_events` table):
  documents, chunks, messages, tasks, scheduled calls, cloud events, call logs.
- **DataStore Preferences**: one JSON-encoded `AppSettings` blob — `modelId` (default `gemma4e2b`),
  `workerUrl`, `pairCode` (auto-generated 6-char code from an unambiguous alphabet), `cloudAi`,
  `cloudVoice`.
- **`RuntimePrefs`** (SharedPreferences `buddy_runtime`): synchronous mirror of those fields so the
  call/alarm receivers can check cloud voice/AI and the Worker config without suspending.

### Project layout

```
LetsCode/app/src/main/java/com/letscode/buddy/
├─ MainActivity.kt, LetsCodeApp.kt (WorkManager enqueue), ServiceLocator.kt (engine/cloud/voice singletons)
├─ ai/        LlmEngine (LiteRT-LM + MediaPipe backends, streaming, loop cancel), ModelManager (BuddyModels,
│             multi-model download, retired-model sweep), BuddyEngine (hybrid cloud/local RAG, citations,
│             grounding, checklist), TextGuard, TextPipeline (Chunker, Retriever), Prompting
├─ net/       CloudClient (health, inbox, ack, cancel, aiAnswer, tts, prettyModelName)
├─ calls/     CallScheduler, CallAlarmReceiver (incl. cloud rows), CallActionReceiver, BootReceiver,
│             CallNotifier (call + reminder channels), CallCoordinator, CloudSync, CloudSyncWorker, AppVisibility
├─ core/      Models (CallReason incl. CLOUD_CALL/CLOUD_MESSAGE), RuntimePrefs (ModelIds: GEMMA_4_E2B, QWEN_0_5B),
│             TimeFmt/Countdown, ScheduleCalc, PermissionChecks
├─ data/      SettingsStore, db/ (AppDatabase v2 + MIGRATION_1_2, Entities, Daos)
├─ docs/      DocumentImporter (PDFBox-Android / TXT / paste / sample asset)
├─ voice/     CloudVoicePlayer (MediaPlayer), TtsSpeaker (init timeout + paced fallback),
│             SpeechRecognizerManager, RingtonePlayer
└─ ui/        AppRoot + ViewModels (AppViewModel incl. hackathon-day briefs, cloud config/sync; CallViewModel;
              ChatViewModel), theme/, components/ (BuddyOrb, BuddyKit, BuddyMarkdown, DateTimeField),
              onboarding/, screens/ (Home, Chat, Docs, Plan, Settings), call/CallScreen
app/src/main/assets/sample_handbook.txt       Evergreen fictional "HackNite 2026" handbook (weekday times, no fixed dates)
app/src/test/java/com/letscode/buddy/         36 tests (below)
../letscode-worker/                           Cloudflare Worker (src/index.js), Control Room site (public/index.html), wrangler.jsonc
../screenshots/                               emulator screenshots incl. the v2.1 Gemma verification run
```

---

## Building

Toolchain used for the verified build (all local, under `../tools/`):

- JDK 21 (`tools/jdk/jdk-21.0.13.1+2`)
- Android SDK with platform `android-36`, build-tools `36.0.0`, platform-tools (`tools/android-sdk`); `local.properties` → `sdk.dir`
- Gradle 8.14.3 (`tools/gradle/gradle-8.14.3`) + generated Gradle wrapper — AGP 8.13.2, **Kotlin 2.3.21**
  (Compose + serialization plugins at the same version), **KSP 2.3.16**, Compose BOM 2025.12.01, Room 2.8.4,
  DataStore 1.1.7, `tasks-genai 0.10.35` (MediaPipe), **`litertlm-android 0.20.1`** (LiteRT-LM; needs
  Kotlin 2.3+ metadata, hence the Kotlin 2.3.21 toolchain), **okhttp 4.12.0** (live WebSocket link),
  pdfbox-android 2.0.27.0, work-runtime-ktx 2.10.1
- Worker: Node 26 + Wrangler 4.x (`letscode-worker/package.json`; `npm install` first if `node_modules` is missing)
- App version 2.3.0 (versionCode 5); the APK is ~194 MB because it ships the native runtimes for both
  LiteRT-LM and MediaPipe (arm64-v8a + x86_64).

From PowerShell:

```powershell
$env:JAVA_HOME = "D:\games\hackthonapps\tools\jdk\jdk-21.0.13.1+2"
$env:ANDROID_HOME = "D:\games\hackthonapps\tools\android-sdk"
& "D:\games\hackthonapps\tools\gradle\gradle-8.14.3\bin\gradle.bat" -p D:\games\hackthonapps\LetsCode assembleDebug
```

Unit tests (first run downloads Robolectric's Android runtime jars — internet needed once):

```powershell
& "D:\games\hackthonapps\tools\gradle\gradle-8.14.3\bin\gradle.bat" -p D:\games\hackthonapps\LetsCode testDebugUnitTest
```

Lint: `… lintDebug` (0 errors; warnings are dependency-update notices and a few deprecation/inlined-API notices).

Output APK: `app/build/outputs/apk/debug/app-debug.apk` (also copied to `../LetsCode-debug.apk`).

Running on a device or emulator:

```powershell
adb install -r D:\games\hackthonapps\LetsCode-debug.apk
adb shell am start -n com.letscode.buddy/.MainActivity
```

> The first launch needs internet for the model download you choose (2.5 GB for Gemma 4 E2B, 521 MB
> for the Lite model) and, if you use the cloud features, to reach your Worker. After that, airplane
> mode is fine (on-device mode). On this machine the emulator SDK lives at `C:\Tools\android-sdk`; the
> verification AVD `oc-test35` (API 35) runs with `-memory 8192` for Gemma 4 E2B.

Deploying the Worker:

```powershell
cd D:\games\hackthonapps\letscode-worker
npm install
npx wrangler deploy          # uses the signed-in account → https://letscode-buddy.djalokyt27.workers.dev
```

---

## Demo script

1. **Phones** → install the APK on one or more phones and finish onboarding (name, role, event; defaults =
   kickoff Friday 18:00, deadline Sunday 09:00; allow notifications). **That's the whole setup** — each
   phone joins the Control Room on its own and shows up on the website within seconds, with no code to
   type or paste.
2. **Website** → open `https://letscode-buddy.djalokyt27.workers.dev` → *Phones in the room* lists every
   connected phone (online/last seen) → keep **All connected phones (N)** selected → send a **Reminder
   message** (e.g. the *Lunch is served* style template) → every phone posts the notification within
   ~15 s and the card fills with *"✓ Ari · 9:44 AM · ✓ Ravi · 9:44 AM"*. Switch to **☎ Buddy call** → **Call
   all phones now** → all phones ring full-screen at once; answer on each → neural voice → ask a
   follow-up → **End**. Or pick one phone chip / *Send only to this phone* to message a single phone.
   Try **In 10 minutes** → *Scheduled*, then **Cancel** before any phone receives it.
3. **Home** → **Load sample**. Optionally **On-device brain → Download 2.5 GB** for Gemma 4 E2B offline
   (the Lite 0.5B model is there for small phones).
4. **Chat** → ask *"What is the submission deadline?"*, *"What do I need to submit?"*, *"How are projects
   judged?"*, *"What prizes can I win?"*, *"What are the team rules?"* → streamed answers with page
   citations and the engine footer. Ask *"Who won the football world cup?"* → honest "couldn't find"
   without an LLM call. Turn on airplane mode and ask again → **Gemma 4 E2B on-device** takes over.
5. **Plan** → **Generate my checklist** (or Re-scan) → tasks extracted by the model; check the Reliability
   card; see the hackathon-day **Day 2 / Day 3 morning brief** calls; schedule a custom call; **Ring in
   10s** → lock the phone → Buddy rings. Answer → greeting → voice or typed Q&A → **End** → Call history.
6. **Settings** → *Control Room* shows this phone auto-joined in the room (name · role · device id),
   **Sync now**, **Website**, the Cloud AI / neural voice switches; switch on-device model / download /
   pause / delete, speech rate + **Hear a sample**, theme, profile save + reschedule.

---

## Permissions

| Permission | Why |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Model downloads, your Control Room Worker (cloud AI, neural voice, reminders/calls inbox). |
| `POST_NOTIFICATIONS` | Incoming-call notification and reminder messages (requested after onboarding; status shown in Plan). |
| `USE_FULL_SCREEN_INTENT` | Incoming-call screen over the lock screen (Android 14+ user toggle; status shown in Plan). |
| `SCHEDULE_EXACT_ALARM` | Ring exactly at kickoff/deadline/hackathon-day calls (`canScheduleExactAlarms` checked; on Android 14+ user grants via the Alarms & reminders page linked from Plan; inexact fallback otherwise). |
| `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` | Hands-free voice Q&A, in-call audio routing (typed input fallback always available). |
| `VIBRATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` | Ringing vibration, screen wake, re-arming alarms after reboot/update/time change. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | `CloudLinkService` — the quiet always-on background link ("Stay reachable when closed") that receives pushed reminders/calls while the app is closed. Shows a low-priority ongoing notification; can be switched off in Settings → Control Room. |

---

## Tests & verification status

`assembleDebug` ✅ · `testDebugUnitTest` ✅ **108/108 passing** (v4.4.0 — auto update + UpdateManager tests) · `assembleRelease` ✅ (R8, arm64-v8a, 18,889,812 bytes) · installed & exercised on the Android 15 emulator ✅ · Worker + landing page live on Cloudflare ✅.

| Suite | Tests | What it proves |
| --- | --- | --- |
| `TextPipelineTest` (pure JVM) | 9 | Paragraph pagination keeps order; oversized paragraphs split at sentence boundaries; paragraphs stay separate and headings glue to their body; chunk bounds/ordering/page numbers; retrieval ranks the direct-answer chunk first and respects the context char budget; stopword/empty queries. |
| `PromptingTest` (pure JVM) | 8 | Plain user prompts keep instruction → excerpts → history → question order and never contain ChatML role tokens; stop-marker cleanup incl. literal `\n`; citations in `[p.N]` / `(p.N)` / `page N`; speech stripping; strict pipe-task parser; loose numbered-list parser with heading/detail splitting and day/time detection. |
| `ScheduleCalcTest` (pure JVM) | 7 | Next daily occurrence (later today, exact-minute rollover, midnight, clamping) and advancing repeating calls after they fire / after missed time. |
| `TextGuardTest` (pure JVM) | 7 | Normal cited answers are untouched; repeated sentences / lines / phrases / long blocks are detected and trimmed; cloud + TTS model ids get friendly names; Worker URL normalisation and device-id / code normalisation (` cnu-z8y ` → `CNUZ8Y`). |
| `ModelCatalogTest` (pure JVM) | 3 | Default on-device model is **Gemma 4 E2B Instruct** on **LiteRT-LM** (`gemma4e2b`, `.litertlm`, exact 2,481,831,936 bytes, 2.5 GB); the retired `qwen1.5b` id falls back to it; the Lite model stays on MediaPipe (`.task`, `qwen0.5b`) and the catalog is exactly those two options. |
| `CoachLogicTest` (pure JVM, 16 tests) | 16 | HACKNITE event clock · time-aware MVP blocks · realistic scope options · adaptive first-30 checklist · pitch/README/error fallbacks · progress mirror · panic next-15 steps · Team Finder ranking · role split · quiet hours · ICS export · crash courses |
| `AppIntegrationTest` (Robolectric, Android 15 SDK 35 sandbox) | 1 | End-to-end with real Android APIs: **auto-connect defaults** (Worker URL = `BuildConfig.DEFAULT_WORKER_URL` = `https://letscode-buddy.djalokyt27.workers.dev`, a `D…` device id is minted on first launch); onboarding → 4 built-in calls + a `Day N morning brief` for each hackathon day inserted and armed in `AlarmManager`; moving the deadline re-plans the hackathon-day briefs while preserving a disabled kickoff call; sample handbook import (49 chunks); a real PDF parsed page-by-page; pasted-text import; delete cascades; RAG `ask` against a fake streaming LLM asserts plain prompt without ChatML, correct excerpt ranked first, citations `[p.1]`, invented `[p.99]` remapped, missing citation auto-added, stray `[20]` removed, ungrounded answers rejected as not-found, section lead-in pulls in the list items, `answer.engine` label; briefing; checklist; tasks; custom + test call rows; daily brief toggle/time; profile reschedule; DataStore round-trip; call notification shape. |
| `UiSmokeTest` (Robolectric + Compose, real `MainActivity`, SDK 34 sandbox) | 1 | Renders the actual app and clicks through: splash → onboarding → Home → sample handbook → Docs → Chat (offline sandbox, no cloud and no model → graceful inline error) → Plan (scheduled calls, reliability card, call history) → Settings (profile, **Control Room** auto-join card, **On-device brain** with Gemma 4 E2B "Download 2.5 GB" + Qwen Lite, voice, appearance, about) → Home → incoming call overlay → Decline → "Call me now" (`BUDDY · CLOUD + ON-DEVICE`, greeting caption) → End → "Call ended" → Done. (Robolectric tests never hit the network: `CloudClient` fails fast under the Robolectric runtime.) |

The Worker's endpoints were additionally probed with HTTP requests: `/api/health` (v2.2.0,
`features.room: true`), `/api/ai/answer` (grounded answer with `[p.1]` in 875 ms), `/api/tts`
(30,250-byte MP3 in 512 ms), the room API (`/api/room/join`, `/api/room`, `/api/room/broadcast`,
`/api/room/ack`, `/api/room/cancel`, `/api/room/delete`, `/api/room/forget`) including a scripted
two-device join → broadcast → ack → receipt → cancel/refuse/delete run, the legacy per-code inbox with a
6-way concurrent add + 3-way concurrent ack stress test (no lost items), and the end-to-end two-phone
broadcast / notification / call / neural-voice flow described in the table at the top.

### Honest caveats

- **Audio was not heard on the emulator:** the AOSP Android 15 image has no TTS / speech-recognition
  engine and nothing is routed to host speakers. Neural voice playback, `MediaPlayer` decoding and call
  pacing were verified through logs and state; microphone listening and local device TTS execute on
  hardware.
- **Gemma 4 E2B size & speed:** 2.5 GB download and roughly 0.8 GB weights + memory-mapped embeddings
  when loaded; the emulator ran with 8 GB AVD RAM. On the emulator's software CPU, short answers take
  ~10 s and long list/rubric answers 14–23 s after the model is loaded (real phone CPUs and GPU/NPU
  backends are faster; the engine is already configured for CPU + XNNPACK with up to 4 threads). After a
  download, expect ~1.9 GB free on a 5.8 GB data partition (model + ~790 MB XNNPACK cache). Cloud mode
  needs no on-device model at all, and the 521 MB Lite model is there for small phones.
- **Cloud mode is not offline:** answers, briefings and neural voice need network access to your Worker;
  offline, Buddy falls back to the installed on-device model and device TTS (or paced captions).
- **Delivery when the app is closed:** with **Stay reachable when closed** on (default) a foreground
  service holds a WebSocket, so "Now" broadcasts arrive in ~1 s with the app swiped away or the screen
  off, and the phone shows *online* the whole time. If that switch is turned off (or the phone kills
  the service), delivery falls back to foreground polling every 15 s while the app is open, the
  15-minute WorkManager window and locally armed alarms for scheduled items. **Force-stopping** the app
  from Android Settings kills the service and nothing (without Firebase Cloud Messaging) can wake it
  until the app is opened again; some aggressive OEM battery managers can also stop background
  services — exempt the app from battery optimisation for a hackathon day. The call overlay
  auto-times-out after ~30 s of unanswered ringing, leaving a missed-call entry. There is no FCM push
  (that would need a Firebase project).
- **Workers AI model availability** varies by account and changes over time — the Worker falls back
  automatically through its chain, and `/api/ai/probe` lists what the account can call.

## Known limitations

- The bundled HackNite sample handbook is fictional and uses weekday-based times (Friday 18:00 kickoff,
  Sunday 09:00 deadline) with no calendar dates, so it stays evergreen and lines up with onboarding defaults.
- Scanned/image-only PDFs have no selectable text and are rejected with a hint to paste the text instead.
- Voice recognition depends on the phone's speech service; if it is missing or keeps failing, calls switch
  to typed questions automatically. Likewise, if TTS and cloud voice are both unavailable, the call
  proceeds silently with captions.
- Android 14+ does not grant exact alarms or full-screen intents by default; the in-app Plan → Reliability
  check card links straight to the needed system toggles. Without exact alarms, Buddy falls back to inexact
  alarms, and without full-screen intent permission Android shows a heads-up notification you can tap to answer.
- **The room is open to anyone who has the Worker URL** (kept simple for a hackathon: phones join with
  just a device id, no account or token). Anyone with the site link can see connected phones' names and
  send them broadcasts, so share the link only with organizers. To lock it down, put Cloudflare Access
  in front of the Worker or add a shared admin key; items older than 3 days and phones unseen for 30
  days are pruned automatically, and the queue is capped at 80 items.


---

## License

Let's Code is released under the **MIT License** — see [`../LICENSE`](../LICENSE) and [`../THIRD_PARTY_NOTICES.md`](../THIRD_PARTY_NOTICES.md). You may reuse, rebrand and redistribute it as an event template with attribution. The optional Gemma 4 E2B weights are downloaded by the participant from Hugging Face and remain under Google's Gemma Terms of Use; they are not bundled in the APK or repository.
