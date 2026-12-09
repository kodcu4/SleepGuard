
package com.sleepguard.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt

class SnoreService : Service() {

    companion object {
        @Volatile
        var sessionActive = false
            private set
    }

    @Volatile
    private var running = false

    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val sampleRate = 16000

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.action == "stop") {
            running = false
            return START_NOT_STICKY
        }

        if (worker?.isAlive == true || running) {
            return START_NOT_STICKY
        }

        if (checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(
            NotificationManager::class.java
        )

        val channel = NotificationChannel(
            "sleep_tracking",
            "Uyku takibi",
            NotificationManager.IMPORTANCE_LOW
        )

        channel.enableVibration(false)
        channel.setSound(null, null)
        manager.createNotificationChannel(channel)

        val notification = Notification.Builder(
            this, "sleep_tracking"
        )
            .setContentTitle("SleepGuard")
            .setContentText("Yapay zeka ses analizi aktif")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(
                100,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(100, notification)
        }

        running = true
        sessionActive = true

        val powerManager = getSystemService(
            POWER_SERVICE
        ) as PowerManager

        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SleepGuard:Tracking"
        )

        wakeLock?.acquire(10 * 60 * 60 * 1000L)

        worker = Thread {
            analyzeAudio()
        }

        worker?.start()

        return START_NOT_STICKY
    }

    private fun analyzeAudio() {

        var recorder: AudioRecord? = null
        var detector: SnoreDetector? = null

        val prefs = getSharedPreferences(
            "sleepguard", MODE_PRIVATE
        )

        val sessionStart = System.currentTimeMillis()

        val saveAudio = prefs.getBoolean(
            "save_audio", false
        )

        val threshold = prefs.getFloat(
            "threshold", 0.80f
        ).coerceIn(0.60f, 0.95f)

        val storage = SnoreRecorder(this)
        val candidate = ShortArray(sampleRate * 3)

        var savedCount = 0
        var snoreCount = 0
        var consecutive = 0
        var quietFrames = 0
        var eventActive = false

        prefs.edit()
            .putBoolean("tracking", true)
            .putLong("start_time", sessionStart)
            .putInt("snore_count", 0)
            .putInt("audio_level", 0)
            .putFloat("snore_score", 0f)
            .putLong("last_snore_time", 0L)
            .putString("detected_sound", "Hazirlaniyor")
            .apply()

        try {

            detector = SnoreDetector(this)

            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            require(minBuffer > 0)

            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, sampleRate * 4)
            )

            check(
                recorder.state ==
                    AudioRecord.STATE_INITIALIZED
            )

            val samples = ShortArray(sampleRate)

            recorder.startRecording()

            while (running) {

                var offset = 0

                while (running && offset < samples.size) {

                    val read = recorder.read(
                        samples,
                        offset,
                        samples.size - offset
                    )

                    if (read <= 0) {
                        throw IllegalStateException(
                            "Mikrofon okuma hatasi: $read"
                        )
                    }

                    offset += read
                }

                if (!running) break

                val result = detector.analyze(samples)

                var sum = 0.0

                for (sample in samples) {
                    sum += sample.toDouble() * sample
                }

                val rms = sqrt(sum / samples.size)

                val now = System.currentTimeMillis()

                val isSnoring =
                    result.snoreScore >= threshold &&
                    result.label.equals(
                        "Snoring",
                        ignoreCase = true
                    )

                if (isSnoring) {

                    if (saveAudio && consecutive < 3) {
                        samples.copyInto(
                            candidate,
                            consecutive * sampleRate
                        )
                    }

                    consecutive++
                    quietFrames = 0

                } else {

                    consecutive = 0
                    quietFrames++

                    if (quietFrames >= 3) {
                        eventActive = false
                    }
                }

                if (consecutive >= 3 && !eventActive) {

                    snoreCount++
                    eventActive = true

                    if (
                        saveAudio &&
                        prefs.getBoolean("save_audio", false) &&
                        savedCount < 100 &&
                        storage.getRecordings().size < 300
                    ) {

                        try {
                            storage.save(candidate)
                            savedCount++
                        } catch (_: Exception) {
                        }
                    }

                    prefs.edit()
                        .putLong("last_snore_time", now)
                        .apply()
                }

                prefs.edit()
                    .putInt("audio_level", rms.toInt())
                    .putInt("snore_count", snoreCount)
                    .putFloat("snore_score", result.snoreScore)
                    .putString("detected_sound", result.label)
                    .apply()
            }

        } catch (e: Exception) {

            prefs.edit()
                .putString(
                    "detected_sound",
                    "Hata: ${e.message}"
                )
                .apply()

        } finally {

            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { detector?.close() }

            val end = System.currentTimeMillis()

            val history = runCatching {
                JSONArray(
                    prefs.getString("history", "[]") ?: "[]"
                )
            }.getOrDefault(JSONArray())

            val updated = JSONArray()

            updated.put(
                JSONObject()
                    .put("start", sessionStart)
                    .put("end", end)
                    .put("count", snoreCount)
                    .put("clips", savedCount)
            )

            for (i in 0 until minOf(history.length(), 99)) {
                history.optJSONObject(i)?.let {
                    updated.put(it)
                }
            }

            prefs.edit()
                .putString("history", updated.toString())
                .putBoolean("tracking", false)
                .putLong("end_time", end)
                .apply()

            running = false
            sessionActive = false

            stopSelf()
        }
    }

    override fun onDestroy() {

        running = false
        sessionActive = false

        wakeLock?.let {
            if (it.isHeld) it.release()
        }

        wakeLock = null

        stopForeground(STOP_FOREGROUND_REMOVE)

        super.onDestroy()
    }
}
