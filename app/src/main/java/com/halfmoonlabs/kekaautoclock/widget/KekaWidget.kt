package com.halfmoonlabs.kekaautoclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.R
import com.halfmoonlabs.kekaautoclock.clock.ClockService

/**
 * Home-screen widget: shows the last known clock state and two buttons that run the
 * same clock-in / clock-out the app does. It shows the last known state, and refreshes
 * itself after any run (see ClockService).
 */
class KekaWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_IN -> startClock(context, ClockService.ACTION_IN)
            ACTION_OUT -> startClock(context, ClockService.ACTION_OUT)
        }
    }

    companion object {
        const val ACTION_IN = "com.halfmoonlabs.kekaautoclock.WIDGET_IN"
        const val ACTION_OUT = "com.halfmoonlabs.kekaautoclock.WIDGET_OUT"

        /** Redraw every placed widget with the current state. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KekaWidget::class.java))
            ids.forEach { render(context, manager, it) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val state = when (Prefs(context).lastClockedIn) {
                1 -> "Clocked in"
                0 -> "Clocked out"
                else -> "Keka Auto Clock"
            }
            val views = RemoteViews(context.packageName, R.layout.widget_keka).apply {
                setTextViewText(R.id.widget_status, state)
                setOnClickPendingIntent(R.id.widget_in, pending(context, ACTION_IN, 1))
                setOnClickPendingIntent(R.id.widget_out, pending(context, ACTION_OUT, 2))
            }
            manager.updateAppWidget(id, views)
        }

        private fun pending(context: Context, action: String, req: Int): PendingIntent {
            val i = Intent(context, KekaWidget::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context, req, i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun startClock(context: Context, action: String) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ClockService::class.java).putExtra(ClockService.EXTRA_ACTION, action)
            )
        }
    }
}
