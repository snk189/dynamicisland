package com.example.dynamicisland.ui.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.dynamicisland.data.NetworkScriptPrefs
import com.example.dynamicisland.service.NetworkAutomationManager
import com.example.dynamicisland.service.ShizukuBridge
import com.example.dynamicisland.service.ShizukuStatus

@Composable
fun NetworkControlScreen() {
    val context = LocalContext.current
    val prefs = remember { NetworkScriptPrefs(context) }

    var simName by remember { mutableStateOf(prefs.simName) }
    var networkMenuName by remember { mutableStateOf(prefs.networkMenuName) }
    var network4gName by remember { mutableStateOf(prefs.network4gName) }
    var network5gName by remember { mutableStateOf(prefs.network5gName) }

    LaunchedEffect(simName, networkMenuName, network4gName, network5gName) {
        prefs.simName = simName
        prefs.networkMenuName = networkMenuName
        prefs.network4gName = network4gName
        prefs.network5gName = network5gName
    }

    val shizukuStatus by ShizukuBridge.status.collectAsState()
    val running by NetworkAutomationManager.running.collectAsState()
    val logs by NetworkAutomationManager.log.collectAsState()

    // Re-check Shizuku whenever the user comes back to this screen (e.g. after starting Shizuku).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) ShizukuBridge.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Network Script Setup",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        // ── Engine card: Shizuku (shell/ADB, no Accessibility) ─────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Automation Engine",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF00E5FF)
                )

                val (statusColor, statusText) = when (shizukuStatus) {
                    ShizukuStatus.READY -> Color(0xFF30D158) to "Shizuku ready — works with Accessibility OFF"
                    ShizukuStatus.NO_PERMISSION -> Color(0xFFFFD60A) to "Shizuku running — permission needed"
                    ShizukuStatus.NOT_RUNNING -> Color(0xFFFF453A) to "Shizuku not running"
                }
                Text(
                    text = "● $statusText",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor
                )

                Text(
                    text = if (shizukuStatus == ShizukuStatus.READY) {
                        "4G/5G is toggled by driving Settings with shell (ADB) commands via Shizuku. No root, no Accessibility Service, banking apps are not affected. Shizuku must be re-started after a phone reboot."
                    } else {
                        "Setup (one time per reboot):\n" +
                            "1. Install Shizuku (button below).\n" +
                            "2. Developer options → Wireless debugging → ON. In Shizuku, pair with the code and press \"Start\".\n" +
                            "3. Come back here and grant the Shizuku permission.\n" +
                            "4. Tap \"Toggle 4G / 5G Now\" or the 4G/5G island button."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { openShizuku(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Open Shizuku", color = Color(0xFF00E5FF))
                    }
                    if (shizukuStatus == ShizukuStatus.NO_PERMISSION) {
                        Button(
                            onClick = { ShizukuBridge.requestPermission() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD60A)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Grant Permission", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Button(
                    onClick = {
                        NetworkAutomationManager.clearLog()
                        NetworkAutomationManager.toggle(context)
                    },
                    enabled = !running,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Running automation…", color = Color.Black, fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            text = "Toggle 4G / 5G Now",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (logs.isNotEmpty()) {
                    Text(
                        text = "Automation log",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFF00E5FF)
                    )
                    Text(
                        text = logs.takeLast(14).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = Color(0xFFB0B0B0),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    )
                }
            }
        }

        // ── Script setup card: the texts the automation looks for ─────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Network Script Setup",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF00E5FF)
                )
                Text(
                    text = "Type the exact text shown in your phone's settings so the automation script knows what to click. The log above shows the visible texts when something is not found.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )

                OutlinedTextField(
                    value = simName,
                    onValueChange = { simName = it },
                    label = { Text("SIM Card Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = networkMenuName,
                    onValueChange = { networkMenuName = it },
                    label = { Text("Network Mode Menu Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OutlinedTextField(
                        value = network4gName,
                        onValueChange = { network4gName = it },
                        label = { Text("4G Option") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = network5gName,
                        onValueChange = { network5gName = it },
                        label = { Text("5G Option") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Note: without Shizuku or Accessibility the button only opens the network settings page, because Android does not allow a normal app to tap inside Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray
        )
    }
}

private fun openShizuku(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)
    if (launch != null) {
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(launch)
            return
        } catch (_: Exception) {
        }
    }
    try {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ShizukuBridge.SHIZUKU_PACKAGE}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(market)
    } catch (_: Exception) {
        try {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(web)
        } catch (_: Exception) {
        }
    }
}
