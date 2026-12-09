package com.sleepguard.app

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
            setBackgroundColor(Color.rgb(15, 23, 42))
        }

        val title = TextView(this).apply {
            text = "🌙 SleepGuard"
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Horlama ve Uyku Takibi"
            textSize = 18f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            text = "Takip başlatılmadı"
            textSize = 20f
            setTextColor(Color.CYAN)
            gravity = Gravity.CENTER
            setPadding(0, 60, 0, 60)
        }

        val start = Button(this).apply {
            text = "Uyku Takibini Başlat"
            setOnClickListener {
                if (checkSelfPermission(
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(
                        arrayOf(Manifest.permission.RECORD_AUDIO),
                        100
                    )
                } else {
                    startTracking()
                }
            }
        }

        val stop = Button(this).apply {
            text = "Takibi Durdur"
            setOnClickListener {
                stopService(
                    Intent(
                        this@MainActivity,
                        SnoreService::class.java
                    )
                )
                status.text = "Takip durduruldu"
            }
        }

        val test = Button(this).apply {
            text = "Saat Bildirim Testi"
            setOnClickListener {
                testNotification()
            }
        }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(status)
        layout.addView(start)
        layout.addView(stop)
        layout.addView(test)

        setContentView(layout)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.POST_NOTIFICATIONS
                ), 101
            )
        }
    }

    private fun startTracking() {
        startForegroundService(
            Intent(this, SnoreService::class.java)
        )
        status.text = "Horlama takibi başlatıldı"
    }

    private fun testNotification() {
        val manager = getSystemService(
            NotificationManager::class.java
        )

        val channel = NotificationChannel(
            "snore_alert",
            "Horlama Bildirimleri",
            NotificationManager.IMPORTANCE_HIGH
        )

        channel.enableVibration(true)
        manager.createNotificationChannel(channel)

        val notification = Notification.Builder(
            this, "snore_alert"
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SleepGuard")
            .setContentText("Akıllı saat bildirim testi")
            .setAutoCancel(true)
            .build()

        manager.notify(200, notification)
    }
}
