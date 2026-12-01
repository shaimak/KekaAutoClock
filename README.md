# Keka Auto Clock

A tiny Android app that does your Keka **web clock-in / clock-out** for you, on a schedule, with a bit of randomness so it's never at exactly the same minute. Built for the echelonera.keka.com instance.

It's the **web** clock-in path — the same one you use in the browser — so **no location / GPS** is ever involved (unlike the Keka mobile app). The app requests no location permission.

## How it works

- You sign into Keka **once** inside the app (OTP and all) through Keka's own login page. The app keeps that session; day-to-day it needs no login. When the session eventually expires, it sends a **"Sign-in needed"** notification.
- Twice a day, at a random minute inside your windows, it loads your Keka page in a hidden WebView and calls Keka's **web clock-in API directly** (no button clicking):
  1. reads the access token from the signed-in page (never stored by us),
  2. **checks if you're already clocked in** via the status endpoint — if you did it manually, it **skips** and tells you,
  3. posts the clock-in / clock-out, with your **comment in the `note` field** (clock-in only), `locationAddress: null`.
- Because it uses the API, it doesn't depend on Keka's page layout, and the comment + "already done" check are exact, not guessed.

### Notifications
- **Clocked in ✓** / **Clocked out ✓**
- **Skipped — already clocked in / out** (you did it yourself)
- **Sign-in needed** (session expired)
- **Couldn't clock in / out** (do it manually) — also shown if the status check fails, so it never punches without confirming your current state.

### When it runs
- **Mon–Fri only.** Weekends are skipped automatically.
- **Master switch (On/Off)** — for a planned holiday or leave, flip it Off any time in advance; it stays off until you turn it back on.
- **Skip today** — one tap for a surprise day off; auto-resets at midnight.
- Comment is applied on **clock-in only** (default `in`, editable). No comment on clock-out. (Keka only asks for a comment on the first clock-in of the day anyway, which is the one the app does.)

## Battery

Turning off battery optimization for this app does **not** make it run in the background or drain your battery. It only stops Samsung from killing the app or delaying its two alarms. The app is asleep all day and wakes for a few seconds twice a day (no GPS, no polling, no always-on service). Real-world drain is negligible — but the exemption is required, or the alarms can be missed on Galaxy phones.

## Install (from Releases)

Grab the APK from this repo's **Releases** page on your phone and install it (allow "install unknown apps" for your browser/file manager once). No building needed.

### First-run setup (~2 min)
1. Tap **Sign in to Keka**, log in with your mobile + OTP, then back out.
2. Tap **Allow background running (battery)** and confirm.
3. Set your **time windows** and **clock-in comment**. Done.
4. Use **Clock in now / Clock out now** to test it live once.

## Build it yourself (optional)

Needs the Android SDK (Android Studio, or command-line SDK).

```bash
./gradlew assembleDebug     # APK: app/build/outputs/apk/debug/app-debug.apk
```

## Notes on the API
The app calls Keka's web endpoints from inside the signed-in page:
- `GET /k/attendance/api/mytime/attendance/current-shift-clock-in-details` → `data.isCurrentlyClockedIn` (status / skip check)
- `POST /k/attendance/api/mytime/attendance/webclockin` with `{ note, originalPunchStatus: 0=in / 1=out, locationAddress: null, ... }`

These are the same calls Keka's web app makes. The token is read from the live session and never stored by the app.

## Planned (V2, not built yet)
- **Refresh calendar**: pull Keka's holiday list and your approved leaves from the site, and auto-pause on those days (no manual Skip).
- **"You didn't clock out" reminder** when the app is paused/off but you're still clocked in.
- Home-screen **widget** for one-tap clock in/out.
