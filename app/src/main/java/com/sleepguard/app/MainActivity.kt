package com.sleepguard.app

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.media.MediaPlayer
import android.os.*
import android.provider.AlarmClock
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var sound: TextView
    private lateinit var count: TextView
    private lateinit var score: TextView
    private lateinit var duration: TextView
    private lateinit var watchStatus: TextView
    private lateinit var level: ProgressBar
    private lateinit var recordingSwitch: CheckBox
    private lateinit var sensitivity: Spinner

    private var player: MediaPlayer? = null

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

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D1425"))
            fitsSystemWindows = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(20), dp(22), dp(28))
        }

        scroll.addView(root)

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.sleepguard_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "SleepGuard"
        }

        root.addView(
            logo,
            LinearLayout.LayoutParams(dp(100), dp(100))
        )

        root.addView(text("SleepGuard", 34, "#FFFFFF"))

        root.addView(
            text("Akıllı horlama ve uyku takibi", 16, "#A0ADC4")
        )

        root.addView(
            text("Sürüm 3.2 • YAMNet AI", 14, "#A99AFF")
        )

        status = text("Takip kapalı", 19, "#41D9C4")
        root.addView(status)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded("#18243A")
            setPadding(dp(18), dp(15), dp(18), dp(15))
        }

        panel.addView(
            text("CANLI SES ANALİZİ", 15, "#A0ADC4")
        )

        level = ProgressBar(
            this,
            null,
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

        count = text("Olası horlama: 0", 23, "#FFFFFF")
        panel.addView(count)

        score = text("Model puanı: %0", 17, "#A99AFF")
        panel.addView(score)

        panel.addView(
            text("TAKİP SÜRESİ", 12, "#A0ADC4")
        )

        duration = text("00:00:00", 30, "#FFFFFF")
        panel.addView(duration)

        root.addView(
            panel,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, dp(16), 0, dp(16))
            }
        )

        root.addView(
            button("▶ TAKİBİ BAŞLAT", "#7662D9") {
                startTracking()
            }
        )

        root.addView(
            button("■ TAKİBİ DURDUR", "#26334A") {

                if (SnoreService.sessionActive) {
                    startService(
                        Intent(this, SnoreService::class.java)
                            .setAction("stop")
                    )
                }
            }
        )

        root.addView(
            button("⌚ SAAT BİLDİRİM TESTİ", "#26334A") {
                testNotification()
            }
        )

        root.addView(
            button("⏰ SAAT ALARM TESTİ", "#7662D9") {
                testAlarm()
            }
        )

        watchStatus = text(
            "Saat testi bekleniyor",
            15,
            "#41D9C4"
        )

        root.addView(watchStatus)

        root.addView(
            text("ALGILAMA HASSASİYETİ", 15, "#A0ADC4")
        )

        sensitivity = Spinner(this)

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            listOf(
                "Hassas (%60)",
                "Normal (%80)",
                "Daha seçici (%90)"
            )
        )

        adapter.setDropDownViewResource(
            android.R.layout.simple_spinner_dropdown_item
        )

        sensitivity.adapter = adapter

        sensitivity.setSelection(
            when (prefs.getFloat("threshold", 0.80f)) {
                0.60f -> 0
                0.90f -> 2
                else -> 1
            }
        )

        sensitivity.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {

                override fun onNothingSelected(
                    parent: AdapterView<*>?
                ) {}

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: android.view.View?,
                    position: Int,
                    id: Long
                ) {

                    val thresholds = listOf(
                        0.60f, 0.80f, 0.90f
                    )

                    prefs.edit()
                        .putFloat(
                            "threshold",
                            thresholds[position]
                        )
                        .apply()
                }
            }

        root.addView(
            sensitivity,
            LinearLayout.LayoutParams(-1, dp(54))
        )

        recordingSwitch = CheckBox(this).apply {

            text = "Olası horlama seslerini kaydet"
            setTextColor(Color.WHITE)

            isChecked = prefs.getBoolean(
                "save_audio", false
            )

            setOnCheckedChangeListener { _, enabled ->

                if (enabled) {

                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Ses kaydı izni")
                        .setMessage(
                            "Ses kayıtları telefonda saklanır. Odadaki herkesin izni olmalıdır."
                        )
                        .setPositiveButton("Kabul ediyorum") { _, _ ->

                            prefs.edit()
                                .putBoolean("save_audio", true)
                                .apply()
                        }
                        .setNegativeButton("Vazgeç") { _, _ ->
                            isChecked = false
                        }
                        .setOnCancelListener {
                            isChecked = false
                        }
                        .show()

                } else {

                    prefs.edit()
                        .putBoolean("save_audio", false)
                        .apply()
                }
            }
        }

        root.addView(recordingSwitch)

        root.addView(
            button("🎙 SES KAYITLARI", "#26334A") {
                showRecordings()
            }
        )

        root.addView(
            button("📊 TAKİP GEÇMİŞİ", "#26334A") {
                showHistory()
            }
        )

        root.addView(
            text(
                "Gece otomatik uyarıları kapalı",
                13,
                "#41D9C4"
            )
        )

        root.addView(
            text(
                "Deneysel ses analizi. Tıbbi tanı aracı değildir.",
                12,
                "#8492A8"
            )
        )

        setContentView(scroll)

        handleTestAck(intent)
    }

    private fun startTracking() {

        if (SnoreService.sessionActive) return

        stopPlayback()

        val permissions = mutableListOf<String>()

        if (checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED) {

            permissions.add(
                Manifest.permission.RECORD_AUDIO
            )
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) {

            permissions.add(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }

        if (permissions.isNotEmpty()) {

            requestPermissions(
                permissions.toTypedArray(),
                10
            )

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
            requestCode,
            permissions,
            grantResults
        )

        if (grantResults.isNotEmpty() &&
            grantResults.all {
                it == PackageManager.PERMISSION_GRANTED
            }) {

            when (requestCode) {
                10 -> startTracking()
                11 -> testNotification()
            }
        }
    }

    private fun updateScreen() {

        val active = SnoreService.sessionActive

        sensitivity.isEnabled = !active
        recordingSwitch.isEnabled = !active

        val detected = prefs.getString(
            "detected_sound", ""
        ) ?: ""

        status.text = when {
            detected.startsWith("Hata:") -> "Analiz hatası"
            active -> "● Ses analizi aktif"
            else -> "Takip kapalı"
        }

        sound.text = when (detected.lowercase()) {

            "snoring" -> "Horlama"
            "speech" -> "Konuşma"
            "cough" -> "Öksürük"
            "silence" -> "Sessizlik"
            "breathing" -> "Nefes sesi"
            "music" -> "Müzik"
            "noise" -> "Ortam gürültüsü"
            "sneeze" -> "Hapşırma"
            "laugh" -> "Gülme"
            "" -> "Bekleniyor"

            else -> detected
        }

        count.text = "Olası horlama: " +
            prefs.getInt("snore_count", 0)

        score.text = "Model puanı: %" +
            (prefs.getFloat("snore_score", 0f) * 100).toInt()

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
            ((end - start) / 1000)
                .coerceAtLeast(0)
        } else {
            0L
        }

        duration.text = String.format(
            "%02d:%02d:%02d",
            seconds / 3600,
            (seconds / 60) % 60,
            seconds % 60
        )

        val lastTest = prefs.getLong(
            "last_watch_test", 0L
        )

        val lastAck = prefs.getLong(
            "last_watch_ack", 0L
        )

        watchStatus.text = when {

            lastTest == 0L ->
                "Saat testi bekleniyor"

            lastAck >= lastTest ->
                "✓ Bildirim kapatma/onay algılandı"

            else ->
                "Bildirim gönderildi • Onay bekleniyor"
        }
    }

    private fun testAlarm() {

    val token = "sleepguard_alarm_test"

    handler.removeCallbacksAndMessages(token)

    fun openAlarm() {

        val alarmTime = Calendar.getInstance()

        alarmTime.add(Calendar.MINUTE, 2)

        val alarmIntent = Intent(
            AlarmClock.ACTION_SET_ALARM
        ).apply {

            putExtra(
                AlarmClock.EXTRA_HOUR,
                alarmTime.get(Calendar.HOUR_OF_DAY)
            )

            putExtra(
                AlarmClock.EXTRA_MINUTES,
                alarmTime.get(Calendar.MINUTE)
            )

            putExtra(
                AlarmClock.EXTRA_MESSAGE,
                "SleepGuard Alarm Testi"
            )

            putExtra(
                AlarmClock.EXTRA_VIBRATE,
                true
            )

            putExtra(
                AlarmClock.EXTRA_SKIP_UI,
                false
            )
        }

        try {

            startActivity(alarmIntent)

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "Alarm oluşturulamadı: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    if (!SnoreService.sessionActive) {

        AlertDialog.Builder(this)
            .setTitle("Manuel alarm testi")
            .setMessage(
                "İki dakika sonrasına test alarmı ayarlansın mı?"
            )
            .setPositiveButton("Alarmı ayarla") { _, _ ->
                openAlarm()
            }
            .setNegativeButton("Vazgeç", null)
            .show()

        return
    }

    AlertDialog.Builder(this)
        .setTitle("Horlama algılama testi")
        .setMessage(
            "Uygulama açıkken 60 saniye boyunca yeni bir horlama algılaması beklenecek."
        )
        .setPositiveButton("Testi başlat") { _, _ ->

            val initialCount = prefs.getInt(
                "snore_count", 0
            )

            val deadline =
                SystemClock.elapsedRealtime() + 60000L

            Toast.makeText(
                this,
                "Horlama testi başladı",
                Toast.LENGTH_SHORT
            ).show()

            val alarmCheck = object : Runnable {

                override fun run() {

                    if (!SnoreService.sessionActive) return

                    if (isFinishing || isDestroyed) return

                    if (!hasWindowFocus()) return

                    if (
                        SystemClock.elapsedRealtime() >= deadline
                    ) {

                        Toast.makeText(
                            this@MainActivity,
                            "Test süresi doldu",
                            Toast.LENGTH_SHORT
                        ).show()

                        return
                    }

                    val currentCount = prefs.getInt(
                        "snore_count", 0
                    )

                    if (currentCount > initialCount) {

                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Horlama algılandı")
                            .setMessage(
                                "Algılama testi başarılı. Takip durdurulup test alarmı ayarlansın mı?"
                            )
                            .setPositiveButton(
                                "Alarmı ayarla"
                            ) { _, _ ->

                                startService(
                                    Intent(
                                        this@MainActivity,
                                        SnoreService::class.java
                                    ).setAction("stop")
                                )

                                openAlarm()
                            }
                            .setNegativeButton(
                                "Vazgeç", null
                            )
                            .show()

                        return
                    }

                    handler.postAtTime(
                        this,
                        token,
                        SystemClock.uptimeMillis() + 500L
                    )
                }
            }

            handler.postAtTime(
                alarmCheck,
                token,
                SystemClock.uptimeMillis() + 500L
            )
        }
        .setNegativeButton("Vazgeç", null)
        .show()
    }

            return
        }

        AlertDialog.Builder(this)
            .setTitle("Saat alarm testi")
            .setMessage(
                "Telefonun Saat uygulamasında iki dakika sonrasına tek seferlik bir test alarmı ayarlanacak."
            )
            .setPositiveButton("Alarmı ayarla") { _, _ ->

                val alarmTime = Calendar.getInstance()

                alarmTime.add(Calendar.MINUTE, 2)

                val alarmIntent = Intent(
                    AlarmClock.ACTION_SET_ALARM
                ).apply {

                    putExtra(
                        AlarmClock.EXTRA_HOUR,
                        alarmTime.get(Calendar.HOUR_OF_DAY)
                    )

                    putExtra(
                        AlarmClock.EXTRA_MINUTES,
                        alarmTime.get(Calendar.MINUTE)
                    )

                    putExtra(
                        AlarmClock.EXTRA_MESSAGE,
                        "SleepGuard Alarm Testi"
                    )

                    putExtra(
                        AlarmClock.EXTRA_VIBRATE,
                        true
                    )

                    putExtra(
                        AlarmClock.EXTRA_SKIP_UI,
                        false
                    )
                }

                try {

                    startActivity(alarmIntent)

                } catch (e: Exception) {

                    Toast.makeText(
                        this,
                        "Alarm oluşturulamadı: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun testNotification() {

        if (SnoreService.sessionActive) {

            Toast.makeText(
                this,
                "Testten önce takibi durdur.",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                arrayOf(
                    Manifest.permission.POST_NOTIFICATIONS
                ),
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

        val acknowledge = PendingIntent.getActivity(
            this,
            20,
            Intent(this, MainActivity::class.java)
                .putExtra("ack_test", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = PendingIntent.getBroadcast(
            this,
            21,
            Intent(this, WatchReceiver::class.java)
                .setAction("SLEEPGUARD_DISMISSED"),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val action = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                android.R.drawable.ic_menu_send
            ),
            "Tamam",
            acknowledge
        ).build()

        val notification = Notification.Builder(
            this,
            "watch_test"
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SleepGuard")
            .setContentText("Akıllı saat bildirim testi")
            .setContentIntent(acknowledge)
            .addAction(action)
            .setAutoCancel(true)
            .setDeleteIntent(dismissIntent)
            .build()

        prefs.edit()
            .putLong(
                "last_watch_test",
                System.currentTimeMillis()
            )
            .putLong("last_watch_ack", 0L)
            .apply()

        manager.notify(200, notification)

        watchStatus.text =
            "Bildirim gönderildi • Onay bekleniyor"
    }

    override fun onNewIntent(intent: Intent) {

        super.onNewIntent(intent)

        handleTestAck(intent)
    }

    private fun handleTestAck(intent: Intent?) {

        if (intent?.getBooleanExtra(
                "ack_test", false
            ) == true) {

            prefs.edit()
                .putLong(
                    "last_watch_ack",
                    System.currentTimeMillis()
                )
                .apply()

            getSystemService(
                NotificationManager::class.java
            ).cancel(200)

            watchStatus.text = "✓ Test onayı alındı"

            Toast.makeText(
                this,
                "Test onayı alındı",
                Toast.LENGTH_SHORT
            ).show()

            intent.removeExtra("ack_test")
        }
    }

    private fun showHistory() {

        val history = runCatching {

            JSONArray(
                prefs.getString("history", "[]") ?: "[]"
            )

        }.getOrDefault(JSONArray())

        val format = SimpleDateFormat(
            "dd.MM.yyyy HH:mm",
            Locale.getDefault()
        )

        val rows = (0 until history.length())
            .mapNotNull { i ->

                history.optJSONObject(i)?.let {

                    val minutes = (
                        (it.optLong("end") -
                         it.optLong("start")) / 60000
                    ).coerceAtLeast(0)

                    "${format.format(Date(it.optLong("start")))}" +
                    "\nTakip: $minutes dakika" +
                    "\nOlası horlama: ${it.optInt("count")}" +
                    "\nSes kaydı: ${it.optInt("clips")}"
                }
            }

        AlertDialog.Builder(this)
            .setTitle("Takip geçmişi")
            .setItems(
                if (rows.isEmpty()) {
                    arrayOf("Henüz kayıt yok")
                } else {
                    rows.toTypedArray()
                },
                null
            )
            .setNegativeButton("Kapat", null)
            .setNeutralButton("Geçmişi sil") { _, _ ->

                AlertDialog.Builder(this)
                    .setMessage("Takip geçmişi silinsin mi?")
                    .setPositiveButton("Sil") { _, _ ->

                        prefs.edit()
                            .remove("history")
                            .apply()
                    }
                    .setNegativeButton("Vazgeç", null)
                    .show()
            }
            .show()
    }

    private fun showRecordings() {

        val storage = SnoreRecorder(this)
        val files = storage.getRecordings()

        if (files.isEmpty()) {

            AlertDialog.Builder(this)
                .setTitle("Ses kayıtları")
                .setMessage("Henüz ses kaydı bulunmuyor.")
                .setPositiveButton("Tamam", null)
                .show()

            return
        }

        val format = SimpleDateFormat(
            "dd.MM.yyyy HH:mm:ss",
            Locale.getDefault()
        )

        val names = files.map {

            format.format(Date(it.lastModified()))

        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Ses kayıtları")
            .setItems(names) { _, index ->

                val file = files[index]

                AlertDialog.Builder(this)
                    .setTitle(names[index])
                    .setItems(
                        arrayOf("Dinle", "Durdur", "Sil")
                    ) { _, action ->

                        stopPlayback()

                        when (action) {

                            0 -> {

                                if (SnoreService.sessionActive) {

                                    Toast.makeText(
                                        this,
                                        "Önce takibi durdur.",
                                        Toast.LENGTH_SHORT
                                    ).show()

                                } else {

                                    runCatching {

                                        MediaPlayer()
                                            .also { player = it }
                                            .apply {

                                                setDataSource(
                                                    file.absolutePath
                                                )

                                                setOnCompletionListener {
                                                    stopPlayback()
                                                }

                                                prepare()
                                                start()
                                            }

                                    }.onFailure {

                                        stopPlayback()

                                        Toast.makeText(
                                            this,
                                            "Kayıt açılamadı",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }

                            2 -> {

                                AlertDialog.Builder(this)
                                    .setMessage("Kayıt silinsin mi?")
                                    .setPositiveButton("Sil") { _, _ ->

                                        storage.deleteRecording(file)
                                        showRecordings()
                                    }
                                    .setNegativeButton("Vazgeç", null)
                                    .show()
                            }
                        }
                    }
                    .show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun stopPlayback() {

        player?.release()
        player = null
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

            setPadding(0, dp(7), 0, dp(7))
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

            layoutParams = LinearLayout.LayoutParams(
                -1,
                dp(54)
            ).apply {

                setMargins(0, dp(7), 0, dp(7))
            }

            setOnClickListener {

                action()
            }
        }
    }

    private fun rounded(
        color: String
    ): GradientDrawable {

        return GradientDrawable().apply {

            setColor(Color.parseColor(color))

            cornerRadius = dp(16).toFloat()
        }
    }

    private fun dp(value: Int): Int {

        return (
            value * resources.displayMetrics.density
        ).toInt()
    }

    override fun onResume() {

        super.onResume()

        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    override fun onPause() {

        handler.removeCallbacks(refresh)

        stopPlayback()

        super.onPause()
    }
}
