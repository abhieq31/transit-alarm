package io.github.abhieq31.transitalarm.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import io.github.abhieq31.transitalarm.data.Alarm

/**
 * Plays the alarm on the ALARM audio stream (so it rings even in silent/vibrate mode),
 * with layered fallbacks so it always makes noise:
 *   your chosen sound → default alarm → default ringtone → default notification → vibration.
 */
class AlarmPlayer(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private var mediaPlayer: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var focusRequest: AudioFocusRequest? = null
    private var restoreVolume: Int? = null
    private var rampStep = 0

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun start(alarm: Alarm, previewOnly: Boolean = false) {
        stop()
        if (!previewOnly) ensureAudible()
        requestFocus()

        val candidates = buildList {
            alarm.ringtoneUri?.let { add(Uri.parse(it)) }
            add(Settings.System.DEFAULT_ALARM_ALERT_URI)
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(it) }
            add(Settings.System.DEFAULT_RINGTONE_URI)
            add(Settings.System.DEFAULT_NOTIFICATION_URI)
        }.distinct()

        val initialVolume = if (alarm.gradualVolume) RAMP_START else 1f
        var playing = candidates.any { tryMediaPlayer(it, initialVolume) }
        if (!playing) playing = candidates.any { tryRingtone(it, initialVolume) }

        if (alarm.vibrate || !playing) startVibration()
        if (alarm.gradualVolume && playing) {
            rampStep = 0
            handler.postDelayed(rampRunnable, RAMP_TICK_MS)
        }
    }

    fun stop() {
        handler.removeCallbacks(rampRunnable)
        mediaPlayer?.runCatching { stop() }
        mediaPlayer?.release()
        mediaPlayer = null
        ringtone?.runCatching { stop() }
        ringtone = null
        vibrator?.cancel()
        vibrator = null
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        focusRequest = null
        restoreVolume?.let { v -> runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, v, 0) } }
        restoreVolume = null
    }

    private val rampRunnable = object : Runnable {
        override fun run() {
            rampStep++
            val v = (RAMP_START + (1f - RAMP_START) * rampStep / RAMP_STEPS).coerceAtMost(1f)
            mediaPlayer?.runCatching { setVolume(v, v) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone?.runCatching { volume = v }
            if (rampStep < RAMP_STEPS) handler.postDelayed(this, RAMP_TICK_MS)
        }
    }

    /** If the alarm volume was turned all the way down, raise it so you still wake up. */
    private fun ensureAudible() {
        runCatching {
            val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val min = max * 6 / 10
            if (current < min.coerceAtLeast(1) / 2) {
                restoreVolume = current
                audio.setStreamVolume(AudioManager.STREAM_ALARM, min.coerceAtLeast(1), 0)
            }
        }.onFailure { e ->
            Log.w(TAG, "Cannot change alarm volume (Do Not Disturb or fixed volume?)", e)
        }
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { }
            .build()
        audio.requestAudioFocus(req)
        focusRequest = req
    }

    private fun tryMediaPlayer(uri: Uri, volume: Float): Boolean {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(attrs)
            mp.setDataSource(context, uri)
            mp.isLooping = true
            mp.setVolume(volume, volume)
            mp.prepare()
            mp.start()
            mediaPlayer = mp
            true
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer could not play scheme=${uri.scheme ?: "unknown"} (${e.javaClass.simpleName})")
            mp.release()
            false
        }
    }

    /** Ringtone can fall back to system-side playback for sounds we can't read directly. */
    private fun tryRingtone(uri: Uri, volume: Float): Boolean = try {
        val r = RingtoneManager.getRingtone(context, uri) ?: return false
        r.audioAttributes = attrs
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            r.isLooping = true
            r.volume = volume
        }
        r.play()
        ringtone = r
        true
    } catch (e: Exception) {
        Log.w(TAG, "Ringtone could not play scheme=${uri.scheme ?: "unknown"} (${e.javaClass.simpleName})")
        false
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        if (!v.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, attrs)
        }
        vibrator = v
    }

    companion object {
        private const val TAG = "AlarmPlayer"
        private const val RAMP_START = 0.05f
        private const val RAMP_STEPS = 30
        private const val RAMP_TICK_MS = 1000L
    }
}
