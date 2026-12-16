package com.halfmoonlabs.kekaautoclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.halfmoonlabs.kekaautoclock.MainActivity
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.R
import com.halfmoonlabs.kekaautoclock.clock.ClockService
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Home-screen widget: status plus the one button that makes sense right now.
 * Clocked out on a working day shows Clock in; clocked in shows Clock out; on a day
 * off (weekend, holiday, skip, or auto off) it shows the reason with no button.
 * Tapping the widget opens the app. State is the last known one, refreshed after each run.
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

        private const val GREEN = 0xFF1D9E75.toInt()
        private const val GREY = 0xFF9AA2AD.toInt()

        /** Redraw every placed widget with the current state. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KekaWidget::class.java))
            ids.forEach { render(context, manager, it) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val p = Prefs(context)
            val today = LocalDate.now()
            val weekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
            val offReason = when {
                !p.enabled -> "Auto off"
                p.isSkippedToday() -> "Skipped today"
                p.weekdaysOnly && weekend -> "Weekend"
                p.isHoliday(today) -> "Holiday"
                else -> null
            }

            var status = "Auto Clock for Keka"
            var sub: String? = "Tap to open"
            var showIn = false
            var showOut = false
            var dot = GREY
            val onLeave = p.isOnLeaveToday()

            when {
                !p.signedIn -> { status = "Sign in"; sub = "Tap to open Auto Clock for Keka" }
                p.lastClockedIn == 1 -> {
                    status = "Clocked in"
                    sub = p.lastTimeFor(setOf("clocked_in", "already_in"))?.let { "since $it" }
                    showOut = true; dot = GREEN
                }
                onLeave -> { status = "On leave"; sub = "Auto off today, tap to clock in"; showIn = true }
                offReason != null -> { status = offReason; sub = "No clock in today" }
                p.lastClockedIn == 0 -> { status = "Clocked out"; sub = null; showIn = true }
                else -> { status = "Auto Clock for Keka"; sub = "Tap to open" }
            }

            val bg = when (p.widgetBg) {
                2 -> R.drawable.widget_bg_glass
                3 -> R.drawable.widget_bg_clear
                1 -> R.drawable.widget_bg_light
                else -> R.drawable.widget_bg
            }
            val views = RemoteViews(context.packageName, R.layout.widget_keka).apply {
                setInt(R.id.widget_root, "setBackgroundResource", bg)
                setTextViewText(R.id.widget_status, status)
                setTextViewText(R.id.widget_sub, sub ?: "")
                setViewVisibility(R.id.widget_sub, if (sub != null) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_in, if (showIn) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_out, if (showOut) View.VISIBLE else View.GONE)
                setInt(R.id.widget_dot, "setColorFilter", dot)
                setOnClickPendingIntent(R.id.widget_in, pending(context, ACTION_IN, 1))
                setOnClickPendingIntent(R.id.widget_out, pending(context, ACTION_OUT, 2))
                setOnClickPendingIntent(R.id.widget_root, openApp(context))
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

        private fun openApp(context: Context): PendingIntent {
            val i = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                context, 3, i,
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
