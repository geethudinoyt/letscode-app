# Third-party notices

Let's Code is released under the **MIT License** (see [`LICENSE`](LICENSE)). It builds on the
open-source projects and third-party services below. This summary is provided for attribution and
convenience; each component's own license governs that component, and the full license texts ship
with the corresponding Maven/npm packages.

## Android app

| Component | License | Notes |
| --- | --- | --- |
| AndroidX / Jetpack (Core, Activity, Lifecycle, Compose UI, Foundation, Material 3, Material Icons Extended, Room, DataStore, WorkManager) | Apache-2.0 | Google / Android Open Source Project |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | Apache-2.0 | JetBrains |
| OkHttp | Apache-2.0 | Square |
| PDFBox-Android | Apache-2.0 | Tom Roush / Apache PDFBox; used for PDF text extraction |
| LiteRT-LM (`litertlm-android`) | Apache-2.0 | Google; on-device inference runtime bundled in the APK (~10 MB compressed on arm64) |
| Gemma 4 E2B Instruct weights (optional download) | Gemma Terms of Use | Downloaded by the participant from Hugging Face `litert-community/gemma-4-E2B-it-litert-lm` only if they choose offline AI. **Not bundled** in the APK or repository. Review Google's Gemma Terms of Use before redistributing the weights. |
| Space Grotesk | SIL Open Font License 1.1 | Florian Karsten |
| JetBrains Mono | SIL Open Font License 1.1 | JetBrains |

## Cloudflare Workers

| Component | License / terms | Notes |
| --- | --- | --- |
| Wrangler, Workers runtime, Durable Objects, Workers AI, KV/storage APIs | Cloudflare Developer Platform terms | Deployed under the organizer's own Cloudflare account |
| AI models called through Workers AI (e.g. `@cf/meta/llama-3.3-70b-instruct-fp8-fast`, Mistral Small 3.1, Llama 4 Scout, Gemma SEA-LION, `@cf/deepgram/aura-1`, MeloTTS) | Each model's provider license / Cloudflare terms | Not redistributed; invoked at runtime by the Worker |
| Kilo AI Gateway | Third-party service terms | Used by the optional AI Bridge; not affiliated with or endorsed by Kilo Code / Anaconda |

## Cloudflare Worker source notes

The Worker source (`letscode-worker/`) is original code written for this project except for the
platform-provided modules (`cloudflare:workers`) and the deployment tooling listed above.

## Model outputs and content

Participants and organizers are responsible for the documents they upload and the prompts they
send. Free model routes may log prompts; do not send personal, confidential or proprietary data.
