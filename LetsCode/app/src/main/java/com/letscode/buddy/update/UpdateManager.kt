package com.letscode.buddy.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.letscode.buddy.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

@Serializable
data class UpdateVariant(
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val downloadUrl: String = "",
    val minAndroid: String = "",
)

@Serializable
data class UpdateRelease(
    val version: String = "",
    val build: Int = 0,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val minAndroid: String = "8.0",
    val sha256: String = "",
    val downloadUrl: String = "",
    val downloadEndpoint: String = "",
    val variants: Map<String, UpdateVariant> = emptyMap(),
    val releaseNotes: List<String> = emptyList(),
    val generatedAt: String = "",
)

enum class UpdatePhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY_TO_INSTALL, ERROR }

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val currentBuild: Int = BuildConfig.VERSION_CODE,
    val latest: UpdateRelease? = null,
    val checkedAt: Long = 0L,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadPath: String = "",
    val needsInstallPermission: Boolean = false,
    val error: String = "",
    val message: String = "",
) {
    /** True once a release with a higher versionCode than this build is known. */
    val hasUpdate: Boolean
        get() = (latest?.build ?: 0) > currentBuild && phase != UpdatePhase.UP_TO_DATE
}

internal object UpdateLogic {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseRelease(raw: String): UpdateRelease = json.decodeFromString(UpdateRelease.serializer(), raw)

    fun isNewer(release: UpdateRelease, currentBuild: Int): Boolean =
        release.build > 0 && release.build > currentBuild

    /** Strips directories and unsafe characters so the feed can never write outside our cache folder. */
    fun safeFileName(release: UpdateRelease): String {
        val raw = release.fileName.ifBlank { "LetsCode-v${release.version}.apk" }
        val cleaned = raw.replace("..", "_").replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "LetsCode-update.apk" }
        return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
    }

    fun downloadUrl(release: UpdateRelease): String =
        release.downloadUrl.trim().ifBlank { release.downloadEndpoint.trim() }

    /**
     * Selects the APK variant that matches this build's architecture. Feeds without `variants`
     * keep the legacy single-APK behaviour (top-level fields); feeds with variants must contain
     * an entry for [abi] so a phone never downloads an APK built for another CPU.
     */
    fun resolveForAbi(release: UpdateRelease, abi: String): UpdateRelease {
        if (release.variants.isEmpty()) return release
        val variant = release.variants[abi]
            ?: throw IOException("This update does not include a package for $abi devices yet.")
        return release.copy(
            fileName = variant.fileName.ifBlank { release.fileName },
            sizeBytes = if (variant.sizeBytes > 0L) variant.sizeBytes else release.sizeBytes,
            sha256 = variant.sha256.ifBlank { release.sha256 },
            downloadUrl = variant.downloadUrl.ifBlank { release.downloadUrl },
            minAndroid = variant.minAndroid.ifBlank { release.minAndroid },
        )
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** Handles the HTTPS release feed, verified APK download and system installer hand-off. */
class UpdateManager(private val context: Context) {
    private val updatesDir: File
        get() = File(context.cacheDir, "updates")

    /**
     * Fetches the newest release metadata. Tries the Cloudflare Worker feed first and falls back
     * to the same JSON mirrored at the GitHub repo root if the Worker is unreachable/rate-limited.
     */
    suspend fun fetchRelease(feedUrl: String = BuildConfig.UPDATE_FEED_URL): UpdateRelease = withContext(Dispatchers.IO) {
        val candidates = listOf(feedUrl, BuildConfig.UPDATE_FEED_FALLBACK_URL)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        var lastError: Exception? = null
        for (url in candidates) {
            try {
                val conn = openHttps(url, "application/json", connectTimeoutMs = 8_000, readTimeoutMs = 8_000)
                val body = try {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    conn.disconnect()
                }
                val release = UpdateLogic.parseRelease(body)
                if (release.build <= 0 || release.version.isBlank()) {
                    throw IOException("The update feed is missing version information.")
                }
                return@withContext UpdateLogic.resolveForAbi(release, BuildConfig.APK_ABI)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Could not reach the update feed.")
    }

    suspend fun cachedApk(release: UpdateRelease): File? = withContext(Dispatchers.IO) {
        val file = File(updatesDir, UpdateLogic.safeFileName(release))
        if (!file.isFile || file.length() <= 0L) return@withContext null
        if (release.sizeBytes > 0L && file.length() != release.sizeBytes) return@withContext null
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256.isNotBlank() && sha.equals(release.sha256, ignoreCase = true)) file else null
    }

    suspend fun downloadApk(release: UpdateRelease, onProgress: (Long, Long) -> Unit): File = withContext(Dispatchers.IO) {
        val url = UpdateLogic.downloadUrl(release)
        if (url.isBlank()) throw IOException("The update feed is missing a download link.")
        val target = File(updatesDir, UpdateLogic.safeFileName(release))
        val file = downloadVerifiedApk(
            url = url,
            targetFile = target,
            expectedSize = release.sizeBytes,
            expectedSha = release.sha256,
            onProgress = onProgress,
        )
        updatesDir.listFiles()?.filter { it.name != target.name && it.name.endsWith(".apk", ignoreCase = true) }?.forEach { it.delete() }
        file
    }

    fun canRequestPackageInstalls(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.packageManager.canRequestPackageInstalls() else true

    fun openInstallPermissionSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrElse {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
    }

    fun openInstaller(file: File): Result<Unit> = runCatching {
        if (!file.isFile || file.length() <= 0L) throw IOException("The update file is missing. Download the update again.")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = android.content.ClipData.newRawUri("Let's Code update", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

/**
 * Downloads to a temporary `.part` file, verifies exact size + SHA-256 and only then promotes it.
 * Kept free of Android APIs so it can be tested on the plain JVM with a local HTTP server.
 */
internal fun downloadVerifiedApk(
    url: String,
    targetFile: File,
    expectedSize: Long,
    expectedSha: String,
    onProgress: (Long, Long) -> Unit,
): File {
    if (expectedSha.length != 64) throw IOException("The update feed is missing a valid SHA-256 checksum.")
    targetFile.parentFile?.mkdirs()
    val part = File(targetFile.parentFile, targetFile.name + ".part")
    if (part.exists()) part.delete()
    val conn = openHttps(url, "application/octet-stream", connectTimeoutMs = 15_000, readTimeoutMs = 25_000)
    try {
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: expectedSize
        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L
        var lastReport = 0L
        conn.inputStream.use { input ->
            part.outputStream().use { out ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    downloaded += n
                    if (downloaded - lastReport >= 96 * 1024 || (total > 0 && downloaded >= total)) {
                        lastReport = downloaded
                        onProgress(downloaded, total)
                    }
                }
                out.flush()
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (expectedSize > 0L && downloaded != expectedSize) {
            throw IOException("The update download was incomplete (${downloaded} of ${expectedSize} bytes). Please try again.")
        }
        if (!sha.equals(expectedSha, ignoreCase = true)) {
            throw IOException("The update download failed its integrity check. Please try again.")
        }
        if (targetFile.exists()) targetFile.delete()
        if (!part.renameTo(targetFile)) {
            part.copyTo(targetFile, overwrite = true)
            part.delete()
        }
        onProgress(downloaded, if (total > 0L) total else downloaded)
        return targetFile
    } catch (e: Exception) {
        part.delete()
        throw e
    } finally {
        conn.disconnect()
    }
}

/** Opens an HTTPS URL, following up to 6 redirects manually (GitHub release assets redirect to a CDN). */
private fun openHttps(url: String, accept: String, connectTimeoutMs: Int, readTimeoutMs: Int): HttpURLConnection {
    var current = URL(url)
    repeat(6) {
        val localLoopback = current.host in setOf("127.0.0.1", "localhost", "::1")
        if (!current.protocol.equals("https", ignoreCase = true) && !(current.protocol.equals("http", ignoreCase = true) && localLoopback)) {
            throw IOException("Updates require a secure HTTPS connection.")
        }
        val conn = (current.openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = false
            useCaches = false
            requestMethod = "GET"
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "LetsCode-Android/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
        }
        val code = conn.responseCode
        if (code in 300..399) {
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (location.isNullOrBlank()) throw IOException("The update server returned an empty redirect (HTTP $code).")
            current = URL(current, location)
        } else if (code in 200..299) {
            return conn
        } else {
            conn.disconnect()
            throw IOException("The update server returned HTTP $code.")
        }
    }
    throw IOException("Too many redirects while contacting the update server.")
}

internal fun formatUpdateBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 KB"
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}
