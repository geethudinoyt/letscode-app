package com.letscode.buddy

import com.letscode.buddy.update.UpdateLogic
import com.letscode.buddy.update.UpdateRelease
import com.letscode.buddy.update.UpdateVariant
import com.letscode.buddy.update.downloadVerifiedApk
import com.letscode.buddy.update.formatUpdateBytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.Random
import kotlin.concurrent.thread

class UpdateManagerTest {
    private val servers = mutableListOf<ServerSocket>()
    private val tempDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        servers.forEach { runCatching { it.close() } }
        servers.clear()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun sha(bytes: ByteArray): String = UpdateLogic.sha256Hex(bytes)

    private fun tempDir(): File = Files.createTempDirectory("letscode-update-test").toFile().also { tempDirs += it }

    private fun serve(bytes: ByteArray, status: Int = 200): String {
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        servers += server
        thread(isDaemon = true, name = "update-test-server") {
            while (!server.isClosed) {
                try {
                    val socket = server.accept()
                    socket.use { s ->
                        val reader = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val reason = if (status == 200) "OK" else "Not Found"
                        val header = "HTTP/1.1 $status $reason\r\n" +
                            "Content-Type: application/octet-stream\r\n" +
                            "Content-Length: ${if (status == 200) bytes.size else 0}\r\n" +
                            "Connection: close\r\n\r\n"
                        val out = s.getOutputStream()
                        out.write(header.toByteArray(Charsets.ISO_8859_1))
                        if (status == 200) out.write(bytes)
                        out.flush()
                    }
                } catch (_: Exception) {
                    if (server.isClosed) break
                }
            }
        }
        return "http://127.0.0.1:${server.localPort}/update.apk"
    }

    @Test
    fun parseReleaseReadsOfficialFeedShapeAndIgnoresUnknownFields() {
        val json = """
            {
              "name": "Let's Code",
              "version": "4.4.0",
              "build": 20,
              "fileName": "LetsCode-v4.4.0.apk",
              "sizeBytes": 18869928,
              "minAndroid": "8.0",
              "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "downloadUrl": "https://github.com/geethudinoyt/letscode-app/releases/download/v4.4.0/LetsCode-v4.4.0.apk",
              "downloadEndpoint": "https://letscode-app.djalokyt27.workers.dev/download/LetsCode.apk",
              "releaseNotes": ["In-app auto update", "Pinned header stays"],
              "generatedAt": "2026-12-18T10:00:00.000Z",
              "futureField": {"something": true}
            }
        """.trimIndent()
        val release = UpdateLogic.parseRelease(json)
        assertEquals("4.4.0", release.version)
        assertEquals(20, release.build)
        assertEquals("LetsCode-v4.4.0.apk", release.fileName)
        assertEquals(18869928L, release.sizeBytes)
        assertEquals(listOf("In-app auto update", "Pinned header stays"), release.releaseNotes)
        assertTrue(UpdateLogic.downloadUrl(release).startsWith("https://github.com/"))
    }

    @Test
    fun isNewerOnlyAcceptsHigherBuilds() {
        val release = UpdateRelease(version = "4.4.0", build = 20)
        assertTrue(UpdateLogic.isNewer(release, 19))
        assertTrue(UpdateLogic.isNewer(release, 1))
        assertFalse(UpdateLogic.isNewer(release, 20))
        assertFalse(UpdateLogic.isNewer(release, 21))
        assertFalse(UpdateLogic.isNewer(UpdateRelease(version = "broken", build = 0), 1))
        assertFalse(UpdateLogic.isNewer(UpdateRelease(version = "4.0.0", build = -5), 1))
    }

    @Test
    fun safeFileNameStripsTraversalAndUnsafeCharacters() {
        val tricky = UpdateRelease(version = "4.4.0", fileName = "../../etc/passwd")
        val safe = UpdateLogic.safeFileName(tricky)
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("\\"))
        assertFalse(safe.contains(".."))
        assertTrue(safe.endsWith(".apk"))
        assertEquals("LetsCode-v4.4.0.apk", UpdateLogic.safeFileName(UpdateRelease(version = "4.4.0")))
        assertEquals("My_Update.apk", UpdateLogic.safeFileName(UpdateRelease(version = "1", fileName = "My Update.apk")))
    }

    @Test
    fun resolveForAbiPicksMatchingArchitectureVariant() {
        val release = UpdateRelease(
            version = "4.4.1",
            build = 21,
            fileName = "LetsCode-v4.4.1.apk",
            sizeBytes = 18_000_000,
            sha256 = "a".repeat(64),
            downloadUrl = "https://github.com/example/LetsCode-v4.4.1.apk",
            variants = mapOf(
                "arm64-v8a" to UpdateVariant(
                    fileName = "LetsCode-v4.4.1.apk",
                    sizeBytes = 18_000_000,
                    sha256 = "a".repeat(64),
                    downloadUrl = "https://github.com/example/LetsCode-v4.4.1.apk",
                ),
                "armeabi-v7a" to UpdateVariant(
                    fileName = "LetsCode-v4.4.1-arm32.apk",
                    sizeBytes = 12_500_000,
                    sha256 = "b".repeat(64),
                    downloadUrl = "https://github.com/example/LetsCode-v4.4.1-arm32.apk",
                ),
            ),
        )
        val arm32 = UpdateLogic.resolveForAbi(release, "armeabi-v7a")
        assertEquals("LetsCode-v4.4.1-arm32.apk", arm32.fileName)
        assertEquals(12_500_000L, arm32.sizeBytes)
        assertEquals("b".repeat(64), arm32.sha256)
        assertEquals("https://github.com/example/LetsCode-v4.4.1-arm32.apk", UpdateLogic.downloadUrl(arm32))
        val arm64 = UpdateLogic.resolveForAbi(release, "arm64-v8a")
        assertEquals("LetsCode-v4.4.1.apk", arm64.fileName)
        assertEquals(18_000_000L, arm64.sizeBytes)
        assertEquals("a".repeat(64), arm64.sha256)
    }

    @Test
    fun resolveForAbiRejectsFeedWithoutMatchingVariant() {
        val variantFeed = UpdateRelease(version = "4.4.1", build = 21, variants = mapOf("arm64-v8a" to UpdateVariant(fileName = "arm64.apk")))
        try {
            UpdateLogic.resolveForAbi(variantFeed, "armeabi-v7a")
            fail("Expected a missing-variant error")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("armeabi-v7a"))
        }
        // Legacy single-APK feeds without `variants` keep working unchanged.
        val legacy = UpdateRelease(version = "4.4.0", build = 20, fileName = "LetsCode-v4.4.0.apk", sha256 = "c".repeat(64))
        val resolved = UpdateLogic.resolveForAbi(legacy, "arm64-v8a")
        assertEquals("LetsCode-v4.4.0.apk", resolved.fileName)
        assertEquals("c".repeat(64), resolved.sha256)
    }

    @Test
    fun parseReleaseReadsPerAbiVariantsFromJson() {
        val json = """
            {
              "version": "4.4.1",
              "build": 21,
              "fileName": "LetsCode-v4.4.1.apk",
              "sizeBytes": 18000000,
              "sha256": "${"a".repeat(64)}",
              "downloadUrl": "https://github.com/example/LetsCode-v4.4.1.apk",
              "variants": {
                "armeabi-v7a": {
                  "fileName": "LetsCode-v4.4.1-arm32.apk",
                  "sizeBytes": 12500000,
                  "sha256": "${"b".repeat(64)}",
                  "downloadUrl": "https://github.com/example/LetsCode-v4.4.1-arm32.apk"
                }
              }
            }
        """.trimIndent()
        val release = UpdateLogic.parseRelease(json)
        assertEquals(1, release.variants.size)
        val arm32 = UpdateLogic.resolveForAbi(release, "armeabi-v7a")
        assertEquals("LetsCode-v4.4.1-arm32.apk", arm32.fileName)
        assertEquals(12_500_000L, arm32.sizeBytes)
        assertTrue(UpdateLogic.downloadUrl(arm32).endsWith("arm32.apk"))
    }

    @Test
    fun downloadUrlFallsBackToDownloadEndpoint() {
        val release = UpdateRelease(version = "4.4.0", build = 20, downloadEndpoint = "https://example.test/download")
        assertEquals("https://example.test/download", UpdateLogic.downloadUrl(release))
    }

    @Test
    fun downloadVerifiedApkSavesExactBytesAndReportsProgress() {
        val bytes = ByteArray(220_000).also { Random(42).nextBytes(it) }
        val url = serve(bytes)
        val target = File(tempDir(), "LetsCode-v4.4.0.apk")
        var lastDone = 0L
        var lastTotal = 0L
        var calls = 0
        val out = downloadVerifiedApk(url, target, bytes.size.toLong(), sha(bytes)) { done, total ->
            calls++
            lastDone = done
            lastTotal = total
        }
        assertTrue(out.isFile)
        assertArrayEquals(bytes, out.readBytes())
        assertEquals(bytes.size.toLong(), out.length())
        assertTrue("expected progress callbacks", calls >= 1)
        assertEquals(bytes.size.toLong(), lastDone)
        assertEquals(bytes.size.toLong(), lastTotal)
        assertFalse(File(target.parentFile, target.name + ".part").exists())
    }

    @Test
    fun downloadVerifiedApkRejectsChecksumMismatchAndCleansUp() {
        val bytes = ByteArray(40_000).also { Random(7).nextBytes(it) }
        val url = serve(bytes)
        val target = File(tempDir(), "bad.apk")
        val wrongSha = "0".repeat(64)
        try {
            downloadVerifiedApk(url, target, bytes.size.toLong(), wrongSha) { _, _ -> }
            fail("Expected an IOException for a mismatched checksum")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("integrity", ignoreCase = true))
        }
        assertFalse(target.exists())
        assertFalse(File(target.parentFile, target.name + ".part").exists())
    }

    @Test
    fun downloadVerifiedApkRejectsIncompleteSize() {
        val bytes = ByteArray(30_000).also { Random(9).nextBytes(it) }
        val url = serve(bytes)
        val target = File(tempDir(), "short.apk")
        try {
            downloadVerifiedApk(url, target, bytes.size.toLong() + 99, sha(bytes)) { _, _ -> }
            fail("Expected an IOException for an incomplete download")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("incomplete", ignoreCase = true))
        }
        assertFalse(target.exists())
    }

    @Test
    fun downloadVerifiedApkSurfacesHttpErrors() {
        val url = serve(ByteArray(0), status = 404)
        val target = File(tempDir(), "missing.apk")
        try {
            downloadVerifiedApk(url, target, 100, "a".repeat(64)) { _, _ -> }
            fail("Expected an IOException for HTTP 404")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("HTTP 404"))
        }
        assertFalse(target.exists())
    }

    @Test
    fun rejectsNonHttpsRemoteUrlsAndInvalidSha() {
        val target = File(tempDir(), "insecure.apk")
        try {
            downloadVerifiedApk("http://example.com/app.apk", target, 10, "a".repeat(64)) { _, _ -> }
            fail("Expected HTTPS enforcement")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("HTTPS"))
        }
        try {
            downloadVerifiedApk("https://example.com/app.apk", target, 10, "short") { _, _ -> }
            fail("Expected checksum format validation")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("SHA-256"))
        }
    }

    @Test
    fun formatsSizesForUi() {
        assertEquals("18.0 MB", formatUpdateBytes(18_869_928))
        assertEquals("512 KB", formatUpdateBytes(524_288))
        assertEquals("0 KB", formatUpdateBytes(-1))
        assertEquals("0 KB", formatUpdateBytes(0))
    }
}
