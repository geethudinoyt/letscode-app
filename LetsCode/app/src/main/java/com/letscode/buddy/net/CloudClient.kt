package com.letscode.buddy.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.letscode.buddy.core.RuntimePrefs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class CloudReminder(
    val id: String,
    val kind: String,
    val title: String,
    val body: String,
    val at: Long,
    val createdAt: Long,
    val deliveredAt: Long?,
    val cancelled: Boolean,
)

/** One poll of the Control Room: my reminders/calls plus how many phones are in the room. */
data class CloudFeed(
    val items: List<CloudReminder>,
    val online: Int,
    val total: Int,
    val serverTime: Long,
    val team: TeamInfo? = null,
    val handbookSig: String = "",
    val handbook: CloudHandbookPayload? = null,
    val addenda: List<CloudAddendum> = emptyList(),
)

/** Team Room state shared by teammates (v3.0). */
data class TeamMember(
    val id: String,
    val name: String,
    val status: String,
    val note: String,
    val online: Boolean,
    val lastSeen: Long,
)

data class TeamTask(
    val id: String,
    val title: String,
    val done: Boolean,
    val doneBy: String,
    val doneAt: Long,
    val createdBy: String,
    val createdAt: Long,
)

data class TeamInfo(
    val code: String,
    val name: String,
    val members: List<TeamMember>,
    val tasks: List<TeamTask>,
    val updatedAt: Long,
)

data class TeamActionOutcome(
    val ok: Boolean,
    val error: String = "",
    val team: TeamInfo? = null,
    val sent: Int = 0,
)

/** A "Get unstuck" mentor help request (v3.0). */
data class HelpRequest(
    val id: String,
    val deviceId: String = "",
    val name: String = "",
    val track: String = "",
    val blocker: String = "",
    val tried: String = "",
    val link: String = "",
    val createdAt: Long = 0L,
    val status: String = "open",
    val answer: String = "",
    val answeredBy: String = "",
    val answeredAt: Long = 0L,
)

/** Organizer-published handbook version fetched from the Control Room (v3.0). */
data class CloudHandbookPayload(
    val version: Int,
    val title: String,
    val text: String,
    val updatedAt: Long,
)

/** One organizer FAQ addendum created from an inline gap answer (v3.0). */
data class CloudAddendum(
    val id: String,
    val question: String,
    val answer: String,
    val createdAt: Long,
)

/** One handbook gap aggregated on a phone: a question Buddy couldn't answer from the handbook. */
data class CloudGapReport(
    val question: String,
    val docTitle: String,
    val count: Int,
    val latestAt: Long,
)

data class CloudAiResult(val text: String, val model: String, val ms: Long)

data class CloudHealth(
    val version: String,
    val textModel: String,
    val textFallbacks: List<String>,
    val ttsModel: String,
    val voice: String,
)

sealed interface CloudResult<out T> {
    data class Ok<T>(val value: T) : CloudResult<T>
    data class Err(val message: String, val code: Int = 0) : CloudResult<Nothing>
}

/** Maps Workers AI model ids to friendly names for the UI. */
fun prettyModelName(raw: String): String {
    val trimmed = raw.trim().removePrefix("@cf/")
    val s = if (trimmed.contains('/')) trimmed.substringAfter('/') else trimmed
    return when {
        s.contains("llama-3.3-70b") -> "Llama 3.3 70B"
        s.contains("llama-4-scout") -> "Llama 4 Scout 17B"
        s.contains("mistral-small-3.1") -> "Mistral Small 3.1 24B"
        s.contains("gemma-sea-lion") -> "Gemma-family SEA-LION 27B"
        s.contains("gemma-4-26b") -> "Gemma 4 26B"
        s.contains("gemma-3-12b") -> "Gemma 3 12B"
        s.contains("gemma-3") -> "Gemma 3"
        s.contains("gemma-2") -> "Gemma 2"
        s.contains("gemma-7b") -> "Gemma 7B"
        s.contains("aura") -> "Deepgram Aura"
        s.contains("melotts") -> "MeloTTS"
        s.contains("qwen3.8") -> "Qwen 3.8 27B"
        s.contains("qwen3-30b") -> "Qwen3 30B"
        s.contains("qwen2.5-coder") -> "Qwen2.5 Coder 32B"
        s.isBlank() -> "Cloud AI"
        else -> trimmed
    }
}

/**
 * Talks to the Let's Code Buddy Control Room Cloudflare Worker: the shared room every phone
 * auto-joins (broadcasts + per-phone delivery receipts), cloud AI answers (large instruct
 * models on Workers AI) and the neural voice TTS endpoint.
 * Small, dependency-free (HttpURLConnection + kotlinx.serialization JSON).
 */
class CloudClient {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Unit tests (Robolectric) must never hit the real network: fail fast like an offline phone. */
    private val offlineForTests: Boolean =
        runCatching { android.os.Build.FINGERPRINT }.getOrNull().equals("robolectric", ignoreCase = true)

    fun normalizeBase(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) u = "https://$u"
        return u.trimEnd('/')
    }

    /** Sync codes are plain A–Z/0–9: spaces, dashes and other punctuation people paste are dropped. */
    fun normalizeCode(raw: String): String = raw.trim().uppercase().replace(Regex("[^A-Z0-9]"), "").take(24)

    fun validCode(code: String): Boolean = Regex("^[A-Z0-9_-]{3,24}$").matches(code)

    /** True when a Worker URL + valid sync code are saved (from the runtime settings mirror). */
    fun isConfiguredFromPrefs(): Boolean = RuntimePrefs.cloudConfigured()

    private data class Raw(val code: Int, val body: ByteArray, val contentType: String)

    private fun request(
        method: String,
        url: String,
        body: ByteArray?,
        contentType: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): Raw {
        if (offlineForTests) throw UnknownHostException("offline in unit tests")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LetsCode-Android/2.0")
            setRequestProperty("Accept", "application/json, audio/mpeg, */*")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
                setRequestProperty("Content-Length", body.size.toString())
            }
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            return Raw(code, bytes, conn.contentType.orEmpty())
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun postJson(url: String, payload: JsonObject, connectMs: Int = 5000, readMs: Int = 30_000): Raw =
        request("POST", url, payload.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8", connectMs, readMs)

    private fun getJson(url: String, connectMs: Int = 5000, readMs: Int = 15_000): Raw =
        request("GET", url, null, "application/json", connectMs, readMs)

    private fun parseObj(raw: Raw): JsonObject? =
        runCatching { json.parseToJsonElement(raw.body.toString(Charsets.UTF_8)).jsonObject }.getOrNull()

    private fun errorMessage(raw: Raw): String {
        val obj = parseObj(raw)
        val err = obj?.get("error")?.jsonPrimitive?.contentOrNull
        return when {
            !err.isNullOrBlank() -> err
            raw.code == 0 -> "Couldn't reach the Worker"
            else -> "Worker replied with HTTP ${raw.code}"
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "The Worker took too long to answer"
        is UnknownHostException -> "Worker host not found — check the URL"
        is java.net.ConnectException -> "Couldn't connect to the Worker"
        else -> e.message ?: e.javaClass.simpleName
    }

    suspend fun health(base: String): CloudResult<CloudHealth> = withContext(Dispatchers.IO) {
        try {
            val raw = getJson("$base/api/health")
            val obj = parseObj(raw)
                ?: return@withContext CloudResult.Err("Unexpected reply from /api/health (HTTP ${raw.code})", raw.code)
            if (raw.code !in 200..299 || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val models = obj["models"]?.jsonObject
            CloudResult.Ok(
                CloudHealth(
                    version = obj["version"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    textModel = models?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    textFallbacks = models?.get("textFallbacks")?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                    ttsModel = models?.get("tts")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    voice = models?.get("voice")?.jsonPrimitive?.contentOrNull.orEmpty(),
                ),
            )
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    private fun parseReminder(el: kotlinx.serialization.json.JsonElement): CloudReminder? {
        val o = runCatching { el.jsonObject }.getOrNull() ?: return null
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return CloudReminder(
            id = id,
            kind = o["kind"]?.jsonPrimitive?.contentOrNull ?: "message",
            title = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            body = o["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            at = o["at"]?.jsonPrimitive?.longOrNull ?: 0L,
            createdAt = o["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
            deliveredAt = o["deliveredAt"]?.jsonPrimitive?.longOrNull,
            cancelled = o["cancelled"]?.jsonPrimitive?.booleanOrNull ?: false,
        )
    }

    /**
     * Joins (or heartbeats) the shared Control Room as this phone and returns everything sent
     * to it — broadcasts to all phones plus items targeted at this device. One round-trip does
     * registration, presence and inbox polling; no pairing code is involved.
     */
    suspend fun joinRoom(
        base: String,
        deviceId: String,
        name: String,
        role: String,
        event: String,
        appVersion: String,
        platform: String = "android",
        handbookSig: String = "",
    ): CloudResult<CloudFeed> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                put("deviceId", deviceId)
                put("name", name.take(40))
                put("role", role.take(30))
                put("event", event.take(48))
                put("appVersion", appVersion.take(16))
                put("platform", platform)
                put("handbookSig", handbookSig.take(40))
            }
            val raw = postJson("$base/api/room/join", payload, connectMs = 5000, readMs = 15_000)
            val obj = parseObj(raw) ?: return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            if (raw.code !in 200..299 || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val items = obj["items"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { parseReminder(it) }
            val room = obj["room"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val handbookEl = obj["handbook"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val handbook = handbookEl?.let { ho ->
                val text = ho["text"]?.jsonPrimitive?.contentOrNull ?: return@let null
                CloudHandbookPayload(
                    version = ho["version"]?.jsonPrimitive?.longOrNull?.toInt() ?: 1,
                    title = ho["title"]?.jsonPrimitive?.contentOrNull ?: "Hackathon Handbook",
                    text = text,
                    updatedAt = ho["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }
            val addenda = obj["addenda"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { el ->
                val ao = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                CloudAddendum(
                    id = ao["id"]?.jsonPrimitive?.contentOrNull ?: "",
                    question = ao["question"]?.jsonPrimitive?.contentOrNull ?: "",
                    answer = ao["answer"]?.jsonPrimitive?.contentOrNull ?: "",
                    createdAt = ao["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }
            CloudResult.Ok(
                CloudFeed(
                    items = items,
                    online = room?.get("online")?.jsonPrimitive?.longOrNull?.toInt() ?: 0,
                    total = room?.get("total")?.jsonPrimitive?.longOrNull?.toInt() ?: 0,
                    serverTime = obj["time"]?.jsonPrimitive?.longOrNull ?: 0L,
                    team = parseTeam(obj["team"]),
                    handbookSig = obj["handbookSig"]?.jsonPrimitive?.contentOrNull ?: "",
                    handbook = handbook,
                    addenda = addenda,
                ),
            )
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    private fun parseTeam(el: kotlinx.serialization.json.JsonElement?): TeamInfo? {
        val o = el?.let { runCatching { it.jsonObject }.getOrNull() } ?: return null
        if (o["code"]?.jsonPrimitive?.contentOrNull == null) return null
        val members = o["members"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { m ->
            val mo = runCatching { m.jsonObject }.getOrNull() ?: return@mapNotNull null
            TeamMember(
                id = mo["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                name = mo["name"]?.jsonPrimitive?.contentOrNull ?: "Teammate",
                status = mo["status"]?.jsonPrimitive?.contentOrNull ?: "building",
                note = mo["note"]?.jsonPrimitive?.contentOrNull ?: "",
                online = mo["online"]?.jsonPrimitive?.booleanOrNull ?: false,
                lastSeen = mo["lastSeen"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }
        val tasks = o["tasks"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { t ->
            val to = runCatching { t.jsonObject }.getOrNull() ?: return@mapNotNull null
            TeamTask(
                id = to["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                title = to["title"]?.jsonPrimitive?.contentOrNull ?: "",
                done = to["done"]?.jsonPrimitive?.booleanOrNull ?: false,
                doneBy = to["doneBy"]?.jsonPrimitive?.contentOrNull ?: "",
                doneAt = to["doneAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                createdBy = to["createdBy"]?.jsonPrimitive?.contentOrNull ?: "",
                createdAt = to["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }
        return TeamInfo(
            code = o["code"]!!.jsonPrimitive.content,
            name = o["name"]?.jsonPrimitive?.contentOrNull ?: "Team",
            members = members,
            tasks = tasks,
            updatedAt = o["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    private fun parseHelpRequest(el: kotlinx.serialization.json.JsonElement?): HelpRequest? {
        val o = el?.let { runCatching { it.jsonObject }.getOrNull() } ?: return null
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return HelpRequest(
            id = id,
            deviceId = o["deviceId"]?.jsonPrimitive?.contentOrNull ?: "",
            name = o["name"]?.jsonPrimitive?.contentOrNull ?: "",
            track = o["track"]?.jsonPrimitive?.contentOrNull ?: "",
            blocker = o["blocker"]?.jsonPrimitive?.contentOrNull ?: "",
            tried = o["tried"]?.jsonPrimitive?.contentOrNull ?: "",
            link = o["link"]?.jsonPrimitive?.contentOrNull ?: "",
            createdAt = o["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
            status = o["status"]?.jsonPrimitive?.contentOrNull ?: "open",
            answer = o["answer"]?.jsonPrimitive?.contentOrNull ?: "",
            answeredBy = o["answeredBy"]?.jsonPrimitive?.contentOrNull ?: "",
            answeredAt = o["answeredAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    /** Shared Team Room action: create/join/leave/state/task-add/task-toggle/task-delete/status/nudge. */
    suspend fun teamAction(base: String, action: String, payload: JsonObject): TeamActionOutcome = withContext(Dispatchers.IO) {
        try {
            val raw = postJson("$base/api/room/team/$action", payload, connectMs = 5000, readMs = 15_000)
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj == null || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext TeamActionOutcome(false, errorMessage(raw))
            }
            TeamActionOutcome(
                ok = true,
                team = parseTeam(obj["team"]),
                sent = obj["sent"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0,
            )
        } catch (e: Throwable) {
            TeamActionOutcome(false, friendly(e))
        }
    }

    suspend fun helpAsk(
        base: String,
        deviceId: String,
        name: String,
        track: String,
        blocker: String,
        tried: String,
        link: String,
    ): CloudResult<HelpRequest> = withContext(Dispatchers.IO) {
        try {
            val raw = postJson(
                "$base/api/room/help/ask",
                buildJsonObject {
                    put("deviceId", deviceId)
                    put("name", name.take(40))
                    put("track", track.take(60))
                    put("blocker", blocker.take(300))
                    put("tried", tried.take(240))
                    put("link", link.take(200))
                },
                connectMs = 5000,
                readMs = 15_000,
            )
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj == null || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val req = parseHelpRequest(obj["request"]) ?: return@withContext CloudResult.Err("The help queue replied with an unexpected response.")
            CloudResult.Ok(req)
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    suspend fun helpList(base: String, deviceId: String): CloudResult<List<HelpRequest>> = withContext(Dispatchers.IO) {
        try {
            val raw = postJson(
                "$base/api/room/help/list",
                buildJsonObject { put("deviceId", deviceId) },
                connectMs = 5000,
                readMs = 15_000,
            )
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj == null || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val list = obj["requests"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { parseHelpRequest(it) }
            CloudResult.Ok(list)
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    // ---------------------------------------------------------------- Team Finder (v4.0)

    private fun parseFinderProfile(el: kotlinx.serialization.json.JsonElement?): com.letscode.buddy.core.FinderProfile? {
        val o = runCatching { el?.jsonObject }.getOrNull() ?: return null
        fun str(k: String) = o[k]?.jsonPrimitive?.contentOrNull ?: ""
        val id = str("deviceId")
        if (id.isBlank()) return null
        return com.letscode.buddy.core.FinderProfile(
            deviceId = id,
            name = str("name"),
            track = str("track").ifBlank { "Team" },
            skills = str("skills"),
            interests = str("interests"),
            timezone = str("timezone"),
            bio = str("bio"),
            lookingFor = str("lookingFor"),
            updatedAt = o["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    suspend fun finderList(base: String, deviceId: String): CloudResult<List<com.letscode.buddy.core.FinderProfile>> = withContext(Dispatchers.IO) {
        try {
            val raw = postJson(
                "$base/api/room/finder/list",
                buildJsonObject { put("deviceId", deviceId) },
                connectMs = 5000,
                readMs = 15_000,
            )
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj == null || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val list = obj["profiles"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { parseFinderProfile(it) }
            CloudResult.Ok(list)
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    suspend fun finderUpsert(base: String, profile: com.letscode.buddy.core.FinderProfile): CloudResult<com.letscode.buddy.core.FinderProfile> = withContext(Dispatchers.IO) {
        try {
            val raw = postJson(
                "$base/api/room/finder/upsert",
                buildJsonObject {
                    put("deviceId", profile.deviceId)
                    put("name", profile.name.take(40))
                    put("track", profile.track.take(12))
                    put("skills", profile.skills.take(160))
                    put("interests", profile.interests.take(160))
                    put("timezone", profile.timezone.take(48))
                    put("bio", profile.bio.take(240))
                    put("lookingFor", profile.lookingFor.take(120))
                },
                connectMs = 5000,
                readMs = 15_000,
            )
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj == null || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val saved = parseFinderProfile(obj["profile"])
            if (saved != null) CloudResult.Ok(saved) else CloudResult.Ok(profile.copy(updatedAt = System.currentTimeMillis()))
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    suspend fun finderRemove(base: String, deviceId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            postJson(
                "$base/api/room/finder/remove",
                buildJsonObject { put("deviceId", deviceId) },
                connectMs = 5000,
                readMs = 10_000,
            ).code in 200..299
        }.getOrDefault(false)
    }

    suspend fun finderWave(base: String, fromDeviceId: String, fromName: String, targetDeviceId: String, message: String): CloudResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val raw = postJson(
                "$base/api/room/finder/wave",
                buildJsonObject {
                    put("deviceId", fromDeviceId)
                    put("name", fromName.take(40))
                    put("targetId", targetDeviceId)
                    put("message", message.take(400))
                },
                connectMs = 5000,
                readMs = 15_000,
            )
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj == null || obj["ok"]?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            CloudResult.Ok(true)
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    /** Delivery receipt: tells the Control Room this phone has delivered [id]. */
    suspend fun ackDevice(base: String, deviceId: String, id: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            postJson("$base/api/room/ack", buildJsonObject { put("deviceId", deviceId); put("id", id) }, readMs = 10_000).code in 200..299
        }.getOrDefault(false)
    }

    /**
     * Reports handbook gaps (aggregated questions Buddy couldn't answer from the handbook) to
     * the Control Room so organizers can see what participants are asking for and update it.
     */
    suspend fun reportGaps(base: String, deviceId: String, gaps: List<CloudGapReport>): Boolean = withContext(Dispatchers.IO) {
        if (gaps.isEmpty()) return@withContext true
        runCatching {
            val payload = buildJsonObject {
                put("deviceId", deviceId)
                put(
                    "items",
                    buildJsonArray {
                        gaps.forEach { g ->
                            add(
                                buildJsonObject {
                                    put("question", g.question.take(200))
                                    put("docTitle", g.docTitle.take(80))
                                    put("count", g.count.coerceIn(1, 50))
                                    put("latestAt", g.latestAt)
                                },
                            )
                        }
                    },
                )
            }
            postJson("$base/api/room/gaps", payload, connectMs = 5000, readMs = 15_000).code in 200..299
        }.getOrDefault(false)
    }

    private val wsClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket: OkHttp keeps it alive with ping frames
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Opens the live push channel (`/api/room/ws`): the Worker sends `{type:"item", item}` the
     * instant the organizer broadcasts something for this phone, and `{type:"cancel", id}` when
     * a scheduled broadcast is cancelled. Kept open by [com.letscode.buddy.calls.CloudLinkService]
     * so broadcasts arrive within a second even when the app UI is closed.
     * [onClosed] fires exactly once when the socket ends (for the reconnect loop).
     */
    fun openRoomSocket(
        base: String,
        deviceId: String,
        name: String,
        role: String,
        event: String,
        appVersion: String,
        onOpen: () -> Unit,
        onItem: (CloudReminder) -> Unit,
        onCancel: (String) -> Unit,
        onClosed: (String) -> Unit,
        onHandbook: () -> Unit = {},
    ): WebSocket? {
        if (offlineForTests) {
            onClosed("offline in unit tests")
            return null
        }
        return try {
            val wsBase = when {
                base.startsWith("https://", true) -> "wss://" + base.substring(8)
                base.startsWith("http://", true) -> "ws://" + base.substring(7)
                else -> "wss://$base"
            }
            fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
            val url = "$wsBase/api/room/ws?deviceId=${enc(deviceId)}" +
                "&name=${enc(name.take(40))}&role=${enc(role.take(30))}&event=${enc(event.take(48))}" +
                "&appVersion=${enc(appVersion)}&platform=android"
            val closed = AtomicBoolean(false)
            fun closeOnce(reason: String) {
                if (closed.compareAndSet(false, true)) runCatching { onClosed(reason) }
            }
            wsClient.newWebSocket(
                Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        runCatching { onOpen() }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        runCatching {
                            val obj = json.parseToJsonElement(text).jsonObject
                            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                                "item" -> obj["item"]?.let { el -> parseReminder(el)?.let(onItem) }
                                "cancel" -> obj["id"]?.jsonPrimitive?.contentOrNull?.let(onCancel)
                                "handbook" -> onHandbook()
                                "ping" -> runCatching { webSocket.send("{\"type\":\"pong\"}") }
                            }
                        }
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        runCatching { webSocket.close(1000, null) }
                        closeOnce("closing:$code")
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        closeOnce("closed:$code")
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        closeOnce(t.message ?: "socket failure")
                    }
                },
            )
        } catch (e: Throwable) {
            runCatching { onClosed(e.message ?: "socket error") }
            null
        }
    }

    suspend fun aiAnswer(
        base: String,
        code: String,
        system: String,
        prompt: String,
        maxTokens: Int = 450,
        temperature: Double = 0.2,
        timeoutMs: Int = 30_000,
    ): CloudResult<CloudAiResult> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                put("code", code)
                if (system.isNotBlank()) put("system", system)
                put("prompt", prompt)
                put("maxTokens", maxTokens)
                put("temperature", temperature)
            }
            val raw = postJson("$base/api/ai/answer", payload, connectMs = 5000, readMs = timeoutMs)
            val obj = parseObj(raw)
            if (raw.code !in 200..299 || obj?.get("ok")?.jsonPrimitive?.booleanOrNull == false) {
                return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            }
            val text = obj?.get("text")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (text.isEmpty()) return@withContext CloudResult.Err("Cloud model returned an empty answer", raw.code)
            CloudResult.Ok(
                CloudAiResult(
                    text = text,
                    model = obj?.get("model")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    ms = obj?.get("ms")?.jsonPrimitive?.longOrNull ?: 0L,
                ),
            )
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }

    suspend fun tts(
        base: String,
        code: String,
        text: String,
        voice: String? = null,
        timeoutMs: Int = 25_000,
    ): CloudResult<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                put("code", code)
                put("text", text.take(880))
                if (!voice.isNullOrBlank()) put("voice", voice)
            }
            val raw = postJson("$base/api/tts", payload, connectMs = 4000, readMs = timeoutMs)
            if (raw.code !in 200..299) return@withContext CloudResult.Err(errorMessage(raw), raw.code)
            if (!raw.contentType.lowercase().startsWith("audio/") || raw.body.size < 500) {
                return@withContext CloudResult.Err("Voice reply was not audio (${raw.contentType.ifBlank { "unknown" }})", raw.code)
            }
            CloudResult.Ok(raw.body)
        } catch (e: Throwable) {
            CloudResult.Err(friendly(e))
        }
    }
}
