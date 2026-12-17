package com.letscode.buddy.bridge

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * A tiny loopback-only, OpenAI-compatible HTTP bridge.
 *
 * Binds 127.0.0.1 only. Requires the per-install local key on every /v1 request. Proxies to the
 * Kilo Gateway with the participant's OAuth token when signed in, or with no Authorization header
 * (Kilo's anonymous free route) when in guest mode. Streaming responses are re-chunked as they
 * arrive so SSE reaches the app immediately.
 */
class AiBridgeServer(
    private val port: Int,
    private val localKey: String,
    private val model: String,
    private val auth: KiloAuthManager,
    private val upstreamOrigin: String,
    private val userAgent: String,
    private val onRequestFinished: (status: Int, durationMs: Long, mode: String) -> Unit = { _, _, _ -> },
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val requestCounter = AtomicLong(0)

    @Volatile
    private var running = false

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workers: ExecutorService? = null

    val isRunning: Boolean
        get() = running

    val requestCount: Long
        get() = requestCounter.get()

    @Synchronized
    fun start(): Result<Unit> {
        if (running) return Result.success(Unit)
        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 64)
            serverSocket = socket
            workers = Executors.newCachedThreadPool { r ->
                Thread(r, "AiBridge-request").apply { isDaemon = true }
            }
            running = true
            acceptThread = Thread({ acceptLoop(socket) }, "AiBridge-accept").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "AI Bridge listening on 127.0.0.1:$port")
            Result.success(Unit)
        } catch (t: Throwable) {
            running = false
            runCatching { serverSocket?.close() }
            serverSocket = null
            workers?.shutdownNow()
            workers = null
            Result.failure(IOException("Could not bind 127.0.0.1:$port (${t.message ?: "port busy"})", t))
        }
    }

    @Synchronized
    fun stop() {
        if (!running && serverSocket == null) return
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        workers?.shutdownNow()
        workers = null
        Log.i(TAG, "AI Bridge stopped")
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running) {
            val client = try {
                socket.accept()
            } catch (e: SocketException) {
                if (running) Log.w(TAG, "accept failed: ${e.message}")
                break
            } catch (t: Throwable) {
                if (running) Log.w(TAG, "accept failed: ${t.message}")
                continue
            }
            try {
                workers?.execute { handleClient(client) }
            } catch (_: Throwable) {
                runCatching { client.close() }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        val startedAt = System.nanoTime()
        var reported = false
        var finalStatus = 500
        var finalMode = if (auth.hasSession()) "account" else "guest"

        try {
            socket.soTimeout = 30_000
            socket.use { s ->
                val input = BufferedInputStream(s.getInputStream())
                val output = BufferedOutputStream(s.getOutputStream())
                val request = readRequest(input) ?: return
                val (path, query) = splitTarget(request.target)
                Log.d(TAG, "${request.method} $path")

                if (request.method == "OPTIONS") {
                    finalStatus = 204
                    writeEmpty(output, 204, corsHeaders())
                    return
                }

                if (path == "/health" || path == "/") {
                    finalStatus = 200
                    val body = if (path == "/health") healthJson() else indexJson()
                    writeJson(output, 200, body)
                    return
                }

                if (!path.startsWith("/v1/")) {
                    finalStatus = 404
                    writeError(output, 404, "not_found", "Unknown route. Try GET /health or POST /v1/chat/completions.")
                    return
                }

                if (!isAuthorized(request)) {
                    finalStatus = 401
                    writeError(output, 401, "authentication_error", "Missing or invalid local bridge API key. Use the key shown in the Let's Code AI Bridge screen.")
                    return
                }

                if (path == "/v1/models") {
                    if (request.method != "GET") {
                        finalStatus = 405
                        writeError(output, 405, "invalid_request_error", "Use GET /v1/models.")
                        return
                    }
                    finalStatus = 200
                    writeJson(output, 200, modelsJson())
                    return
                }

                if (request.method != "POST") {
                    finalStatus = 405
                    writeError(output, 405, "invalid_request_error", "Use POST for /v1 inference endpoints.")
                    return
                }

                if (request.body.isEmpty()) {
                    finalStatus = 400
                    writeError(output, 400, "invalid_request_error", "Request body is empty.")
                    return
                }

                val upstreamPath = "/api/v1/" + path.removePrefix("/v1/")
                val upstreamUrl = upstreamOrigin.trimEnd('/') + upstreamPath + if (query.isNullOrEmpty()) "" else "?$query"
                val contentType = request.headers["content-type"] ?: "application/json"
                val outBody = prepareRequestBody(path, contentType, request.body)

                val result = executeUpstream(upstreamUrl, outBody, request.headers)
                val response = result.first
                finalMode = result.second
                finalStatus = response.code
                response.use { relayResponse(output, it, finalMode) }
            }
        } catch (e: PayloadTooLargeException) {
            finalStatus = 413
            runCatching { writeError(BufferedOutputStream(socket.getOutputStream()), 413, "invalid_request_error", e.message ?: "Request body too large") }
        } catch (e: BadRequestException) {
            finalStatus = 400
            runCatching { writeError(BufferedOutputStream(socket.getOutputStream()), 400, "invalid_request_error", e.message ?: "Bad request") }
        } catch (e: SocketException) {
            Log.d(TAG, "Client disconnected: ${e.message}")
        } catch (t: Throwable) {
            Log.w(TAG, "Bridge request failed: ${t.message}", t)
            if (!socket.isClosed) {
                runCatching {
                    writeError(BufferedOutputStream(socket.getOutputStream()), 502, "upstream_error", "Bridge request failed: ${t.message ?: "unknown error"}")
                }
            }
        } finally {
            if (!reported) {
                reported = true
                requestCounter.incrementAndGet()
                val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
                runCatching { onRequestFinished(finalStatus, elapsedMs, finalMode) }
            }
        }
    }

    private fun executeUpstream(upstreamUrl: String, body: ByteArray, clientHeaders: Map<String, String>): Pair<Response, String> {
        var token = auth.getAccessToken()
        var mode = if (token != null) "account" else "guest"

        fun build(authToken: String?): Request {
            val builder = Request.Builder()
                .url(upstreamUrl)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", clientHeaders["accept"] ?: "application/json, text/event-stream")
                .header("User-Agent", userAgent)
                .post(body.toRequestBody(jsonMedia))
            if (!authToken.isNullOrBlank()) builder.header("Authorization", "Bearer $authToken")
            return builder.build()
        }

        var call = http.newCall(build(token))
        var response = call.execute()

        if (response.code == 401 && token != null) {
            response.close()
            val fresh = auth.getAccessToken(forceRefresh = true)
            if (fresh != null) {
                token = fresh
                mode = "account"
                call = http.newCall(build(token))
                response = call.execute()
            }
            if (response.code == 401 && fresh == null) {
                // The account session could not be refreshed; keep the bridge usable as a guest.
                response.close()
                token = null
                mode = "guest"
                call = http.newCall(build(null))
                response = call.execute()
            }
        }
        return response to mode
    }

    private fun prepareRequestBody(path: String, contentType: String, body: ByteArray): ByteArray {
        if (!contentType.lowercase(Locale.US).contains("json")) return body
        if (!(path.endsWith("/chat/completions") || path.endsWith("/responses") || path.endsWith("/messages") || path == "/v1/chat/completions")) {
            return body
        }
        val json = runCatching { JSONObject(String(body, StandardCharsets.UTF_8)) }.getOrNull() ?: return body
        val requested = json.optString("model").trim()
        val alias = requested.isBlank() || requested in setOf("default", "ai-bridge", "hackathon-free", "bridge")
        if (alias) {
            json.put("model", model)
            return json.toString().toByteArray(StandardCharsets.UTF_8)
        }
        return body
    }

    private fun relayResponse(output: BufferedOutputStream, upstream: Response, mode: String) {
        val status = upstream.code
        val contentType = safeHeader(upstream.header("Content-Type") ?: "application/json; charset=utf-8")

        if (status in 200..299) {
            val head = StringBuilder()
            head.append("HTTP/1.1 $status ${reason(status)}\r\n")
            head.append("Content-Type: $contentType\r\n")
            head.append("Cache-Control: no-cache\r\n")
            head.append("Transfer-Encoding: chunked\r\n")
            head.append("Connection: close\r\n")
            head.append("X-Bridge-Mode: $mode\r\n")
            upstream.header("X-Kilo-Resolved-Model")?.let {
                head.append("X-Bridge-Upstream-Model: ${safeHeader(it)}\r\n")
            }
            appendCors(head)
            head.append("\r\n")
            output.write(head.toString().toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()

            val body = upstream.body
            if (body == null) {
                output.write("0\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                output.flush()
                return
            }
            body.byteStream().use { stream ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    output.write((Integer.toHexString(n) + "\r\n").toByteArray(StandardCharsets.ISO_8859_1))
                    output.write(buffer, 0, n)
                    output.write("\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    output.flush()
                }
            }
            output.write("0\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()
            return
        }

        // Upstream error: relay status/body and the retry headers clients need.
        val bytes = runCatching { readLimited(upstream.body?.byteStream(), MAX_ERROR_BYTES) }.getOrNull() ?: ByteArray(0)
        val head = StringBuilder()
        head.append("HTTP/1.1 $status ${reason(status)}\r\n")
        head.append("Content-Type: $contentType\r\n")
        head.append("Content-Length: ${bytes.size}\r\n")
        head.append("Cache-Control: no-store\r\n")
        head.append("Connection: close\r\n")
        head.append("X-Bridge-Mode: $mode\r\n")
        upstream.header("Retry-After")?.let { head.append("Retry-After: ${safeHeader(it)}\r\n") }
        upstream.header("x-should-retry")?.let { head.append("x-should-retry: ${safeHeader(it)}\r\n") }
        upstream.header("X-Kilo-Resolved-Model")?.let { head.append("X-Bridge-Upstream-Model: ${safeHeader(it)}\r\n") }
        appendCors(head)
        head.append("\r\n")
        output.write(head.toString().toByteArray(StandardCharsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun healthJson(): String {
        val json = JSONObject()
            .put("ok", true)
            .put("service", "letscode-ai-bridge")
            .put("version", com.letscode.buddy.BuildConfig.VERSION_NAME)
            .put("running", running)
            .put("port", port)
            .put("base_url", "http://127.0.0.1:$port/v1")
            .put("model", model)
            .put("signed_in", auth.hasSession())
            .put("auth_mode", if (auth.hasSession()) "kilo-account" else "guest-anonymous-free")
            .put("requests", requestCounter.get())
        return json.toString()
    }

    private fun indexJson(): String {
        return JSONObject()
            .put("service", "letscode-ai-bridge")
            .put("description", "Local OpenAI-compatible bridge for hackathon apps. Requests go to Kilo Gateway using the signed-in Kilo account, or Kilo's anonymous free route when in guest mode.")
            .put("endpoint", "http://127.0.0.1:$port/v1")
            .put("authentication", "Authorization: Bearer <local bridge key shown in the app>")
            .put("endpoints", JSONArray().put("GET /v1/models").put("POST /v1/chat/completions").put("POST /v1/responses").put("POST /v1/messages").put("GET /health"))
            .put("model", model)
            .put("not_affiliated_with_kilo", true)
            .toString()
    }

    private fun modelsJson(): String {
        val data = JSONArray().put(
            JSONObject()
                .put("id", model)
                .put("object", "model")
                .put("created", 0)
                .put("owned_by", "kilo-gateway"),
        )
        return JSONObject().put("object", "list").put("data", data).toString()
    }

    private fun isAuthorized(request: LocalRequest): Boolean {
        val bearer = request.headers["authorization"]?.trim().orEmpty()
        val candidate = when {
            bearer.lowercase(Locale.US).startsWith("bearer ") -> bearer.substring(7).trim()
            !request.headers["x-api-key"].isNullOrBlank() -> request.headers["x-api-key"]!!.trim()
            else -> ""
        }
        if (candidate.isEmpty()) return false
        return MessageDigest.isEqual(candidate.toByteArray(StandardCharsets.UTF_8), localKey.toByteArray(StandardCharsets.UTF_8))
    }

    private fun readRequest(input: BufferedInputStream): LocalRequest? {
        val requestLine = readLine(input) ?: return null
        if (requestLine.isBlank()) return null
        val parts = requestLine.split(' ')
        if (parts.size < 3) throw BadRequestException("Malformed HTTP request")
        val method = parts[0].uppercase(Locale.US)
        val target = parts[1]
        val headers = linkedMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: throw BadRequestException("Unexpected end of headers")
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val name = line.substring(0, idx).trim().lowercase(Locale.US)
            val value = line.substring(idx + 1).trim()
            headers[name] = if (headers.containsKey(name)) headers[name] + ", " + value else value
            if (headers.size > 100) throw BadRequestException("Too many headers")
        }

        val transferEncoding = headers["transfer-encoding"]?.lowercase(Locale.US).orEmpty()
        val body = when {
            transferEncoding.contains("chunked") -> readChunkedBody(input)
            method == "GET" || method == "HEAD" || method == "OPTIONS" -> ByteArray(0)
            headers.containsKey("content-length") -> {
                val length = headers["content-length"]!!.trim().toLongOrNull()
                    ?: throw BadRequestException("Invalid Content-Length")
                if (length < 0) throw BadRequestException("Invalid Content-Length")
                if (length > MAX_BODY_BYTES) throw PayloadTooLargeException("Request body is too large (max ${MAX_BODY_BYTES / 1024 / 1024} MB).")
                readFixed(input, length.toInt())
            }
            else -> throw BadRequestException("Missing Content-Length; send a JSON body with Content-Length.")
        }
        return LocalRequest(method, target, headers, body)
    }

    private fun readChunkedBody(input: BufferedInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val line = readLine(input) ?: throw BadRequestException("Unexpected end of chunked body")
            val sizeText = line.substringBefore(';').trim()
            val size = sizeText.toLongOrNull(16) ?: throw BadRequestException("Invalid chunk size")
            if (size == 0L) {
                // Consume optional trailers through the terminating blank line.
                while (true) {
                    val trailer = readLine(input) ?: break
                    if (trailer.isEmpty()) break
                }
                break
            }
            if (size < 0 || out.size().toLong() + size > MAX_BODY_BYTES) {
                throw PayloadTooLargeException("Request body is too large (max ${MAX_BODY_BYTES / 1024 / 1024} MB).")
            }
            val chunk = readFixed(input, size.toInt())
            out.write(chunk)
            val crlf = readLine(input) ?: throw BadRequestException("Unexpected end of chunk")
            if (crlf.isNotEmpty()) throw BadRequestException("Malformed chunk terminator")
        }
        return out.toByteArray()
    }

    private fun readFixed(input: InputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val n = input.read(out, offset, length - offset)
            if (n < 0) throw BadRequestException("Unexpected end of request body")
            offset += n
        }
        return out
    }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b < 0) {
                if (!sawAny) return null
                break
            }
            sawAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                if (out.size() >= MAX_LINE_BYTES) throw BadRequestException("HTTP line too long")
                out.write(b)
            }
        }
        return String(out.toByteArray(), StandardCharsets.ISO_8859_1)
    }

    private fun readLimited(input: InputStream?, max: Int): ByteArray {
        if (input == null) return ByteArray(0)
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (out.size() < max) {
                val n = stream.read(buffer, 0, minOf(buffer.size, max - out.size()))
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun splitTarget(target: String): Pair<String, String?> {
        val idx = target.indexOf('?')
        return if (idx < 0) target to null else target.substring(0, idx) to target.substring(idx + 1)
    }

    private fun corsHeaders(): Map<String, String> = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers" to "Authorization, Content-Type, X-API-Key",
        "Access-Control-Max-Age" to "86400",
    )

    private fun appendCors(head: StringBuilder) {
        for ((k, v) in corsHeaders()) head.append("$k: $v\r\n")
    }

    private fun writeEmpty(output: OutputStream, status: Int, headers: Map<String, String>) {
        val head = StringBuilder()
        head.append("HTTP/1.1 $status ${reason(status)}\r\n")
        for ((k, v) in headers) head.append("$k: $v\r\n")
        head.append("Content-Length: 0\r\nConnection: close\r\n\r\n")
        output.write(head.toString().toByteArray(StandardCharsets.ISO_8859_1))
        output.flush()
    }

    private fun writeJson(output: OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val head = StringBuilder()
        head.append("HTTP/1.1 $status ${reason(status)}\r\n")
        head.append("Content-Type: application/json; charset=utf-8\r\n")
        head.append("Content-Length: ${bytes.size}\r\n")
        head.append("Cache-Control: no-store\r\n")
        head.append("Connection: close\r\n")
        appendCors(head)
        head.append("\r\n")
        output.write(head.toString().toByteArray(StandardCharsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun writeError(output: OutputStream, status: Int, type: String, message: String) {
        val body = JSONObject()
            .put("error", JSONObject().put("message", message).put("type", type))
            .toString()
        writeJson(output, status, body)
    }

    private fun safeHeader(value: String): String = value.replace("\r", " ").replace("\n", " ")

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        408 -> "Request Timeout"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        422 -> "Unprocessable Entity"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> "Status"
    }

    private data class LocalRequest(
        val method: String,
        val target: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private class BadRequestException(message: String) : IOException(message)
    private class PayloadTooLargeException(message: String) : IOException(message)

    private companion object {
        const val TAG = "AiBridge"
        const val MAX_BODY_BYTES = 16 * 1024 * 1024
        const val MAX_ERROR_BYTES = 1024 * 1024
        const val MAX_LINE_BYTES = 16 * 1024
    }
}
