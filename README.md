# Let's Code — Android app downloads

**Download page:** https://letscode-app.djalokyt27.workers.dev/
**Direct APK:** https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk

Let's Code is the free Android companion app for HackNova 2026 participants: handbook Q&A with
page citations, natural voice calls, instant organizer reminders and calls, an offline Gemma mode,
and the **AI Bridge** that turns a participant's phone into a local OpenAI-compatible endpoint for
the app they are building.

## Release v2.6.0 — Participant Edition

- APK: `LetsCode-v2.6.0.apk`
- Size: 185.6 MB (194,570,098 bytes)
- Requires: Android 8.0+ (minSdk 26)
- SHA-256: `e4b1a31a51fc0bbcef69045ae1f3a44473e6268c9f90f5cbf9d9fd11496ab35a`

This update removes all organizer/admin controls from the APK: no dashboard links, no Worker URL
field, no sync/test/website buttons and no role picker. Every profile is locked to **Participant**
(existing profiles are migrated), while organizer alerts, WhatsApp-style calls, cloud/offline AI
and the AI Bridge keep working automatically.

The APK is attached to the [v2.6.0 release](https://github.com/geethudinoyt/letscode-app/releases/tag/v2.6.0)
and served through the download page above.

## Install

1. Download the APK on an Android phone from the download page.
2. Open it and allow installs from Chrome/Files if Android asks.
3. Open Let's Code, finish onboarding, allow notifications and full-screen intents for calls.
4. For the AI Bridge: **Home → AI Bridge for your app → Start bridge** (guest mode works
   immediately; signing in with your own Kilo account is optional).

The AI Bridge listens only on `127.0.0.1:8787` and uses a per-install local API key. For a laptop
app, run `adb forward tcp:8787 tcp:8787` and call `http://127.0.0.1:8787/v1`.

## Notes

- AI Bridge connects to Kilo AI Gateway. Not affiliated with or endorsed by Kilo Code / Anaconda.
- Free model routes may log prompts — do not send personal or confidential data.