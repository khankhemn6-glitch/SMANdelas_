package com.smandelas.batam.cbt.security

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import com.smandelas.batam.cbt.R

object AntiCheatAlarm {

    const val SUPERVISOR_LOCK_WARNING_THRESHOLD = 3
    const val ALARM_VOLUME_RATIO = 0.80f
    const val ALARM_MAX_DURATION_MS = 12_000L

    private var mainHandler: Handler? = null
    private var activeAlarmPlayer: MediaPlayer? = null
    private val stopAlarmRunnable = Runnable { stopSecurityAlarm() }

    fun shouldLockAndSoundAlarm(warningCount: Int): Boolean {
        return warningCount >= SUPERVISOR_LOCK_WARNING_THRESHOLD
    }

    fun computeForcedVolume(maxVolume: Int, ratio: Float = ALARM_VOLUME_RATIO): Int {
        if (maxVolume <= 0) return 0
        return (maxVolume * ratio).toInt().coerceIn(1, maxVolume)
    }

    fun soundSecurityAlarm(context: Context, durationMs: Long = ALARM_MAX_DURATION_MS) {
        stopSecurityAlarm()
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                val targetVol = computeForcedVolume(maxVol, ALARM_VOLUME_RATIO)
                if (targetVol > 0) {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
                }
            }

            val afd = context.resources.openRawResourceFd(R.raw.alarm_keamanan)
            if (afd == null) {
                soundViolationAlarm(context)
                return
            }
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = true
                setOnErrorListener { _, _, _ ->
                    stopSecurityAlarm()
                    true
                }
                prepare()
                start()
            }
            activeAlarmPlayer = player
            val h = mainHandler ?: Handler(Looper.getMainLooper()).also { mainHandler = it }
            h.postDelayed(stopAlarmRunnable, durationMs)
        } catch (_: Exception) {
            stopSecurityAlarm()
            soundViolationAlarm(context)
        }
    }

    fun stopSecurityAlarm() {
        mainHandler?.removeCallbacks(stopAlarmRunnable)
        val player = activeAlarmPlayer ?: return
        activeAlarmPlayer = null
        try {
            if (player.isPlaying) {
                player.stop()
            }
        } catch (_: Exception) {
        }
        try {
            player.release()
        } catch (_: Exception) {
        }
    }

    fun soundViolationAlarm(context: Context) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                val targetVol = computeForcedVolume(maxVol, ALARM_VOLUME_RATIO)
                if (targetVol > 0) {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
                }
            }

            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            val h = mainHandler ?: Handler(Looper.getMainLooper()).also { mainHandler = it }
            tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 400)
            h.postDelayed({ tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 400) }, 500L)
            h.postDelayed({ tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500) }, 1000L)
            h.postDelayed({ tone.release() }, 1650L)
        } catch (_: Exception) {
            // Best-effort alarm; never block violation handling
        }
    }
}
