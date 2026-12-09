package com.sleepguard.app

import android.app.*
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import kotlin.math.sqrt
import kotlin.math.log10

class SnoreService : Service() {

    @Volatile
    private var running = false

    private var recorder: AudioRecord? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (running) return START_NOT_STICKY

        val manager = getSystemService(
            NotificationManager::class.java
        )

        manager.createNotificationChannel(
            NotificationChannel(
                "tracking",
                "Uyku Takibi",
                NotificationManager.IMPORTANCE_LOW
            )
        )

        val notification = Notification.Builder(
            this, "tracking"
        )
            .setContentTitle("SleepGuard")
            .setContentText("Ses takibi devam ediyor")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()

        startForeground(1, notification)

        val power = getSystemService(
            PowerManager::class.java
        )

        wakeLock = power.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SleepGuard:Tracking"
        )

        wakeLock?.acquire(10 * 60 * 60 * 1000L)

        running = true

        Thread {
            analyzeAudio()
        }.start()

        return START_NOT_STICKY
    }

    private fun analyzeAudio() {

        val sampleRate = 16000

        val bufferSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (bufferSize <= 0) {
            stopSelf()
            return
        }

        try {
            val audio = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            recorder = audio

            val buffer = ShortArray(bufferSize / 2)

            audio.startRecording()

            while (running) {

                val count = audio.read(
                    buffer, 0, buffer.size
                )

                if (count < 0) break

                if (count > 0) {

                    var sum = 0.0

                    for (i in 0 until count) {
                        val sample = buffer[i] / 32768.0
                        sum += sample * sample
                    }

                    val rms = sqrt(sum / count)

                    val db = 20 * log10(
                        rms.coerceAtLeast(0.000001)
                    )

                    getSharedPreferences(
                        "sleepguard", MODE_PRIVATE
                    ).edit()
                        .putFloat("audio_level", db.toFloat())
                        .apply()
                }
            }

        } catch (e: Exception) {
            stopSelf()
        } finally {
            try {
                recorder?.stop()
            } catch (_: Exception) {}

            recorder?.release()
            recorder = null
            stopSelf()
        }
    }

    override fun onDestroy() {

        running = false

        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }

        super.onDestroy()
    }
}
