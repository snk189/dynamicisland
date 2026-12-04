package com.example.dynamicisland.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.dynamicisland.AodPillActivity
import com.example.dynamicisland.MainActivity
import com.example.dynamicisland.R
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.model.CallActivity
import com.example.dynamicisland.ui.island.DynamicIslandOverlay
import com.example.dynamicisland.util.GestureStore
import com.example.dynamicisland.util.NotchDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DynamicIslandOverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "dynamic_island_service"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, DynamicIslandOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DynamicIslandOverlayService::class.java))
        }
    }

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> {
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                    val isCharging = plugged > 0 ||
                        status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL && plugged > 0
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = if (level >= 0) (level * 100 / scale) else {
                        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                        bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    }
                    IslandRepository.showBattery(pct.coerceIn(0, 100), isCharging)
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val name = try {
                        device?.name ?: "Bluetooth Audio"
                    } catch (_: SecurityException) {
                        "Bluetooth Device"
                    }
                    IslandRepository.showBluetooth(name, true)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    val s = IslandRepository.settings.value
                    val st = IslandRepository.uiState.value
                    val shouldShowAod = s.showOnScreenOff &&
                        s.serviceEnabled &&
                        (st.battery?.isCharging == true || (st.battery?.level ?: 100) < 20 || st.timer != null || st.music?.isPlaying == true || st.call != null)
                    if (shouldShowAod) {
                        try {
                            val aodIntent = Intent(context, AodPillActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(aodIntent)
                        } catch (_: Exception) {
                        }
                    }
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    val curCall = IslandRepository.uiState.value.call
                    when (stateStr) {
                        TelephonyManager.EXTRA_STATE_RINGING -> {
                            if (curCall == null) {
                                IslandRepository.updateCall(
                                    CallActivity(
                                        key = "phone_state_call",
                                        packageName = "com.android.dialer",
                                        callerName = "Incoming Call",
                                        callerSubtext = "Ringing",
                                        isIncoming = true,
                                        isOngoing = false
                                    )
                                )
                            }
                        }
                        TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                            if (curCall == null || curCall.isIncoming) {
                                IslandRepository.updateCall(
                                    CallActivity(
                                        key = curCall?.key ?: "phone_state_call",
                                        packageName = curCall?.packageName ?: "com.android.dialer",
                                        callerName = curCall?.callerName ?: "Active Call",
                                        callerSubtext = "Ongoing Call",
                                        isIncoming = false,
                                        isOngoing = true
                                    )
                                )
                            }
                        }
                        TelephonyManager.EXTRA_STATE_IDLE -> {
                            IslandRepository.updateCall(null)
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        IslandRepository.init(this)
        GestureStore.init(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForeground(NOTIF_ID, buildServiceNotification())

        if (!Settings.canDrawOverlays(this)) {
            IslandRepository.updateSettings { it.copy(serviceEnabled = false) }
            stopSelf()
            return
        }

        if (!IslandRepository.notchGeometry.value.detected) {
            NotchDetector.detectFromContext(this)
        }

        setupOverlayView()
        registerSystemEvents()
        observePositionChanges()
        observeForegroundMutedApps()
    }

    private fun observeForegroundMutedApps() {
        serviceScope.launch {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return@launch
            var lastForegroundPkg: String? = null
            while (isActive) {
                val muted = IslandRepository.settings.value.mutedPackages
                var isMutedFg = false
                if (muted.isNotEmpty()) {
                    try {
                        val now = System.currentTimeMillis()
                        val events = usm.queryEvents(now - 5000L, now)
                        val event = UsageEvents.Event()
                        while (events.hasNextEvent()) {
                            events.getNextEvent(event)
                            @Suppress("DEPRECATION")
                            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                            ) {
                                lastForegroundPkg = event.packageName
                            }
                        }
                        isMutedFg = lastForegroundPkg != null && muted.contains(lastForegroundPkg)
                    } catch (_: Exception) {
                    }
                }
                val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val shouldHide = isLandscape || DynamicAccessibilityService.isRunning || isMutedFg
                IslandRepository.setHiddenForForegroundApp(isMutedFg)
                if (shouldHide) {
                    if (composeView != null) {
                        try {
                            windowManager.removeView(composeView)
                        } catch (_: Exception) {
                        }
                        composeView = null
                    }
                } else if (composeView == null && Settings.canDrawOverlays(this@DynamicIslandOverlayService)) {
                    setupOverlayView()
                }
                if (IslandRepository.uiState.value.call != null) {
                    IslandRepository.syncCallAudioState(this@DynamicIslandOverlayService)
                }
                delay(700L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (composeView == null && !DynamicAccessibilityService.isRunning) {
            setupOverlayView()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (IslandRepository.settings.value.serviceEnabled && Settings.canDrawOverlays(this)) {
            val restartIntent = Intent(applicationContext, DynamicIslandOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                applicationContext.startForegroundService(restartIntent)
            } else {
                applicationContext.startService(restartIntent)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupOverlayView() {
        val owner = OverlayLifecycleOwner().apply {
            performCreate()
            performResume()
        }
        lifecycleOwner = owner

        val notch = IslandRepository.notchGeometry.value
        val settings = IslandRepository.settings.value
        val density = resources.displayMetrics.density

        val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = (notch.centerX - notch.screenWidth / 2) + (settings.xOffsetDp * density).toInt()
            y = notch.topY + (settings.yOffsetDp * density).toInt()
            layoutInDisplayCutoutMode = cutoutMode
        }
        layoutParams = params

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    IslandRepository.setExpanded(false)
                }
                false
            }
            setContent {
                DynamicIslandOverlay()
            }
        }
        composeView = view

        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun observePositionChanges() {
        serviceScope.launch {
            combine(
                IslandRepository.notchGeometry,
                IslandRepository.settings,
                IslandRepository.uiState
            ) { notch, settings, uiState -> Triple(notch, settings, uiState) }
                .collect { (notch, settings, uiState) ->
                    val view = composeView ?: return@collect
                    val params = layoutParams ?: return@collect
                    if (uiState.isGesturePadOpen) {
                        if (params.width != WindowManager.LayoutParams.MATCH_PARENT) {
                            params.width = WindowManager.LayoutParams.MATCH_PARENT
                            params.height = WindowManager.LayoutParams.MATCH_PARENT
                            params.x = 0
                            params.y = 0
                            try {
                                windowManager.updateViewLayout(view, params)
                            } catch (_: Exception) {
                            }
                        }
                    } else {
                        val density = resources.displayMetrics.density
                        val newX = (notch.centerX - notch.screenWidth / 2) + (settings.xOffsetDp * density).toInt()
                        val newY = (notch.topY + (settings.yOffsetDp * density).toInt() - 2).coerceAtLeast(0)
                        if (params.width != WindowManager.LayoutParams.WRAP_CONTENT || params.x != newX || params.y != newY) {
                            params.width = WindowManager.LayoutParams.WRAP_CONTENT
                            params.height = WindowManager.LayoutParams.WRAP_CONTENT
                            params.x = newX
                            params.y = newY
                            try {
                                windowManager.updateViewLayout(view, params)
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
        }
    }

    private fun registerSystemEvents() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
        }
        val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemEventReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemEventReceiver, filter)
        }
        sticky?.let { systemEventReceiver.onReceive(this, it) }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Dynamic Island Service",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps the Dynamic Island overlay active around your notch"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildServiceNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Dynamic Island Active")
            .setContentText("Tap to customize notch & muted apps")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        try {
            unregisterReceiver(systemEventReceiver)
        } catch (_: Exception) {
        }
        composeView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        composeView = null
        lifecycleOwner?.performDestroy()
        lifecycleOwner = null
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
