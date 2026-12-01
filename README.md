# Keka Auto Clock

A tiny Android app that does your Keka **web clock-in / clock-out** for you, on a schedule, with a bit of randomness so it's never at exactly the same minute. Built for the echelonera.keka.com instance.

It does exactly what you do by hand — the **web** clock-in in a browser, so no location/GPS permission is ever involved (unlike the Keka app).

## How it works

- You sign into Keka **once** inside the app (OTP and all). The app keeps that session, so day-to-day it needs no login. When the session eventually expires, it sends a **"Sign-in needed"** notification.
- Twice a day, at a random minute inside your windows, it quietly opens your attendance page in a hidden WebView and clicks the button.
- It reads status **from the button text**: a "Web Clock-in" button means you're clocked out; "Web Clock-out" means you're already clocked in. So if you **clocked in manually**, it sees that and **skips** — and tells you it skipped.
- After acting, it **re-reads the button** to confirm the state actually flipped. It never claims success it didn't verify; if it couldn't, it notifies you to do it manually.

### Notifications
- **Clocked in ✓** / **Clocked out ✓**
- **Skipped — already clocked in / out** (you did it yourself)
- **Sign-in needed** (session expired)
- **Couldn't clock in / out** (do it manually)

### When it runs
- **Mon–Fri only.** Weekends are skipped automatically.
- **Master switch (On/Off)** — for a planned holiday or leave, flip it Off any time in advance; it stays off until you turn it back on.
- **Skip today** — one tap for a surprise day off; auto-resets at midnight.
- Comment is applied on **clock-in only** (default `in`, editable). No comment on clock-out.

## Battery

Turning off battery optimization for this app does **not** make it run in the background or drain your battery. It only stops Samsung from killing the app or delaying its two alarms. The app is asleep all day and wakes for a few seconds twice a day (no GPS, no polling, no always-on service). Real-world drain is negligible — but the exemption is required, or the alarms can be missed on Galaxy phones.

## Build & install

Needs the Android SDK (Android Studio, or command-line SDK on your Linux box).

**Android Studio:** open the project folder, let it sync, Run ▶ to your phone — or Build → Build APK(s).

**Command line:**
```bash
# one-time, if gradlew isn't present yet:
gradle wrapper
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```
Copy the APK to the phone and install (allow "install unknown apps" for your file manager once).

## First-run setup (~2 min)
1. Tap **Sign in to Keka**, log in with your mobile + OTP, then back out.
2. Tap **Allow background running (battery)** and confirm.
3. Set your **time windows** and **clock-in comment**. Done.
4. Use **Clock in now / Clock out now** to test the flow live before trusting the schedule.

## Known limit / to verify
The clock-in confirmation popup (note field + confirm button) is handled with resilient, text-based selectors, since it only appears when you're clocked **out**. Verify it on the first real clock-in using **Clock in now**. `test/keka-mock.html` reproduces the expected button → modal → confirm flow for checking the script in a desktop browser.

```
shortcut: clock-in modal selectors are defensive (textarea + confirm-by-text), not pinned to Keka's exact markup; tighten them once confirmed on a real clocked-out page.
```

## Planned (V2, not built yet)
- **Refresh calendar**: pull Keka's holiday list and your approved leaves from the site, and auto-pause on those days (no manual Skip).
- **"You didn't clock out" reminder** when the app is paused/off but you're still clocked in.
- Home-screen **widget** for one-tap clock in/out.
