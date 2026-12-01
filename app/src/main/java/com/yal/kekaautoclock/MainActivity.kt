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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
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
        var enabled by remember { mutableStateOf(prefs.enabled) }
        var inStart by remember { mutableStateOf(prefs.inStart) }
        var inEnd by remember { mutableStateOf(prefs.inEnd) }
        var outStart by remember { mutableStateOf(prefs.outStart) }
        var outEnd by remember { mutableStateOf(prefs.outEnd) }
        var comment by remember { mutableStateOf(prefs.comment) }
        var skipped by remember { mutableStateOf(prefs.isSkippedToday()) }
        val last = remember { prefs.lastResult }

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
                        Text(statusText(last), color = KekaNavy)
                    }

                    Section {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Automatic clock-in / out", fontWeight = FontWeight.SemiBold, color = KekaNavy)
                                Text(
                                    if (enabled) "On — runs Mon–Fri" else "Off — nothing will run",
                                    fontSize = 13.sp, color = KekaNavy.copy(alpha = 0.6f)
                                )
                            }
                            Switch(checked = enabled, onCheckedChange = {
                                enabled = it; prefs.enabled = it
                                if (it) Scheduler.scheduleNext(ctx) else Scheduler.cancel(ctx)
                            })
                        }
                    }

                    Section {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Skip today", fontWeight = FontWeight.SemiBold, color = KekaNavy)
                                Text(
                                    if (skipped) "Today is skipped" else "Holiday or leave today? Tap to skip.",
                                    fontSize = 13.sp, color = KekaNavy.copy(alpha = 0.6f)
                                )
                            }
                            Switch(checked = skipped, onCheckedChange = {
                                skipped = it
                                prefs.skipDate = if (it) LocalDate.now().toString() else ""
                            })
                        }
                    }

                    Section {
                        Text("Timing windows (HH:mm, 24-hour)", fontWeight = FontWeight.SemiBold, color = KekaNavy)
                        Spacer(Modifier.height(8.dp))
                        TimeRow("Clock-in between", inStart, inEnd,
                            { inStart = it; prefs.inStart = it; Scheduler.scheduleNext(ctx) },
                            { inEnd = it; prefs.inEnd = it; Scheduler.scheduleNext(ctx) })
                        Spacer(Modifier.height(8.dp))
                        TimeRow("Clock-out between", outStart, outEnd,
                            { outStart = it; prefs.outStart = it; Scheduler.scheduleNext(ctx) },
                            { outEnd = it; prefs.outEnd = it; Scheduler.scheduleNext(ctx) })
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = comment,
                            onValueChange = { comment = it; prefs.comment = it },
                            label = { Text("Clock-in comment") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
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
                    ) { Text("Sign in to Keka") }

                    if (!isIgnoringBattery()) {
                        Button(
                            onClick = { requestIgnoreBattery() },
                            colors = ButtonDefaults.buttonColors(containerColor = KekaNavy, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Allow background running (battery)") }
                    }

                    Text(
                        "For a planned holiday or leave, turn the switch Off any time in advance — " +
                            "it stays off until you turn it back on.",
                        fontSize = 12.sp, color = KekaNavy.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }

    @Composable
    private fun Section(content: @Composable ColumnScope.() -> Unit) {
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }

    @Composable
    private fun TimeRow(
        label: String, start: String, end: String,
        onStart: (String) -> Unit, onEnd: (String) -> Unit
    ) {
        Column {
            Text(label, fontSize = 13.sp, color = KekaNavy.copy(alpha = 0.7f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(start, onStart, singleLine = true,
                    label = { Text("from") }, modifier = Modifier.weight(1f))
                OutlinedTextField(end, onEnd, singleLine = true,
                    label = { Text("to") }, modifier = Modifier.weight(1f))
            }
        }
    }

    private fun statusText(last: String): String {
        if (last.isBlank()) return "No clock action yet. First run happens in your next window."
        val parts = last.split("|")
        val action = if (parts.getOrNull(0) == "IN") "Clock-in" else "Clock-out"
        val outcome = when (parts.getOrNull(1)) {
            "clocked_in", "clocked_out" -> "done ✓"
            "already_in", "already_out" -> "skipped (already done)"
            "not_logged_in" -> "needs sign-in"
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
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
        )
    }
}
