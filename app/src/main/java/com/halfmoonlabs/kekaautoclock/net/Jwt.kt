package com.halfmoonlabs.kekaautoclock.net

import android.util.Base64
import org.json.JSONObject

/** Decodes the public claims of a Keka access token (JWT) — no verification, just reading. */
object Jwt {
    fun payload(token: String): JSONObject? {
        val parts = token.split(".")
        if (parts.size < 2) return null
        return try {
            val seg = parts[1]
            val padded = seg + "=".repeat((4 - seg.length % 4) % 4)
            JSONObject(String(Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)))
        } catch (e: Exception) {
            null
        }
    }

    fun expiryMs(token: String): Long? {
        val exp = payload(token)?.optLong("exp", -1L) ?: return null
        return if (exp > 0) exp * 1000L else null
    }

    fun clientId(token: String): String? =
        payload(token)?.optString("client_id")?.takeIf { it.isNotBlank() }

    fun issuer(token: String): String? =
        payload(token)?.optString("iss")?.trimEnd('/')?.takeIf { it.isNotBlank() }

    fun email(token: String): String? {
        val p = payload(token) ?: return null
        for (k in listOf("email", "preferred_username", "unique_name", "username")) {
            val v = p.optString(k)
            if (v.isNotBlank()) return v
        }
        return null
    }
}
