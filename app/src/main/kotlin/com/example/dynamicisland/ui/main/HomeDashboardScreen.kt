package com.example.dynamicisland.ui.main

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.util.NotchDetector
import com.example.dynamicisland.util.OtaUpdateInfo
import com.example.dynamicisland.util.WifiOtaUpdater
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeDashboardScreen(
    hasOverlayPerm: Boolean,
    hasNotifAccess: Boolean,
    hasPostNotifPerm: Boolean,
    hasUsageAccess: Boolean,
    hasAccessibility: Boolean,
    hasBatteryExempt: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestNotifAccess: () -> Unit,
    onRequestPostNotif: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestBatteryExempt: () -> Unit,
    onToggleService: (Boolean) -> Unit
) {
    val settings by IslandRepository.settings.collectAsState()
    val notch by IslandRepository.notchGeometry.collectAsState()
    val context = LocalContext.current
    val (curCode, curName) = remember { WifiOtaUpdater.getCurrentVersion(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Dynamic Island",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "v$curName ($curCode)",
                color = Color(0xFF0A84FF),
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }

        // Master Toggle Card
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (settings.serviceEnabled) Color(0xFF34C759) else Color(0xFF8E8E93))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (settings.serviceEnabled) "Island Active" else "Island Paused",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (hasOverlayPerm && hasNotifAccess) {
                            "Ready for music, calls & live notifications"
                        } else {
                            "Grant permissions below to enable"
                        },
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp
                    )
                }
                Switch(
                    checked = settings.serviceEnabled,
                    onCheckedChange = onToggleService,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF34C759)
                    )
                )
            }
        }

        // Notification Opt-In Card
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Show App Notifications",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Off by default (only Music & Calls show unless enabled)",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = settings.showNotificationPill,
                    onCheckedChange = { v ->
                        IslandRepository.updateSettings { it.copy(showNotificationPill = v) }
                    }
                )
            }
        }

        // Permissions Card
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Required Permissions",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )

                PermissionRow(
                    title = "Display Over Other Apps",
                    subtitle = "Draws the Dynamic Island over your notch",
                    granted = hasOverlayPerm,
                    onGrant = onRequestOverlay
                )

                PermissionRow(
                    title = "Notification & Media Access",
                    subtitle = "Reads music, calls & notifications",
                    granted = hasNotifAccess,
                    onGrant = onRequestNotifAccess
                )

                PermissionRow(
                    title = "Foreground Service Notification",
                    subtitle = "Keeps the overlay running reliably",
                    granted = hasPostNotifPerm,
                    onGrant = onRequestPostNotif
                )

                PermissionRow(
                    title = "Usage Access (Hide in Muted Apps)",
                    subtitle = "Hides the island when a muted app is open",
                    granted = hasUsageAccess,
                    onGrant = onRequestUsageAccess
                )

                PermissionRow(
                    title = "Above Notification Bar (Optional)",
                    subtitle = "Accessibility — leave OFF if banking apps block it",
                    granted = hasAccessibility,
                    onGrant = onRequestAccessibility
                )

                PermissionRow(
                    title = "Unrestricted Battery (Keep Alive)",
                    subtitle = "Prevents phone from killing the island in background",
                    granted = hasBatteryExempt,
                    onGrant = onRequestBatteryExempt
                )
            }
        }

        // Auto-Detected Notch Card
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = null,
                            tint = Color(0xFF0A84FF)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Notch Auto-Detection",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            (context as? Activity)?.let { NotchDetector.detectFromActivity(it) }
                                ?: NotchDetector.detectFromContext(context)
                        }
                    ) {
                        Text("Re-detect", fontSize = 12.sp)
                    }
                }
                Text(
                    text = "Type: ${notch.cutoutType}",
                    color = Color(0xFF0A84FF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Position: centerX=${notch.centerX}px, topY=${notch.topY}px (${notch.width}×${notch.height}px)",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )
            }
        }

        // Live Test Playground
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Live Test Playground",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
                Text(
                    text = "Preview Apple-style animations & interactions right on your notch",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TestChip("Music", Icons.Rounded.MusicNote) { IslandRepository.simulateMusic() }
                    TestChip("Call", Icons.Rounded.Call) { IslandRepository.simulateCall(true) }
                    TestChip("Message", Icons.Rounded.Notifications) { IslandRepository.simulateNotification() }
                    TestChip("Charging", Icons.Rounded.BatteryChargingFull) { IslandRepository.showBattery(88, true) }
                    TestChip("1m Timer", Icons.Rounded.Timer) { IslandRepository.startQuickTimer(60, "Quick Timer") }
                    TestChip("Clear", Icons.Rounded.ClearAll) { IslandRepository.clearAll() }
                }
            }
        }

        WifiOtaUpdateCard()

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun WifiOtaUpdateCard() {
    val context = LocalContext.current
    val settings by IslandRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    val phoneIp = remember { WifiOtaUpdater.getPhoneWifiIp() ?: "Not on Wi-Fi" }
    val (curCode, curName) = remember { WifiOtaUpdater.getCurrentVersion(context) }

    var serverIpInput by remember(settings.otaServerIp) { mutableStateOf(settings.otaServerIp) }
    var statusText by remember { mutableStateOf("Installed: v$curName (build $curCode)") }
    var updateInfo by remember { mutableStateOf<OtaUpdateInfo?>(null) }
    var isChecking by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    fun runCheck(autoInstallIfNewer: Boolean = false) {
        if (isChecking || isDownloading) return
        scope.launch {
            isChecking = true
            statusText = "Checking laptop over Wi-Fi..."
            IslandRepository.updateSettings { it.copy(otaServerIp = serverIpInput.trim()) }
            val res = WifiOtaUpdater.checkForUpdate(context, serverIpInput.trim())
            isChecking = false
            res.onSuccess { info ->
                updateInfo = info
                serverIpInput = info.serverIp
                if (info.hasUpdate) {
                    statusText = "Update available: v${info.remoteVersionName} (build ${info.remoteVersionCode})"
                    if (autoInstallIfNewer) {
                        isDownloading = true
                        downloadProgress = 0f
                        val dl = WifiOtaUpdater.downloadAndInstall(context, info.serverIp) { p ->
                            downloadProgress = p
                        }
                        isDownloading = false
                        dl.onFailure { err -> statusText = "Install error: ${err.message}" }
                    }
                } else {
                    statusText = "Up to date (v${info.currentVersionName} • build ${info.currentVersionCode}) via ${info.serverIp}"
                }
            }.onFailure { err ->
                statusText = err.message ?: "Server not reachable"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (settings.autoCheckUpdates) {
            runCheck(autoInstallIfNewer = false)
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = Color(0xFF34C759))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Wi-Fi Auto-Update",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }
            val latestLabel = when {
                updateInfo != null -> "v${updateInfo!!.remoteVersionName} (build ${updateInfo!!.remoteVersionCode})"
                isChecking -> "Checking..."
                else -> "Unavailable"
            }
            Text(
                text = "Installed: v$curName (build $curCode)  •  Latest: $latestLabel",
                color = if (updateInfo?.hasUpdate == true) Color(0xFF34C759) else Color.White.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Phone Wi-Fi IP: $phoneIp",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp
            )
            OutlinedTextField(
                value = serverIpInput,
                onValueChange = { serverIpInput = it },
                label = { Text("Laptop IP (auto-scans if unreachable)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = statusText,
                color = if (updateInfo?.hasUpdate == true) Color(0xFF34C759) else Color.White.copy(alpha = 0.75f),
                fontSize = 12.sp
            )
            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { downloadProgress },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { runCheck(autoInstallIfNewer = false) },
                    enabled = !isChecking && !isDownloading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isChecking) "Scanning..." else "Check Wi-Fi")
                }
                val canPull = updateInfo == null || updateInfo?.hasUpdate == true
                Button(
                    onClick = {
                        val info = updateInfo
                        if (info != null && info.hasUpdate) {
                            scope.launch {
                                isDownloading = true
                                downloadProgress = 0f
                                val dl = WifiOtaUpdater.downloadAndInstall(context, info.serverIp) { p ->
                                    downloadProgress = p
                                }
                                isDownloading = false
                                dl.onFailure { err -> statusText = "Install error: ${err.message}" }
                            }
                        } else if (info == null) {
                            runCheck(autoInstallIfNewer = true)
                        }
                    },
                    enabled = !isChecking && !isDownloading && canPull,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (updateInfo?.hasUpdate == true) Color(0xFF34C759) else Color(0xFF2C2C2E),
                        disabledContainerColor = Color(0xFF232326),
                        disabledContentColor = Color.White.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            isDownloading -> "Downloading..."
                            updateInfo != null && !updateInfo!!.hasUpdate -> "Up to Date"
                            updateInfo?.hasUpdate == true -> "Pull v${updateInfo!!.remoteVersionName}"
                            else -> "Check & Pull"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) Color(0xFF34C759) else Color(0xFFFF9F0A),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }
        if (!granted) {
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onGrant,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF))
            ) {
                Text("Grant", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TestChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp)
    }
}
