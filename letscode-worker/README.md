# Let's Code — Buddy Control Room Worker

A single Cloudflare Worker that gives the **Let's Code** Android app (see [`../LetsCode`](../LetsCode)):

- a **fleet Control Room website** (`public/index.html`) where every phone running the app appears
  automatically — no pairing codes — and organizers can **broadcast reminder notifications and Buddy
  calls to all connected phones at once** (or target a single phone), watching live per-phone delivery receipts,
- a shared **Durable Object room** (`ControlRoom`, bound as `ROOM`): phone roster + presence, the
  broadcast queue and one receipt per phone per item (requests are serialized so concurrent
  joins/acks/broadcasts never clobber each other),
- a **live WebSocket push channel** (`GET /api/room/ws`, hibernatable Durable Object WebSockets): the
  app's background service holds the socket open, so the moment a broadcast is created the Worker
  pushes it to every targeted phone — **delivery in ~1 second even when the app is closed, swiped
  from Recents or the screen is off**; cancelling a scheduled broadcast pushes `{type:"cancel"}` so
  phones disarm their local alarms immediately. A phone holding a socket counts as *online*,
- a **cloud LLM** via Workers AI (default `@cf/meta/llama-3.3-70b-instruct-fp8-fast`, with a fallback chain including Mistral Small 3.1 24B, Llama 4 Scout 17B and a Gemma-family model),
- a **neural voice** via Deepgram Aura-1 TTS (`@cf/deepgram/aura-1`, voice `asteria`, MeloTTS fallback).

## AI Bridge OAuth metadata

`GET /api/oauth/client.json` serves the public Kilo OAuth **Client ID Metadata Document** for the
Let's Code AI Bridge (`client_name: "Let's Code AI Bridge"`, device-code + rotating refresh grant,
public client with no secret). The document URL itself is the OAuth `client_id`:

`https://letscode-buddy.djalokyt27.workers.dev/api/oauth/client.json`

It is cached for 5 minutes and does not require a key. It lets participants sign in to their own
Kilo account from the app; AI traffic goes directly from the phone to `https://ai-gateway.kilo.ai`
and never passes through this Worker.

## Handbook gaps (v2.9.0)

Phones report questions Buddy couldn't answer from the handbook (answers with no page citations) via
`POST /api/room/gaps` with `{deviceId, items:[{question, docTitle, count, latestAt}]}`. The Durable
Object merges duplicates case-insensitively, keeps the highest ask count and latest time, caps the
list at 300, and returns the aggregated gaps. `GET /api/room` (the dashboard snapshot) now includes
`gaps`, and the Control Room page renders a **Handbook gaps** card (question, ask count, source
handbook, last asked) with per-gap resolve (`POST /api/room/gaps/delete {id}`) and **Clear all**
(`{all:true}`). This closes the support loop: participants see gaps under Docs → Handbook health,
organizers see exactly what to update, then broadcast a note and clear the gap.

## General AI answers (v3.1.0)

The app's `/api/ai/answer` route already accepts any `system` + `prompt` pair, so v3.1.0 also
uses it for general-knowledge questions (e.g. “what is HTML?”) with no handbook excerpts. The
phone prefers its optional on-device Gemma model for those questions and only calls this Worker as
the fallback; handbook Q&amp;A still sends the retrieved excerpts for page-cited answers. No route
changes were needed for v3.1.0.

## Team Rooms, mentor help, handbook publishing & FAQ addenda (v3.0.0)

- **Team Rooms:** `POST /api/room/team/{create,join,leave,state,task/add,task/toggle,task/delete,status,nudge}`
  with `{deviceId, name, ...}`. Teams live in the Durable Object (`teams` key, 6-character codes,
  up to 12 members and 80 tasks each, empty teams pruned after 7 days). `join` returns the caller's
  team with online flags; `task/toggle` records `doneBy`/`doneAt`; `status` accepts
  `building|break|sleeping|blocked|demo` + a 60-char note; `nudge` pushes a `kind:"message"` item
  (`source:"team-nudge"`) to every other member so their phones show a Buddy notification.
- **Mentor help queue (`Get unstuck`):** `POST /api/room/help/{ask,list,answer,resolve}` with
  `{deviceId, name, track, blocker, tried, link}` for `ask`, `{deviceId}` for `list` (the phone's
  own requests), `{id, answer, by}` for `answer`, and `{id}` for `resolve`. Answering marks the
  request `answered` and pushes a `kind:"message"` item (`source:"help-answer"`,
  title "Mentor answered your help request") to the asker's device. Up to 3 open requests per device.
- **Organizer handbook publishing:** `POST /api/room/handbook {title, text}` (20–100,000 chars)
  increments the handbook version, stores `{version, title, text, updatedAt}`, and pushes
  `{type:"handbook"}` to every connected phone. `POST /api/room/gaps/answer {id, answer}` appends an
  **Organizer FAQ addendum** `{id, question, answer, createdAt}` (`addenda` list, `addendaRev`)
  and removes the gap, then pushes `{type:"handbook"}`.
- **Join payload:** `POST /api/room/join` accepts `handbookSig` and now returns `team`,
  `handbookSig` (`"<version>:<addendaRev>"`) and — only when the phone's signature differs — `handbook`
  and `addenda`. Phones re-index the combined text automatically (`OrganizerHandbookSync`).
- **Dashboard snapshot:** `GET /api/room` now also returns `help`, `teams` and `handbook`
  metadata. The Control Room page adds **Help requests** (answer → notification, resolve),
  **Publish handbook update** (paste or load .txt/.md, publish to all phones, live status) and
  **Teams in the room**, and each **Handbook gaps** row gets **Answer inline → FAQ** with a
  one-line answer box.

## Deploy

**Live now:** `https://letscode-buddy.djalokyt27.workers.dev` (deployed on the Cloudflare account signed
in to Wrangler on this machine). To redeploy after edits:

```powershell
cd D:\games\hackthonapps\letscode-worker
npm install
npx wrangler deploy         # → https://letscode-buddy.djalokyt27.workers.dev
npx wrangler login          # only if the Wrangler session has expired
```

Deploying elsewhere / without an account? `npx wrangler deploy` to any Cloudflare account gives
`https://letscode-buddy.<your-subdomain>.workers.dev`; `npx wrangler deploy --temporary` (while logged
out) provisions a 60-minute preview account with a claim URL.

The app **ships pointed at this Worker** (`DEFAULT_WORKER_URL` in `app/build.gradle.kts`) and joins the
room by itself on first launch, so there is nothing to configure on the phone. Open the Worker URL in a
browser to see every connected phone and control them all.

## Website (Control Room)

`public/index.html` + `public/_headers` are served as static assets by the Worker (everything except
`/api/*`).

- **Phones in the room** — every app install appears automatically with its name · role, event, app
  version and *online now* / *last seen* status. A phone is online while its background service holds
  the live WebSocket (even with the app closed) or while it heartbeated in the last 50 s (app open,
  polling every 15 s). Offline phones can be removed from the roster.
- **Broadcast** — target *All connected phones (N)* or one phone; send a *Reminder message* (heads-up
  notification) or a *Buddy call* (all targeted phones ring full-screen, answer and hear the message
  in the neural voice); Now / In 10 minutes / In 1 hour / Pick date & time; six quick templates.
- **Broadcasts & receipts** — live queue (refresh every 5 s) with target badge, Scheduled / Queued /
  Delivered / Partial x/y / Cancelled state, a receipt chip per phone with its delivery time,
  *"Delivered to all N phones"*, Cancel (only until the first phone receives it) and Delete.
- Page auto-refreshes, has no console errors and scores **1.0 / 1.0 / 1.0** in Lighthouse
  (Accessibility, Best Practices, SEO). Served with `Cache-Control: no-cache`, so after editing the HTML
  or `_headers` just run `npx wrangler deploy` and reload.

> The room is intentionally open for a hackathon: anyone with the Worker URL can see the phone roster
> and broadcast. Share the link only with organizers (or put Cloudflare Access / an admin key in front).

## Configure

Edit `wrangler.jsonc` → `vars` and redeploy to change models:

| Var | Default | Purpose |
| --- | --- | --- |
| `AI_TEXT_MODEL` | `@cf/meta/llama-3.3-70b-instruct-fp8-fast` | Primary Workers AI text model |
| `AI_TEXT_FALLBACK` | `@cf/mistralai/mistral-small-3.1-24b-instruct` | First fallback in the chain |
| `TTS_MODEL` | `@cf/deepgram/aura-1` | Neural TTS model |
| `TTS_VOICE` | `asteria` | Aura voice |

Check which models your account can call:

```
GET https://<worker>/api/ai/probe
GET https://<worker>/api/ai/probe?models=@cf/meta/llama-3.3-70b-instruct-fp8-fast,@cf/google/gemma-3-12b-it
```

## API

**Fleet room (used by the app and the website):**

| Method & path | Body / query | Result |
| --- | --- | --- |
| `GET /api/room/ws?deviceId=…&name=…&role=…&event=…&appVersion=…` | WebSocket upgrade | live push channel: registers/refreshes presence, sends `{type:"hello", time, room:{online,total}}`, then `{type:"item", item}` for each new matching broadcast and `{type:"cancel", id}` when one is cancelled; answers `{"type":"ping"}` with `{type:"pong"}` |
| `POST /api/room/join` | `{deviceId, name, role, event, appVersion, platform}` | register/heartbeat a phone and fetch everything addressed to it: `{ok, time, items:[…my items with deliveredAt…], room:{online,total}}` |
| `POST /api/room/ack` | `{deviceId, id}` | delivery receipt from one phone → `{ok, deliveredAt}` |
| `GET /api/room` | — | dashboard snapshot: `{ok, time, devices:[{id,name,role,event,appVersion,platform,registeredAt,lastSeen,online}], items:[{…, to, receipts:[{deviceId,name,role,at}], deliveredCount, targetCount, targetIds}], stats:{online,total}}` |
| `POST /api/room/broadcast` | `{kind:"message"\|"call", title, body, at?, to?:"all"\|deviceId}` | create a broadcast (or single-phone item) |
| `POST /api/room/cancel` | `{id}` | cancel — only while no phone has a receipt, otherwise `409` |
| `POST /api/room/delete` | `{id}` | remove the item and its receipts |
| `POST /api/room/forget` | `{deviceId}` | remove a phone from the roster |

**AI + health:**

| Method & path | Body / query | Result |
| --- | --- | --- |
| `GET /api/health` | — | `{ok, service, version: "2.3.0", models, features:{ai, durableInbox, room, assets}}` |
| `POST /api/ai/answer` | `{code, system?, prompt, maxTokens?, temperature?}` | `{ok, text, model, ms}` (`code` = the phone's device id, validated only) |
| `POST /api/tts` | `{code, text, voice?}` | `audio/mpeg` bytes (`x-tts-model` header) |
| `GET /api/ai/probe` | `?models=…` | diagnostic: which models the account can call |

**Legacy per-code inbox** (kept for older app builds): `GET /api/inbox?code=CODE`,
`POST /api/reminders {code, kind, title, body, at?}`, `POST /api/reminders/cancel|delete {code, id}`,
`POST /api/ack {code, id}`.

Bindings (see `wrangler.jsonc`): `AI` (Workers AI), `ROOM` (Durable Object `ControlRoom`, SQLite,
migration `v2`), `INBOX` (Durable Object `CodeInbox`, SQLite, migration `v1`), `ASSETS` (`./public`,
`run_worker_first: ["/api/*"]`).

Room data limits: broadcasts kept 3 days / max 80 items; phones unseen for 30 days are pruned; roster
capped at 500 devices; per-phone receipts live under `rcpt:<itemId>` so values stay well below the
Durable Object 128 KB limit.

## Local development

```powershell
npx wrangler dev
```

The app also accepts a local URL such as `http://10.0.2.2:8787` (emulator loopback) in Settings → Control Room
→ Worker URL for LAN/emulator testing.
