package com.halfmoonlabs.kekaautoclock.login

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.halfmoonlabs.kekaautoclock.Prefs
import com.halfmoonlabs.kekaautoclock.net.Jwt
import com.halfmoonlabs.kekaautoclock.schedule.Scheduler
import com.halfmoonlabs.kekaautoclock.widget.KekaWidget
import org.json.JSONObject

/**
 * Sign in on Keka's own page. When Keka hands the browser its tokens, we read them from
 * the page and store them along with the Keka address the page is on — so nothing is
 * hardcoded and the app works for any *.keka.com tenant. No password is ever seen.
 */
class LoginActivity : Activity() {
    private lateinit var web: WebView
    private var captured = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 24, 24, 24)
        }
        // Keep the URL bar clear of the status bar.
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            bar.setPadding(24, top + 24, 24, 24)
            insets
        }
        val urlField = EditText(this).apply {
            setText(prefs.baseUrl.ifBlank { "https://app.keka.com" })
            setSingleLine(true)
        }
        val go = Button(this).apply { text = "Go" }
        bar.addView(urlField, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(go, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        web = WebView(this)
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) = pollToken()
        }

        go.setOnClickListener { captured = false; web.loadUrl(normalize(urlField.text.toString())) }
        web.loadUrl(normalize(urlField.text.toString()))
    }

    private fun pollToken() {
        if (captured || isFinishing) return
        web.evaluateJavascript(
            """
            (function(){
              try {
                var a = localStorage.getItem('access_token');
                var r = localStorage.getItem('refresh_token');
                if (!a) {
                  for (var i=0;i<localStorage.length;i++){
                    var v = localStorage.getItem(localStorage.key(i));
                    if (v && v.indexOf('access_token')>-1){ try{var o=JSON.parse(v); if(o && o.access_token){a=o.access_token; r=r||o.refresh_token||'';}}catch(e){} }
                  }
                }
                return JSON.stringify({a:a||'', r:r||'', o:location.origin});
              } catch(e){ return null; }
            })();
            """.trimIndent()
        ) { raw ->
            val json = unwrap(raw) ?: run { web.postDelayed({ pollToken() }, 1500); return@evaluateJavascript }
            val access = json.optString("a")
            val origin = json.optString("o")
            val host = Uri.parse(origin).host.orEmpty()
            val isIdentity = host == "app.keka.com" || host == "login.keka.com" || host.startsWith("identity")
            if (access.isBlank() || isIdentity) {
                web.postDelayed({ pollToken() }, 1500)
                return@evaluateJavascript
            }
            captured = true
            Prefs(this).saveSession(access, json.optString("r"), origin, Jwt.email(access))
            Scheduler.scheduleNext(this)
            KekaWidget.refresh(this)
            Toast.makeText(this, "Signed in", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun normalize(raw: String): String {
        var t = raw.trim().trimEnd('/')
        if (t.isBlank()) return "https://app.keka.com"
        if (!t.contains("://")) t = "https://$t"
        return t
    }

    private fun unwrap(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val text = raw.trim().removePrefix("\"").removeSuffix("\"")
            .replace("\\\"", "\"").replace("\\\\", "\\")
        return try { JSONObject(text) } catch (e: Exception) { null }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
