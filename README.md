# Let's Code — HackNite 2026

The official Android companion app and shared backend for **HackNite 2026** participants.

> **Download page:** https://letscode-app.djalokyt27.workers.dev/  
> **Direct APK:** https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk  
> **Current release:** [v2.8.0 — Buddy Agent + Hackathon Autopilot](https://github.com/geethudinoyt/letscode-app/releases/tag/v2.8.0)  
> **Organizer Control Room:** https://letscode-buddy.djalokyt27.workers.dev/

Let's Code is a native Android app (Kotlin + Jetpack Compose, Material 3) plus two Cloudflare
Workers. It answers questions from the HackNite handbook with page citations, rings participants
for kickoff/deadlines, breaks, meals and organizer announcements, works offline with an on-device
Gemma model, includes **Buddy Agent** that turns chat and live calls into scheduled calls and
tasks, and ships **AI Bridge** — a local OpenAI-compatible endpoint for the app each participant
is building.

## Download v2.8.0

| | |
| --- | --- |
| File | `LetsCode-v2.8.0.apk` (attached to the GitHub Release) |
| Size | 185.8 MB (194,850,489 bytes) |
| Requires | Android 8.0+ (minSdk 26) |
| Version | 2.8.0, build 10 (versionCode 10) |
| SHA-256 | `9a0f5226910d84c246db3322c17938ad83501b96a5307a9d1d4f854baf421293` |

Install directly on an Android phone from the download page, or:

```powershell
adb install -r LetsCode-v2.8.0.apk
```

## Features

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
- **Participant-only edition** — every profile is locked to Participant. No organizer/admin
  controls, dashboard links, Worker URL field, role picker, sync/test buttons or Website button
  exist in the APK. Old profiles migrate automatically.
- **HackNite 2026** — event name updated across the app, onboarding, sample handbook, tests,
  download page and organizer control panel. Old `HackNova 2026` profiles migrate to HackNite.
- **Handbook Q&A with page citations** — import PDF/TXT/MD, chunk + index locally in SQLite,
  retrieve the best passages, and answer with `[p.N]` citations using cloud Workers AI or the
  on-device model.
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
  voice. The dashboard URL is intentionally not linked from participant surfaces.
- **Offline mode** — optional on-device Gemma 4 E2B (LiteRT-LM) and Qwen 0.5B Lite models, with
  Cloudflare Workers AI fallback when online.

## Repository layout

```text
LetsCode/                 Android app (Kotlin, Jetpack Compose, Gradle)
  app/src/main/           UI, AI engine, calls, speech, agent, Room DB, AI Bridge, assets
  app/src/test/           Unit + Robolectric integration/UI tests
  app/build.gradle.kts    Application config, dependencies, versioning
letscode-worker/          Cloudflare Worker: Control Room dashboard, Durable Object room,
                          WebSocket push, Workers AI answers/TTS, OAuth client metadata doc
letscode-app-site/        Cloudflare Worker: public download landing page + APK redirect
```

## Build & test the Android app

Requirements: JDK 17–21, Android SDK platform 36 + build-tools 36 (or Android Studio). Gradle
wrapper `gradle-8.14.3` is included.

```powershell
cd LetsCode
# local.properties should point at your Android SDK (not committed)
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Output: `LetsCode/app/build/outputs/apk/debug/app-debug.apk`.

Tests cover the handbook/chunker/prompt pipeline, schedules, text guard, AI Bridge loopback server
(auth, CORS, JSON proxying, SSE streaming, model alias rewrite), grouped/ongoing/missed-call
notifications, the Buddy Agent parser (50+ phrasings), the hackathon autopilot timeline generator,
the agent lifecycle in chat/calls, and Robolectric UI/integration flows. Current result:
**59 tests, 0 failures**.

## Deploy the Workers

Both Workers use Wrangler. Authenticate once with `npx wrangler login` or `CLOUDFLARE_API_TOKEN`.

### Control Room Worker (`letscode-worker`)

```powershell
cd letscode-worker
npm install
npx wrangler deploy
```

Bindings in `wrangler.jsonc`: Workers AI (`AI`), Durable Objects (`INBOX`, `ROOM`) and static
assets. It serves the organizer dashboard, `/api/room/*` push/ack/telemetry endpoints, cloud
answers/TTS, and `/api/oauth/client.json` (Kilo OAuth Client ID Metadata Document). No provider
secrets are stored in the repo.

### Download site Worker (`letscode-app-site`)

```powershell
cd letscode-app-site
npm install
npx wrangler deploy
```

Live at https://letscode-app.djalokyt27.workers.dev/. The Worker serves the landing page and
redirects `/download/LetsCode.apk` to the GitHub Release APK asset (the 195 MB APK cannot fit
Cloudflare's 25 MiB per-asset limit). Update `RELEASE` in `src/index.js` and the version/checksum
text in `public/index.html` when publishing a new APK.

## Publishing a release

1. Bump `versionCode` / `versionName` in `LetsCode/app/build.gradle.kts`, rebuild and run tests.
2. Create a GitHub Release and upload the APK as an asset (e.g. `LetsCode-v2.8.0.apk`).
3. Update `RELEASE` in `letscode-app-site/src/index.js` and the visible version / SHA-256 /
   download links in `letscode-app-site/public/index.html`; deploy the site Worker.
4. Verify the branded download redirects to the asset and the full downloaded file matches the
   published SHA-256.

## Privacy, safety and attribution

- Documents, chats and call transcripts are stored in the app's private storage. No account, ads or
  analytics inside the app.
- Agent commands (reminders, breaks, focus sessions, tasks, autopilot) are processed entirely on
  the phone; nothing about them leaves the device.
- Cloud answers send only the retrieved handbook excerpts to the Control Room Worker. AI Bridge
  requests go directly from the phone to Kilo AI Gateway using the participant's OAuth session (or
  anonymous guest route).
- Free model routes may log prompts or use them for improvement — **do not send personal,
  confidential or proprietary data**.
- AI Bridge is an independent integration and is **not affiliated with or endorsed by Kilo Code /
  Anaconda**. It does not run or bundle the Kilo CLI.
- The organizer dashboard is intentionally not linked from the participant landing page or app UI.
