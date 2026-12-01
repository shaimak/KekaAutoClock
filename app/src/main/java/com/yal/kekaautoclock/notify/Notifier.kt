package com.yal.kekaautoclock.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import com.yal.kekaautoclock.R
import com.yal.kekaautoclock.clock.ClockService

object Notifier {
    private const val CH_ONGOING = "keka_ongoing"
    private const val CH_RESULT = "keka_result"

    private fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, "Working", NotificationManager.IMPORTANCE_MIN)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, "Clock result", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    /** Low-key ongoing notification required for the foreground service. */
    fun working(context: Context, action: String): Notification {
        channels(context)
        val what = if (action == ClockService.ACTION_IN) "Clocking in…" else "Clocking out…"
        return NotificationCompat.Builder(context, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_clock)
            .setContentTitle("Keka Auto Clock")
            .setContentText(what)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    fun result(context: Context, action: String, result: String) {
        channels(context)
        val isIn = action == ClockService.ACTION_IN
        val pair = when (result) {
            "clocked_in" -> "Clocked in ✓" to "Keka web clock-in done."
            "clocked_out" -> "Clocked out ✓" to "Keka web clock-out done."
            "already_in" -> "Skipped — already clocked in" to "You were already clocked in, so I left it."
            "already_out" -> "Skipped — already clocked out" to "You were already clocked out, so I left it."
            "not_logged_in" -> "Sign-in needed" to "Open Keka Auto Clock and sign in to Keka."
            else -> (if (isIn) "Couldn't clock in" else "Couldn't clock out") to "Please do it manually in Keka."
        }
        val n = NotificationCompat.Builder(context, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_clock)
            .setContentTitle(pair.first)
            .setContentText(pair.second)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify((System.currentTimeMillis() % 100000).toInt(), n)
    }
}
