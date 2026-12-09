
package com.sleepguard.app

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var sound: TextView
    private lateinit var count: TextView
    private lateinit var score: TextView
    private lateinit var duration: TextView
    private lateinit var level: ProgressBar

    private val handler = Handler(Looper.getMainLooper())

    private val prefs by lazy {
        getSharedPreferences("sleepguard", MODE_PRIVATE)
    }

    private val refresh = object : Runnable {
        override fun run() {
            updateScreen()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0D1425")
        window.navigationBarColor = Color.parseColor("#0D1425")

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.parseColor("#0D1425"))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(28), dp(22), dp(28))
        }

        scroll.addView(root)

        root.addView(text("🌙 SleepGuard", 32, "#FFFFFF"))

        root.addView(
            text("Akıllı horlama ve uyku takibi", 16, "#A0ADC4")
        )

        root.addView(text("Sürüm 2.0 • YAMNet AI", 13, "#A99AFF"))

        status = text("Takip başlatılmadı", 19, "#41D9C4")
        root.addView(status)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded("#18243A")
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }

        panel.addView(text("CANLI SES ANALİZİ", 15, "#A0ADC4"))

        level = ProgressBar(
            this, null,
            android.R.attr.progressBarStyleHorizontal
        )

        level.max = 100

        level.progressTintList =
            android.content.res.ColorStateList.valueOf(
                Color.parseColor("#41D9C4")
            )

        panel.addView(
            level,
            LinearLayout.LayoutParams(-1, dp(18))
        )

        sound = text("Bekleniyor", 26, "#41D9C4")
        panel.addView(sound)

        count = text("Horlama algılaması: 0", 23, "#FFFFFF")
        panel.addView(count)

        score = text("Model puanı: %0", 19, "#A99AFF")
        panel.addView(score)

        duration = text("00:00:00", 28, "#FFFFFF")
        panel.addView(duration)

        root.addView(
            panel,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, dp(20), 0, dp(20))
            }
        )

        root.addView(
            button("▶ TAKİBİ BAŞLAT", "#7662D9") {
                startTracking()
            }
        )

        root.addView(
            button("■ TAKİBİ DURDUR", "#26334A") {
                stopService(
                    Intent(this, SnoreService::class.java)
                )
                status.text = "Takip durduruluyor"
            }
        )

        root.addView(
            button("⌚ SAAT BİLDİRİM TESTİ", "#26334A") {
                testNotification()
            }
        )

        root.addView(
            text(
                "Deneysel ses analizi • Tıbbi tanı aracı değildir",
                12,
                "#8492A8"
            )
        )

        setContentView(scroll)
    }

    private fun startTracking() {

        val permissions = mutableListOf<String>()

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.RECORD_AUDIO)
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (permissions.isNotEmpty()) {
            requestPermissions(permissions.toTypedArray(), 10)
            return
        }

        startForegroundService(
            Intent(this, SnoreService::class.java)
        )

        status.text = "Analiz başlatılıyor"
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )

        if (requestCode == 10 &&
            grantResults.isNotEmpty() &&
            grantResults.all {
                it == PackageManager.PERMISSION_GRANTED
            }) {
            startTracking()
        }
    }

    private fun updateScreen() {

        val active = prefs.getBoolean("tracking", false)
        val detected = prefs.getString("detected_sound", "") ?: ""

        status.text = when {
            detected.startsWith("Hata:") -> "Analiz hatası"
            active -> "● Ses analizi aktif"
            else -> "Takip kapalı"
        }

        val label = when (detected.lowercase()) {
            "snoring" -> "Horlama"
            "speech" -> "Konuşma"
            "cough" -> "Öksürük"
            "silence" -> "Sessizlik"
            "breathing" -> "Nefes sesi"
            "" -> "Bekleniyor"
            else -> detected
        }

        sound.text = label

        count.text = "Horlama algılaması: " +
            prefs.getInt("snore_count", 0)

        val confidence =
            prefs.getFloat("snore_score", 0f)

        score.text = "Model puanı: %" +
            (confidence * 100).toInt()

        level.progress = if (active) {
            (prefs.getInt("audio_level", 0) / 50)
                .coerceIn(0, 100)
        } else {
            0
        }

        val start = prefs.getLong("start_time", 0L)

        val end = if (active) {
            System.currentTimeMillis()
        } else {
            prefs.getLong("end_time", start)
        }

        val seconds = if (start > 0) {
            ((end - start) / 1000).coerceAtLeast(0)
        } else {
            0L
        }

        duration.text = String.format(
            "%02d:%02d:%02d",
            seconds / 3600,
            (seconds / 60) % 60,
            seconds % 60
        )
    }

    private fun testNotification() {

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                11
            )
            return
        }

        val manager = getSystemService(
            NotificationManager::class.java
        )

        val channel = NotificationChannel(
            "watch_test",
            "Saat bildirim testi",
            NotificationManager.IMPORTANCE_HIGH
        )

        channel.enableVibration(true)

        channel.vibrationPattern =
            longArrayOf(0, 400, 200, 400)

        manager.createNotificationChannel(channel)

        val notification = Notification.Builder(
            this, "watch_test"
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SleepGuard")
            .setContentText("Akıllı saat bildirim testi")
            .setAutoCancel(true)
            .build()

        manager.notify(
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
            notification
        )
    }

    private fun text(
        value: String,
        size: Int,
        color: String
    ): TextView {

        return TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(Color.parseColor(color))
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(9), 0, dp(9))
        }
    }

    private fun button(
        label: String,
        color: String,
        action: () -> Unit
    ): Button {

        return Button(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            background = rounded(color)

            layoutParams =
                LinearLayout.LayoutParams(-1, dp(56)).apply {
                    setMargins(0, dp(7), 0, dp(7))
                }

            setOnClickListener { action() }
        }
    }

    private fun rounded(color: String): GradientDrawable {

        return GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(16).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }
}
