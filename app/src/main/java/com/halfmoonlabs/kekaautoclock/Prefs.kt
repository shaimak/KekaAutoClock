package com.halfmoonlabs.kekaautoclock

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/** All settings, tokens and small state in one place. */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("keka", Context.MODE_PRIVATE)

    /** For observing changes (e.g. the UI reacting to a finished run). */
    val shared: SharedPreferences get() = sp

    // --- schedule ---
    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    var weekdaysOnly: Boolean
        get() = sp.getBoolean("weekdaysOnly", true)
        set(v) = sp.edit().putBoolean("weekdaysOnly", v).apply()

    /** Target times "HH:mm"; actual fire is target ± variance. */
    var inTarget: String
        get() = sp.getString("inTarget", "10:00")!!
        set(v) = sp.edit().putString("inTarget", v).apply()
    var outTarget: String
        get() = sp.getString("outTarget", "18:45")!!
        set(v) = sp.edit().putString("outTarget", v).apply()

    /** +/- minutes of random spread around each target. */
    var varianceMin: Int
        get() = sp.getInt("varianceMin", 10)
        set(v) = sp.edit().putInt("varianceMin", v.coerceIn(0, 120)).apply()

    var comment: String
        get() = sp.getString("comment", "in")!!
        set(v) = sp.edit().putString("comment", v).apply()

    /** yyyy-MM-dd to skip, or "". */
    var skipDate: String
        get() = sp.getString("skipDate", "")!!
        set(v) = sp.edit().putString("skipDate", v).apply()

    fun isSkippedToday(): Boolean = skipDate == LocalDate.now().toString()

    // --- holidays (auto-skip) ---
    var skipHolidays: Boolean
        get() = sp.getBoolean("skipHolidays", false)
        set(v) = sp.edit().putBoolean("skipHolidays", v).apply()

    var skipLeaves: Boolean
        get() = sp.getBoolean("skipLeaves", true)
        set(v) = sp.edit().putBoolean("skipLeaves", v).apply()

    /** The date we last found you on approved leave ("yyyy-MM-dd"), so the widget/home can show it. */
    var leaveDate: String
        get() = sp.getString("leaveDate", "")!!
        set(v) = sp.edit().putString("leaveDate", v).apply()

    fun isOnLeaveToday(): Boolean = skipLeaves && leaveDate == LocalDate.now().toString()

    /** Upcoming holiday dates "yyyy-MM-dd" to auto-skip. */
    var holidayDates: Set<String>
        get() = sp.getString("holidayDates", "")!!.split("\n").filter { it.isNotBlank() }.toSet()
        set(v) = sp.edit().putString("holidayDates", v.joinToString("\n")).apply()

    /** True when the last holiday sync failed, so the UI can show a retry note. */
    var holidaySyncFailed: Boolean
        get() = sp.getBoolean("holidaySyncFailed", false)
        set(v) = sp.edit().putBoolean("holidaySyncFailed", v).apply()

    fun isHoliday(date: LocalDate): Boolean = skipHolidays && holidayDates.contains(date.toString())

    /** Last known clock state, for the home-screen widget: -1 unknown, 0 out, 1 in. */
    var lastClockedIn: Int
        get() = sp.getInt("lastClockedIn", -1)
        set(v) = sp.edit().putInt("lastClockedIn", v).apply()

    /** Widget background: 0 solid, 1 light, 2 glass, 3 clear. */
    var widgetBg: Int
        get() = sp.getInt("widgetBg", 2)
        set(v) = sp.edit().putInt("widgetBg", v).apply()

    var nextInAt: Long
        get() = sp.getLong("nextInAt", 0L)
        set(v) = sp.edit().putLong("nextInAt", v).apply()
    var nextOutAt: Long
        get() = sp.getLong("nextOutAt", 0L)
        set(v) = sp.edit().putLong("nextOutAt", v).apply()

    /** "IN|clocked_in|<epochMillis>" */
    var lastResult: String
        get() = sp.getString("lastResult", "")!!
        set(v) = sp.edit().putString("lastResult", v).apply()

    /** Recent runs, newest first, max 10. Each entry "IN|clocked_in|<epochMillis>". */
    val runs: List<String>
        get() = sp.getString("runs", "")!!.split("\n").filter { it.isNotBlank() }

    fun addRun(action: String, result: String) {
        val entry = "$action|$result|${System.currentTimeMillis()}"
        val kept = (listOf(entry) + runs).take(10)
        sp.edit().putString("runs", kept.joinToString("\n")).apply()
    }

    /** Clock time "HH:mm" of the most recent run whose result is in [results], or null. */
    fun lastTimeFor(results: Set<String>): String? {
        val today = LocalDate.now()
        for (r in runs) {
            val p = r.split("|")
            if (p.size >= 3 && p[1] in results) {
                val t = Instant.ofEpochMilli(p[2].toLongOrNull() ?: continue)
                    .atZone(ZoneId.systemDefault())
                // The newest match is first, so if it isn't today, there's no clock today to show.
                return if (t.toLocalDate() == today) "%02d:%02d".format(t.hour, t.minute) else null
            }
        }
        return null
    }

    // --- session (captured at sign-in) ---
    var baseUrl: String
        get() = sp.getString("baseUrl", "")!!
        set(v) = sp.edit().putString("baseUrl", v).apply()
    var accessToken: String
        get() = sp.getString("accessToken", "")!!
        set(v) = sp.edit().putString("accessToken", v).apply()
    var refreshToken: String
        get() = sp.getString("refreshToken", "")!!
        set(v) = sp.edit().putString("refreshToken", v).apply()
    var email: String
        get() = sp.getString("email", "")!!
        set(v) = sp.edit().putString("email", v).apply()

    val signedIn: Boolean get() = accessToken.isNotBlank()

    fun saveSession(access: String, refresh: String, base: String, emailHint: String?) {
        sp.edit()
            .putString("accessToken", access)
            .putString("refreshToken", refresh)
            .putString("baseUrl", base.ifBlank { baseUrl })
            .putString("email", emailHint ?: email)
            .apply()
    }

    fun clearSession() {
        sp.edit().remove("accessToken").remove("refreshToken").remove("email").apply()
    }

    /**
     * A random offset in [-variance, +variance] minutes, rolled once per day and remembered,
     * so the fire time is stable within a day but varies day to day. Keeps the last ~10 days.
     */
    fun offsetFor(dayKey: String, variance: Int): Int {
        if (variance <= 0) return 0
        val raw = sp.getString("offsets", "")!!
        val map = raw.split(";").mapNotNull {
            val p = it.split("=", limit = 2)
            if (p.size == 2 && p[1].toIntOrNull() != null) p[0] to p[1].toInt() else null
        }.toMap().toMutableMap()
        map[dayKey]?.let { return it.coerceIn(-variance, variance) }
        val rolled = Random.nextInt(-variance, variance + 1)
        map[dayKey] = rolled
        val kept = map.entries.sortedByDescending { it.key }.take(20) // 2 keys/day → ~10 days
        sp.edit().putString("offsets", kept.joinToString(";") { "${it.key}=${it.value}" }).apply()
        return rolled
    }
}
