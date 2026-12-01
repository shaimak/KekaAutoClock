package com.yal.kekaautoclock.clock

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.yal.kekaautoclock.Prefs
import com.yal.kekaautoclock.notify.Notifier
import com.yal.kekaautoclock.schedule.Scheduler

/**
 * Loads the Keka attendance page in an off-screen WebView (using the session cookies
 * saved by LoginActivity), runs ClockJs, waits for its verified result, notifies, and
 * re-arms the next alarm. Runs for a few seconds then stops itself.
 */
class ClockService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.getStringExtra(EXTRA_ACTION) ?: ACTION_IN
        startForeground(SERVICE_ID, Notifier.working(this, action))
        start(action)
        return START_NOT_STICKY
    }

    private fun start(action: String) {
        val comment = Prefs(this).comment
        CookieManager.getInstance().setAcceptCookie(true)
        val wv = WebView(this)
        webView = wv
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = DESKTOP_UA
        }
        wv.webViewClient = object : WebViewClient() {
            var injected = false
            override fun onPageFinished(view: WebView, url: String) {
                if (injected) return
                injected = true
                main.postDelayed({ inject(wv, action, comment) }, 600)
            }
        }
        wv.loadUrl(ATTENDANCE_URL)
        main.postDelayed({ finish(action, "failed") }, OVERALL_TIMEOUT_MS)
    }

    private fun inject(wv: WebView, action: String, comment: String) {
        wv.evaluateJavascript(ClockJs.run(action, comment), null)
        poll(wv, action, 0)
    }

    private fun poll(wv: WebView, action: String, tries: Int) {
        if (finished) return
        main.postDelayed({
            if (finished) return@postDelayed
            wv.evaluateJavascript(ClockJs.POLL) { raw ->
                val res = raw?.trim('"')?.takeIf { it != "null" && it.isNotBlank() }
                when {
                    res != null -> finish(action, res)
                    tries < MAX_POLLS -> poll(wv, action, tries + 1)
                    else -> finish(action, "failed")
                }
            }
        }, 1000)
    }

    private fun finish(action: String, result: String) {
        if (finished) return
        finished = true
        main.removeCallbacksAndMessages(null)
        CookieManager.getInstance().flush()
        Prefs(this).lastResult = "$action|$result|${System.currentTimeMillis()}"
        Notifier.result(this, action, result)
        Scheduler.scheduleNext(this)
        webView?.destroy()
        webView = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val ACTION_IN = "IN"
        const val ACTION_OUT = "OUT"
        private const val SERVICE_ID = 42
        private const val OVERALL_TIMEOUT_MS = 70_000L
        private const val MAX_POLLS = 60
        const val ATTENDANCE_URL = "https://echelonera.keka.com/#/me/attendance/logs"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36"
    }
}
