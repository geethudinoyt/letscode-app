package com.letscode.buddy.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * Plays neural-voice audio (MP3/WAV bytes from the Cloudflare Worker's Deepgram Aura TTS)
 * through the voice-communication audio stream. [play] suspends until playback finishes,
 * fails (returns false so the caller can fall back to device TTS) or is cancelled.
 */
class CloudVoicePlayer(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val cacheDir: File get() = File(appContext.cacheDir, "voice")

    private var player: MediaPlayer? = null
    private var currentFile: File? = null

    suspend fun play(bytes: ByteArray): Boolean = suspendCancellableCoroutine { cont ->
        cacheDir.mkdirs()
        val file = File(cacheDir, "line_${System.nanoTime()}.audio")
        try {
            file.writeBytes(bytes)
        } catch (_: Throwable) {
            runCatching { file.delete() }
            if (cont.isActive) cont.resume(false)
            return@suspendCancellableCoroutine
        }
        var settled = false
        fun finish(ok: Boolean) {
            if (settled) return
            settled = true
            if (com.letscode.buddy.BuildConfig.DEBUG) {
                android.util.Log.d("BuddyVoice", "MediaPlayer finished ok=$ok bytes=${bytes.size} ms=${System.currentTimeMillis()}")
            }
            main.post {
                runCatching { player?.release() }
                player = null
                currentFile = null
                runCatching { file.delete() }
                if (cont.isActive) cont.resume(ok)
            }
        }
        try {
            val mp = MediaPlayer()
            player = mp
            currentFile = file
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { finish(true) }
            mp.setOnErrorListener { _, _, _ ->
                finish(false)
                true
            }
            mp.setOnPreparedListener { prepared ->
                runCatching { prepared.start() }.onFailure { finish(false) }
            }
            mp.prepareAsync()
            cont.invokeOnCancellation {
                main.post {
                    settled = true
                    runCatching { player?.stop() }
                    runCatching { player?.release() }
                    player = null
                    currentFile = null
                    runCatching { file.delete() }
                }
            }
        } catch (_: Throwable) {
            runCatching { player?.release() }
            player = null
            runCatching { file.delete() }
            if (cont.isActive) cont.resume(false)
        }
    }

    fun stop() {
        main.post {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            currentFile?.let { runCatching { it.delete() } }
            currentFile = null
        }
    }
}
