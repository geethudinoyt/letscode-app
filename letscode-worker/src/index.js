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
      return json({ ok: true, time: now, items: out, room: { online, total: Object.keys(devices).length } });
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
      return json({
        ok: true,
        time: now,
        devices: deviceList,
        items: outItems,
        gaps: (await this._gaps()).slice(0, 100),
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
