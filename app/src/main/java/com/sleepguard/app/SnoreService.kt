package com.sleepguard.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
    private val silenceThreshold = 12.0
    private val quietCheckInterval = 5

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

        if (
            checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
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
            this,
            "sleep_tracking"
        )
            .setContentTitle("SleepGuard")
            .setContentText(
                "Enerji tasarruflu ses analizi aktif"
            )
            .setSmallIcon(
                android.R.drawable.ic_btn_speak_now
            )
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

    private fun sendSnoreNotification(): Boolean {

        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return runCatching {

            val manager = getSystemService(
                NotificationManager::class.java
            )

            if (!manager.areNotificationsEnabled()) {
                return false
            }

            val channel = NotificationChannel(
                "watch_test",
                "Saat bildirimleri",
                NotificationManager.IMPORTANCE_HIGH
            )

            channel.enableVibration(true)

            channel.vibrationPattern =
                longArrayOf(0, 400, 200, 400)

            manager.createNotificationChannel(channel)

            val contentIntent = PendingIntent.getActivity(
                this,
                30,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

            val notification = Notification.Builder(
                this,
                "watch_test"
            )
                .setSmallIcon(
                    android.R.drawable.ic_dialog_info
                )
                .setContentTitle("SleepGuard")
                .setContentText("Olası horlama algılandı")
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(60000L)
                .build()

            manager.notify(201, notification)

            true

        }.getOrDefault(false)
    }

    private fun analyzeAudio() {

        var recorder: AudioRecord? = null
        var detector: SnoreDetector? = null

        val prefs = getSharedPreferences(
            "sleepguard",
            MODE_PRIVATE
        )

        val powerManager = getSystemService(
            POWER_SERVICE
        ) as PowerManager

        val sessionStart = System.currentTimeMillis()

        val saveAudio = prefs.getBoolean(
            "save_audio",
            false
        )

        val sensitivity = prefs.getFloat(
            "threshold",
            0.80f
        )

        val threshold = when {
            sensitivity <= 0.60f -> 0.25f
            sensitivity >= 0.90f -> 0.65f
            else -> 0.45f
        }

        val storage = SnoreRecorder(this)

        val recentHits = ArrayDeque<Boolean>()
        val recentAudio = ArrayDeque<ShortArray>()

        var snoreCount = 0
        var savedCount = 0

        var quietFrames = 0
        var silenceFrames = 0
        var followUpFrames = 0

        var eventActive = false

        var totalFrames = 0
        var analyzedFrames = 0

        var notificationSent = false

        var lastUiUpdate = 0L
        var lastSnoreTime = 0L

        prefs.edit()
            .putBoolean("tracking", true)
            .putLong("start_time", sessionStart)
            .putInt("snore_count", 0)
            .putInt("audio_level", 0)
            .putFloat("snore_score", 0f)
            .putLong("last_snore_time", 0L)
            .putBoolean("snore_notification_sent", false)
            .putString("detected_sound", "Hazırlanıyor")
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
                            "Mikrofon okuma hatası: $read"
                        )
                    }

                    offset += read
                }

                if (!running) break

                totalFrames++

                var sum = 0.0

                for (sample in samples) {
                    sum += sample.toDouble() * sample
                }

                val rms = sqrt(sum / samples.size)

                val now = System.currentTimeMillis()

                if (rms >= silenceThreshold) {

                    silenceFrames = 0

                } else {

                    silenceFrames++
                }

                val recordingEnabled =
                    saveAudio &&
                    prefs.getBoolean("save_audio", false)

                if (recordingEnabled) {

                    recentAudio.addLast(samples.copyOf())

                    while (recentAudio.size > 5) {
                        recentAudio.removeFirst()
                    }

                } else {

                    recentAudio.clear()
                }

                val shouldAnalyze =
                    rms >= silenceThreshold ||
                    silenceFrames % quietCheckInterval == 0 ||
                    followUpFrames > 0

                if (followUpFrames > 0) {
                    followUpFrames--
                }

                var snoreScore = 0f
                var detectedLabel = "Sessizlik"

                if (shouldAnalyze) {

                    val result = detector.analyze(samples)

                    analyzedFrames++

                    snoreScore = result.snoreScore
                    detectedLabel = result.label

                    if (snoreScore >= threshold) {
                        followUpFrames = 3
                    }
                }

                val possibleSnore =
                    shouldAnalyze &&
                    snoreScore >= threshold

                recentHits.addLast(possibleSnore)

                while (recentHits.size > 5) {
                    recentHits.removeFirst()
                }

                val hits = recentHits.count { it }

                val strongSnore =
                    snoreScore >= 0.85f

                val confirmedSnore =
                    possibleSnore &&
                    (hits >= 2 || strongSnore)

                if (possibleSnore) {

                    quietFrames = 0

                } else {

                    quietFrames++

                    if (quietFrames >= 5) {

                        eventActive = false
                        recentHits.clear()
                    }
                }

                var newEvent = false

                if (confirmedSnore && !eventActive) {

                    eventActive = true
                    snoreCount++

                    newEvent = true
                    lastSnoreTime = now

                    if (
                        recordingEnabled &&
                        savedCount < 100 &&
                        storage.getRecordings().size < 300
                    ) {

                        try {

                            val frames = recentAudio.toList()

                            val clip = ShortArray(
                                frames.size * sampleRate
                            )

                            frames.forEachIndexed { index, frame ->

                                frame.copyInto(
                                    clip,
                                    index * sampleRate
                                )
                            }

                            storage.save(clip)

                            savedCount++

                        } catch (_: Exception) {
                        }
                    }
                }

                if (
                    running &&
                    confirmedSnore &&
                    hits >= 2 &&
                    !notificationSent
                ) {

                    notificationSent =
                        sendSnoreNotification()

                    prefs.edit()
                        .putBoolean(
                            "snore_notification_sent",
                            notificationSent
                        )
                        .apply()
                }

                val displayLabel = when {

                    confirmedSnore ->
                        "Olası horlama"

                    possibleSnore ->
                        "Horlama şüphesi"

                    else ->
                        detectedLabel
                }

                val updateInterval =
                    if (powerManager.isInteractive) {
                        1000L
                    } else {
                        5000L
                    }

                if (
                    newEvent ||
                    now - lastUiUpdate >= updateInterval
                ) {

                    prefs.edit()
                        .putInt("audio_level", rms.toInt())
                        .putInt("snore_count", snoreCount)
                        .putFloat("snore_score", snoreScore)
                        .putString(
                            "detected_sound",
                            displayLabel
                        )
                        .putLong(
                            "last_snore_time",
                            lastSnoreTime
                        )
                        .putInt(
                            "total_frames",
                            totalFrames
                        )
                        .putInt(
                            "analyzed_frames",
                            analyzedFrames
                        )
                        .apply()

                    lastUiUpdate = now
                }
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

            recentAudio.clear()
            recentHits.clear()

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
                    .put("notification_sent", notificationSent)
            )

            for (i in 0 until minOf(history.length(), 99)) {

                history.optJSONObject(i)?.let {

                    updated.put(it)
                }
            }

            prefs.edit()
                .putString(
                    "history",
                    updated.toString()
                )
                .putBoolean("tracking", false)
                .putLong("end_time", end)
                .putInt("snore_count", snoreCount)
                .putInt("total_frames", totalFrames)
                .putInt("analyzed_frames", analyzedFrames)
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

            if (it.isHeld) {
                it.release()
            }
        }

        wakeLock = null

        stopForeground(STOP_FOREGROUND_REMOVE)

        super.onDestroy()
    }
}
