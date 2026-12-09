package com.sleepguard.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class WatchReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {

        if (intent.action != "SLEEPGUARD_DISMISSED") return

        context.getSharedPreferences(
            "sleepguard",
            Context.MODE_PRIVATE
        ).edit()
            .putLong(
                "last_watch_ack",
                System.currentTimeMillis()
            )
            .apply()

        Toast.makeText(
            context,
            "SleepGuard: Bildirim kapatildi",
            Toast.LENGTH_SHORT
        ).show()
    }
}
