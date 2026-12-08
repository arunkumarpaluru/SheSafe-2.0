package com.shesafe.app

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Local SOS attention alarm. It runs for a bounded 60 seconds so a forgotten
 * alarm cannot drain the battery indefinitely. It is independent of SMS/call
 * submission and therefore still sounds when network actions fail.
 */
internal object SosAlarmController {
    private const val ALARM_DURATION_MS = 60_000L
    private const val TONE_DURATION_MS = 700
    private const val TONE_INTERVAL_MS = 950L

    private val handler = Handler(Looper.getMainLooper())
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var toneRunnable: Runnable? = null
    private var stopRunnable: Runnable? = null

    @Synchronized
    fun start(context: Context) {
        stopInternal()
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            val toneTask = object : Runnable {
                override fun run() {
                    try {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, TONE_DURATION_MS)
                    } catch (_: RuntimeException) {
                        // Audio hardware may be unavailable; keep vibration active.
                    }
                    handler.postDelayed(this, TONE_INTERVAL_MS)
                }
            }
            toneRunnable = toneTask
            handler.post(toneTask)
        } catch (_: RuntimeException) {
            toneGenerator?.release()
            toneGenerator = null
        }

        try {
            val service = context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE)
            vibrator = service as? Vibrator
            if (vibrator?.hasVibrator() == true) {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0L, 500L, 250L, 500L), 0)
                )
            }
        } catch (_: Exception) {
            // Sound remains available if vibration is unsupported.
        }

        val stopTask = Runnable { stop() }
        stopRunnable = stopTask
        handler.postDelayed(stopTask, ALARM_DURATION_MS)
    }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        toneRunnable?.let(handler::removeCallbacks)
        stopRunnable?.let(handler::removeCallbacks)
        toneRunnable = null
        stopRunnable = null
        try {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        } catch (_: RuntimeException) {
        }
        toneGenerator = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null
    }
}
