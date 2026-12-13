package com.example.dynamicisland.data

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.compose.ui.graphics.Color
import com.example.dynamicisland.model.ActiveIslandTab
import com.example.dynamicisland.model.BatteryActivity
import com.example.dynamicisland.model.BluetoothActivity
import com.example.dynamicisland.model.CallActivity
import com.example.dynamicisland.model.GestureAction
import com.example.dynamicisland.model.IslandSettings
import com.example.dynamicisland.model.IslandThemeStyle
import com.example.dynamicisland.model.IslandUiState
import com.example.dynamicisland.model.MusicActivity
import com.example.dynamicisland.model.NotchGeometry
import com.example.dynamicisland.model.NotificationActivity
import com.example.dynamicisland.model.TimerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object IslandRepository {
    private const val PREFS_NAME = "dynamic_island_prefs"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prefs: SharedPreferences? = null
    private var timerJob: Job? = null
    private var transientJob: Job? = null
    private var pausedMusicJob: Job? = null

    private val _settings = MutableStateFlow(IslandSettings())
    val settings: StateFlow<IslandSettings> = _settings.asStateFlow()

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    private val _notchGeometry = MutableStateFlow(NotchGeometry())
    val notchGeometry: StateFlow<NotchGeometry> = _notchGeometry.asStateFlow()

    var onMediaPlayPause: (() -> Unit)? = null
    var onMediaNext: (() -> Unit)? = null
    var onMediaPrevious: (() -> Unit)? = null
    var onMediaSeekTo: ((Long) -> Unit)? = null
    var onMediaCustomAction: ((String, android.os.Bundle?) -> Unit)? = null
    var onMediaToggleLike: ((Boolean) -> Unit)? = null
    var onOpenApp: ((String) -> Unit)? = null

    fun init(context: Context) {
        if (prefs != null) return
        val appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        loadFromPrefs()
    }

    private fun loadFromPrefs() {
        val p = prefs ?: return
        val themeName = p.getString("theme_style", IslandThemeStyle.ADAPTIVE_GLOW.name)
        val theme = IslandThemeStyle.entries.firstOrNull { it.name == themeName }
            ?: IslandThemeStyle.ADAPTIVE_GLOW
        val doubleTapName = p.getString("double_tap_action", GestureAction.OPEN_GESTURE_PAD.name)
        val doubleTap = GestureAction.entries.firstOrNull { it.name == doubleTapName }
            ?: GestureAction.OPEN_GESTURE_PAD
        val longPressName = p.getString("long_press_action", GestureAction.OPEN_ACTIVE_APP.name)
        val longPress = GestureAction.entries.firstOrNull { it.name == longPressName }
            ?: GestureAction.OPEN_ACTIVE_APP

        _settings.value = IslandSettings(
            serviceEnabled = p.getBoolean("service_enabled", false),
            alwaysShowIdlePill = p.getBoolean("always_show_idle_pill", true),
            xOffsetDp = p.getFloat("x_offset_dp", 0f),
            yOffsetDp = p.getFloat("y_offset_dp", 0f),
            widthScale = p.getFloat("width_scale", 1.0f),
            heightScale = p.getFloat("height_scale", 1.0f),
            themeStyle = theme,
            autoCollapseSeconds = p.getInt("auto_collapse_seconds", 6),
            hapticFeedback = p.getBoolean("haptic_feedback", true),
            showVisualizer = p.getBoolean("show_visualizer", true),
            showMusicPill = p.getBoolean("show_music_pill", true),
            showCallPill = p.getBoolean("show_call_pill", true),
            showNotificationPill = p.getBoolean("show_notification_pill", false),
            showChargingPill = p.getBoolean("show_charging_pill", true),
            showBluetoothPill = p.getBoolean("show_bluetooth_pill", true),
            doubleTapAction = doubleTap,
            longPressAction = longPress,
            otaServerIp = p.getString("ota_server_ip", "192.168.0.105") ?: "192.168.0.105",
            autoCheckUpdates = p.getBoolean("auto_check_updates", true),
            mutedPackages = p.getStringSet("muted_packages", emptySet())?.toSet() ?: emptySet(),
            allowedNotifPackages = p.getStringSet("allowed_notif_packages", emptySet())?.toSet() ?: emptySet(),
            filterMusicByAllowedApps = p.getBoolean("filter_music_by_allowed", false),
            showOnScreenOff = p.getBoolean("show_on_screen_off", true),
            glowBorderWidthDp = p.getFloat("glow_border_width_dp", 3.0f),
            showMusicGlow = p.getBoolean("show_music_glow", true),
            showCallGlow = p.getBoolean("show_call_glow", true),
            showBatteryGlow = p.getBoolean("show_battery_glow", true)
        )

        if (p.contains("notch_center_x")) {
            _notchGeometry.value = NotchGeometry(
                detected = p.getBoolean("notch_detected", false),
                centerX = p.getInt("notch_center_x", 540),
                topY = p.getInt("notch_top_y", 18),
                width = p.getInt("notch_width", 96),
                height = p.getInt("notch_height", 78),
                screenWidth = p.getInt("notch_screen_w", 1080),
                screenHeight = p.getInt("notch_screen_h", 2400),
                statusBarHeight = p.getInt("notch_status_h", 96),
                cutoutType = p.getString("notch_type", "Auto-detected") ?: "Auto-detected"
            )
        }
    }

    fun updateSettings(transform: (IslandSettings) -> IslandSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs?.edit()?.apply {
            putBoolean("service_enabled", updated.serviceEnabled)
            putBoolean("always_show_idle_pill", updated.alwaysShowIdlePill)
            putFloat("x_offset_dp", updated.xOffsetDp)
            putFloat("y_offset_dp", updated.yOffsetDp)
            putFloat("width_scale", updated.widthScale)
            putFloat("height_scale", updated.heightScale)
            putString("theme_style", updated.themeStyle.name)
            putInt("auto_collapse_seconds", updated.autoCollapseSeconds)
            putBoolean("haptic_feedback", updated.hapticFeedback)
            putBoolean("show_visualizer", updated.showVisualizer)
            putBoolean("show_music_pill", updated.showMusicPill)
            putBoolean("show_call_pill", updated.showCallPill)
            putBoolean("show_notification_pill", updated.showNotificationPill)
            putBoolean("show_charging_pill", updated.showChargingPill)
            putBoolean("show_bluetooth_pill", updated.showBluetoothPill)
            putString("double_tap_action", updated.doubleTapAction.name)
            putString("long_press_action", updated.longPressAction.name)
            putString("ota_server_ip", updated.otaServerIp)
            putBoolean("auto_check_updates", updated.autoCheckUpdates)
            putStringSet("muted_packages", updated.mutedPackages)
            putStringSet("allowed_notif_packages", updated.allowedNotifPackages)
            putBoolean("filter_music_by_allowed", updated.filterMusicByAllowedApps)
            putBoolean("show_on_screen_off", updated.showOnScreenOff)
            putFloat("glow_border_width_dp", updated.glowBorderWidthDp)
            putBoolean("show_music_glow", updated.showMusicGlow)
            putBoolean("show_call_glow", updated.showCallGlow)
            putBoolean("show_battery_glow", updated.showBatteryGlow)
            apply()
        }
    }

    fun updateNotchGeometry(geometry: NotchGeometry) {
        _notchGeometry.value = geometry
        prefs?.edit()?.apply {
            putBoolean("notch_detected", geometry.detected)
            putInt("notch_center_x", geometry.centerX)
            putInt("notch_top_y", geometry.topY)
            putInt("notch_width", geometry.width)
            putInt("notch_height", geometry.height)
            putInt("notch_screen_w", geometry.screenWidth)
            putInt("notch_screen_h", geometry.screenHeight)
            putInt("notch_status_h", geometry.statusBarHeight)
            putString("notch_type", geometry.cutoutType)
            apply()
        }
    }

    fun isAppMuted(packageName: String): Boolean {
        return _settings.value.mutedPackages.contains(packageName)
    }

    fun isNotifAllowed(packageName: String): Boolean {
        return _settings.value.allowedNotifPackages.contains(packageName)
    }

    fun toggleNotifAllowed(packageName: String) {
        val current = _settings.value.allowedNotifPackages
        val next = if (current.contains(packageName)) current - packageName else current + packageName
        updateSettings { it.copy(allowedNotifPackages = next) }
    }

    fun bumpInteraction() {
        _uiState.update { it.copy(interactionEpoch = System.currentTimeMillis()) }
    }

    fun toggleMuteApp(packageName: String) {
        val current = _settings.value.mutedPackages
        val next = if (current.contains(packageName)) {
            current - packageName
        } else {
            current + packageName
        }
        updateSettings { it.copy(mutedPackages = next) }
        if (next.contains(packageName)) {
            clearPackageActivities(packageName)
        }
    }

    fun muteApp(packageName: String) {
        if (packageName.isBlank()) return
        updateSettings { it.copy(mutedPackages = it.mutedPackages + packageName) }
        clearPackageActivities(packageName)
    }

    private fun clearPackageActivities(packageName: String) {
        _uiState.update { state ->
            state.copy(
                music = state.music?.takeUnless { it.packageName == packageName },
                notification = state.notification?.takeUnless { it.packageName == packageName },
                call = state.call?.takeUnless { it.packageName == packageName },
                isExpanded = false
            )
        }
    }

    fun updateMusic(music: MusicActivity?) {
        if (music != null && isAppMuted(music.packageName)) return
        pausedMusicJob?.cancel()
        val prevMusic = _uiState.value.music
        val isNewTrack = prevMusic == null || prevMusic.title != music?.title || prevMusic.isPlaying != music.isPlaying
        _uiState.update {
            it.copy(
                music = music,
                isCollapsedToPunchHole = if (isNewTrack && music != null) false else it.isCollapsedToPunchHole
            )
        }
        if (music != null && !music.isPlaying) {
            pausedMusicJob = scope.launch {
                delay(10_000L)
                _uiState.update { state ->
                    if (state.music?.isPlaying == false && !state.isExpanded) {
                        state.copy(music = null, selectedTab = null, isCollapsedToPunchHole = true)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun setCollapsedToPunchHole(collapsed: Boolean) {
        _uiState.update {
            it.copy(
                isCollapsedToPunchHole = collapsed,
                isExpanded = if (collapsed) false else it.isExpanded
            )
        }
    }

    fun openFromPunchHole() {
        _uiState.update {
            it.copy(
                isCollapsedToPunchHole = false,
                isExpanded = true
            )
        }
    }

    fun setHiddenForForegroundApp(hidden: Boolean) {
        if (_uiState.value.isHiddenForForegroundApp != hidden) {
            _uiState.update {
                it.copy(
                    isHiddenForForegroundApp = hidden,
                    isExpanded = if (hidden) false else it.isExpanded
                )
            }
        }
    }

    fun seekMusicLocally(positionMs: Long) {
        _uiState.update { state ->
            val m = state.music ?: return@update state
            state.copy(music = m.copy(positionMs = positionMs.coerceIn(0L, m.durationMs.coerceAtLeast(1L))))
        }
        onMediaSeekTo?.invoke(positionMs)
    }

    fun toggleMusicLikeLocally() {
        val current = _uiState.value.music ?: return
        val next = !current.isLiked
        _uiState.update { it.copy(music = current.copy(isLiked = next)) }
        onMediaToggleLike?.invoke(next)
    }

    fun updateCall(call: CallActivity?) {
        if (call != null && isAppMuted(call.packageName)) return
        _uiState.update { state ->
            if (call == null) {
                return@update state.copy(call = null, isCallMuted = false, isCallSpeaker = false)
            }
            val existing = state.call
            val preservedStartTime = when {
                existing != null && (existing.key == call.key || existing.key == "phone_state_call") && existing.isOngoing && call.isOngoing ->
                    existing.startTimeMs
                existing != null && existing.key == call.key && existing.isIncoming && call.isIncoming ->
                    existing.startTimeMs
                else -> call.startTimeMs
            }
            state.copy(
                call = call.copy(startTimeMs = preservedStartTime),
                selectedTab = ActiveIslandTab.CALL,
                isCollapsedToPunchHole = false,
                isExpanded = if (call.isIncoming) true else state.isExpanded
            )
        }
    }

    fun updateNotification(notification: NotificationActivity?) {
        if (notification != null && isAppMuted(notification.packageName)) return
        _uiState.update {
            it.copy(
                notification = notification,
                isCollapsedToPunchHole = if (notification != null) false else it.isCollapsedToPunchHole,
                selectedTab = if (notification != null) ActiveIslandTab.NOTIFICATION else it.selectedTab
            )
        }
        if (notification != null && !notification.hasProgress) {
            scheduleTransientDismiss(ActiveIslandTab.NOTIFICATION, 7500L)
        }
    }

    fun removeNotificationByKey(key: String) {
        _uiState.update { state ->
            val nextNotif = state.notification?.takeUnless { it.key == key }
            val nextCall = state.call?.takeUnless { it.key == key }
            state.copy(notification = nextNotif, call = nextCall)
        }
    }

    fun showBattery(level: Int, isCharging: Boolean) {
        if (!isCharging || !_settings.value.showChargingPill) {
            _uiState.update { state ->
                state.copy(
                    battery = null,
                    selectedTab = if (state.selectedTab == ActiveIslandTab.BATTERY) null else state.selectedTab
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                battery = BatteryActivity(level = level, isCharging = true)
            )
        }
    }

    fun showBluetooth(deviceName: String, isConnected: Boolean) {
        if (!_settings.value.showBluetoothPill) return
        _uiState.update {
            it.copy(
                bluetooth = BluetoothActivity(deviceName = deviceName, isConnected = isConnected),
                selectedTab = ActiveIslandTab.BLUETOOTH
            )
        }
        scheduleTransientDismiss(ActiveIslandTab.BLUETOOTH, 4500L)
    }

    private fun scheduleTransientDismiss(tab: ActiveIslandTab, delayMs: Long) {
        transientJob?.cancel()
        transientJob = scope.launch {
            delay(delayMs)
            _uiState.update { state ->
                if (state.isExpanded) return@update state
                when (tab) {
                    ActiveIslandTab.NOTIFICATION -> state.copy(
                        notification = null,
                        selectedTab = if (state.selectedTab == tab) null else state.selectedTab
                    )
                    ActiveIslandTab.BATTERY -> state.copy(
                        battery = null,
                        selectedTab = if (state.selectedTab == tab) null else state.selectedTab
                    )
                    ActiveIslandTab.BLUETOOTH -> state.copy(
                        bluetooth = null,
                        selectedTab = if (state.selectedTab == tab) null else state.selectedTab
                    )
                    else -> state
                }
            }
        }
    }

    fun setExpanded(expanded: Boolean) {
        _uiState.update { it.copy(isExpanded = expanded) }
    }

    fun cycleActiveTab(direction: Int = 1) {
        val s = _settings.value
        val state = _uiState.value
        val active = ActiveIslandTab.entries.filter { state.isTabActive(it, s) }
        if (active.size <= 1) return
        val current = state.primaryTab(s) ?: active.first()
        val idx = active.indexOf(current)
        val nextIdx = (idx + direction + active.size) % active.size
        _uiState.update { it.copy(selectedTab = active[nextIdx]) }
    }

    fun dismissCurrentActivity() {
        val s = _settings.value
        _uiState.update { state ->
            when (state.primaryTab(s)) {
                ActiveIslandTab.NOTIFICATION -> state.copy(notification = null, isExpanded = false, selectedTab = null)
                ActiveIslandTab.BATTERY -> state.copy(battery = null, isExpanded = false, selectedTab = null)
                ActiveIslandTab.BLUETOOTH -> state.copy(bluetooth = null, isExpanded = false, selectedTab = null)
                ActiveIslandTab.TIMER -> {
                    timerJob?.cancel()
                    state.copy(timer = null, isExpanded = false, selectedTab = null)
                }
                ActiveIslandTab.CALL -> state.copy(call = null, isExpanded = false, selectedTab = null)
                ActiveIslandTab.MUSIC -> state.copy(music = null, isExpanded = false, selectedTab = null)
                null -> state.copy(isExpanded = false)
            }
        }
    }

    fun startQuickTimer(seconds: Int, label: String = "Quick Timer") {
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                timer = TimerActivity(
                    label = label,
                    totalSeconds = seconds,
                    remainingSeconds = seconds,
                    isRunning = true
                ),
                selectedTab = ActiveIslandTab.TIMER
            )
        }
        timerJob = scope.launch {
            while (true) {
                delay(1000L)
                val current = _uiState.value.timer ?: break
                if (!current.isRunning) continue
                if (current.remainingSeconds <= 1) {
                    _uiState.update { state ->
                        state.copy(
                            timer = null,
                            notification = NotificationActivity(
                                key = "timer_done_${System.currentTimeMillis()}",
                                packageName = "com.example.dynamicisland",
                                appName = "Dynamic Island",
                                title = "$label Finished",
                                text = "Your countdown has completed.",
                                isSimulated = true
                            ),
                            selectedTab = ActiveIslandTab.NOTIFICATION
                        )
                    }
                    break
                } else {
                    _uiState.update { state ->
                        state.copy(timer = current.copy(remainingSeconds = current.remainingSeconds - 1))
                    }
                }
            }
        }
    }

    fun toggleTimerPause() {
        _uiState.update { state ->
            val t = state.timer ?: return@update state
            state.copy(timer = t.copy(isRunning = !t.isRunning))
        }
    }

    fun addTimerSeconds(extraSeconds: Int) {
        _uiState.update { state ->
            val t = state.timer ?: return@update state
            val newRemaining = (t.remainingSeconds + extraSeconds).coerceAtLeast(1)
            val newTotal = maxOf(t.totalSeconds, newRemaining)
            state.copy(timer = t.copy(remainingSeconds = newRemaining, totalSeconds = newTotal))
        }
    }

    fun resetTimer() {
        _uiState.update { state ->
            val t = state.timer ?: return@update state
            state.copy(timer = t.copy(remainingSeconds = t.totalSeconds, isRunning = false))
        }
    }

    fun cancelTimer() {
        timerJob?.cancel()
        _uiState.update { it.copy(timer = null, selectedTab = null) }
    }

    fun toggleFlashlight(context: Context) {
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            val next = !_uiState.value.isFlashlightOn
            cm.setTorchMode(cameraId, next)
            _uiState.update { it.copy(isFlashlightOn = next) }
        } catch (_: Exception) {
        }
    }

    fun toggleCallMute(context: Context, call: CallActivity? = null) {
        val next = !_uiState.value.isCallMuted
        _uiState.update { it.copy(isCallMuted = next) }
        val sentIntent = try {
            val intent = call?.muteIntent
            if (intent != null) {
                intent.send()
                true
            } else if (call?.onMuteAction != null) {
                call.onMuteAction.invoke()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
        if (!sentIntent) {
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.isMicrophoneMute = next
            } catch (_: Exception) {
            }
        }
    }

    @Suppress("DEPRECATION")
    fun toggleCallSpeaker(context: Context, call: CallActivity? = null) {
        val next = !_uiState.value.isCallSpeaker
        _uiState.update { it.copy(isCallSpeaker = next) }
        val sentIntent = try {
            val intent = call?.speakerIntent
            if (intent != null) {
                intent.send()
                true
            } else if (call?.onSpeakerAction != null) {
                call.onSpeakerAction.invoke()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
        if (!sentIntent) {
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    if (next) {
                        val speaker = am.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        val ok = speaker != null && am.setCommunicationDevice(speaker)
                        if (!ok) {
                            am.isSpeakerphoneOn = true
                        }
                    } else {
                        am.clearCommunicationDevice()
                        am.isSpeakerphoneOn = false
                    }
                } else {
                    am.isSpeakerphoneOn = next
                }
            } catch (_: Exception) {
            }
        }
    }

    @Suppress("DEPRECATION")
    fun syncCallAudioState(context: Context) {
        if (_uiState.value.call == null) return
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val muted = am.isMicrophoneMute
            val speaker = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                am.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || am.isSpeakerphoneOn
            } else {
                am.isSpeakerphoneOn
            }
            _uiState.update { state ->
                if (state.isCallMuted == muted && state.isCallSpeaker == speaker) state
                else state.copy(isCallMuted = muted, isCallSpeaker = speaker)
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    fun endCall(context: Context, call: CallActivity) {
        try {
            call.declineIntent?.send()
        } catch (_: Exception) {
        }
        try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            tm.endCall()
        } catch (_: Exception) {
        }
        _uiState.update { it.copy(call = null, isExpanded = false, isCallMuted = false, isCallSpeaker = false) }
    }

    fun toggleDnd(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.isNotificationPolicyAccessGranted) {
                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            }
            val currentlyOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            val nextFilter = if (currentlyOn) {
                NotificationManager.INTERRUPTION_FILTER_ALL
            } else {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            }
            nm.setInterruptionFilter(nextFilter)
            _uiState.update { it.copy(isDndOn = !currentlyOn) }
        } catch (_: Exception) {
        }
    }

    fun adjustMediaVolume(context: Context, raise: Boolean) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val dir = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        } catch (_: Exception) {
        }
    }

    fun getMasterVolumeFraction(context: Context): Float {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_RING)
            (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
        } catch (_: Exception) {
            0.5f
        }
    }

    fun setMasterVolumeFraction(context: Context, fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            // Ringtone & Alarm follow the slider; Music & Notification stay muted/down
            for (stream in intArrayOf(AudioManager.STREAM_RING, AudioManager.STREAM_ALARM)) {
                try {
                    val max = am.getStreamMaxVolume(stream)
                    val target = if (f <= 0.02f) 0 else (f * max).toInt().coerceIn(0, max)
                    am.setStreamVolume(stream, target, 0)
                } catch (_: Exception) {
                }
            }
            for (stream in intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION)) {
                try {
                    am.setStreamVolume(stream, 0, 0)
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    fun setGesturePadOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isGesturePadOpen = open,
                isExpanded = if (open) false else it.isExpanded
            )
        }
    }

    fun executeGestureAction(context: Context, action: GestureAction) {
        when (action) {
            GestureAction.OPEN_GESTURE_PAD -> setGesturePadOpen(true)
            GestureAction.TOGGLE_TORCH -> toggleFlashlight(context)
            GestureAction.PLAY_PAUSE_MUSIC -> onMediaPlayPause?.invoke()
            GestureAction.TOGGLE_DND -> toggleDnd(context)
            GestureAction.OPEN_CAMERA -> {
                try {
                    val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            GestureAction.START_1M_TIMER -> startQuickTimer(60, "Quick Timer")
            GestureAction.OPEN_ACTIVE_APP -> {
                val state = _uiState.value
                val pkg = when (state.primaryTab(_settings.value)) {
                    ActiveIslandTab.CALL -> state.call?.packageName
                    ActiveIslandTab.MUSIC -> state.music?.packageName
                    ActiveIslandTab.NOTIFICATION -> state.notification?.packageName
                    else -> null
                }
                if (pkg != null) {
                    onOpenApp?.invoke(pkg)
                }
            }
            GestureAction.NONE -> Unit
        }
    }

    // --- Live Playground Simulation Helpers ---
    fun simulateMusic() {
        updateMusic(
            MusicActivity(
                packageName = "com.spotify.music",
                appName = "Spotify",
                title = "Starboy (feat. Daft Punk)",
                artist = "The Weeknd",
                isPlaying = true,
                durationMs = 230_000L,
                positionMs = 84_000L,
                accentColor = Color(0xFFE53935)
            )
        )
        _uiState.update { it.copy(selectedTab = ActiveIslandTab.MUSIC) }
    }

    fun simulateCall(incoming: Boolean = true) {
        updateCall(
            CallActivity(
                key = "sim_call",
                packageName = "com.google.android.dialer",
                callerName = "Alex Mercer",
                callerSubtext = if (incoming) "Mobile • Incoming Call" else "Mobile • HD Voice",
                isIncoming = incoming,
                isOngoing = !incoming
            )
        )
    }

    fun simulateNotification() {
        updateNotification(
            NotificationActivity(
                key = "sim_notif_${System.currentTimeMillis()}",
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                title = "Maya Lin",
                text = "Hey! Are we still meeting at 7 PM tonight?",
                isSimulated = true
            )
        )
    }

    fun clearAll() {
        timerJob?.cancel()
        transientJob?.cancel()
        _uiState.value = IslandUiState()
    }

    fun extractAccentColor(bitmap: Bitmap?): Color {
        if (bitmap == null || bitmap.isRecycled) return Color(0xFF1DB954)
        return try {
            val scaled = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L
            for (x in 0 until scaled.width) {
                for (y in 0 until scaled.height) {
                    val px = scaled.getPixel(x, y)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    if (r + g + b in 90..690) {
                        rSum += r
                        gSum += g
                        bSum += b
                        count++
                    }
                }
            }
            if (scaled != bitmap) scaled.recycle()
            if (count == 0L) Color(0xFF1DB954)
            else Color(
                red = (rSum / count).toInt().coerceIn(40, 255),
                green = (gSum / count).toInt().coerceIn(40, 255),
                blue = (bSum / count).toInt().coerceIn(40, 255)
            )
        } catch (_: Exception) {
            Color(0xFF1DB954)
        }
    }
}
