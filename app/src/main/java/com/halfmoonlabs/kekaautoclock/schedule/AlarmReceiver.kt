package com.halfmoonlabs.kekaautoclock.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.clock.ClockService

/** Fires at a scheduled clock-in/out time. Skips if paused or marked skip-today. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.getStringExtra(ClockService.EXTRA_ACTION) ?: ClockService.ACTION_IN
        val p = Prefs(context)
        if (!p.enabled || p.isSkippedToday()) {
            Scheduler.scheduleNext(context) // re-arm for the next day
            return
        }
        ContextCompat.startForegroundService(
            context,
            Intent(context, ClockService::class.java)
                .putExtra(ClockService.EXTRA_ACTION, action)
                .putExtra(ClockService.EXTRA_AUTO, true)
        )
        // ClockService re-arms the next alarm when it finishes.
    }
}
