package com.example.dynamicisland

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.service.DynamicAccessibilityService
import com.example.dynamicisland.service.DynamicIslandOverlayService
import com.example.dynamicisland.ui.apps.AppMuteScreen
import com.example.dynamicisland.ui.apps.NotifAppsScreen
import com.example.dynamicisland.ui.gestures.GestureManagerScreen
import com.example.dynamicisland.ui.main.HomeDashboardScreen
import com.example.dynamicisland.ui.network.NetworkControlScreen
import com.example.dynamicisland.ui.settings.NotchSettingsScreen
import com.example.dynamicisland.ui.theme.DynamicIslandTheme
import com.example.dynamicisland.util.GestureStore
import com.example.dynamicisland.util.NotchDetector

class MainActivity : ComponentActivity() {

    private var hasOverlayPerm by mutableStateOf(false)
    private var hasNotifAccess by mutableStateOf(false)
    private var hasPostNotifPerm by mutableStateOf(true)
    private var hasUsageAccess by mutableStateOf(false)
    private var hasAccessibility by mutableStateOf(false)
    private var hasBatteryExempt by mutableStateOf(true)

    private val postNotifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPostNotifPerm = granted
        syncServiceState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IslandRepository.init(this)
        GestureStore.init(this)
        enableEdgeToEdge()
        refreshPermissions()

        setContent {
            DynamicIslandTheme(darkTheme = true) {
                DynamicIslandMainScaffold(
                    hasOverlayPerm = hasOverlayPerm,
                    hasNotifAccess = hasNotifAccess,
                    hasPostNotifPerm = hasPostNotifPerm,
                    hasUsageAccess = hasUsageAccess,
                    hasAccessibility = hasAccessibility,
                    hasBatteryExempt = hasBatteryExempt,
                    onRequestOverlay = { openOverlayPermission() },
                    onRequestNotifAccess = { openNotificationListenerSettings() },
                    onRequestPostNotif = { requestPostNotification() },
                    onRequestUsageAccess = { openUsageAccessSettings() },
                    onRequestAccessibility = { openAccessibilitySettings() },
                    onRequestBatteryExempt = { openBatteryOptimizationSettings() },
                    onToggleService = { enabled -> handleToggleService(enabled) }
                )
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        window.decorView.post {
            NotchDetector.detectFromActivity(this)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        syncServiceState()
    }

    private fun refreshPermissions() {
        hasOverlayPerm = Settings.canDrawOverlays(this)
        hasNotifAccess = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        hasPostNotifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        hasUsageAccess = checkUsageStatsPermission()
        hasAccessibility = DynamicAccessibilityService.isRunning
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        hasBatteryExempt = pm.isIgnoringBatteryOptimizations(packageName)
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun openBatteryOptimizationSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    @Suppress("DEPRECATION")
    private fun checkUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun openUsageAccessSettings() {
        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    private fun handleToggleService(enabled: Boolean) {
        if (enabled && !hasOverlayPerm) {
            openOverlayPermission()
            return
        }
        IslandRepository.updateSettings { it.copy(serviceEnabled = enabled) }
        syncServiceState()
    }

    private fun syncServiceState() {
        val enabled = IslandRepository.settings.value.serviceEnabled
        if (enabled && hasOverlayPerm) {
            DynamicIslandOverlayService.start(this)
        } else {
            DynamicIslandOverlayService.stop(this)
        }
    }

    private fun openOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun openNotificationListenerSettings() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun requestPostNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            postNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun DynamicIslandMainScaffold(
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
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF111113)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                    alwaysShowLabel = false
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.Draw, contentDescription = "Gestures") },
                    label = { Text("Gestures") },
                    alwaysShowLabel = false
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Bolt, contentDescription = "Network") },
                    label = { Text("Network") },
                    alwaysShowLabel = false
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Rounded.NotificationsActive, contentDescription = "Notify") },
                    label = { Text("Notify") },
                    alwaysShowLabel = false
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Rounded.NotificationsOff, contentDescription = "Hide") },
                    label = { Text("Hide") },
                    alwaysShowLabel = false
                )
                NavigationBarItem(
                    selected = selectedTab == 5,
                    onClick = { selectedTab = 5 },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = "Style") },
                    label = { Text("Style") },
                    alwaysShowLabel = false
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> HomeDashboardScreen(
                    hasOverlayPerm = hasOverlayPerm,
                    hasNotifAccess = hasNotifAccess,
                    hasPostNotifPerm = hasPostNotifPerm,
                    hasUsageAccess = hasUsageAccess,
                    hasAccessibility = hasAccessibility,
                    hasBatteryExempt = hasBatteryExempt,
                    onRequestOverlay = onRequestOverlay,
                    onRequestNotifAccess = onRequestNotifAccess,
                    onRequestPostNotif = onRequestPostNotif,
                    onRequestUsageAccess = onRequestUsageAccess,
                    onRequestAccessibility = onRequestAccessibility,
                    onRequestBatteryExempt = onRequestBatteryExempt,
                    onToggleService = onToggleService
                )
                1 -> GestureManagerScreen()
                2 -> NetworkControlScreen()
                3 -> NotifAppsScreen()
                4 -> AppMuteScreen()
                5 -> NotchSettingsScreen()
            }
        }
    }
}
