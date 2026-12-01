package com.yal.kekaautoclock.clock

import org.json.JSONObject

/**
 * The punch is done by calling Keka's own web clock-in API from inside the signed-in
 * WebView page — no button clicking, no DOM scraping. Because the script runs in the
 * page's own origin, it reuses the live session + access token (read from the page's
 * storage), so we never handle the password or the token ourselves.
 *
 * Flow:
 *   1. read the access token from the page (localStorage / sessionStorage).
 *   2. GET current-shift-clock-in-details -> are you already clocked in?
 *      (want IN but already in => already_in; want OUT but already out => already_out).
 *   3. POST webclockin with { note = your comment on IN, originalPunchStatus 0=in/1=out }.
 *
 * Result (polled from Kotlin via window.__kekaResult):
 *   clocked_in | clocked_out | already_in | already_out |
 *   not_logged_in | status_failed | failed | error
 */
object ClockJs {
    const val POLL = "window.__kekaResult"

    fun run(action: String, comment: String): String {
        val wantIn = if (action == "IN") "true" else "false"
        val commentJs = JSONObject.quote(comment)
        return """
(function(){
  try {
    if (window.__kekaBusy) { return; }
    window.__kekaBusy = true; window.__kekaResult = null;
    var WANT_IN = $wantIn;
    var COMMENT = $commentJs;

    function done(s){ window.__kekaResult = s; window.__kekaBusy = false; }
    function loggedOut(){
      return !!document.querySelector('input[type=password]') ||
             /login to keka|continue with (password|mobile)/i.test(document.body.innerText || '');
    }
    function looksJwt(s){ return typeof s==='string' && s.indexOf('eyJ')===0 && s.split('.').length===3 && s.length>40; }
    function getToken(){
      var stores = [window.localStorage, window.sessionStorage];
      for (var s=0;s<stores.length;s++){
        var st = stores[s]; if(!st) continue;
        for (var i=0;i<st.length;i++){
          var v = st.getItem(st.key(i)); if(!v) continue;
          if (v.indexOf('access_token') > -1) { try { var o = JSON.parse(v); if (o && o.access_token) return o.access_token; } catch(e){} }
          if (looksJwt(v)) return v;
        }
      }
      return null;
    }

    var origin = location.origin;
    var tries = 0;

    (function waitToken(){
      if (loggedOut()) { return done('not_logged_in'); }
      var tok = getToken();
      if (tok) { return proceed(tok); }
      if (++tries > 12) { return done('not_logged_in'); }
      setTimeout(waitToken, 500);
    })();

    function proceed(tok){
      var H = {
        'Authorization': 'Bearer ' + tok,
        'Content-Type': 'application/json',
        'Accept': 'application/json, text/plain, */*',
        'X-Requested-With': 'XMLHttpRequest'
      };
      // 1. status check — fail safe: if we cannot confirm current state, do NOT punch.
      fetch(origin + '/k/attendance/api/mytime/attendance/current-shift-clock-in-details',
            { headers: H, credentials: 'include' })
        .then(function(r){ return r.ok ? r.json() : null; })
        .then(function(j){
          var inNow = (j && j.data && typeof j.data.isCurrentlyClockedIn === 'boolean') ? j.data.isCurrentlyClockedIn : null;
          if (inNow === null) { return done('status_failed'); }
          if (inNow === true && WANT_IN) { return done('already_in'); }
          if (inNow === false && !WANT_IN) { return done('already_out'); }
          return punch(H);
        })
        .catch(function(){ return done('status_failed'); });
    }

    function punch(H){
      var body = {
        timestamp: new Date().toISOString(),
        attendanceLogSource: 1,
        locationAddress: null,
        manualClockinType: 1,
        note: (WANT_IN ? COMMENT : ''),
        originalPunchStatus: (WANT_IN ? 0 : 1)
      };
      function post(u){ return fetch(u, { method:'POST', headers:H, credentials:'include', body: JSON.stringify(body) }); }
      var ok = WANT_IN ? 'clocked_in' : 'clocked_out';
      post(origin + '/k/attendance/api/mytime/attendance/webclockin')
        .then(function(r){
          if (r.ok) { return done(ok); }
          if (r.status === 404) { return post(origin + '/k/dashboard/api/mytime/attendance/webclockin')
              .then(function(r2){ return done(r2.ok ? ok : 'failed'); }); }
          return done('failed');
        })
        .catch(function(){ return done('failed'); });
    }
  } catch (e) { window.__kekaResult = 'error'; window.__kekaBusy = false; }
})();
""".trimIndent()
    }
}
