package com.madhesh.watchlink.phone

import android.content.Context
import android.hardware.camera2.*
import android.media.*
import android.os.*
import com.madhesh.watchlink.Options

/** Rings the phone when the watch is looking for it. Uses the alarm volume, so it works on silent. */
class Ringer(private val context: Context, private val options: () -> Options, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val vibrator = @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    private var player: MediaPlayer? = null
    private var volumeBefore: Int? = null
    private var light = false
    private val limit = Runnable { stop() }
    var ringing = false; private set

    fun start() {
        main.removeCallbacks(limit)
        main.postDelayed(limit, 60_000)
        if (ringing) return
        ringing = true
        if (options().ringLoud) try {
            volumeBefore = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (_: SecurityException) { volumeBefore = null } // Do not disturb can forbid it.
        val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        if (options().ringVibrate) @Suppress("DEPRECATION") vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 400), 0), sound)
        if (options().ringLight) blink.run()
        for (kind in listOf(RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_ALARM)) {
            val next = MediaPlayer()
            try {
                next.setAudioAttributes(sound)
                next.setDataSource(context, (if (kind == RingtoneManager.TYPE_RINGTONE) RingtoneManager.getActualDefaultRingtoneUri(context, kind) else null) ?: RingtoneManager.getDefaultUri(kind))
                next.isLooping = true
                next.prepare()
                next.start()
                player = next
                break
            } catch (_: Exception) { next.release() } // A missing or unreadable ringtone.
        }
        changed()
    }

    fun stop() {
        main.removeCallbacks(limit)
        if (!ringing) return
        ringing = false
        player?.release(); player = null
        vibrator.cancel()
        main.removeCallbacks(blink); torch(false)
        volumeBefore?.let { try { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } catch (_: SecurityException) { } }
        volumeBefore = null
        changed()
    }

    private val blink = object : Runnable { override fun run() { torch(!light); main.postDelayed(this, 400) } }

    private fun torch(on: Boolean) {
        if (on == light) return
        try {
            val back = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return
            cameras.setTorchMode(back, on); light = on
        } catch (_: CameraAccessException) { light = false } catch (_: IllegalArgumentException) { light = false } // The camera is in use.
    }
}
