package com.yal.kekaautoclock.clock

import org.json.JSONObject

/**
 * The page script. It reads the Keka attendance page the same way a person does:
 *  - "Web Clock-in" button showing  => currently clocked OUT
 *  - "Web Clock-out" button showing => currently clocked IN
 * So if we want to clock IN but only a "Web Clock-out" button exists, you are already
 * clocked in (maybe you did it manually) and we skip.
 *
 * It clicks, fills the comment (clock-in only), confirms any popup, then VERIFIES by
 * re-reading the button text. It never reports success it didn't confirm.
 *
 * Result is written to window.__kekaResult (polled from Kotlin):
 *   clocked_in | clocked_out | already_in | already_out |
 *   not_logged_in | button_not_found | failed | error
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
    var RE_IN = /web\s*clock[\s-]*in/i;
    var RE_OUT = /web\s*clock[\s-]*out/i;
    function txt(el){ return (el.textContent || el.value || '').trim(); }
    function vis(el){ if(!el) return false; var r = el.getBoundingClientRect(); return r.width>0 && r.height>0; }
    function findBtn(re){
      var list = document.querySelectorAll('button, a, input[type=button], input[type=submit]');
      for (var i=0;i<list.length;i++){ if (re.test(txt(list[i])) && vis(list[i])) return list[i]; }
      return null;
    }
    function loggedOut(){
      return !!document.querySelector('input[type=password]') ||
             /login to keka|continue with (password|mobile)/i.test(document.body.innerText || '');
    }
    function done(s){ window.__kekaResult = s; window.__kekaBusy = false; }

    setTimeout(function(){
      try {
        if (loggedOut()) { return done('not_logged_in'); }
        var target = WANT_IN ? findBtn(RE_IN) : findBtn(RE_OUT);
        var opposite = WANT_IN ? findBtn(RE_OUT) : findBtn(RE_IN);
        if (!target && opposite) { return done(WANT_IN ? 'already_in' : 'already_out'); }
        if (!target) { return done('button_not_found'); }
        target.click();

        var tries = 0;
        var iv = setInterval(function(){
          tries++;
          if (WANT_IN && COMMENT) {
            var ta = document.querySelector('.modal textarea, .modal-content textarea, [role=dialog] textarea, textarea');
            if (ta && vis(ta) && ta.value !== COMMENT) {
              ta.focus(); ta.value = COMMENT;
              ta.dispatchEvent(new Event('input', { bubbles: true }));
              ta.dispatchEvent(new Event('change', { bubbles: true }));
            }
          }
          var reConfirm = WANT_IN
            ? /^\s*(web\s*)?clock[\s-]*in\s*$|^\s*confirm\s*$|^\s*submit\s*$|^\s*ok\s*$|^\s*yes\s*$/i
            : /^\s*(web\s*)?clock[\s-]*out\s*$|^\s*confirm\s*$|^\s*submit\s*$|^\s*ok\s*$|^\s*yes\s*$/i;
          var scope = document.querySelector('.modal.show, .modal.in, .modal[style*="block"], [role=dialog]') || document;
          var btns = scope.querySelectorAll('button, a, input[type=button], input[type=submit]');
          var confirmBtn = null;
          for (var j=0;j<btns.length;j++){
            if (btns[j] === target) continue;
            if (reConfirm.test(txt(btns[j])) && vis(btns[j])) { confirmBtn = btns[j]; break; }
          }
          if (confirmBtn) { confirmBtn.click(); clearInterval(iv); verify(); }
          else if (tries > 14) { clearInterval(iv); verify(); }
        }, 700);

        function verify(){
          var vt = 0;
          var vv = setInterval(function(){
            vt++;
            var ok = WANT_IN ? findBtn(RE_OUT) : findBtn(RE_IN);
            var still = WANT_IN ? findBtn(RE_IN) : findBtn(RE_OUT);
            if (ok && !still) { clearInterval(vv); return done(WANT_IN ? 'clocked_in' : 'clocked_out'); }
            if (vt > 18) { clearInterval(vv); return done('failed'); }
          }, 800);
        }
      } catch (e) { done('error'); }
    }, 1500);
  } catch (e) { window.__kekaResult = 'error'; window.__kekaBusy = false; }
})();
""".trimIndent()
    }
}
