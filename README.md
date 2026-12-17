# Let's Code — Android app downloads

**Landing page:** https://letscode-app.djalokyt27.workers.dev/
**Download APK:** https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk
**Control Room:** https://letscode-buddy.djalokyt27.workers.dev/

Let's Code is the free Android companion app for HackNova 2026: handbook Q&A with page citations,
natural voice calls, WhatsApp-style reminder and call notifications, an offline Gemma mode, and the
**AI Bridge** that turns a participant's phone into a local OpenAI-compatible endpoint for the app
they are building.

## Release v2.5.0

- APK: `LetsCode-v2.5.0.apk`
- Size: 185.6 MB (194,586,506 bytes)
- Requires: Android 8.0+ (minSdk 26)
- SHA-256: `bc7126933b25f2fe289bfc23998366455d1b259e2b806df1f61c138383fbea5a`

The APK is attached to the [v2.5.0 release](https://github.com/geethudinoyt/letscode-app/releases/tag/v2.5.0).

## Install

1. Download the APK on an Android phone from the landing page.
2. Open it and allow installs from Chrome/Files if Android asks.
3. Open Let's Code, finish onboarding, allow notifications and full-screen intents for calls.
4. For the AI Bridge: **Home → AI Bridge for your app → Start bridge** (guest mode works
   immediately; signing in with your own Kilo account is optional).

The AI Bridge listens only on `127.0.0.1:8787` and uses a per-install local API key. For a laptop
app, run `adb forward tcp:8787 tcp:8787` and call `http://127.0.0.1:8787/v1`.

## Notes

- AI Bridge connects to Kilo AI Gateway. Not affiliated with or endorsed by Kilo Code / Anaconda.
- Free model routes may log prompts — do not send personal or confidential data.