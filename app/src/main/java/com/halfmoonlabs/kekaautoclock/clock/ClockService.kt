package com.halfmoonlabs.kekaautoclock.clock

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.net.KekaClient
import com.halfmoonlabs.kekaautoclock.notify.Notifier
import com.halfmoonlabs.kekaautoclock.schedule.Scheduler
import com.halfmoonlabs.kekaautoclock.widget.KekaWidget

/**
 * Does one punch: calls Keka's API (status check, then clock in/out), notifies the
 * result, and re-arms the next alarm. A few seconds of network on a background thread —
 * no WebView.
 */
class ClockService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ctx = applicationContext
        val action = intent?.getStringExtra(EXTRA_ACTION) ?: ACTION_IN
        val auto = intent?.getBooleanExtra(EXTRA_AUTO, false) ?: false
        startForeground(SERVICE_ID, Notifier.working(this, action))
        Thread {
            val result = try {
                KekaClient(Prefs(ctx)).run(action, auto)
            } catch (e: Exception) {
                "failed"
            }
            val p = Prefs(ctx)
            p.lastResult = "$action|$result|${System.currentTimeMillis()}"
            p.addRun(action, result)
            p.lastClockedIn = when (result) {
                "clocked_in", "already_in" -> 1
                "clocked_out", "already_out" -> 0
                else -> p.lastClockedIn
            }
            // Remember a leave day for the widget/home; a real punch clears it.
            p.leaveDate = when (result) {
                "on_leave" -> java.time.LocalDate.now().toString()
                "clocked_in", "clocked_out", "already_in", "already_out" -> ""
                else -> p.leaveDate
            }
            Notifier.result(ctx, action, result)
            KekaWidget.refresh(ctx)
            Scheduler.scheduleNext(ctx)
            // Keep the holiday list current without extra wake-ups (runs at most twice a weekday).
            if (p.skipHolidays) {
                val dates = KekaClient(p).fetchHolidays()
                if (dates != null) { p.holidayDates = dates.toSet(); p.holidaySyncFailed = false }
                else p.holidaySyncFailed = true
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }.start()
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_AUTO = "auto"
        const val ACTION_IN = "IN"
        const val ACTION_OUT = "OUT"
        private const val SERVICE_ID = 42
    }
}
