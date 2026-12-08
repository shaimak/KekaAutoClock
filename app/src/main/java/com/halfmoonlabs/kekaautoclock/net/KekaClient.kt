package com.halfmoonlabs.kekaautoclock.net

import com.halfmoonlabs.kekaautoclock.Prefs
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Everything that talks to Keka, in one place. Three things matter to the rest of the app:
 *   liveClockedIn() -> are you clocked in right now? (the single source of truth)
 *   run(action)     -> check status, then clock in/out if needed; returns a result string
 *   refreshToken()  -> swap the refresh token for a fresh access token (called automatically)
 *
 * Uses the stored OAuth tokens; no WebView, no password. Call off the main thread.
 *
 * run() result: clocked_in | clocked_out | already_in | already_out |
 *               not_logged_in | status_failed | failed | on_leave
 */
class KekaClient(private val prefs: Prefs) {

    /** Full flow for one punch. action = "IN" or "OUT".
     *  auto = true for a scheduled punch; only those skip a day you're on approved leave.
     *  Manual taps (app buttons, widget) always go through. */
    fun run(action: String, auto: Boolean = false): String {
        if (!prefs.signedIn || prefs.baseUrl.isBlank()) return "not_logged_in"
        ensureFreshToken()
        if (auto && prefs.skipLeaves && onLeaveToday() == true) return "on_leave"
        val wantIn = action == "IN"

        val inNow = liveClockedIn() ?: return "status_failed" // fail safe: never punch unconfirmed
        if (inNow && wantIn) return "already_in"
        if (!inNow && !wantIn) return "already_out"

        var r = postPunch(wantIn)
        if (r == AUTH && refreshToken()) r = postPunch(wantIn)
        return when (r) {
            OK -> if (wantIn) "clocked_in" else "clocked_out"
            AUTH -> "not_logged_in"
            else -> "failed"
        }
    }

    /** True = clocked in, false = clocked out, null = couldn't tell.
     *  Counts today's punches (ins vs outs). A session is open, so you're clocked
     *  in, when there's one more in than out. Counting beats trusting the single
     *  most-recent entry, which picks the wrong direction when an in and an out
     *  land in the same second (a double-fire) and leaves a session unpaired. */
    fun liveClockedIn(): Boolean? {
        ensureFreshToken()
        return try {
            val today = java.time.LocalDate.now().toString() // yyyy-MM-dd
            val arr = get("${prefs.baseUrl}/k/attendance/api/mytime/attendance/summary?fromDate=$today&toDate=$today")
                ?.optJSONArray("data") ?: return null
            // The range can return more than the asked day, so match today's row.
            var entries: org.json.JSONArray? = null
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                if (row.optString("attendanceDate").startsWith(today)) {
                    entries = row.optJSONArray("timeEntries"); break
                }
            }
            val te = entries ?: return false // no row for today = no punches = clocked out
            var ins = 0; var outs = 0
            for (i in 0 until te.length()) {
                val e = te.optJSONObject(i) ?: continue
                if (e.optBoolean("isDeleted", false)) continue
                when (e.optInt("punchStatus", -1)) { 0 -> ins++; 1 -> outs++ } // ignore system/dup statuses
            }
            ins > outs
            // shortcut: today only, so a night shift open across midnight reads as out; revisit if a night-shift user needs it
        } catch (e: Exception) {
            null
        }
    }

    /** True = an approved leave is in effect for this punch right now (skip the auto punch),
     *  false = no such leave, null = couldn't tell. Reads the same day summary as the status check.
     *  A full-day leave takes the whole day; a part-day leave counts only while its window covers now. */
    fun onLeaveToday(): Boolean? {
        ensureFreshToken()
        return try {
            val today = java.time.LocalDate.now().toString()
            val arr = get("${prefs.baseUrl}/k/attendance/api/mytime/attendance/summary?fromDate=$today&toDate=$today")
                ?.optJSONArray("data") ?: return null
            var details: org.json.JSONArray? = null
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                if (row.optString("attendanceDate").startsWith(today)) { details = row.optJSONArray("leaveDetails"); break }
            }
            val d = details ?: return false // no leave on today's row = not on leave
            val now = java.time.LocalDateTime.now()
            for (i in 0 until d.length()) {
                val e = d.optJSONObject(i) ?: continue
                if (e.optBoolean("isHourlyLeave", false)) continue // a short hourly leave doesn't take the day
                val start = parseLocal(e.optString("startTime")) ?: continue
                val end = parseLocal(e.optString("endTime")) ?: continue
                val fullDay = java.time.Duration.between(start, end).toHours() >= 7
                if (fullDay || (!now.isBefore(start) && !now.isAfter(end))) return true // whole day, or we're inside a part-day leave
            }
            false
        } catch (e: Exception) {
            null
        }
    }

    private fun parseLocal(ts: String): java.time.LocalDateTime? =
        try { java.time.LocalDateTime.parse(ts.take(19)) } catch (e: Exception) { null }

    /** Upcoming non-floater holiday dates "yyyy-MM-dd", or null if it couldn't fetch. */
    fun fetchHolidays(): List<String>? {
        ensureFreshToken()
        return try {
            val arr = get("${prefs.baseUrl}/k/dashboard/api/dashboard/holidays")
                ?.optJSONArray("data") ?: return null
            val today = java.time.LocalDate.now().toString()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optBoolean("isFloater", false)) continue // floaters are optional, not days off by default
                val d = o.optString("date").take(10)
                if (d.length == 10 && d >= today) out.add(d)
            }
            out.distinct()
        } catch (e: Exception) {
            null
        }
    }

    private fun ensureFreshToken() {
        val exp = Jwt.expiryMs(prefs.accessToken) ?: return
        if (exp <= System.currentTimeMillis() + 60_000) refreshToken()
    }

    fun refreshToken(): Boolean {
        val refresh = prefs.refreshToken
        val clientId = Jwt.clientId(prefs.accessToken) ?: return false
        val issuer = Jwt.issuer(prefs.accessToken) ?: "https://app.keka.com"
        if (refresh.isBlank()) return false
        val body = "grant_type=refresh_token&refresh_token=${enc(refresh)}&client_id=${enc(clientId)}"
        return try {
            val conn = open("$issuer/connect/token", "POST").apply {
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body) }
            val code = conn.responseCode
            val raw = stream(conn, code)
            conn.disconnect()
            if (code !in 200..299) return false
            val json = JSONObject(raw)
            val access = json.optString("access_token")
            if (access.isBlank()) return false
            val nextRefresh = json.optString("refresh_token").ifBlank { refresh }
            prefs.saveSession(access, nextRefresh, prefs.baseUrl, Jwt.email(access))
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun postPunch(wantIn: Boolean): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val payload = JSONObject()
            .put("timestamp", stamp)
            .put("attendanceLogSource", 1)
            .put("locationAddress", JSONObject.NULL)
            .put("manualClockinType", 1)
            .put("note", if (wantIn) prefs.comment else "")
            .put("originalPunchStatus", if (wantIn) 0 else 1)

        val urls = listOf(
            "${prefs.baseUrl}/k/attendance/api/mytime/attendance/webclockin",
            "${prefs.baseUrl}/k/dashboard/api/mytime/attendance/webclockin"
        )
        for ((i, u) in urls.withIndex()) {
            try {
                val conn = open(u, "POST").apply {
                    setRequestProperty("Authorization", "Bearer ${prefs.accessToken}")
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json, text/plain, */*")
                    setRequestProperty("X-Requested-With", "XMLHttpRequest")
                    setRequestProperty("Referer", "${prefs.baseUrl}/")
                    doOutput = true
                }
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val code = conn.responseCode
                val raw = stream(conn, code)
                conn.disconnect()
                if (code == 401 || code == 403) return AUTH
                if (code == 404 && i == 0) continue // try the dashboard path
                if (code in 200..299 && !raw.contains("\"succeeded\":false")) return OK
                return FAIL
            } catch (e: Exception) {
                if (i == urls.lastIndex) return FAIL
            }
        }
        return FAIL
    }

    private fun get(url: String): JSONObject? {
        val fresh = if (url.contains("?")) "$url&_=${System.currentTimeMillis()}" else "$url?_=${System.currentTimeMillis()}"
        val conn = open(fresh, "GET").apply {
            setRequestProperty("Authorization", "Bearer ${prefs.accessToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
            setRequestProperty("Referer", "${prefs.baseUrl}/")
            setRequestProperty("Cache-Control", "no-cache")
        }
        val code = conn.responseCode
        val raw = stream(conn, code)
        conn.disconnect()
        if (code !in 200..299) return null
        return JSONObject(raw)
    }

    private fun open(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", UA)
        }

    private fun stream(conn: HttpURLConnection, code: Int): String =
        (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.readText().orEmpty()

    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

    companion object {
        private const val OK = "ok"
        private const val AUTH = "auth"
        private const val FAIL = "fail"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
