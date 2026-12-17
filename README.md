# Let's Code — HackNite 2026 Android app downloads

**Download page:** https://letscode-app.djalokyt27.workers.dev/
**Direct APK:** https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk

Let's Code is the free Android companion app for **HackNite 2026** participants: handbook Q&A with
page citations, natural voice calls, instant organizer reminders and calls, an offline Gemma mode,
and the **AI Bridge** that turns a participant's phone into a local OpenAI-compatible endpoint for
the app they are building.

## Release v2.7.0 — HackNite 2026

- APK: `LetsCode-v2.7.0.apk`
- Size: 185.6 MB (194,570,098 bytes)
- Requires: Android 8.0+ (minSdk 26)
- SHA-256: `f13d4193ad8356b02af08fdc4de8b6b052ae54d98c768617d88681e4e88f7878`

### What's new

- **Microphone + call voice fixed:** microphone permission is requested automatically when a call
  starts; speech recognition now uses the phone's language and is allowed to use the online
  recognizer (the forced offline-only setting that made voice fail even with permission granted was
  removed); SpeechRecognizer calls are marshalled to the main thread.
- **Type during a call:** if speech recognition isn't available (or you prefer typing), the Type box
  opens automatically with the keyboard. Type a question, send it, Buddy answers out loud, and the
  keyboard returns for the next question. The keyboard Send key also sends the question.
- **HackNite 2026 everywhere:** renamed from HackNova to HackNite across the app, sample handbook,
  onboarding, tests, download page and organizer control panel. Existing profiles migrate
  automatically.
- **Participant-only edition (from v2.6.0):** no organizer/admin controls in the APK, no dashboard
  links, no URL field, no role picker; every profile is locked to Participant.

The APK is attached to the [v2.7.0 release](https://github.com/geethudinoyt/letscode-app/releases/tag/v2.7.0)
and served through the download page above.

## Install

1. Download the APK on an Android phone from the download page.
2. Open it and allow installs from Chrome/Files if Android asks.
3. Open Let's Code, finish onboarding, allow notifications and full-screen intents for calls.
4. For a Buddy call, allow microphone access when prompted — or just type your question.
5. For the AI Bridge: **Home → AI Bridge for your app → Start bridge** (guest mode works
   immediately; signing in with your own Kilo account is optional).

The AI Bridge listens only on `127.0.0.1:8787` and uses a
per-install local API key. For a laptop app, run `adb forward tcp:8787 tcp:8787` and call
`http://127.0.0.1:8787/v1`.

## Notes

- AI Bridge connects to Kilo AI Gateway. Not affiliated with or endorsed by Kilo Code / Anaconda.
- Free model routes may log prompts — do not send personal or confidential data.