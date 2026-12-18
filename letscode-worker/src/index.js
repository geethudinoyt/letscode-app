/**
 * Let's Code — Buddy Control Room Worker
 *
 * One Cloudflare Worker that powers three things for the Let's Code Android app:
 *   1. Control-room website (static assets in ./public) + reminder/call inbox API
 *      backed by a strongly-consistent Durable Object per pairing code.
 *   2. Smart cloud answers via Workers AI (Gemma by default) so the app can use a
 *      much larger model when online and fall back to the on-device model offline.
 *   3. Natural neural text-to-speech (Deepgram Aura by default, MeloTTS fallback)
 *      streamed as MP3 so Buddy's phone-call voice sounds human instead of robotic.
 *
 * API (all JSON, CORS enabled):
 *   GET  /api/health
 *   Control Room room (auto-joined phones, broadcasts, receipts):
 *     GET  /api/room/ws?deviceId=…  (WebSocket upgrade: instant push of new items + cancels while the app is closed)
 *     POST /api/room/join        {deviceId, name, role, event, appVersion, platform} -> {items, room}
 *     POST /api/room/ack         {deviceId, id}
 *     GET  /api/room             dashboard snapshot {devices, items, stats}
 *     POST /api/room/broadcast   {kind:"message"|"call", title, body, at?, to?:"all"|deviceId}
 *     POST /api/room/cancel      {id}   (only while no phone has received it)
 *     POST /api/room/delete      {id}
 *     POST /api/room/gaps        {deviceId, items:[{question, docTitle, count, latestAt}]}  handbook gaps from phones
 *     POST /api/room/gaps/delete {id} | {all:true}   mark a gap resolved / clear all
 *   Legacy per-code inbox (still supported):
 *     GET  /api/inbox?code=CODE
 *     POST /api/reminders        {code, kind:"message"|"call", title, body, at?}
 *     POST /api/reminders/cancel {code, id}
 *     POST /api/reminders/delete {code, id}
 *     POST /api/ack              {code, id}
 *   AI:
 *     POST /api/ai/answer        {code, system?, prompt, maxTokens?, temperature?} -> {ok, text, model}
 *     POST /api/tts              {code, text, voice?}                              -> audio/mpeg bytes
 */

import { DurableObject } from "cloudflare:workers";

const CODE_RE = /^[A-Z0-9_-]{3,24}$/;
const DEVICE_ID_RE = /^[A-Z0-9_-]{6,40}$/;
const ROOM_NAME = "main";
const DEVICE_ONLINE_MS = 50_000; // 3 missed 15-second foreground polls
const ROOM_ITEM_TTL_MS = 3 * 24 * 3600 * 1000;
const ROOM_MAX_ITEMS = 80;
const ROOM_MAX_DEVICES = 500;
const MAX_TEXT_BODY = 600;
const MAX_TITLE = 80;
const TTS_MAX_CHARS = 900;
const AI_BRIDGE_CLIENT_ID = "https://letscode-buddy.djalokyt27.workers.dev/api/oauth/client.json";
const AI_BRIDGE_CLIENT_METADATA = {
  client_id: AI_BRIDGE_CLIENT_ID,
  client_name: "Let's Code AI Bridge",
  grant_types: ["urn:ietf:params:oauth:grant-type:device_code", "refresh_token"],
  token_endpoint_auth_method: "none",
};

const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,OPTIONS",
  "access-control-allow-headers": "content-type",
  "access-control-max-age": "86400",
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...CORS },
  });
}

function cleanCode(raw) {
  return String(raw ?? "").trim().toUpperCase().replace(/[^A-Z0-9_-]/g, "");
}

function nowMs() {
  return Date.now();
}

/* ------------------------------------------------------------------ Durable Object */

/**
 * Strongly-consistent inbox for one pairing code. Stores a single JSON array of
 * reminders in SQLite-backed Durable Object storage (well under the 128 KB value limit
 * at our capped list size), which avoids KV's eventual-consistency lag between the
 * website, the phone and the Worker.
 */
export class CodeInbox extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    // Requests are chained one at a time so read-modify-write cycles (add / ack / cancel /
    // delete) can never interleave: a concurrent ack can no longer overwrite a newly added
    // reminder with an older copy of the list.
    this._chain = Promise.resolve();
  }

  _serial(task) {
    const run = this._chain.then(task, task);
    this._chain = run.then(() => {}, () => {});
    return run;
  }

  async _load() {
    const items = await this.ctx.storage.get("items");
    return Array.isArray(items) ? items : [];
  }

  async _save(items) {
    await this.ctx.storage.put("items", items);
  }

  async fetch(request) {
    return this._serial(() => this._handle(request));
  }

  async _handle(request) {
    const url = new URL(request.url);
    let items = await this._load();
    const now = nowMs();

    if (url.pathname === "/list") {
      // Hide long-cancelled items and anything older than 3 days from the dashboard/app.
      const visible = items
        .filter((it) => !(it.cancelled && now - (it.at || it.createdAt) > 12 * 3600 * 1000))
        .filter((it) => now - (it.at || it.createdAt) < 3 * 24 * 3600 * 1000)
        .sort((a, b) => (a.at || 0) - (b.at || 0));
      return json({ ok: true, items: visible, time: now });
    }

    if (url.pathname === "/add" && request.method === "POST") {
      let body = {};
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "Invalid JSON body" }, 400);
      }
      const kind = body.kind === "call" ? "call" : "message";
      const text = String(body.body ?? "").trim().slice(0, MAX_TEXT_BODY);
      const title = (String(body.title ?? "").trim().slice(0, MAX_TITLE)) ||
        (kind === "call" ? "Buddy is calling" : "Reminder from Buddy");
      if (kind === "message" && !text) {
        return json({ ok: false, error: "Message text is required for a reminder" }, 400);
      }
      let at = Number(body.at);
      if (!Number.isFinite(at) || at <= 0) at = now;
      // Reject absurd far-future times (more than 60 days ahead) and clamp the past to now.
      if (at > now + 60 * 24 * 3600 * 1000) return json({ ok: false, error: "Time is too far in the future" }, 400);
      if (at < now) at = now;

      const item = {
        id: crypto.randomUUID(),
        kind,
        title,
        body: text || (kind === "call" ? "Buddy is calling to check in with you." : ""),
        at,
        createdAt: now,
        deliveredAt: null,
        cancelled: false,
        source: String(body.source ?? "control-room").slice(0, 40),
      };
      // Prune old history: keep 3 days, cap at 120 items.
      let next = items.filter((it) => now - (it.at || it.createdAt) < 3 * 24 * 3600 * 1000);
      next.push(item);
      if (next.length > 120) next = next.slice(next.length - 120);
      await this._save(next);
      return json({ ok: true, item });
    }

    if (url.pathname === "/ack" && request.method === "POST") {
      let body = {};
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "Invalid JSON body" }, 400);
      }
      const id = String(body.id ?? "");
      let changed = false;
      for (const it of items) {
        if (it.id === id && !it.deliveredAt) {
          it.deliveredAt = now;
          changed = true;
        }
      }
      if (changed) await this._save(items);
      return json({ ok: true });
    }

    if (url.pathname === "/cancel" && request.method === "POST") {
      let body = {};
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "Invalid JSON body" }, 400);
      }
      const id = String(body.id ?? "");
      let changed = false;
      let item = null;
      for (const it of items) {
        if (it.id !== id) continue;
        item = it;
        // An item the phone already delivered cannot be un-delivered by cancelling.
        if (!it.cancelled && !it.deliveredAt) {
          it.cancelled = true;
          changed = true;
        }
      }
      if (changed) await this._save(items);
      return json({ ok: true, item, cancelled: changed });
    }

    if (url.pathname === "/delete" && request.method === "POST") {
      let body = {};
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "Invalid JSON body" }, 400);
      }
      const id = String(body.id ?? "");
      await this._save(items.filter((it) => it.id !== id));
      return json({ ok: true });
    }

    return json({ ok: false, error: "Unknown inbox operation" }, 404);
  }
}

/* ------------------------------------------------------------------ Control Room (fleet) */

/**
 * One shared room for every phone running the Let's Code app. Phones auto-join with a stable
 * device id (no pairing codes); the organizer's Control Room website broadcasts reminders and
 * Buddy calls to all joined phones at once — or targets a single phone — and sees per-phone
 * delivery receipts. Requests are serialized so concurrent joins/acks/broadcasts never clobber
 * each other. Storage layout (KV API, all values small):
 *   devices          -> { [deviceId]: { id, name, role, event, appVersion, platform, registeredAt, lastSeen } }
 *   items            -> [ { id, kind, title, body, at, createdAt, cancelled, source, to: "all" | deviceId } ]
 *   rcpt:<itemId>    -> { [deviceId]: deliveredAt }
 */
export class ControlRoom extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this._chain = Promise.resolve();
  }

  _serial(task) {
    const run = this._chain.then(task, task);
    this._chain = run.then(() => {}, () => {});
    return run;
  }

  async _devices() {
    const d = await this.ctx.storage.get("devices");
    return d && typeof d === "object" && !Array.isArray(d) ? d : {};
  }

  async _items() {
    const it = await this.ctx.storage.get("items");
    return Array.isArray(it) ? it : [];
  }

  /** Aggregated handbook gaps reported by phones: questions Buddy couldn't answer from the handbook. */
  async _gaps() {
    const g = await this.ctx.storage.get("gaps");
    return Array.isArray(g) ? g : [];
  }

  async _teams() {
    const t = await this.ctx.storage.get("teams");
    return t && typeof t === "object" && !Array.isArray(t) ? t : {};
  }

  async _help() {
    const h = await this.ctx.storage.get("help");
    return Array.isArray(h) ? h : [];
  }

  /** Team Finder board: opt-in participant profiles (no emails), one per device. */
  async _finder() {
    const f = await this.ctx.storage.get("finder");
    return Array.isArray(f) ? f : [];
  }

  async _addenda() {
    const a = await this.ctx.storage.get("addenda");
    return Array.isArray(a) ? a : [];
  }

  async _addendaRev() {
    const r = await this.ctx.storage.get("addendaRev");
    return Number.isFinite(Number(r)) ? Number(r) : 0;
  }

  async _handbook() {
    const h = await this.ctx.storage.get("handbook");
    return h && typeof h === "object" && h.text ? h : null;
  }

  _teamFor(teams, deviceId) {
    for (const t of Object.values(teams)) {
      if (Array.isArray(t.members) && t.members.some((m) => m.id === deviceId)) return t;
    }
    return null;
  }

  /** Public team shape (members ordered online-first, tasks open-first). */
  _teamView(t, devices, live, now) {
    if (!t) return null;
    return {
      code: t.code,
      name: t.name,
      createdAt: t.createdAt || 0,
      updatedAt: t.updatedAt || t.createdAt || 0,
      members: (t.members || [])
        .map((m) => ({
          id: m.id,
          name: m.name,
          status: m.status || "building",
          note: m.note || "",
          online: Boolean(devices[m.id] && this._isOnline(devices[m.id], live, now)),
          lastSeen: m.lastSeen || 0,
        }))
        .sort((a, b) => Number(b.online) - Number(a.online) || String(a.name).localeCompare(String(b.name))),
      tasks: (t.tasks || []).slice().sort((a, b) => (a.done === b.done ? (a.createdAt || 0) - (b.createdAt || 0) : (a.done ? 1 : -1))),
    };
  }

  async _receiptsFor(ids) {
    const out = {};
    if (!ids.length) return out;
    const map = await this.ctx.storage.get(ids.map((id) => "rcpt:" + id));
    for (const id of ids) {
      const r = map.get("rcpt:" + id);
      out[id] = r && typeof r === "object" ? r : {};
    }
    return out;
  }

  async _prune(devices, items, now) {
    // Drop phones unseen for 30 days and keep the list capped.
    let devicesChanged = false;
    for (const [id, d] of Object.entries(devices)) {
      if (now - (d.lastSeen || d.registeredAt || 0) > 30 * 24 * 3600 * 1000) {
        delete devices[id];
        devicesChanged = true;
      }
    }
    const allIds = Object.keys(devices);
    if (allIds.length > ROOM_MAX_DEVICES) {
      allIds.sort((a, b) => (devices[b].lastSeen || 0) - (devices[a].lastSeen || 0));
      for (const id of allIds.slice(ROOM_MAX_DEVICES)) {
        delete devices[id];
        devicesChanged = true;
      }
    }
    const kept = items.filter((it) => now - (it.at || it.createdAt) < ROOM_ITEM_TTL_MS);
    let itemsChanged = kept.length !== items.length;
    const limited = kept.length > ROOM_MAX_ITEMS ? kept.slice(kept.length - ROOM_MAX_ITEMS) : kept;
    if (limited.length !== kept.length) itemsChanged = true;
    if (itemsChanged) {
      // Clean receipts of removed items.
      const live = new Set(limited.map((it) => it.id));
      const keys = await this.ctx.storage.list({ prefix: "rcpt:" });
      const stale = [];
      for (const k of keys.keys()) {
        if (!live.has(k.slice(5))) stale.push(k);
      }
      if (stale.length) await this.ctx.storage.delete(stale);
    }
    return { devicesChanged, itemsChanged, items: limited };
  }

  /** Device ids that currently hold a live WebSocket (instantly reachable, even with the app closed). */
  _wsIds() {
    const ids = new Set();
    try {
      for (const ws of this.ctx.getWebSockets()) {
        try {
          const att = ws.deserializeAttachment();
          if (att && att.deviceId) ids.add(att.deviceId);
        } catch {}
      }
    } catch {}
    return ids;
  }

  /** Online = holds a live socket OR heartbeated within the last ~50 seconds. */
  _isOnline(d, live, now) {
    return live.has(d.id) || now - (d.lastSeen || 0) <= DEVICE_ONLINE_MS;
  }

  /** Push a JSON payload to every open phone socket whose device id matches [match]. */
  _push(match, payload) {
    let sent = 0;
    const text = JSON.stringify(payload);
    try {
      for (const ws of this.ctx.getWebSockets()) {
        try {
          const att = ws.deserializeAttachment();
          if (att && att.deviceId && match(att.deviceId)) {
            ws.send(text);
            sent++;
          }
        } catch {}
      }
    } catch {}
    return sent;
  }

  // Hibernation API handlers: phones keep their sockets open across object hibernation.
  async webSocketMessage(ws, message) {
    try {
      const data = typeof message === "string" ? JSON.parse(message) : null;
      if (data && data.type === "ping") ws.send(JSON.stringify({ type: "pong", time: nowMs() }));
    } catch {}
  }

  async webSocketClose(ws) {
    try {
      ws.close(1000, "closed");
    } catch {}
  }

  async webSocketError(ws) {
    try {
      ws.close(1011, "error");
    } catch {}
  }

  async fetch(request) {
    return this._serial(() => this._handle(request));
  }

  async _handle(request) {
    const url = new URL(request.url);
    let body = {};
    if (request.method === "POST") {
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "Invalid JSON body" }, 400);
      }
    }
    const now = nowMs();

    // ---- phone: persistent live socket (kept open by the app's background service) ----
    // The Worker checks the device id and forwards the upgrade request here.
    if (String(request.headers.get("Upgrade") || "").toLowerCase() === "websocket") {
      const deviceId = String(url.searchParams.get("deviceId") ?? "").trim().toUpperCase();
      if (!DEVICE_ID_RE.test(deviceId)) return new Response("Invalid device id", { status: 400 });
      let devices = await this._devices();
      const items = await this._items();
      const pruned = await this._prune(devices, items, now);
      const prev = devices[deviceId] || {};
      const q = (k) => String(url.searchParams.get(k) ?? "").trim();
      devices[deviceId] = {
        id: deviceId,
        name: q("name").slice(0, 40) || prev.name || "Buddy user",
        role: q("role").slice(0, 30) || prev.role || "",
        event: q("event").slice(0, 48) || prev.event || "",
        appVersion: q("appVersion").slice(0, 16) || prev.appVersion || "",
        platform: q("platform").slice(0, 16) || prev.platform || "android",
        registeredAt: prev.registeredAt || now,
        lastSeen: now,
      };
      await this.ctx.storage.put("devices", devices);
      if (pruned.itemsChanged) await this.ctx.storage.put("items", pruned.items);
      const pair = new WebSocketPair();
      const client = pair[0];
      const server = pair[1];
      this.ctx.acceptWebSocket(server);
      try {
        server.serializeAttachment({ deviceId, connectedAt: now });
      } catch {}
      const live = this._wsIds();
      const online = Object.values(devices).filter((d) => this._isOnline(d, live, now)).length;
      try {
        server.send(JSON.stringify({ type: "hello", time: now, room: { online, total: Object.keys(devices).length } }));
      } catch {}
      return new Response(null, { status: 101, webSocket: client });
    }

    // ---- phone: register/heartbeat + fetch my items in one round-trip
    if (url.pathname === "/join" && request.method === "POST") {
      const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
      if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
      let devices = await this._devices();
      let items = await this._items();
      const pruned = await this._prune(devices, items, now);
      items = pruned.items;
      const prev = devices[deviceId] || {};
      devices[deviceId] = {
        id: deviceId,
        name: String(body.name ?? "").trim().slice(0, 40) || "Buddy user",
        role: String(body.role ?? "").trim().slice(0, 30),
        event: String(body.event ?? "").trim().slice(0, 48),
        appVersion: String(body.appVersion ?? "").trim().slice(0, 16),
        platform: String(body.platform ?? "android").trim().slice(0, 16) || "android",
        registeredAt: prev.registeredAt || now,
        lastSeen: now,
      };
      await this.ctx.storage.put("devices", devices);
      if (pruned.itemsChanged) await this.ctx.storage.put("items", items);
      const mine = items.filter((it) => !it.to || it.to === "all" || it.to === deviceId);
      const receipts = await this._receiptsFor(mine.map((it) => it.id));
      const out = mine.map((it) => ({ ...it, deliveredAt: (receipts[it.id] && receipts[it.id][deviceId]) || null }));
      const live = this._wsIds();
      const online = Object.values(devices).filter((d) => this._isOnline(d, live, now)).length;
      // Team room for this phone (also refreshes the member's name/lastSeen).
      const teams = await this._teams();
      const team = this._teamFor(teams, deviceId);
      if (team) {
        const member = (team.members || []).find((m) => m.id === deviceId);
        if (member) {
          member.lastSeen = now;
          if (devices[deviceId] && devices[deviceId].name) member.name = devices[deviceId].name;
          await this.ctx.storage.put("teams", teams);
        }
      }
      // Organizer-published handbook + FAQ addenda: send only when the phone's signature differs.
      const hb = await this._handbook();
      const addenda = await this._addenda();
      const addendaRev = await this._addendaRev();
      const hbVersion = hb ? Number(hb.version) || 0 : 0;
      const sig = hbVersion + ":" + addendaRev;
      const payload = {
        ok: true,
        time: now,
        items: out,
        room: { online, total: Object.keys(devices).length },
        team: this._teamView(team, devices, live, now),
        handbookSig: sig,
      };
      if ((hb || addenda.length) && String(body.handbookSig ?? "") !== sig) {
        payload.handbook = hb ? { version: hbVersion, title: hb.title, text: hb.text, updatedAt: hb.updatedAt } : null;
        payload.addenda = addenda;
      }
      return json(payload);
    }

    // ---- phone: delivery receipt for one item
    if (url.pathname === "/ack" && request.method === "POST") {
      const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
      const id = String(body.id ?? "");
      if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
      if (!id) return json({ ok: false, error: "Missing item id" }, 400);
      const items = await this._items();
      const item = items.find((it) => it.id === id);
      if (!item) return json({ ok: false, error: "Item not found" }, 404);
      const key = "rcpt:" + id;
      const rcpt = (await this.ctx.storage.get(key)) || {};
      const map = rcpt && typeof rcpt === "object" ? rcpt : {};
      if (!map[deviceId]) {
        map[deviceId] = now;
        await this.ctx.storage.put(key, map);
      }
      return json({ ok: true, deliveredAt: map[deviceId] });
    }

    // ---- phone: report handbook gaps (aggregated unanswered questions) for organizers
    if (url.pathname === "/gaps" && request.method === "POST") {
      const items = Array.isArray(body.items) ? body.items.slice(0, 40) : [];
      const deviceId = String(body.deviceId ?? "").trim().toUpperCase().slice(0, 24);
      let gaps = await this._gaps();
      for (const raw of items) {
        if (!raw || typeof raw !== "object") continue;
        const question = String(raw.question ?? "").replace(/\s+/g, " ").trim().slice(0, 200);
        if (question.length < 4) continue;
        const key = question.toLowerCase().replace(/[^a-z0-9 ]/g, " ").replace(/\s+/g, " ").trim().slice(0, 120);
        if (!key) continue;
        const count = Math.max(1, Math.min(50, Math.round(Number(raw.count) || 1)));
        const latestAt = Number(raw.latestAt) > 0 ? Math.min(now, Number(raw.latestAt)) : now;
        const docTitle = String(raw.docTitle ?? "").replace(/\s+/g, " ").trim().slice(0, 80);
        const existing = gaps.find((g) => g.key === key);
        if (existing) {
          existing.count = Math.max(existing.count || 1, count);
          existing.lastAt = Math.max(existing.lastAt || 0, latestAt);
          if (docTitle) existing.docTitle = docTitle;
          existing.devices = Array.isArray(existing.devices) ? existing.devices : [];
          if (deviceId && !existing.devices.includes(deviceId)) existing.devices.push(deviceId);
          if (existing.devices.length > 20) existing.devices = existing.devices.slice(-20);
        } else {
          gaps.push({
            id: crypto.randomUUID(),
            key,
            question,
            docTitle,
            count,
            firstAt: latestAt,
            lastAt: latestAt,
            devices: deviceId ? [deviceId] : [],
          });
        }
      }
      gaps.sort((a, b) => (b.count || 0) - (a.count || 0) || (b.lastAt || 0) - (a.lastAt || 0));
      if (gaps.length > 300) gaps = gaps.slice(0, 300);
      await this.ctx.storage.put("gaps", gaps);
      return json({ ok: true, gaps: gaps.slice(0, 100), total: gaps.length });
    }

    // ---- website: mark a gap resolved (or clear all) after updating the handbook
    if (url.pathname === "/gaps/delete" && request.method === "POST") {
      let gaps = await this._gaps();
      if (body && body.all === true) {
        gaps = [];
      } else {
        const id = String(body.id ?? "");
        gaps = gaps.filter((g) => g.id !== id);
      }
      await this.ctx.storage.put("gaps", gaps);
      return json({ ok: true, total: gaps.length });
    }

    // ---- team room (v3.0)
    if (url.pathname.startsWith("/team/") && request.method === "POST") {
      const action = url.pathname.slice("/team/".length);
      const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
      if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
      const name = String(body.name ?? "").trim().slice(0, 32) || "Teammate";
      let teams = await this._teams();
      for (const [code, t] of Object.entries(teams)) {
        if ((!t.members || !t.members.length) && now - (t.updatedAt || t.createdAt || 0) > 7 * 24 * 3600 * 1000) delete teams[code];
      }
      let team = this._teamFor(teams, deviceId);
      const devices = await this._devices();
      const live = this._wsIds();
      const view = () => this._teamView(team, devices, live, now);
      const respond = async () => {
        await this.ctx.storage.put("teams", teams);
        return json({ ok: true, team: view() });
      };
      if (action === "state") {
        if (team) {
          const member = (team.members || []).find((m) => m.id === deviceId);
          if (member) { member.lastSeen = now; member.name = name; await this.ctx.storage.put("teams", teams); }
        }
        return json({ ok: true, team: view() });
      }
      if (action === "create") {
        if (team) return json({ ok: false, error: "You're already in a team — leave it first." }, 409);
        if (Object.keys(teams).length >= 200) return json({ ok: false, error: "Too many teams right now. Try again later." }, 503);
        const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        const makeCode = () => {
          let code = "";
          for (let i = 0; i < 6; i++) code += alphabet[Math.floor(Math.random() * alphabet.length)];
          return code;
        };
        let code = makeCode();
        while (teams[code]) code = makeCode();
        team = {
          code,
          name: String(body.teamName ?? "").trim().slice(0, 40) || "Team " + code,
          createdAt: now,
          updatedAt: now,
          members: [{ id: deviceId, name, status: "building", note: "", lastSeen: now }],
          tasks: [],
        };
        teams[code] = team;
        return respond();
      }
      if (action === "join") {
        const code = String(body.code ?? "").trim().toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 8);
        const target = teams[code];
        if (!target) return json({ ok: false, error: "Team code not found — double-check the 6 characters." }, 404);
        if (team && team.code !== code) {
          team.members = (team.members || []).filter((m) => m.id !== deviceId);
          if (!team.members.length) delete teams[team.code]; else team.updatedAt = now;
        }
        if (!Array.isArray(target.members)) target.members = [];
        const existing = target.members.find((m) => m.id === deviceId);
        if (existing) {
          existing.name = name;
          existing.lastSeen = now;
        } else {
          if (target.members.length >= 4) return json({ ok: false, error: "Teams can have up to 4 members (HACKNITE rule)." }, 409);
          target.members.push({ id: deviceId, name, status: "building", note: "", lastSeen: now });
        }
        target.updatedAt = now;
        team = target;
        return respond();
      }
      if (action === "leave") {
        if (team) {
          team.members = (team.members || []).filter((m) => m.id !== deviceId);
          if (!team.members.length) delete teams[team.code]; else team.updatedAt = now;
          team = null;
        }
        await this.ctx.storage.put("teams", teams);
        return json({ ok: true, team: null });
      }
      if (!team) return json({ ok: false, error: "Join or create a team first." }, 409);
      const me = team.members.find((m) => m.id === deviceId) || { id: deviceId, name };
      me.lastSeen = now;
      me.name = name;
      if (action === "task/add") {
        const title = String(body.title ?? "").replace(/\s+/g, " ").trim().slice(0, 90);
        if (title.length < 2) return json({ ok: false, error: "Write a task first." }, 400);
        if (!Array.isArray(team.tasks)) team.tasks = [];
        if (team.tasks.length >= 80) team.tasks = team.tasks.slice(-79);
        team.tasks.push({ id: crypto.randomUUID(), title, done: false, doneBy: "", doneAt: 0, createdBy: me.name, createdAt: now });
        team.updatedAt = now;
        return respond();
      }
      if (action === "task/toggle") {
        const task = (team.tasks || []).find((t) => t.id === String(body.taskId ?? ""));
        if (!task) return json({ ok: false, error: "That task was removed." }, 404);
        task.done = !task.done;
        task.doneBy = task.done ? me.name : "";
        task.doneAt = task.done ? now : 0;
        team.updatedAt = now;
        return respond();
      }
      if (action === "task/delete") {
        team.tasks = (team.tasks || []).filter((t) => t.id !== String(body.taskId ?? ""));
        team.updatedAt = now;
        return respond();
      }
      if (action === "status") {
        const allowed = ["building", "break", "sleeping", "blocked", "demo"];
        me.status = allowed.includes(String(body.status ?? "")) ? String(body.status) : "building";
        me.note = String(body.note ?? "").replace(/\s+/g, " ").trim().slice(0, 60);
        team.updatedAt = now;
        return respond();
      }
      if (action === "nudge") {
        const text = String(body.message ?? "").replace(/\s+/g, " ").trim().slice(0, 180) || "Team check-in — how is everyone doing?";
        const others = (team.members || []).filter((m) => m.id !== deviceId);
        if (!others.length) return json({ ok: true, team: view(), sent: 0 });
        let items = await this._items();
        for (const other of others) {
          const item = {
            id: crypto.randomUUID(),
            kind: "message",
            title: "Team nudge · " + (me.name || "Teammate"),
            body: text + " — " + (team.name || team.code),
            at: now,
            createdAt: now,
            cancelled: false,
            source: "team-nudge",
            to: other.id,
          };
          items.push(item);
          this._push((id) => id === other.id, { type: "item", item: { ...item, deliveredAt: null } });
        }
        if (items.length > ROOM_MAX_ITEMS) items = items.slice(items.length - ROOM_MAX_ITEMS);
        await this.ctx.storage.put("items", items);
        return json({ ok: true, team: view(), sent: others.length });
      }
      return json({ ok: false, error: "Unknown team action" }, 404);
    }

    // ---- mentor help queue (v3.0)
    if (url.pathname.startsWith("/help/") && request.method === "POST") {
      const action = url.pathname.slice("/help/".length);
      let help = await this._help();
      if (action === "ask") {
        const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
        if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
        const blocker = String(body.blocker ?? "").replace(/\s+/g, " ").trim().slice(0, 300);
        if (blocker.length < 5) return json({ ok: false, error: "Describe what you're stuck on in a few words." }, 400);
        const openForMe = help.filter((h) => h.deviceId === deviceId && h.status === "open");
        if (openForMe.length >= 3) return json({ ok: false, error: "You already have 3 open help requests — wait for a mentor or resolve one." }, 409);
        const req = {
          id: crypto.randomUUID(),
          deviceId,
          name: String(body.name ?? "").trim().slice(0, 32) || "Participant",
          track: String(body.track ?? "").replace(/\s+/g, " ").trim().slice(0, 40),
          blocker,
          tried: String(body.tried ?? "").replace(/\s+/g, " ").trim().slice(0, 240),
          link: String(body.link ?? "").replace(/\s+/g, " ").trim().slice(0, 200),
          createdAt: now,
          status: "open",
          answer: "",
          answeredBy: "",
          answeredAt: 0,
        };
        help.push(req);
        if (help.length > 200) help = help.slice(help.length - 200);
        await this.ctx.storage.put("help", help);
        return json({ ok: true, request: req });
      }
      if (action === "list") {
        const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
        const mine = deviceId ? help.filter((h) => h.deviceId === deviceId) : help;
        mine.sort((a, b) => (a.status === b.status ? (b.createdAt || 0) - (a.createdAt || 0) : (a.status === "open" ? -1 : 1)));
        return json({ ok: true, requests: mine.slice(0, 100) });
      }
      if (action === "answer") {
        const req = help.find((h) => h.id === String(body.id ?? ""));
        if (!req) return json({ ok: false, error: "That help request no longer exists." }, 404);
        const answer = String(body.answer ?? "").replace(/\s+/g, " ").trim().slice(0, 600);
        if (answer.length < 2) return json({ ok: false, error: "Write an answer first." }, 400);
        req.status = "answered";
        req.answer = answer;
        req.answeredBy = String(body.by ?? "Mentor").trim().slice(0, 32) || "Mentor";
        req.answeredAt = now;
        await this.ctx.storage.put("help", help);
        let items = await this._items();
        const item = {
          id: crypto.randomUUID(),
          kind: "message",
          title: "Mentor answered your help request",
          body: answer,
          at: now,
          createdAt: now,
          cancelled: false,
          source: "help-answer",
          to: req.deviceId,
        };
        items.push(item);
        if (items.length > ROOM_MAX_ITEMS) items = items.slice(items.length - ROOM_MAX_ITEMS);
        await this.ctx.storage.put("items", items);
        this._push((id) => id === req.deviceId, { type: "item", item: { ...item, deliveredAt: null } });
        return json({ ok: true, request: req });
      }
      if (action === "resolve") {
        const id = String(body.id ?? "");
        const before = help.length;
        help = help.filter((h) => h.id !== id);
        await this.ctx.storage.put("help", help);
        return json({ ok: true, removed: before - help.length });
      }
      return json({ ok: false, error: "Unknown help action" }, 404);
    }

    // ---- Team Finder board (v4.0): opt-in profiles for solo/remote participants
    if (url.pathname.startsWith("/finder/") && request.method === "POST") {
      const action = url.pathname.slice("/finder/".length);
      let finder = (await this._finder()).filter((p) => p && p.deviceId && now - (p.updatedAt || 0) < 7 * 24 * 3600 * 1000);
      if (action === "list") {
        const profiles = finder
          .filter((p) => now - (p.updatedAt || 0) <= 36 * 3600 * 1000)
          .sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0))
          .slice(0, 120);
        return json({ ok: true, profiles });
      }
      const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
      if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
      if (action === "remove") {
        finder = finder.filter((p) => p.deviceId !== deviceId);
        await this.ctx.storage.put("finder", finder);
        return json({ ok: true, removed: true });
      }
      if (action === "upsert") {
        const text = (k, n) => String(body[k] ?? "").replace(/\s+/g, " ").trim().slice(0, n);
        const prev = finder.find((p) => p.deviceId === deviceId) || {};
        const profile = {
          deviceId,
          name: text("name", 40) || prev.name || "Hacker",
          track: text("track", 12) === "Solo" ? "Solo" : "Team",
          skills: text("skills", 160),
          interests: text("interests", 160),
          timezone: text("timezone", 48),
          bio: text("bio", 240),
          lookingFor: text("lookingFor", 120),
          updatedAt: now,
        };
        if (!profile.skills && !profile.interests && !profile.bio) {
          return json({ ok: false, error: "Add at least your skills, interests or a short bio so teammates can match with you." }, 400);
        }
        finder = finder.filter((p) => p.deviceId !== deviceId);
        finder.push(profile);
        if (finder.length > 300) finder = finder.slice(finder.length - 300);
        await this.ctx.storage.put("finder", finder);
        return json({ ok: true, profile });
      }
      if (action === "wave") {
        const targetId = String(body.targetId ?? "").trim().toUpperCase();
        if (!DEVICE_ID_RE.test(targetId)) return json({ ok: false, error: "Pick a teammate first." }, 400);
        if (targetId === deviceId) return json({ ok: false, error: "That's your own profile." }, 400);
        const fromName = String(body.name ?? "").replace(/\s+/g, " ").trim().slice(0, 40) || "A builder";
        const message = String(body.message ?? "").replace(/\s+/g, " ").trim().slice(0, 400) || "Hey! Want to team up for HACKNITE?";
        let items = await this._items();
        const item = {
          id: crypto.randomUUID(),
          kind: "message",
          title: "Team Finder hello · " + fromName,
          body: message,
          at: now,
          createdAt: now,
          cancelled: false,
          source: "team-finder",
          to: targetId,
        };
        items.push(item);
        if (items.length > ROOM_MAX_ITEMS) items = items.slice(items.length - ROOM_MAX_ITEMS);
        await this.ctx.storage.put("items", items);
        this._push((id) => id === targetId, { type: "item", item: { ...item, deliveredAt: null } });
        return json({ ok: true, sent: 1 });
      }
      return json({ ok: false, error: "Unknown finder action" }, 404);
    }

    // ---- organizer handbook publishing + inline gap answers (v3.0)
    if (url.pathname === "/handbook" && request.method === "POST") {
      const textValue = String(body.text ?? "").replace(/\r\n/g, "\n").trim();
      const title = String(body.title ?? "").trim().slice(0, 80) || "Hackathon Handbook";
      if (textValue.length < 20) return json({ ok: false, error: "Paste at least a few lines of handbook text." }, 400);
      if (textValue.length > 100000) return json({ ok: false, error: "Handbook text is too long (100,000 character limit)." }, 400);
      const prev = await this._handbook();
      const version = prev && Number(prev.version) ? Number(prev.version) + 1 : 1;
      const handbook = { version, title, text: textValue, updatedAt: now };
      await this.ctx.storage.put("handbook", handbook);
      // Publishing a new official handbook can clear stale FAQ addenda from an older edition.
      if (body.clearAddenda === true) {
        await this.ctx.storage.put("addenda", []);
        await this.ctx.storage.put("addendaRev", (await this._addendaRev()) + 1);
      }
      // Wake every connected phone to pull the new version right away.
      this._push(() => true, { type: "handbook" });
      return json({ ok: true, handbook: { version, title, updatedAt: now, length: textValue.length } });
    }
    if (url.pathname === "/gaps/answer" && request.method === "POST") {
      const id = String(body.id ?? "");
      const answer = String(body.answer ?? "").replace(/\s+/g, " ").trim().slice(0, 500);
      if (answer.length < 2) return json({ ok: false, error: "Write a short answer first." }, 400);
      let gaps = await this._gaps();
      const gap = gaps.find((g) => g.id === id);
      if (!gap) return json({ ok: false, error: "That gap was already cleared." }, 404);
      let addenda = await this._addenda();
      const addendum = { id: crypto.randomUUID(), question: gap.question, answer, createdAt: now };
      addenda.push(addendum);
      if (addenda.length > 200) addenda = addenda.slice(addenda.length - 200);
      await this.ctx.storage.put("addenda", addenda);
      await this.ctx.storage.put("addendaRev", (await this._addendaRev()) + 1);
      gaps = gaps.filter((g) => g.id !== id);
      await this.ctx.storage.put("gaps", gaps);
      this._push(() => true, { type: "handbook" });
      return json({ ok: true, addendum, gapRemoved: true, gapsTotal: gaps.length });
    }

    // ---- website: whole-room snapshot (phones + broadcasts + receipts)
    if (url.pathname === "/dashboard" && request.method === "GET") {
      let devices = await this._devices();
      let items = await this._items();
      const pruned = await this._prune(devices, items, now);
      items = pruned.items;
      if (pruned.devicesChanged) await this.ctx.storage.put("devices", devices);
      if (pruned.itemsChanged) await this.ctx.storage.put("items", items);
      const receipts = await this._receiptsFor(items.map((it) => it.id));
      const live = this._wsIds();
      const deviceList = Object.values(devices)
        .map((d) => ({ ...d, online: this._isOnline(d, live, now), live: live.has(d.id) }))
        .sort((a, b) => Number(b.online) - Number(a.online) || (b.lastSeen || 0) - (a.lastSeen || 0));
      const outItems = items.map((it) => {
        const r = receipts[it.id] || {};
        const targetIds = !it.to || it.to === "all" ? Object.keys(devices) : (devices[it.to] ? [it.to] : []);
        const rcptList = Object.entries(r)
          .map(([deviceId, at]) => ({
            deviceId,
            at,
            name: (devices[deviceId] && devices[deviceId].name) || "Phone",
            role: (devices[deviceId] && devices[deviceId].role) || "",
          }))
          .sort((a, b) => a.at - b.at);
        return { ...it, receipts: rcptList, deliveredCount: rcptList.length, targetCount: targetIds.length, targetIds };
      });
      const helpList = await this._help();
      helpList.sort((a, b) => (a.status === b.status ? (b.createdAt || 0) - (a.createdAt || 0) : (a.status === "open" ? -1 : 1)));
      const teams = await this._teams();
      const hb = await this._handbook();
      const addenda = await this._addenda();
      return json({
        ok: true,
        time: now,
        devices: deviceList,
        items: outItems,
        gaps: (await this._gaps()).slice(0, 100),
        help: helpList.slice(0, 100),
        teams: Object.values(teams)
          .map((t) => ({
            code: t.code,
            name: t.name,
            members: (t.members || []).length,
            openTasks: (t.tasks || []).filter((x) => !x.done).length,
            updatedAt: t.updatedAt || t.createdAt || 0,
          }))
          .sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0))
          .slice(0, 40),
        handbook: hb
          ? { version: hb.version, title: hb.title, length: hb.text.length, updatedAt: hb.updatedAt, addendaCount: addenda.length }
          : null,
        stats: { online: deviceList.filter((d) => d.online).length, total: deviceList.length },
      });
    }

    // ---- website: create a broadcast (or a single-phone message)
    if (url.pathname === "/broadcast" && request.method === "POST") {
      const kind = body.kind === "call" ? "call" : "message";
      const text = String(body.body ?? "").trim().slice(0, MAX_TEXT_BODY);
      const title = String(body.title ?? "").trim().slice(0, MAX_TITLE);
      if (kind === "message" && !text) return json({ ok: false, error: "Write a message for the reminder" }, 400);
      if (kind === "call" && !title && !text) return json({ ok: false, error: "Add a short title or message for the call" }, 400);
      let at = Number(body.at);
      if (!Number.isFinite(at) || at <= 0) at = now;
      if (at > now + 60 * 24 * 3600 * 1000) return json({ ok: false, error: "Time is too far in the future" }, 400);
      if (at < now) at = now;
      let to = String(body.to ?? "all").trim();
      to = !to || to === "all" ? "all" : to.toUpperCase();
      if (to !== "all" && !DEVICE_ID_RE.test(to)) return json({ ok: false, error: "Invalid target phone" }, 400);
      const item = {
        id: crypto.randomUUID(),
        kind,
        title: title || (kind === "call" ? "Buddy is calling" : "Reminder from Buddy"),
        body: text || (kind === "call" ? "Buddy is calling to check in with you." : ""),
        at,
        createdAt: now,
        cancelled: false,
        source: String(body.source ?? "control-room").slice(0, 40),
        to,
      };
      let devices = await this._devices();
      let items = await this._items();
      const pruned = await this._prune(devices, items, now);
      items = pruned.items;
      items.push(item);
      if (items.length > ROOM_MAX_ITEMS) items = items.slice(items.length - ROOM_MAX_ITEMS);
      await this.ctx.storage.put("items", items);
      await this._prune(devices, items, now);
      // Instant push to every phone that currently holds a live socket.
      this._push((id) => to === "all" || id === to, { type: "item", item: { ...item, deliveredAt: null } });
      const targetCount = to === "all" ? Object.keys(devices).length : (devices[to] ? 1 : 0);
      return json({ ok: true, item: { ...item, receipts: [], deliveredCount: 0, targetCount, targetIds: to === "all" ? Object.keys(devices) : (devices[to] ? [to] : []) } });
    }

    // ---- website: cancel (only while no phone has received it yet)
    if (url.pathname === "/cancel" && request.method === "POST") {
      const id = String(body.id ?? "");
      if (!id) return json({ ok: false, error: "Missing item id" }, 400);
      const items = await this._items();
      const item = items.find((it) => it.id === id);
      if (!item) return json({ ok: false, error: "Item not found" }, 404);
      if (item.cancelled) return json({ ok: true, item, cancelled: true });
      const rcpt = await this.ctx.storage.get("rcpt:" + id);
      const delivered = rcpt && typeof rcpt === "object" ? Object.keys(rcpt).length : 0;
      if (delivered > 0) {
        return json({ ok: false, error: `Already delivered to ${delivered} phone${delivered === 1 ? "" : "s"} — it can no longer be cancelled`, delivered }, 409);
      }
      item.cancelled = true;
      await this.ctx.storage.put("items", items);
      // Tell connected phones right away so they disarm any local alarm.
      this._push((id) => !item.to || item.to === "all" || id === item.to, { type: "cancel", id: item.id });
      return json({ ok: true, item, cancelled: true });
    }

    // ---- website: delete from the queue (local rows on phones ignore missing items)
    if (url.pathname === "/delete" && request.method === "POST") {
      const id = String(body.id ?? "");
      if (!id) return json({ ok: false, error: "Missing item id" }, 400);
      const items = await this._items();
      const next = items.filter((it) => it.id !== id);
      await this.ctx.storage.put("items", next);
      await this.ctx.storage.delete("rcpt:" + id);
      return json({ ok: true });
    }

    // ---- website: forget a phone (e.g. a retired test device)
    if (url.pathname === "/forget" && request.method === "POST") {
      const deviceId = String(body.deviceId ?? "").trim().toUpperCase();
      if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
      const devices = await this._devices();
      const existed = Boolean(devices[deviceId]);
      delete devices[deviceId];
      await this.ctx.storage.put("devices", devices);
      return json({ ok: true, removed: existed });
    }

    return json({ ok: false, error: "Unknown room operation" }, 404);
  }
}

/* ------------------------------------------------------------------ helpers */

async function callRoom(env, path, method = "GET", body = null) {
  const id = env.ROOM.idFromName(ROOM_NAME);
  const stub = env.ROOM.get(id);
  return stub.fetch(`https://room.internal${path}`, {
    method,
    headers: { "content-type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
}

async function callInbox(env, code, path, method = "GET", body = null) {
  const id = env.INBOX.idFromName(code);
  const stub = env.INBOX.get(id);
  return stub.fetch(`https://inbox.internal${path}`, {
    method,
    headers: { "content-type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
}

function clampNumber(value, min, max, fallback) {
  const n = Number(value);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, n));
}

function extractText(out) {
  if (!out) return "";
  if (typeof out === "string") return out;
  if (typeof out.response === "string") return out.response;
  if (Array.isArray(out.choices) && out.choices.length > 0) {
    const c = out.choices[0];
    if (typeof c?.message?.content === "string") return c.message.content;
    if (typeof c?.text === "string") return c.text;
  }
  if (typeof out.result?.response === "string") return out.result.response;
  if (typeof out.text === "string") return out.text;
  return "";
}

function textModelCandidates(env) {
  // Ordered best-first. Defaults are models that are fast and enabled on Workers AI
  // (including temporary accounts); set AI_TEXT_MODEL in wrangler.jsonc or the Cloudflare
  // dashboard to "@cf/google/gemma-3-12b-it" / "@cf/google/gemma-4-26b-a4b-it" on your own
  // account if you prefer a Gemma model.
  const list = [
    env.AI_TEXT_MODEL,
    env.AI_TEXT_FALLBACK,
    "@cf/meta/llama-4-scout-17b-16e-instruct",
    "@cf/aisingapore/gemma-sea-lion-v4-27b-it",
    "@cf/google/gemma-3-12b-it",
  ];
  return [...new Set(list.filter((m) => typeof m === "string" && m.trim().length > 0))];
}

async function runTextModel(env, { system, prompt, maxTokens, temperature }) {
  const messages = [];
  if (system && String(system).trim()) messages.push({ role: "system", content: String(system).slice(0, 6000) });
  messages.push({ role: "user", content: String(prompt).slice(0, 9000) });
  const inputs = {
    messages,
    temperature: clampNumber(temperature, 0, 1, 0.25),
    max_tokens: Math.round(clampNumber(maxTokens, 32, 1024, 420)),
  };
  const errors = [];
  for (const model of textModelCandidates(env)) {
    try {
      const out = await env.AI.run(model, inputs);
      const text = extractText(out).trim();
      if (text) return { text, model };
      errors.push(`${model}: empty response`);
    } catch (e) {
      errors.push(`${model}: ${e?.message ?? e}`);
    }
  }
  throw new Error(errors.join(" | ") || "No Workers AI text model available");
}

function sniffAudioType(bytes) {
  if (bytes.length >= 12 && bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46) return "audio/wav";
  if (bytes.length >= 3 && bytes[0] === 0x49 && bytes[1] === 0x44 && bytes[2] === 0x33) return "audio/mpeg";
  if (bytes.length >= 2 && bytes[0] === 0xff && (bytes[1] & 0xe0) === 0xe0) return "audio/mpeg";
  if (bytes.length >= 4 && bytes[0] === 0x4f && bytes[1] === 0x67 && bytes[2] === 0x67 && bytes[3] === 0x53) return "audio/ogg";
  return "audio/mpeg";
}

async function toUint8(maybe) {
  if (!maybe) return null;
  if (maybe instanceof Uint8Array) return maybe;
  if (maybe instanceof ArrayBuffer) return new Uint8Array(maybe);
  if (ArrayBuffer.isView(maybe)) return new Uint8Array(maybe.buffer, maybe.byteOffset, maybe.byteLength);
  if (typeof maybe.arrayBuffer === "function") return new Uint8Array(await maybe.arrayBuffer());
  return null;
}

async function runTts(env, text, voice) {
  const errors = [];
  // 1) Deepgram Aura — natural, context-aware neural voice (raw MP3 stream).
  try {
    const auraModel = env.TTS_MODEL || "@cf/deepgram/aura-1";
    const res = await env.AI.run(
      auraModel,
      { text, speaker: voice || env.TTS_VOICE || "asteria", encoding: "mp3" },
      { returnRawResponse: true },
    );
    const bytes = await toUint8(res);
    if (bytes && bytes.length > 400) {
      const type = sniffAudioType(bytes);
      if (type.startsWith("audio/")) return { bytes, type, model: auraModel };
      errors.push(`${auraModel}: non-audio response (${type})`);
    } else {
      errors.push(`${auraModel}: empty audio`);
    }
  } catch (e) {
    errors.push(`${env.TTS_MODEL || "aura"}: ${e?.message ?? e}`);
  }
  // 2) MeloTTS fallback — returns JSON with base64 audio.
  try {
    const out = await env.AI.run("@cf/myshell-ai/melotts", { prompt: text.slice(0, 400), lang: "en" });
    let b64 = out?.audio ?? out?.result?.audio;
    if (typeof b64 === "string" && b64.length > 400) {
      const comma = b64.indexOf(",");
      if (b64.startsWith("data:") && comma > 0) b64 = b64.slice(comma + 1);
      const bin = atob(b64);
      const bytes = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
      if (bytes.length > 400) return { bytes, type: sniffAudioType(bytes), model: "@cf/myshell-ai/melotts" };
    }
    errors.push("melotts: empty audio");
  } catch (e) {
    errors.push(`melotts: ${e?.message ?? e}`);
  }
  throw new Error(errors.join(" | ") || "No Workers AI TTS model available");
}

/* ------------------------------------------------------------------ Worker */

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS });
    }

    try {
      if (path === "/api/health" && request.method === "GET") {
        return json({
          ok: true,
          service: "letscode-buddy-control-room",
          version: "2.4.0",
          time: nowMs(),
          models: {
            text: env.AI_TEXT_MODEL || "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
            textFallbacks: textModelCandidates(env),
            tts: env.TTS_MODEL || "@cf/deepgram/aura-1",
            ttsFallback: "@cf/myshell-ai/melotts",
            voice: env.TTS_VOICE || "asteria",
          },
          features: { ai: Boolean(env.AI), durableInbox: Boolean(env.INBOX), room: Boolean(env.ROOM), assets: Boolean(env.ASSETS), oauthClientMetadata: true },
        });
      }

      if (path === "/api/oauth/client.json" && request.method === "GET") {
        // Kilo OAuth 2.1 Client ID Metadata Document for the in-app AI Bridge.
        // The exact HTTPS URL above is the public client_id; no secret is involved.
        return new Response(JSON.stringify(AI_BRIDGE_CLIENT_METADATA), {
          status: 200,
          headers: {
            "content-type": "application/json; charset=utf-8",
            "cache-control": "public, max-age=300",
            ...CORS,
          },
        });
      }

      if (path === "/api/inbox" && request.method === "GET") {
        const code = cleanCode(url.searchParams.get("code"));
        if (!CODE_RE.test(code)) return json({ ok: false, error: "Invalid pairing code" }, 400);
        const res = await callInbox(env, code, "/list");
        const data = await res.json();
        return json({ ...data, code });
      }

      if (path === "/api/reminders" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const code = cleanCode(body.code);
        if (!CODE_RE.test(code)) return json({ ok: false, error: "Invalid pairing code (use 3-24 letters / digits)" }, 400);
        const kind = body.kind === "call" ? "call" : "message";
        const title = String(body.title ?? "").trim().slice(0, MAX_TITLE);
        const text = String(body.body ?? "").trim().slice(0, MAX_TEXT_BODY);
        if (kind === "message" && !text) return json({ ok: false, error: "Write a message for the reminder" }, 400);
        if (kind === "call" && !title && !text) return json({ ok: false, error: "Add a short title or message for the call" }, 400);
        let at = Number(body.at);
        if (!Number.isFinite(at) || at <= 0) at = nowMs();
        if (at > nowMs() + 60 * 24 * 3600 * 1000) return json({ ok: false, error: "Time is too far in the future" }, 400);
        const res = await callInbox(env, code, "/add", "POST", { kind, title, body: text, at, source: body.source ?? "control-room" });
        const data = await res.json();
        return json({ ...data, code }, data.ok ? 200 : 400);
      }

      if ((path === "/api/reminders/cancel" || path === "/api/reminders/delete") && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const code = cleanCode(body.code);
        if (!CODE_RE.test(code)) return json({ ok: false, error: "Invalid pairing code" }, 400);
        const id = String(body.id ?? "");
        if (!id) return json({ ok: false, error: "Missing reminder id" }, 400);
        const op = path.endsWith("/delete") ? "/delete" : "/cancel";
        const res = await callInbox(env, code, op, "POST", { id });
        return json(await res.json());
      }

      if (path === "/api/ack" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const code = cleanCode(body.code);
        if (!CODE_RE.test(code)) return json({ ok: false, error: "Invalid pairing code" }, 400);
        const id = String(body.id ?? "");
        if (!id) return json({ ok: false, error: "Missing reminder id" }, 400);
        const res = await callInbox(env, code, "/ack", "POST", { id });
        return json(await res.json());
      }

      /* ---- Control Room 2.x: every phone auto-joins one room; broadcasts + receipts ---- */

      if (path === "/api/room/ws") {
        // Live push channel for phones whose background service holds the socket open.
        if (!env.ROOM) return new Response("Room binding is not configured", { status: 503 });
        if (String(request.headers.get("Upgrade") || "").toLowerCase() !== "websocket") {
          return json({ ok: false, error: "Expected a WebSocket upgrade" }, 426);
        }
        const deviceId = cleanCode(url.searchParams.get("deviceId"));
        if (!DEVICE_ID_RE.test(deviceId)) return json({ ok: false, error: "Invalid device id" }, 400);
        const id = env.ROOM.idFromName(ROOM_NAME);
        const stub = env.ROOM.get(id);
        return stub.fetch(request);
      }

      if (path === "/api/room/join" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        if (!env.ROOM) return json({ ok: false, error: "Room binding is not configured" }, 503);
        const res = await callRoom(env, "/join", "POST", body);
        return json(await res.json(), res.status);
      }

      if (path === "/api/room/ack" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const res = await callRoom(env, "/ack", "POST", body);
        return json(await res.json(), res.status);
      }

      if (path === "/api/room" && request.method === "GET") {
        if (!env.ROOM) return json({ ok: false, error: "Room binding is not configured" }, 503);
        const res = await callRoom(env, "/dashboard", "GET");
        return json(await res.json(), res.status);
      }

      if (path === "/api/room/broadcast" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const res = await callRoom(env, "/broadcast", "POST", body);
        return json(await res.json(), res.status);
      }

      if ((path === "/api/room/cancel" || path === "/api/room/delete" || path === "/api/room/forget") && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const op = path.endsWith("/delete") ? "/delete" : (path.endsWith("/forget") ? "/forget" : "/cancel");
        const res = await callRoom(env, op, "POST", body);
        return json(await res.json(), res.status);
      }

      if ((path === "/api/room/gaps" || path === "/api/room/gaps/delete") && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        if (!env.ROOM) return json({ ok: false, error: "Room binding is not configured" }, 503);
        const op = path === "/api/room/gaps" ? "/gaps" : "/gaps/delete";
        const res = await callRoom(env, op, "POST", body);
        return json(await res.json(), res.status);
      }

      if (
        (path.startsWith("/api/room/team/") || path.startsWith("/api/room/help/") || path.startsWith("/api/room/finder/") || path === "/api/room/handbook" || path === "/api/room/gaps/answer") &&
        request.method === "POST"
      ) {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        if (!env.ROOM) return json({ ok: false, error: "Room binding is not configured" }, 503);
        let op;
        if (path.startsWith("/api/room/team/")) op = "/team/" + path.slice("/api/room/team/".length);
        else if (path.startsWith("/api/room/help/")) op = "/help/" + path.slice("/api/room/help/".length);
        else if (path.startsWith("/api/room/finder/")) op = "/finder/" + path.slice("/api/room/finder/".length);
        else if (path === "/api/room/handbook") op = "/handbook";
        else op = "/gaps/answer";
        const res = await callRoom(env, op, "POST", body);
        return json(await res.json(), res.status);
      }

      if (path === "/api/ai/probe") {
        // Diagnostic helper: reports which Workers AI text models this account can call
        // and the JSON shape they return. Handy when deploying to a new Cloudflare account.
        const defaults = [
          ...textModelCandidates(env),
          "@cf/qwen/qwen3.8-27b",
          "@cf/meta/llama-4-scout-17b-16e-instruct",
          "@cf/openai/gpt-oss-20b",
          "@cf/mistralai/mistral-small-3.1-24b-instruct",
          "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
          "@cf/google/gemma-7b-it-lora",
          "@cf/meta/llama-3-8b-instruct",
          "@cf/qwen/qwen2.5-coder-32b-instruct",
          "@cf/aisingapore/gemma-sea-lion-v4-27b-it",
        ];
        const requested = (url.searchParams.get("models") || "").split(",").map((s) => s.trim()).filter(Boolean);
        const models = [...new Set(requested.length ? requested : defaults)];
        const results = [];
        for (const m of models.slice(0, 16)) {
          const started = nowMs();
          try {
            const out = await env.AI.run(m, {
              messages: [{ role: "user", content: "Say hello in one short sentence." }],
              max_tokens: 40,
              temperature: 0.2,
            });
            let shape = "";
            try {
              shape = JSON.stringify(out);
            } catch {
              shape = String(out);
            }
            results.push({ model: m, ok: true, ms: nowMs() - started, shape: String(shape).slice(0, 500) });
          } catch (e) {
            results.push({ model: m, ok: false, ms: nowMs() - started, error: String(e?.message ?? e).slice(0, 240) });
          }
        }
        return json({ ok: true, results });
      }

      if (path === "/api/ai/answer" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const code = cleanCode(body.code);
        if (!CODE_RE.test(code)) return json({ ok: false, error: "Invalid pairing code" }, 400);
        const prompt = String(body.prompt ?? "").trim();
        if (!prompt) return json({ ok: false, error: "Missing prompt" }, 400);
        if (!env.AI) return json({ ok: false, error: "Workers AI binding is not configured" }, 503);
        const started = nowMs();
        const { text, model } = await runTextModel(env, {
          system: body.system ?? "",
          prompt,
          maxTokens: body.maxTokens ?? 420,
          temperature: body.temperature ?? 0.25,
        });
        return json({ ok: true, text, model, ms: nowMs() - started });
      }

      if (path === "/api/tts" && request.method === "POST") {
        let body = {};
        try {
          body = await request.json();
        } catch {
          return json({ ok: false, error: "Invalid JSON body" }, 400);
        }
        const code = cleanCode(body.code);
        if (!CODE_RE.test(code)) return json({ ok: false, error: "Invalid pairing code" }, 400);
        const text = String(body.text ?? "").trim();
        if (!text) return json({ ok: false, error: "Missing text" }, 400);
        if (text.length > TTS_MAX_CHARS) return json({ ok: false, error: `Text too long for one utterance (max ${TTS_MAX_CHARS} chars)` }, 400);
        if (!env.AI) return json({ ok: false, error: "Workers AI binding is not configured" }, 503);
        const started = nowMs();
        const { bytes, type, model } = await runTts(env, text, String(body.voice ?? "").trim() || undefined);
        return new Response(bytes, {
          status: 200,
          headers: {
            "content-type": type,
            "content-length": String(bytes.length),
            "cache-control": "no-store",
            "x-tts-model": model,
            "x-tts-ms": String(nowMs() - started),
            ...CORS,
          },
        });
      }

      if (path.startsWith("/api/")) {
        return json({ ok: false, error: "Not found" }, 404);
      }

      // Everything else is the control-room website (static assets).
      if (env.ASSETS) return env.ASSETS.fetch(request);
      return new Response("Let's Code control room — deploy with assets to see the website.", {
        status: 200,
        headers: { "content-type": "text/plain; charset=utf-8" },
      });
    } catch (e) {
      return json({ ok: false, error: String(e?.message ?? e ?? "Unexpected error") }, 500);
    }
  },
};
