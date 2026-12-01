package com.halfmoonlabs.kekaautoclock.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.clock.ClockService
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * One exact alarm for the next clock-in and one for the next clock-out.
 * Each fires at its target time +/- a random variance that is rolled once per day
 * (so it's stable within a day, different day to day).
 */
object Scheduler {
    private const val REQ_IN = 101
    private const val REQ_OUT = 102

    fun scheduleNext(context: Context) {
        val p = Prefs(context)
        if (!p.enabled) { cancel(context); return }

        val inAt = nextFire(p.inTarget, p)
        p.nextInAt = inAt
        arm(context, ClockService.ACTION_IN, REQ_IN, inAt)

        var outAt = nextFire(p.outTarget, p)
        if (sameDay(outAt, inAt) && outAt <= inAt) outAt = inAt + 60_000 // keep clock-out after clock-in
        p.nextOutAt = outAt
        arm(context, ClockService.ACTION_OUT, REQ_OUT, outAt)
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(pending(context, ClockService.ACTION_IN, REQ_IN))
        am.cancel(pending(context, ClockService.ACTION_OUT, REQ_OUT))
    }

    private fun arm(context: Context, action: String, req: Int, atMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(context, action, req))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(context, action, req))
        }
    }

    private fun pending(context: Context, action: String, req: Int): PendingIntent {
        val i = Intent(context, AlarmReceiver::class.java).putExtra(ClockService.EXTRA_ACTION, action)
        return PendingIntent.getBroadcast(
            context, req, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Next valid day at target ± the day's rolled variance, still in the future. */
    private fun nextFire(target: String, p: Prefs): Long {
        val zone = ZoneId.systemDefault()
        val t = try { LocalTime.parse(target) } catch (e: Exception) { LocalTime.of(10, 0) }
        val now = LocalDateTime.now(zone)
        for (d in 0..8L) {
            val date = now.toLocalDate().plusDays(d)
            if (p.weekdaysOnly && (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY)) continue
            if (p.isHoliday(date)) continue
            val offset = p.offsetFor("$date|$target", p.varianceMin)
            val candidate = date.atTime(t).plusMinutes(offset.toLong())
            if (candidate.isAfter(now.plusSeconds(30))) {
                return candidate.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return now.plusDays(3).atZone(zone).toInstant().toEpochMilli()
    }

    private fun sameDay(a: Long, b: Long): Boolean {
        val zone = ZoneId.systemDefault()
        return java.time.Instant.ofEpochMilli(a).atZone(zone).toLocalDate() ==
            java.time.Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
    }
}
