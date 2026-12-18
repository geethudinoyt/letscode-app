package com.letscode.buddy.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.letscode.buddy.R

/**
 * Loops Buddy's own ringtone while an incoming call is ringing, with a gentle vibration
 * pattern. The bundled ringtone (`res/raw/buddy_ringtone.ogg`) is a bright 8-second musical
 * arpeggio that loops seamlessly; if the phone cannot play it we fall back to the system
 * ringtone so a call always makes a sound.
 */
class RingtonePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    fun start(vibrate: Boolean = true) {
        stop()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val playedOwn = runCatching {
            val mp = MediaPlayer.create(context, R.raw.buddy_ringtone, attrs, 0) ?: return@runCatching false
            mp.isLooping = true
            mp.start()
            player = mp
            true
        }.getOrDefault(false)
        if (!playedOwn) {
            runCatching {
                player?.release()
                player = null
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes = attrs
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                    play()
                }
            }
        }
        if (!vibrate) return
        runCatching {
            val v = vibratorOf(context) ?: return@runCatching
            // Two soft pulses, then a slightly longer buzz to match the ringtone's phrase.
            val pattern = longArrayOf(0, 420, 220, 420, 700)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
            vibrator = v
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun vibratorOf(ctx: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
}
