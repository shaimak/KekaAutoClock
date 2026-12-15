# Keka Auto Clock

A tiny Android app that does your Keka **web clock-in / clock-out** for you, on a schedule, with a bit of randomness so it's never at exactly the same minute.

Works with **any `*.keka.com`** — you just sign in and the app remembers your Keka address. It's the web clock-in path, so **no location / GPS** is ever involved (unlike the Keka mobile app). The app requests no location permission.

## How it works

- You **sign in once** through Keka's own login page (OTP and all). The moment Keka hands the browser its tokens, the app reads them from the page and stores them — along with your Keka address. No password or token is ever handled by hand.
- After that it runs on its own. Twice a day, at a random minute in your band, it calls Keka's **web clock-in API directly** (no WebView, no button clicking):
  1. **checks if you're already clocked in** via the status endpoint — if you did it manually, it **skips** and tells you,
  2. clock-in / clock-out, with your **comment in the `note` field** (clock-in only), `locationAddress: null`.
- The short-lived access token is **auto-refreshed** in the background using the refresh token, so you only have to sign in again rarely (when the refresh token finally expires). A **"Sign-in needed"** notification tells you when.

### Notifications
Clocked in ✓ · Clocked out ✓ · Skipped (already done) · On leave (auto skipped) · Sign-in needed · Couldn't clock in/out (also if the status check fails — it never punches without confirming your state). The latest result replaces the previous one instead of stacking up.

### Settings
- **Automatic clock in and out** — the master switch.
- **Skip today** — one tap for a surprise day off; resets at midnight.
- **Auto-skip rules** (tap to expand): **Weekdays only** (Mon–Fri, default on), **Skip holidays** (auto-syncs your company holidays from Keka), and **Skip approved leave** (default on — skips the automatic punch on a day you have approved leave on Keka; your manual buttons still work).
- **Target times + variance** — set a clock-in / clock-out *target* and a **± minutes** spread. e.g. 10:00 ± 15 fires randomly in 09:45–10:15, a different minute each day (rolled once per day).
- **Clock-in comment** — default `in`, editable. No comment on clock-out.

The home screen also has **Clock in now / Clock out now** buttons (the one matching your current state is greyed out), and a home-screen **widget** with a single clock button. Saves and results appear as a green banner that slides in from the top.

## Battery

Turning off battery optimization does **not** make the app run in the background or drain your battery — it only stops the OS from killing the app or delaying its two alarms. The app is asleep all day and wakes for a few seconds twice a day. The exemption is required on aggressive OEMs (e.g. Samsung), or alarms can be missed.

## Install (from Releases)

Download the APK from this repo's **Releases** on your phone and install it (allow "install unknown apps" once). No building needed.

Coming from an older build? It was signed with a different key, so uninstall the old one first, then install the new APK.

**First run (~2 min):** Sign in to Keka → Allow background running (battery) → set your target times, variance and comment. Use **Clock in now / Clock out now** to test it once.

## Build it yourself (optional)

Needs the Android SDK. `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

## How the API part works

From the stored token, it calls Keka's own web endpoints:
- `GET  <your-keka>/k/attendance/api/mytime/attendance/summary?fromDate=<today>&toDate=<today>` → current state by counting today's punches (more ins than outs = still clocked in); the same response also carries your approved-leave info for the day
- `POST <your-keka>/k/attendance/api/mytime/attendance/webclockin` with `{ note, originalPunchStatus: 0=in / 1=out, locationAddress: null }`
- Token refresh: `POST <issuer>/connect/token` (`grant_type=refresh_token`), issuer + client id decoded from the JWT.

These are the same calls Keka's web app makes. Tokens live in the app's private storage, never in the code.

_The API + token-refresh approach was learned from [yshplsngh/auto-keka](https://github.com/yshplsngh/auto-keka); this is an independent implementation._

## Planned
- **"You didn't clock out" reminder** when paused/off but still clocked in.

(Auto-skip for holidays and approved leave, and the home-screen widget, are now built.)

## Privacy

The app collects nothing and sends nothing anywhere except Keka's own web pages. Your sign in stays on your phone. See [PRIVACY.md](PRIVACY.md).

## License
MIT, see [LICENSE](LICENSE).
