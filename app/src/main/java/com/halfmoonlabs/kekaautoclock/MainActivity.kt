package com.halfmoonlabs.kekaautoclock

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.halfmoonlabs.kekaautoclock.clock.ClockService
import com.halfmoonlabs.kekaautoclock.login.LoginActivity
import com.halfmoonlabs.kekaautoclock.net.KekaClient
import com.halfmoonlabs.kekaautoclock.schedule.Scheduler
import com.halfmoonlabs.kekaautoclock.widget.KekaWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val KekaPurple = Color(0xFF5746AF)
private val KekaNavy = Color(0xFF122E44)
private val KekaMint = Color(0xFF1D9E75)
private val KekaDanger = Color(0xFFFA5F5F)
private val KekaBg = Color(0xFFF2F3F5)
private val KekaGreyText = Color(0xFF6B7585)
private val KekaDisabledBg = Color(0xFFE4E6EA)
private val KekaDisabledText = Color(0xFF9AA2AD)
private val KekaBanner = Color(0xFF148F6F)
private val MintBg = Color(0xFFE2F3EC)
private val GreyBg = Color(0xFFECEEF1)
private val AmberText = Color(0xFFBA7517)

private class Issue(val label: String, val sub: String, val fix: () -> Unit)

class MainActivity : ComponentActivity() {

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Don't arm alarms until signed in, so a brand-new user gets no "sign in needed" at 10am.
        if (Prefs(this).signedIn) Scheduler.scheduleNext(this)
        setContent { App() }
    }

    @Composable
    private fun App() {
        val ctx = this
        val prefs = remember { Prefs(ctx) }

        var tick by remember { mutableStateOf(0) }
        DisposableEffect(Unit) {
            val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
            this@MainActivity.lifecycle.addObserver(obs)
            onDispose { this@MainActivity.lifecycle.removeObserver(obs) }
        }

        val signedIn = remember(tick) { prefs.signedIn }
        val email = remember(tick) { prefs.email }
        val runs = remember(tick) { prefs.runs }

        var enabled by remember { mutableStateOf(prefs.enabled) }
        var weekdays by remember { mutableStateOf(prefs.weekdaysOnly) }
        var skipped by remember(tick) { mutableStateOf(prefs.isSkippedToday()) }
        var inTarget by remember { mutableStateOf(prefs.inTarget) }
        var outTarget by remember { mutableStateOf(prefs.outTarget) }
        var variance by remember { mutableStateOf(prefs.varianceMin.toString()) }
        var comment by remember { mutableStateOf(prefs.comment) }
        var skipHolidays by remember(tick) { mutableStateOf(prefs.skipHolidays) }
        var skipLeaves by remember(tick) { mutableStateOf(prefs.skipLeaves) }
        var holidayCount by remember(tick) { mutableStateOf(prefs.holidayDates.size) }
        var holidayFailed by remember(tick) { mutableStateOf(prefs.holidaySyncFailed) }
        var widgetBg by remember(tick) { mutableStateOf(prefs.widgetBg) }
        var menuOpen by remember { mutableStateOf(false) }
        var aboutOpen by remember { mutableStateOf(false) }
        var runsOpen by remember { mutableStateOf(false) }
        var widgetBgOpen by remember { mutableStateOf(false) }
        var rulesOpen by remember { mutableStateOf(false) }

        // A green banner slides in from the top to confirm a save or a run, then clears itself.
        var bannerMsg by remember { mutableStateOf("") }
        var bannerOk by remember { mutableStateOf(true) }
        var bannerAt by remember { mutableStateOf(0L) }
        val scope = rememberCoroutineScope()
        val showBanner: (String, Boolean) -> Unit = { msg, ok ->
            bannerMsg = msg; bannerOk = ok; bannerAt = System.currentTimeMillis()
        }
        LaunchedEffect(bannerAt) {
            if (bannerAt == 0L) return@LaunchedEffect
            delay(2200); bannerMsg = ""
        }
        // Show the result inside the app whenever a run finishes (manual or scheduled).
        DisposableEffect(Unit) {
            val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == "lastResult") scope.launch {
                    tick++
                    val res = prefs.lastResult.split("|").getOrNull(1) ?: ""
                    val good = res in listOf("clocked_in", "clocked_out", "already_in", "already_out", "on_leave")
                    showBanner(snackbarFor(prefs.lastResult), good)
                }
            }
            prefs.shared.registerOnSharedPreferenceChangeListener(l)
            onDispose { prefs.shared.unregisterOnSharedPreferenceChangeListener(l) }
        }

        // Live clocked-in state and leave state, checked when the screen opens.
        var live by remember(tick) { mutableStateOf(if (signedIn) "loading" else "signedout") }
        var onLeave by remember(tick) { mutableStateOf(prefs.isOnLeaveToday()) }
        LaunchedEffect(tick, signedIn) {
            if (!signedIn) { live = "signedout"; return@LaunchedEffect }
            live = "loading"
            val client = KekaClient(prefs)
            val r = withContext(Dispatchers.IO) { runCatching { client.liveClockedIn() }.getOrNull() }
            val lv = withContext(Dispatchers.IO) { runCatching { client.onLeaveToday() }.getOrNull() }
            live = when (r) { true -> "in"; false -> "out"; else -> "unknown" }
            // Keep the widget and home in step with what the app just learned.
            when (r) { true -> prefs.lastClockedIn = 1; false -> prefs.lastClockedIn = 0; else -> {} }
            if (lv != null) {
                prefs.leaveDate = if (lv) LocalDate.now().toString() else ""
                onLeave = prefs.isOnLeaveToday()
            }
            if (r != null || lv != null) KekaWidget.refresh(ctx)
        }
        // Retry a failed holiday sync quietly when the screen opens.
        LaunchedEffect(signedIn) {
            if (signedIn && prefs.skipHolidays && prefs.holidaySyncFailed) {
                syncHolidays { _, _ -> scope.launch { tick++ } }
            }
        }

        val scheme = lightColorScheme(
            primary = KekaPurple, secondary = KekaMint, background = KekaBg, surface = Color.White
        )

        MaterialTheme(colorScheme = scheme) {
          Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = KekaBg,
                topBar = {
                    Surface(color = KekaPurple) {
                        Row(
                            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Auto Clock for Keka",
                                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(vertical = 16.dp)
                            )
                            Box {
                                TextButton(onClick = { menuOpen = true }) {
                                    Text("⋮", color = Color.White, fontSize = 22.sp)
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (signedIn) {
                                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                            Text("Signed in as", fontSize = 11.sp, color = KekaGreyText)
                                            Text(email.ifBlank { "Keka" }, fontSize = 13.sp, color = KekaNavy)
                                        }
                                        HorizontalDivider()
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Recent runs") },
                                        onClick = { menuOpen = false; runsOpen = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Widget background") },
                                        onClick = { menuOpen = false; widgetBgOpen = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("About and privacy") },
                                        onClick = { menuOpen = false; aboutOpen = true }
                                    )
                                    if (signedIn) {
                                        DropdownMenuItem(
                                            text = { Text("Sign out", color = KekaDanger) },
                                            onClick = {
                                                menuOpen = false
                                                prefs.clearSession()
                                                prefs.lastClockedIn = -1
                                                prefs.leaveDate = ""
                                                Scheduler.cancel(ctx)
                                                KekaWidget.refresh(ctx)
                                                tick++
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            ) { pad ->
                Column(
                    Modifier.padding(pad).padding(16.dp).fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    StatusCard(signedIn, enabled, live, onLeave, prefs)

                    // Only the useful direction is tappable. Grey out the one that
                    // would repeat your current state, so you can't double-punch.
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { runNow(ClockService.ACTION_IN) },
                            enabled = live == "out",
                            colors = ButtonDefaults.buttonColors(
                                containerColor = KekaMint, contentColor = Color.White,
                                disabledContainerColor = KekaDisabledBg, disabledContentColor = KekaDisabledText
                            ),
                            modifier = Modifier.weight(1f)
                        ) { Text("Clock in now") }
                        Button(
                            onClick = { runNow(ClockService.ACTION_OUT) },
                            enabled = live == "in",
                            colors = ButtonDefaults.buttonColors(
                                containerColor = KekaDanger, contentColor = Color.White,
                                disabledContainerColor = KekaDisabledBg, disabledContentColor = KekaDisabledText
                            ),
                            modifier = Modifier.weight(1f)
                        ) { Text("Clock out now") }
                    }

                    HealthPanel(signedIn)

                    Section {
                        SwitchRow(
                            "Automatic clock in and out",
                            if (enabled) "On" else "Off", enabled
                        ) {
                            enabled = it; prefs.enabled = it
                            if (it) Scheduler.scheduleNext(ctx) else Scheduler.cancel(ctx)
                        }
                        Spacer(Modifier.height(4.dp))
                        SwitchRow(
                            "Skip today",
                            if (skipped) "On. Turns off again tomorrow" else "For a holiday or a day off", skipped
                        ) {
                            skipped = it; prefs.skipDate = if (it) LocalDate.now().toString() else ""
                            tick++ // refresh the status card so it reflects the skip
                        }
                        Spacer(Modifier.height(4.dp))
                        // The three set-once rules fold into one row you expand when you need them.
                        val onRules = buildList {
                            if (weekdays) add("weekends")
                            if (skipHolidays) add("holidays")
                            if (skipLeaves) add("leave")
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .clickable { rulesOpen = !rulesOpen }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Auto-skip rules", fontSize = 15.sp, color = KekaNavy)
                                Text(
                                    if (onRules.isEmpty()) "None on" else "Skips " + onRules.joinToString(", "),
                                    fontSize = 12.sp, color = KekaGreyText
                                )
                            }
                            Text(if (rulesOpen) "▲" else "▼", fontSize = 13.sp, color = KekaGreyText)
                        }
                        AnimatedVisibility(rulesOpen) {
                            Column {
                                SwitchRow(
                                    "Weekdays only",
                                    if (weekdays) "Skips Saturday and Sunday" else "Runs every day", weekdays
                                ) {
                                    weekdays = it; prefs.weekdaysOnly = it; Scheduler.scheduleNext(ctx)
                                }
                                Spacer(Modifier.height(4.dp))
                                SwitchRow(
                                    "Skip holidays",
                                    when {
                                        !skipHolidays -> "Skip company holidays automatically"
                                        holidayFailed -> "On. Couldn't sync, will retry on the next run"
                                        holidayCount > 0 -> "On. $holidayCount upcoming holidays synced"
                                        else -> "On. Syncing holidays"
                                    },
                                    skipHolidays
                                ) {
                                    skipHolidays = it; prefs.skipHolidays = it
                                    if (it) {
                                        showBanner("Syncing holidays", true)
                                        syncHolidays { ok, msg ->
                                            scope.launch { tick++; showBanner(msg, ok) }
                                        }
                                    } else Scheduler.scheduleNext(ctx)
                                }
                                Spacer(Modifier.height(4.dp))
                                SwitchRow(
                                    "Skip approved leave",
                                    if (skipLeaves) "On. Won't auto clock on a leave day" else "Auto clock runs even on leave days",
                                    skipLeaves
                                ) {
                                    skipLeaves = it; prefs.skipLeaves = it
                                }
                            }
                        }
                    }

                    Section {
                        Text("Timing", fontWeight = FontWeight.SemiBold, color = KekaNavy)
                        Spacer(Modifier.height(10.dp))
                        TimeRow("Clock in time", inTarget) {
                            pickTime(inTarget) {
                                inTarget = it; prefs.inTarget = it; Scheduler.scheduleNext(ctx)
                                showBanner("Clock-in time saved", true)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        TimeRow("Clock out time", outTarget) {
                            pickTime(outTarget) {
                                outTarget = it; prefs.outTarget = it; Scheduler.scheduleNext(ctx)
                                showBanner("Clock-out time saved", true)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            variance,
                            { v -> variance = v.filter { it.isDigit() }; prefs.varianceMin = variance.toIntOrNull() ?: 0; Scheduler.scheduleNext(ctx) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("Vary the time by (minutes)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            bandExample(inTarget, variance.toIntOrNull() ?: 0),
                            fontSize = 12.sp, color = KekaGreyText
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            comment, { comment = it; prefs.comment = it },
                            singleLine = true, label = { Text("Clock in note") }, modifier = Modifier.fillMaxWidth()
                        )
                        Text("Added when you clock in", fontSize = 12.sp, color = KekaGreyText,
                            modifier = Modifier.padding(top = 4.dp))
                    }

                    OutlinedButton(
                        onClick = { startActivity(Intent(ctx, LoginActivity::class.java)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (signedIn) "Sign in to Keka again" else "Sign in to Keka") }
                }
            }
            SaveBanner(bannerMsg, bannerOk, Modifier.align(Alignment.TopCenter))
          }
        }

        if (aboutOpen) AboutDialog { aboutOpen = false }
        if (runsOpen) RunsDialog(runs) { runsOpen = false }
        if (widgetBgOpen) WidgetBgDialog(
            current = widgetBg,
            onSelect = { widgetBg = it; prefs.widgetBg = it; KekaWidget.refresh(ctx) }
        ) { widgetBgOpen = false }
    }

    @Composable
    private fun WidgetBgDialog(current: Int, onSelect: (Int) -> Unit, onClose: () -> Unit) {
        val options = listOf("Solid", "Light", "Glass", "Clear")
        AlertDialog(
            onDismissRequest = onClose,
            confirmButton = { TextButton(onClick = onClose) { Text("Done") } },
            title = { Text("Widget background") },
            text = {
                Column {
                    options.forEachIndexed { i, label ->
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .clickable { onSelect(i) }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, Modifier.weight(1f), color = KekaNavy)
                            if (current == i) Text("✓", color = KekaMint, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        )
    }

    @Composable
    private fun StatusCard(signedIn: Boolean, enabled: Boolean, live: String, onLeave: Boolean, prefs: Prefs) {
        val title: String
        val green: Boolean
        when {
            !signedIn -> { title = "Not signed in"; green = false }
            live == "loading" -> { title = "Checking your status"; green = false }
            live == "in" -> {
                val at = prefs.lastTimeFor(setOf("clocked_in", "already_in"))
                title = "Clocked in" + (at?.let { " at $it" } ?: ""); green = true
            }
            live == "out" -> {
                val at = prefs.lastTimeFor(setOf("clocked_out", "already_out"))
                title = "Clocked out" + (at?.let { " at $it" } ?: ""); green = false
            }
            else -> { title = "Status unavailable"; green = false }
        }
        val sub = when {
            !signedIn -> "Sign in to Keka to get started"
            !enabled -> "Auto clock is off"
            onLeave -> "On leave today, auto clock paused"
            prefs.isSkippedToday() -> "Skipped today, auto resumes tomorrow"
            live == "in" -> "Auto clock on" + fmtNextClause("out", prefs.nextOutAt)
            live == "out" -> "Auto clock on" + fmtNextClause("in", prefs.nextInAt)
            else -> "Auto clock on"
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape)
                        .background(if (green) MintBg else GreyBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (green) "✓" else "◷", color = if (green) KekaMint else KekaGreyText, fontSize = 20.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = KekaNavy)
                    Text(sub, fontSize = 13.sp, color = KekaGreyText)
                }
            }
        }
    }

    @Composable
    private fun HealthPanel(signedIn: Boolean) {
        val issues = buildList {
            if (!signedIn) add(Issue("Not signed in", "Sign in so it can clock you in") {
                startActivity(Intent(this@MainActivity, LoginActivity::class.java))
            })
            if (!notifOn()) add(Issue("Turn on notifications", "So you see each result") {
                // Only reachable on SDK 33+. If the system will still show the dialog, ask;
                // otherwise it's permanently denied, so send the user to settings (a dead re-ask).
                if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else openNotificationSettings()
            })
            if (!isIgnoringBattery()) add(Issue("Allow background running", "Alarms may be delayed") {
                requestIgnoreBattery()
            })
            if (!exactAlarmOk()) add(Issue("Allow exact alarms", "Clock times may drift") {
                requestExactAlarm()
            })
        }
        if (issues.isEmpty()) return
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                issues.forEachIndexed { i, issue ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("!", color = AmberText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(issue.label, fontSize = 14.sp, color = KekaNavy)
                            Text(issue.sub, fontSize = 12.sp, color = KekaGreyText)
                        }
                        TextButton(onClick = issue.fix) { Text("Fix") }
                    }
                    if (i < issues.lastIndex) HorizontalDivider()
                }
            }
        }
    }

    @Composable
    private fun RunRow(entry: String) {
        val p = entry.split("|")
        val action = p.getOrNull(0) ?: "IN"
        val result = p.getOrNull(1) ?: ""
        val label = when (result) {
            "clocked_in" -> "Clocked in"
            "clocked_out" -> "Clocked out"
            "already_in" -> "Skipped, already clocked in"
            "already_out" -> "Skipped, already clocked out"
            "not_logged_in" -> "Sign in needed"
            "status_failed" -> "Couldn't check status"
            "on_leave" -> "Didn't clock in, on leave"
            else -> if (action == "IN") "Couldn't clock in" else "Couldn't clock out"
        }
        val when0 = p.getOrNull(2)?.toLongOrNull()?.let { fmtWhen(it) } ?: ""
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, color = KekaNavy, modifier = Modifier.weight(1f))
            Text(when0, fontSize = 13.sp, color = KekaGreyText)
        }
    }

    @Composable
    private fun AboutDialog(onClose: () -> Unit) {
        AlertDialog(
            onDismissRequest = onClose,
            confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
            title = { Text("About") },
            text = {
                Text(
                    "Auto Clock for Keka, version " + appVersion() + ".\n\n" +
                        "Your privacy: the developer of this app does not collect or receive any of your data. " +
                        "Your Keka sign-in is kept only on this phone and is used only to clock you in " +
                        "and out on Keka's own web pages. Nothing is sent anywhere else. " +
                        "There are no ads, no analytics, and no tracking."
                )
            }
        )
    }

    @Composable
    private fun RunsDialog(runs: List<String>, onClose: () -> Unit) {
        AlertDialog(
            onDismissRequest = onClose,
            confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
            title = { Text("Recent runs") },
            text = {
                if (runs.isEmpty()) {
                    Text("No runs yet.", color = KekaGreyText)
                } else {
                    Column { runs.forEach { RunRow(it) } }
                }
            }
        )
    }

    private fun snackbarFor(last: String): String {
        val p = last.split("|")
        val action = p.getOrNull(0) ?: "IN"
        return when (p.getOrNull(1)) {
            "clocked_in" -> "Clocked in"
            "clocked_out" -> "Clocked out"
            "already_in" -> "Already clocked in, nothing changed"
            "already_out" -> "Already clocked out, nothing changed"
            "not_logged_in" -> "Sign in needed. Tap Sign in to Keka."
            "status_failed" -> "Couldn't check your status. Try again."
            "on_leave" -> "On leave today, so auto clock was skipped"
            else -> if (action == "IN") "Couldn't clock in" else "Couldn't clock out"
        }
    }

    @Composable
    private fun TimeRow(label: String, value: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 15.sp, color = KekaNavy, modifier = Modifier.weight(1f))
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = KekaPurple)
        }
    }

    @Composable
    private fun SaveBanner(message: String, ok: Boolean, modifier: Modifier = Modifier) {
        AnimatedVisibility(
            visible = message.isNotBlank(),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = modifier.statusBarsPadding().padding(top = 60.dp, start = 12.dp, end = 12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (ok) KekaBanner else KekaDanger)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (ok) "✓" else "!", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text(message, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    @Composable
    private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = KekaNavy)
                Text(sub, fontSize = 13.sp, color = KekaGreyText)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }

    @Composable
    private fun Section(content: @Composable ColumnScope.() -> Unit) {
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }

    private fun fmtNextClause(dir: String, millis: Long): String {
        val s = fmtNext(millis)
        return if (s.isBlank()) "" else ". Next $dir $s"
    }

    /** "at 09:48", "tomorrow at 09:48", "Mon at 09:48", or "" if not set. */
    private fun fmtNext(millis: Long): String {
        if (millis <= System.currentTimeMillis()) return ""
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(millis).atZone(zone)
        val today = LocalDate.now(zone)
        val day = when (dt.toLocalDate()) {
            today -> ""
            today.plusDays(1) -> "tomorrow "
            else -> dt.format(DateTimeFormatter.ofPattern("EEE "))
        }
        return "${day}at %02d:%02d".format(dt.hour, dt.minute)
    }

    private fun fmtWhen(millis: Long): String {
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(millis).atZone(zone)
        val today = LocalDate.now(zone)
        val day = when (dt.toLocalDate()) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> dt.format(DateTimeFormatter.ofPattern("EEE d MMM"))
        }
        return "$day, %02d:%02d".format(dt.hour, dt.minute)
    }

    private fun bandExample(target: String, v: Int): String {
        val t = runCatching { LocalTime.parse(target) }.getOrNull() ?: return ""
        if (v <= 0) return "Clocks in at $target every day."
        val lo = t.minusMinutes(v.toLong())
        val hi = t.plusMinutes(v.toLong())
        return "Clocks in between %02d:%02d and %02d:%02d, a new minute each day."
            .format(lo.hour, lo.minute, hi.hour, hi.minute)
    }

    private fun pickTime(current: String, onPicked: (String) -> Unit) {
        val t = runCatching { LocalTime.parse(current) }.getOrDefault(LocalTime.of(10, 0))
        TimePickerDialog(this, { _, h, m -> onPicked("%02d:%02d".format(h, m)) }, t.hour, t.minute, true).show()
    }

    private fun runNow(action: String) {
        ContextCompat.startForegroundService(
            this, Intent(this, ClockService::class.java).putExtra(ClockService.EXTRA_ACTION, action)
        )
    }

    /** Fetch upcoming holidays off the main thread, store them, and re-arm the alarms. */
    private fun syncHolidays(onDone: (Boolean, String) -> Unit) {
        Thread {
            val prefs = Prefs(this)
            val dates = KekaClient(prefs).fetchHolidays()
            val ok = dates != null
            val msg = if (!ok) "Couldn't sync holidays" else {
                prefs.holidayDates = dates!!.toSet()
                Scheduler.scheduleNext(this)
                "Synced ${dates.size} upcoming holidays"
            }
            prefs.holidaySyncFailed = !ok
            runOnUiThread { onDone(ok, msg) }
        }.start()
    }

    private fun appVersion(): String =
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: "" }.getOrDefault("")

    private fun notifOn(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun exactAlarmOk(): Boolean =
        Build.VERSION.SDK_INT < 31 || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun isIgnoringBattery(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun requestIgnoreBattery() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        )
    }

    private fun requestExactAlarm() {
        if (Build.VERSION.SDK_INT >= 31) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun openNotificationSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }.onFailure { openAppSettings() }
    }
}
