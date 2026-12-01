package com.halfmoonlabs.kekaautoclock.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-arm the alarms after a reboot (alarms don't survive a restart). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Scheduler.scheduleNext(context)
        }
    }
}
