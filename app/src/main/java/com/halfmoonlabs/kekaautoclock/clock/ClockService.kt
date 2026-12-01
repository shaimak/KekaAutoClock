package com.halfmoonlabs.kekaautoclock.clock

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.net.KekaClient
import com.halfmoonlabs.kekaautoclock.notify.Notifier
import com.halfmoonlabs.kekaautoclock.schedule.Scheduler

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
        startForeground(SERVICE_ID, Notifier.working(this, action))
        Thread {
            val result = try {
                KekaClient(Prefs(ctx)).run(action)
            } catch (e: Exception) {
                "failed"
            }
            Prefs(ctx).lastResult = "$action|$result|${System.currentTimeMillis()}"
            Prefs(ctx).addRun(action, result)
            Notifier.result(ctx, action, result)
            Scheduler.scheduleNext(ctx)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }.start()
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val ACTION_IN = "IN"
        const val ACTION_OUT = "OUT"
        private const val SERVICE_ID = 42
    }
}
