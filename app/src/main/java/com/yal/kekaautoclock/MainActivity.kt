package com.yal.kekaautoclock

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yal.kekaautoclock.clock.ClockService
import com.yal.kekaautoclock.login.LoginActivity
import com.yal.kekaautoclock.schedule.Scheduler
import java.time.LocalDate

private val KekaPurple = Color(0xFF5746AF)
private val KekaNavy = Color(0xFF122E44)
private val KekaMint = Color(0xFF6ED0BC)
private val KekaDanger = Color(0xFFFA5F5F)
private val KekaBg = Color(0xFFF2F3F5)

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
        Scheduler.scheduleNext(this)
        setContent { App() }
    }

    @Composable
    private fun App() {
        val ctx = this
        val prefs = remember { Prefs(ctx) }

        // re-read live state whenever we come back to the screen (e.g. after sign-in)
        var tick by remember { mutableStateOf(0) }
        DisposableEffect(Unit) {
            val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
            this@MainActivity.lifecycle.addObserver(obs)
            onDispose { this@MainActivity.lifecycle.removeObserver(obs) }
        }
        val signedIn = remember(tick) { prefs.signedIn }
        val email = remember(tick) { prefs.email }
        val last = remember(tick) { prefs.lastResult }

        var enabled by remember { mutableStateOf(prefs.enabled) }
        var weekdays by remember { mutableStateOf(prefs.weekdaysOnly) }
        var skipped by remember { mutableStateOf(prefs.isSkippedToday()) }
        var inTarget by remember { mutableStateOf(prefs.inTarget) }
        var outTarget by remember { mutableStateOf(prefs.outTarget) }
        var variance by remember { mutableStateOf(prefs.varianceMin.toString()) }
        var comment by remember { mutableStateOf(prefs.comment) }

        val scheme = lightColorScheme(
            primary = KekaPurple, secondary = KekaMint, background = KekaBg, surface = Color.White
        )

        MaterialTheme(colorScheme = scheme) {
            Scaffold(
                containerColor = KekaBg,
                topBar = {
                    Surface(color = KekaPurple) {
                        Text(
                            "Keka Auto Clock",
                            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp)
                        )
                    }
                }
            ) { pad ->
                Column(
                    Modifier.padding(pad).padding(16.dp).fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Section {
                        Text("Status", color = KekaNavy, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (signedIn) "Signed in${if (email.isNotBlank()) " as $email" else ""}"
                            else "Not signed in — tap Sign in to Keka below.",
                            color = KekaNavy
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(statusText(last), color = KekaNavy.copy(alpha = 0.75f), fontSize = 13.sp)
                    }

                    Section {
                        SwitchRow("Automatic clock-in / out",
                            if (enabled) "On" else "Off — nothing will run", enabled) {
                            enabled = it; prefs.enabled = it
                            if (it) Scheduler.scheduleNext(ctx) else Scheduler.cancel(ctx)
                        }
                        Spacer(Modifier.height(4.dp))
                        SwitchRow("Weekdays only (Mon–Fri)",
                            if (weekdays) "Skips weekends" else "Runs every day", weekdays) {
                            weekdays = it; prefs.weekdaysOnly = it; Scheduler.scheduleNext(ctx)
                        }
                        Spacer(Modifier.height(4.dp))
                        SwitchRow("Skip today",
                            if (skipped) "Today is skipped" else "Holiday or leave today? Skip it.", skipped) {
                            skipped = it; prefs.skipDate = if (it) LocalDate.now().toString() else ""
                        }
                    }

                    Section {
                        Text("Timing (24-hour)", fontWeight = FontWeight.SemiBold, color = KekaNavy)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(inTarget, {
                                inTarget = it; prefs.inTarget = it; Scheduler.scheduleNext(ctx)
                            }, singleLine = true, label = { Text("Clock-in target") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(outTarget, {
                                outTarget = it; prefs.outTarget = it; Scheduler.scheduleNext(ctx)
                            }, singleLine = true, label = { Text("Clock-out target") }, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            variance,
                            { v -> variance = v.filter { it.isDigit() }; prefs.varianceMin = variance.toIntOrNull() ?: 0; Scheduler.scheduleNext(ctx) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("Random variance ± minutes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Example: 10:00 with ±${variance.ifBlank { "0" }} fires anywhere in that band, a different minute each day.",
                            fontSize = 12.sp, color = KekaNavy.copy(alpha = 0.6f)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            comment, { comment = it; prefs.comment = it },
                            singleLine = true, label = { Text("Clock-in comment") }, modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Button(
                        onClick = { runNow(ClockService.ACTION_IN) },
                        colors = ButtonDefaults.buttonColors(containerColor = KekaMint, contentColor = KekaNavy),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Clock in now") }

                    Button(
                        onClick = { runNow(ClockService.ACTION_OUT) },
                        colors = ButtonDefaults.buttonColors(containerColor = KekaDanger, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Clock out now") }

                    OutlinedButton(
                        onClick = { startActivity(Intent(ctx, LoginActivity::class.java)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (signedIn) "Re-sign in to Keka" else "Sign in to Keka") }

                    if (!isIgnoringBattery()) {
                        Button(
                            onClick = { requestIgnoreBattery() },
                            colors = ButtonDefaults.buttonColors(containerColor = KekaNavy, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Allow background running (battery)") }
                    }

                    Text(
                        "Planned holiday or leave? Turn the top switch Off in advance — it stays off until you turn it back on.",
                        fontSize = 12.sp, color = KekaNavy.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }

    @Composable
    private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = KekaNavy)
                Text(sub, fontSize = 13.sp, color = KekaNavy.copy(alpha = 0.6f))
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

    private fun statusText(last: String): String {
        if (last.isBlank()) return "No clock action yet."
        val parts = last.split("|")
        val action = if (parts.getOrNull(0) == "IN") "Clock-in" else "Clock-out"
        val outcome = when (parts.getOrNull(1)) {
            "clocked_in", "clocked_out" -> "done ✓"
            "already_in", "already_out" -> "skipped (already done)"
            "not_logged_in" -> "needs sign-in"
            "status_failed" -> "couldn't check status — do manually"
            else -> "failed — do it manually"
        }
        return "Last: $action — $outcome"
    }

    private fun runNow(action: String) {
        ContextCompat.startForegroundService(
            this, Intent(this, ClockService::class.java).putExtra(ClockService.EXTRA_ACTION, action)
        )
    }

    private fun isIgnoringBattery(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun requestIgnoreBattery() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        )
    }
}
