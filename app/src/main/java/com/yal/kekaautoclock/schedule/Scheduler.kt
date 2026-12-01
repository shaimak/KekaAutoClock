package com.yal.kekaautoclock.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.yal.kekaautoclock.Prefs
import com.yal.kekaautoclock.clock.ClockService
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

/** Sets one exact alarm for the next clock-in and one for the next clock-out. */
object Scheduler {
    private const val REQ_IN = 101
    private const val REQ_OUT = 102

    fun scheduleNext(context: Context) {
        val p = Prefs(context)
        if (!p.enabled) { cancel(context); return }
        setAlarm(context, ClockService.ACTION_IN, REQ_IN, nextWeekdayTime(p.inStart, p.inEnd))
        setAlarm(context, ClockService.ACTION_OUT, REQ_OUT, nextWeekdayTime(p.outStart, p.outEnd))
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(pending(context, ClockService.ACTION_IN, REQ_IN))
        am.cancel(pending(context, ClockService.ACTION_OUT, REQ_OUT))
    }

    private fun setAlarm(context: Context, action: String, req: Int, atMillis: Long) {
        context.getSystemService(AlarmManager::class.java)
            .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(context, action, req))
    }

    private fun pending(context: Context, action: String, req: Int): PendingIntent {
        val i = Intent(context, AlarmReceiver::class.java).putExtra(ClockService.EXTRA_ACTION, action)
        return PendingIntent.getBroadcast(
            context, req, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Next Mon–Fri day, at a random time inside [start,end], that is still in the future. */
    private fun nextWeekdayTime(start: String, end: String): Long {
        val zone = ZoneId.systemDefault()
        val lo = LocalTime.parse(start).toSecondOfDay()
        val hi = maxOf(LocalTime.parse(end).toSecondOfDay(), lo)
        val now = LocalDateTime.now(zone)
        for (offset in 0..8L) {
            val d = now.plusDays(offset).toLocalDate()
            if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) continue
            val sec = if (hi > lo) Random.nextInt(lo, hi + 1) else lo
            val candidate = d.atTime(LocalTime.ofSecondOfDay(sec.toLong()))
            if (candidate.isAfter(now.plusSeconds(30))) {
                return candidate.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return now.plusDays(3).atZone(zone).toInstant().toEpochMilli() // safety fallback
    }
}
