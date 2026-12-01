package com.yal.kekaautoclock

import android.content.Context
import java.time.LocalDate

/** Tiny settings + last-run store. */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("keka", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    var inStart: String
        get() = sp.getString("inStart", "09:45")!!
        set(v) = sp.edit().putString("inStart", v).apply()
    var inEnd: String
        get() = sp.getString("inEnd", "10:05")!!
        set(v) = sp.edit().putString("inEnd", v).apply()
    var outStart: String
        get() = sp.getString("outStart", "18:40")!!
        set(v) = sp.edit().putString("outStart", v).apply()
    var outEnd: String
        get() = sp.getString("outEnd", "19:05")!!
        set(v) = sp.edit().putString("outEnd", v).apply()

    var comment: String
        get() = sp.getString("comment", "in")!!
        set(v) = sp.edit().putString("comment", v).apply()

    /** yyyy-MM-dd we should skip, or "". */
    var skipDate: String
        get() = sp.getString("skipDate", "")!!
        set(v) = sp.edit().putString("skipDate", v).apply()

    /** "IN|clocked_in|<epochMillis>" */
    var lastResult: String
        get() = sp.getString("lastResult", "")!!
        set(v) = sp.edit().putString("lastResult", v).apply()

    fun isSkippedToday(): Boolean = skipDate == LocalDate.now().toString()
}
