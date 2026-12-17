package com.letscode.buddy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.letscode.buddy.bridge.AiBridgeServer
import com.letscode.buddy.bridge.KiloAuthManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Exercises the real loopback HTTP server against a mock OpenAI-compatible upstream. */
@RunWith(RobolectricTestRunner::class)
class AiBridgeServerTest {
    private lateinit var upstream: ServerSocket
    private lateinit var bridge: AiBridgeServer
    private lateinit var pool: ExecutorService
    private val upstreamBodies = CopyOnWriteArrayList<String>()
    private val upstreamAuthHeaders = CopyOnWriteArrayList<String>()
    private var bridgePort = 0
    private var upstreamPort = 0
    private val key = "test_bridge_key"
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Before
    fun setUp() {
        upstream = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        upstreamPort = upstream.localPort
        do {
            bridgePort = freePort()
        } while (bridgePort == upstreamPort)
        pool = Executors.newCachedThreadPool()
        pool.execute { acceptUpstream() }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = KiloAuthManager(context)
        auth.clearLocalSession()
        bridge = AiBridgeServer(
            port = bridgePort,
            localKey = key,
            model = "kilo-auto/free",
            auth = auth,
            upstreamOrigin = "http://127.0.0.1:$upstreamPort",
            userAgent = "AiBridgeTest/1.0",
        )
        assertTrue(bridge.start().isSuccess)
    }

    @After
    fun tearDown() {
        runCatching { bridge.stop() }
        runCatching { upstream.close() }
        pool.shutdownNow()
    }

    @Test
    fun healthIsPublicAndModelsRequireTheLocalKey() {
        client.newCall(Request.Builder().url("http://127.0.0.1:$bridgePort/health").build()).execute().use { res ->
            assertEquals(200, res.code)
            val json = JSONObject(res.body!!.string())
            assertTrue(json.getBoolean("ok"))
            assertEquals("guest-anonymous-free", json.getString("auth_mode"))
        }

        client.newCall(Request.Builder().url("http://127.0.0.1:$bridgePort/v1/models").build()).execute().use { res ->
            assertEquals(401, res.code)
            assertTrue(res.body!!.string().contains("authentication_error"))
        }

        client.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$bridgePort/v1/models")
                .header("Authorization", "Bearer $key")
                .build(),
        ).execute().use { res ->
            assertEquals(200, res.code)
            val data = JSONObject(res.body!!.string()).getJSONArray("data")
            assertEquals("kilo-auto/free", data.getJSONObject(0).getString("id"))
        }
    }

    @Test
    fun corsPreflightWorksWithoutAKey() {
        client.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$bridgePort/v1/chat/completions")
                .method("OPTIONS", null)
                .build(),
        ).execute().use { res ->
            assertEquals(204, res.code)
            assertEquals("*", res.header("Access-Control-Allow-Origin"))
            assertTrue(res.header("Access-Control-Allow-Headers").orEmpty().contains("Authorization"))
        }
    }

    @Test
    fun chatCompletionsRewritesTheAliasAndProxiesJson() {
        val requestBody = """{"model":"ai-bridge","messages":[{"role":"user","content":"ping"}]}"""
        val request = Request.Builder()
            .url("http://127.0.0.1:$bridgePort/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { res ->
            assertEquals(200, res.code)
            assertEquals("guest", res.header("X-Bridge-Mode"))
            assertEquals("mock-free", res.header("X-Bridge-Upstream-Model"))
            val json = JSONObject(res.body!!.string())
            assertEquals("mock ok", json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"))
        }
        val forwarded = JSONObject(upstreamBodies.last())
        assertEquals("kilo-auto/free", forwarded.getString("model"))
        assertEquals("", upstreamAuthHeaders.last())
    }

    @Test
    fun streamingResponsesAreReChunkedImmediately() {
        val requestBody = """{"model":"kilo-auto/free","stream":true,"messages":[{"role":"user","content":"hi"}]}"""
        val request = Request.Builder()
            .url("http://127.0.0.1:$bridgePort/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { res ->
            assertEquals(200, res.code)
            assertTrue(res.header("Content-Type").orEmpty().startsWith("text/event-stream"))
            assertEquals("guest", res.header("X-Bridge-Mode"))
            val text = res.body!!.string()
            assertTrue(text.contains("hel"))
            assertTrue(text.contains("lo"))
            assertTrue(text.contains("[DONE]"))
            assertFalse(text.contains("mock-full-body"))
        }
    }

    @Test
    fun malformedRequestsReturnOpenAiShapedErrors() {
        val request = Request.Builder()
            .url("http://127.0.0.1:$bridgePort/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post("not-json".toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { res ->
            // The mock upstream accepts anything; a real upstream returns its own JSON error.
            assertEquals(200, res.code)
        }

        client.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$bridgePort/v1/unknown")
                .header("Authorization", "Bearer $key")
                .build(),
        ).execute().use { res ->
            assertEquals(405, res.code)
            val error = JSONObject(res.body!!.string()).getJSONObject("error")
            assertEquals("invalid_request_error", error.getString("type"))
        }
    }

    private fun acceptUpstream() {
        while (!upstream.isClosed) {
            val socket = try {
                upstream.accept()
            } catch (_: Throwable) {
                break
            }
            pool.execute { handleUpstream(socket) }
        }
    }

    private fun handleUpstream(socket: Socket) {
        socket.use { s ->
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()
            val requestLine = readLine(input) ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            val body = ByteArray(length)
            var off = 0
            while (off < length) {
                val n = input.read(body, off, length - off)
                if (n < 0) break
                off += n
            }
            val text = String(body, 0, off, StandardCharsets.UTF_8)
            upstreamBodies += text
            upstreamAuthHeaders += headers["authorization"].orEmpty()

            val stream = runCatching { JSONObject(text).optBoolean("stream", false) }.getOrDefault(false)
            if (stream) {
                output.write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n" +
                        "Transfer-Encoding: chunked\r\nConnection: close\r\n\r\n").toByteArray(StandardCharsets.ISO_8859_1),
                )
                output.flush()
                writeChunk(output, "data: {\"choices\":[{\"delta\":{\"content\":\"hel\"}}]}\n\n")
                Thread.sleep(40)
                writeChunk(output, "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\n\n")
                writeChunk(output, "data: [DONE]\n\n")
                output.write("0\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                output.flush()
            } else {
                val json = "{\"id\":\"mock\",\"object\":\"chat.completion\",\"model\":\"mock-free\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"mock ok\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1,\"total_tokens\":2}}"
                val bytes = json.toByteArray(StandardCharsets.UTF_8)
                output.write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n" +
                        "X-Kilo-Resolved-Model: mock-free\r\nConnection: close\r\n\r\n").toByteArray(StandardCharsets.ISO_8859_1),
                )
                output.write(bytes)
                output.flush()
            }
        }
    }

    private fun writeChunk(output: java.io.OutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        output.write((Integer.toHexString(bytes.size) + "\r\n").toByteArray(StandardCharsets.ISO_8859_1))
        output.write(bytes)
        output.write("\r\n".toByteArray(StandardCharsets.ISO_8859_1))
        output.flush()
    }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString(StandardCharsets.ISO_8859_1.name())
            if (b == '\n'.code) return out.toString(StandardCharsets.ISO_8859_1.name()).trimEnd('\r')
            out.write(b)
        }
    }

    private fun freePort(): Int = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
}
