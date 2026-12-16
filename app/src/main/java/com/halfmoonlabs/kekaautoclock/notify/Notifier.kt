package com.halfmoonlabs.kekaautoclock.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.halfmoonlabs.kekaautoclock.MainActivity
import com.halfmoonlabs.kekaautoclock.R
import com.halfmoonlabs.kekaautoclock.clock.ClockService
import com.halfmoonlabs.kekaautoclock.login.LoginActivity

object Notifier {
    private const val CH_ONGOING = "keka_ongoing"
    private const val CH_RESULT = "keka_result"
    private const val RESULT_ID = 7 // one id for results, so the newest replaces the last instead of stacking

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
        val what = if (action == ClockService.ACTION_IN) "Clocking in" else "Clocking out"
        return NotificationCompat.Builder(context, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_clock)
            .setContentTitle("Auto Clock for Keka")
            .setContentText(what)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    fun result(context: Context, action: String, result: String) {
        channels(context)
        val isIn = action == ClockService.ACTION_IN
        val (title, body) = when (result) {
            "clocked_in" -> "🟢 Clocked in" to "You're clocked in on Keka."
            "clocked_out" -> "🔴 Clocked out" to "You're clocked out on Keka."
            "already_in" -> "👍 Already clocked in" to "You were already clocked in, so nothing changed."
            "already_out" -> "👍 Already clocked out" to "You were already clocked out, so nothing changed."
            "not_logged_in" -> "🔑 Sign in needed" to "Open the app and sign in so it can clock you in."
            "on_leave" -> "🌴 On leave" to "You're on approved leave today, so auto clock was skipped."
            else -> (if (isIn) "⚠️ Couldn't clock in" else "⚠️ Couldn't clock out") to
                "Clock ${if (isIn) "in" else "out"} on Keka yourself when you can."
        }
        // Sign-in notifications open the login screen; everything else opens the app.
        val target = if (result == "not_logged_in")
            Intent(context, LoginActivity::class.java)
        else
            Intent(context, MainActivity::class.java)
        target.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        val pi = PendingIntent.getActivity(
            context, result.hashCode(), target,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_clock)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(RESULT_ID, n)
    }
}
