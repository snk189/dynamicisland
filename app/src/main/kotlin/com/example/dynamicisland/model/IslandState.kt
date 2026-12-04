package com.example.dynamicisland.model

import android.app.PendingIntent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color

enum class IslandDisplayMode {
    HIDDEN,
    IDLE_PILL,
    COMPACT,
    EXPANDED
}

enum class IslandThemeStyle(val label: String) {
    APPLE_OLED("Apple OLED Black"),
    ADAPTIVE_GLOW("Adaptive Album Glow"),
    NEON_EDGE("Neon Accent Border")
}

enum class GestureAction(val label: String) {
    OPEN_GESTURE_PAD("Open Gesture Pad"),
    TOGGLE_TORCH("Toggle Flashlight"),
    PLAY_PAUSE_MUSIC("Play / Pause Music"),
    TOGGLE_DND("Toggle Do Not Disturb"),
    OPEN_CAMERA("Open Camera"),
    START_1M_TIMER("Start 1m Timer"),
    OPEN_ACTIVE_APP("Open Active App"),
    NONE("Do Nothing")
}

enum class ActiveIslandTab {
    CALL,
    MUSIC,
    NOTIFICATION,
    TIMER,
    BATTERY,
    BLUETOOTH
}

data class NotchGeometry(
    val detected: Boolean = false,
    val centerX: Int = 540,
    val topY: Int = 18,
    val width: Int = 96,
    val height: Int = 78,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val statusBarHeight: Int = 96,
    val cutoutType: String = "Auto-detecting..."
)

data class MediaCustomAction(
    val action: String,
    val name: String,
    val icon: Bitmap? = null,
    val extras: android.os.Bundle? = null
)

data class MusicActivity(
    val packageName: String,
    val appName: String,
    val title: String,
    val artist: String,
    val albumArt: Bitmap? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val accentColor: Color = Color(0xFF1DB954),
    val customActions: List<MediaCustomAction> = emptyList(),
    val isLiked: Boolean = false,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

data class CallActivity(
    val key: String,
    val packageName: String,
    val callerName: String,
    val callerSubtext: String = "",
    val isIncoming: Boolean = false,
    val isOngoing: Boolean = false,
    val startTimeMs: Long = System.currentTimeMillis(),
    val avatar: Bitmap? = null,
    val answerIntent: PendingIntent? = null,
    val declineIntent: PendingIntent? = null,
    val muteIntent: PendingIntent? = null,
    val speakerIntent: PendingIntent? = null,
    val contentIntent: PendingIntent? = null,
    val onMuteAction: (() -> Unit)? = null,
    val onSpeakerAction: (() -> Unit)? = null
)

data class NotificationActivity(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val appIcon: Bitmap? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val hasProgress: Boolean = false,
    val progress: Int = 0,
    val maxProgress: Int = 100,
    val contentIntent: PendingIntent? = null,
    val isSimulated: Boolean = false
)

data class BatteryActivity(
    val level: Int,
    val isCharging: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class BluetoothActivity(
    val deviceName: String,
    val isConnected: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class TimerActivity(
    val label: String = "Quick Timer",
    val totalSeconds: Int = 60,
    val remainingSeconds: Int = 60,
    val isRunning: Boolean = false
)

data class IslandSettings(
    val serviceEnabled: Boolean = false,
    val alwaysShowIdlePill: Boolean = true,
    val xOffsetDp: Float = 0f,
    val yOffsetDp: Float = 0f,
    val widthScale: Float = 1.0f,
    val heightScale: Float = 1.0f,
    val themeStyle: IslandThemeStyle = IslandThemeStyle.ADAPTIVE_GLOW,
    val autoCollapseSeconds: Int = 5,
    val hapticFeedback: Boolean = true,
    val showVisualizer: Boolean = true,
    val showMusicPill: Boolean = true,
    val showCallPill: Boolean = true,
    val showNotificationPill: Boolean = false,
    val showChargingPill: Boolean = true,
    val showBluetoothPill: Boolean = true,
    val doubleTapAction: GestureAction = GestureAction.OPEN_GESTURE_PAD,
    val longPressAction: GestureAction = GestureAction.OPEN_ACTIVE_APP,
    val otaServerIp: String = "192.168.0.105",
    val autoCheckUpdates: Boolean = true,
    val mutedPackages: Set<String> = emptySet(),
    val allowedNotifPackages: Set<String> = emptySet(),
    val filterMusicByAllowedApps: Boolean = false,
    val showOnScreenOff: Boolean = true,
    val glowBorderWidthDp: Float = 3.0f,
    val showMusicGlow: Boolean = true,
    val showCallGlow: Boolean = true,
    val showBatteryGlow: Boolean = true
)

data class IslandUiState(
    val call: CallActivity? = null,
    val music: MusicActivity? = null,
    val notification: NotificationActivity? = null,
    val battery: BatteryActivity? = null,
    val bluetooth: BluetoothActivity? = null,
    val timer: TimerActivity? = null,
    val isExpanded: Boolean = false,
    val selectedTab: ActiveIslandTab? = null,
    val isFlashlightOn: Boolean = false,
    val isCallMuted: Boolean = false,
    val isCallSpeaker: Boolean = false,
    val isDndOn: Boolean = false,
    val isHiddenForForegroundApp: Boolean = false,
    val isCollapsedToPunchHole: Boolean = false,
    val isGesturePadOpen: Boolean = false,
    val interactionEpoch: Long = 0L
) {
    fun primaryTab(settings: IslandSettings): ActiveIslandTab? {
        if (selectedTab != null && isTabActive(selectedTab, settings)) return selectedTab
        if (call != null && settings.showCallPill) return ActiveIslandTab.CALL
        if (notification != null && settings.showNotificationPill) return ActiveIslandTab.NOTIFICATION
        if (bluetooth != null && settings.showBluetoothPill) return ActiveIslandTab.BLUETOOTH
        if (music != null && settings.showMusicPill) return ActiveIslandTab.MUSIC
        if (timer != null) return ActiveIslandTab.TIMER
        if (battery != null && settings.showChargingPill) return ActiveIslandTab.BATTERY
        return null
    }

    fun secondaryTab(primary: ActiveIslandTab?, settings: IslandSettings): ActiveIslandTab? {
        if (primary == null) return null
        val candidates = listOfNotNull(
            ActiveIslandTab.CALL.takeIf { call != null && settings.showCallPill },
            ActiveIslandTab.MUSIC.takeIf { music != null && settings.showMusicPill },
            ActiveIslandTab.TIMER.takeIf { timer != null },
            ActiveIslandTab.NOTIFICATION.takeIf { notification != null && settings.showNotificationPill }
        )
        return candidates.firstOrNull { it != primary }
    }

    fun isTabActive(tab: ActiveIslandTab, settings: IslandSettings): Boolean = when (tab) {
        ActiveIslandTab.CALL -> call != null && settings.showCallPill
        ActiveIslandTab.MUSIC -> music != null && settings.showMusicPill
        ActiveIslandTab.NOTIFICATION -> notification != null && settings.showNotificationPill
        ActiveIslandTab.TIMER -> timer != null
        ActiveIslandTab.BATTERY -> battery != null && settings.showChargingPill
        ActiveIslandTab.BLUETOOTH -> bluetooth != null && settings.showBluetoothPill
    }
}
